package com.mygenshin.app.data

import com.mygenshin.core.database.dao.AccountDao
import com.mygenshin.core.database.dao.BuildPlanDao
import com.mygenshin.core.database.dao.EnkaDao
import com.mygenshin.core.database.dao.PlayerCacheDao
import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.model.AiContextChip
import com.mygenshin.core.model.BuildPlanCalculator
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.EnkaCharacter
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.network.OpenAiToolDefinition
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlin.math.round

data class ToolExecutionOutput(
    val displayTitle: String,
    val resultSummary: String,
    val jsonPayload: String,
    val isError: Boolean = false,
)

class LocalGenshinToolExecutor(
    private val accountDao: AccountDao,
    private val playerCacheDao: PlayerCacheDao,
    private val wikiDao: WikiDao,
    private val buildPlanDao: BuildPlanDao,
    private val enkaDao: EnkaDao? = null,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun toolDefinitions(): List<OpenAiToolDefinition> = listOf(
        OpenAiToolDefinition(
            name = "get_user_box",
            description = "查询当前已登录玩家的原神角色盒子（含等级、命座、武器和圣遗物套装摘要）。可按元素过滤。",
            parametersSchema = buildJsonObject {
                put("type", "object")
                put(
                    "properties",
                    buildJsonObject {
                        put(
                            "element",
                            buildJsonObject {
                                put("type", "string")
                                put("description", "可选元素过滤：PYRO/HYDRO/ANEMO/ELECTRO/DENDRO/CRYO/GEO 或中文如 火/水/雷")
                            },
                        )
                        put(
                            "limit",
                            buildJsonObject {
                                put("type", "integer")
                                put("description", "最多返回角色数量，默认 40")
                            },
                        )
                    },
                )
            },
        ),
        OpenAiToolDefinition(
            name = "get_character_build",
            description = "查询玩家已拥有的某个指定角色的详细练度（等级、命座、好感、佩戴武器、圣遗物主副词条及技能等级）。",
            parametersSchema = buildJsonObject {
                put("type", "object")
                put(
                    "properties",
                    buildJsonObject {
                        put(
                            "name",
                            buildJsonObject {
                                put("type", "string")
                                put("description", "角色名称或常见别名，例如 雷电将军、雷神、芙宁娜")
                            },
                        )
                    },
                )
                put("required", buildJsonArray { add(JsonPrimitive("name")) })
            },
        ),
        OpenAiToolDefinition(
            name = "query_wiki",
            description = "查询本地离线原神中文图鉴（角色、武器、圣遗物）以核实准确名称、星级、元素、副属性或套装效果，防止编造不存在的实体。",
            parametersSchema = buildJsonObject {
                put("type", "object")
                put(
                    "properties",
                    buildJsonObject {
                        put(
                            "category",
                            buildJsonObject {
                                put("type", "string")
                                put("description", "类别：character / weapon / artifact")
                            },
                        )
                        put(
                            "query",
                            buildJsonObject {
                                put("type", "string")
                                put("description", "搜索关键词（中文名、别名或英文名）")
                            },
                        )
                    },
                )
                put("required", buildJsonArray { add(JsonPrimitive("query")) })
            },
        ),
        OpenAiToolDefinition(
            name = "get_abyss_record",
            description = "查询当前玩家的深境螺旋（本期/上期）、幻想真境剧诗及账号活跃概览。",
            parametersSchema = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {})
            },
        ),
        OpenAiToolDefinition(
            name = "get_build_plans",
            description = "查询用户当前创建的养成计划列表及合并后的材料总需求。",
            parametersSchema = buildJsonObject {
                put("type", "object")
                put("properties", buildJsonObject {})
            },
        ),
    )

    suspend fun execute(toolName: String, argumentsJson: String): ToolExecutionOutput {
        val args = runCatching { json.parseToJsonElement(argumentsJson).jsonObject }.getOrNull()
        return when (toolName) {
            "get_user_box" -> runGetUserBox(args, accountDao.getActiveAccount()?.toDomain())
            "get_character_build" -> runGetCharacterBuild(args, accountDao.getActiveAccount()?.toDomain())
            "query_wiki" -> runQueryWiki(args)
            "get_abyss_record" -> runGetAbyssRecord(accountDao.getActiveAccount()?.toDomain())
            "get_build_plans" -> runGetBuildPlans()
            else -> ToolExecutionOutput(
                displayTitle = "未知工具 $toolName",
                resultSummary = "不支持的工具调用",
                jsonPayload = """{"error":"unknown_tool","tool":"$toolName"}""",
                isError = true,
            )
        }
    }

    /**
     * Builds a compact context summary block when context chips are attached (especially helpful
     * for models without native Tool Calling or to give immediate grounding).
     */
    suspend fun buildAttachedContextSummary(chips: List<AiContextChip>): String {
        if (chips.isEmpty()) return ""
        val account = accountDao.getActiveAccount()?.toDomain()
        val needsEnka = chips.any { it == AiContextChip.MyBox || it is AiContextChip.Character }
        val enka = if (needsEnka && enkaDao != null) {
            EnkaProfileResolver(enkaDao, account?.activeGameUid).resolve()
        } else null
        val sections = mutableListOf<String>()
        for (chip in chips) {
            when (chip) {
                AiContextChip.MyBox -> {
                    val out = runGetUserBox(null, account)
                    val enkaSummary = buildEnkaContextSnippet(enka, characterQuery = null)
                    val combined = if (enkaSummary.isNotBlank()) {
                        "【已附加：我的角色 Box】\n${out.jsonPayload}\n\n【已缓存 Enka 展柜精确面板】\n$enkaSummary"
                    } else {
                        "【已附加：我的角色 Box】\n${out.jsonPayload}"
                    }
                    sections += combined
                }
                AiContextChip.CurrentAbyss -> {
                    val out = runGetAbyssRecord(account)
                    sections += "【已附加：本期深渊与战绩】\n${out.jsonPayload}"
                }
                AiContextChip.BuildPlans -> {
                    val out = runGetBuildPlans()
                    sections += "【已附加：当前养成计划】\n${out.jsonPayload}"
                }
                is AiContextChip.Character -> {
                    val buildOut = runGetCharacterBuild(buildJsonObject { put("name", chip.characterName) }, account)
                    val wikiOut = runQueryWiki(
                        buildJsonObject {
                            put("category", "character")
                            put("query", chip.characterName)
                        },
                    )
                    val enkaSummary = buildEnkaContextSnippet(enka, characterQuery = chip.characterName)
                    val enkaPart = if (enkaSummary.isNotBlank()) "\nEnka 精确面板：$enkaSummary" else ""
                    sections += "【已附加角色：${chip.characterName}】\n图鉴信息：${wikiOut.jsonPayload}\n玩家练度：${buildOut.jsonPayload}$enkaPart"
                }
            }
        }
        return sections.joinToString("\n\n")
    }

    private suspend fun runGetUserBox(
        args: JsonObject?,
        account: MiyousheAccount?,
    ): ToolExecutionOutput {
        if (account == null) {
            return ToolExecutionOutput(
                displayTitle = "查询我的角色 Box",
                resultSummary = "未登录米游社",
                jsonPayload = """{"status":"not_logged_in","message":"用户尚未绑定米游社账号，无法读取角色盒子"}""",
            )
        }
        val rawElement = (args?.get("element") as? JsonPrimitive)?.content?.trim().orEmpty()
        val filterElement = parseElementHint(rawElement)
        val limit = ((args?.get("limit") as? JsonPrimitive)?.intOrNull ?: 40).coerceIn(1, 80)

        val chars = playerCacheDao.getOwnedCharacters(account.activeGameUid)
            .mapNotNull { it.toDomain() }
            .filter { filterElement == null || it.element == filterElement }
            .sortedWith(
                compareByDescending<com.mygenshin.core.model.OwnedCharacter> { it.level }
                    .thenByDescending { it.rarity.stars }
                    .thenByDescending { it.activedConstellationNum },
            )

        if (chars.isEmpty()) {
            return ToolExecutionOutput(
                displayTitle = "查询我的角色 Box",
                resultSummary = "暂无缓存角色",
                jsonPayload = """{"status":"empty","uid":"${account.activeGameUid}","message":"本地尚未同步角色数据，请提示用户先在「角色」页刷新同步"}""",
            )
        }

        val payload = buildJsonObject {
            put("uid", account.activeGameUid)
            put("adventure_rank", account.activeRoleLevel)
            put("total_count", chars.size)
            put(
                "characters",
                buildJsonArray {
                    for (c in chars.take(limit)) {
                        add(
                            buildJsonObject {
                                put("name", c.name)
                                put("element", c.element?.displayName ?: "无")
                                put("rarity", c.rarity.stars)
                                put("level", c.level)
                                put("constellation", c.activedConstellationNum)
                                c.weapon?.let { w ->
                                    put("weapon", "${w.name}(Lv.${w.level}/R${w.affixLevel})")
                                }
                                if (c.artifacts.isNotEmpty()) {
                                    val sets = c.artifacts.groupingBy { it.setName }.eachCount()
                                        .filter { it.key.isNotBlank() && it.value >= 2 }
                                        .entries.joinToString("+") { "${it.key}x${it.value}" }
                                    if (sets.isNotBlank()) put("artifact_sets", sets)
                                }
                            },
                        )
                    }
                },
            )
        }.toString()

        return ToolExecutionOutput(
            displayTitle = "查询我的角色 Box",
            resultSummary = "共 ${chars.size} 名角色",
            jsonPayload = payload,
        )
    }

    private suspend fun runGetCharacterBuild(
        args: JsonObject?,
        account: MiyousheAccount?,
    ): ToolExecutionOutput {
        val name = (args?.get("name") as? JsonPrimitive)?.content?.trim().orEmpty()
        if (account == null) {
            return ToolExecutionOutput(
                displayTitle = "查询角色练度：$name",
                resultSummary = "未登录米游社",
                jsonPayload = """{"status":"not_logged_in"}""",
            )
        }
        val ownedList = playerCacheDao.getOwnedCharacters(account.activeGameUid).mapNotNull { it.toDomain() }
        val matched = ownedList.firstOrNull {
            it.name.equals(name, ignoreCase = true) || GenshinTextFormatter.matchesSearch(name, it.name, "")
        } ?: return ToolExecutionOutput(
            displayTitle = "查询角色练度：$name",
            resultSummary = "未拥有或未同步",
            jsonPayload = """{"status":"not_owned","query":"$name"}""",
        )

        val payload = buildJsonObject {
            put("name", matched.name)
            put("level", matched.level)
            put("constellation", matched.activedConstellationNum)
            put("fetter", matched.fetter)
            put("element", matched.element?.displayName ?: "无")
            matched.weapon?.let { w ->
                put(
                    "weapon",
                    buildJsonObject {
                        put("name", w.name)
                        put("level", w.level)
                        put("refinement", w.affixLevel)
                        put("main_stat", "${w.mainStatLabel} ${w.mainStatValue}".trim())
                        put("sub_stat", "${w.subStatLabel} ${w.subStatValue}".trim())
                    },
                )
            }
            if (matched.skills.isNotEmpty()) {
                put(
                    "skills",
                    buildJsonArray {
                        matched.skills.forEach { sk ->
                            add(buildJsonObject { put("name", sk.name); put("level", sk.level) })
                        }
                    },
                )
            }
            if (matched.artifacts.isNotEmpty()) {
                put(
                    "artifacts",
                    buildJsonArray {
                        matched.artifacts.forEach { art ->
                            add(
                                buildJsonObject {
                                    put("pos", art.posName)
                                    put("set", art.setName)
                                    put("level", art.level)
                                    put("main", "${art.mainPropName} ${art.mainPropValue}".trim())
                                    put(
                                        "subs",
                                        art.subStats.joinToString(", ") { "${it.propName}${it.value}" },
                                    )
                                },
                            )
                        }
                    },
                )
            }
        }.toString()

        return ToolExecutionOutput(
            displayTitle = "查询角色练度：${matched.name}",
            resultSummary = "Lv.${matched.level} · C${matched.activedConstellationNum}",
            jsonPayload = payload,
        )
    }

    private fun buildEnkaContextSnippet(enka: EnkaResolution?, characterQuery: String?): String {
        val profile = enka?.profile ?: return ""
        val chars: List<EnkaCharacter> = if (characterQuery.isNullOrBlank()) {
            profile.characters
        } else {
            profile.characters.filter { ch ->
                ch.name.equals(characterQuery, ignoreCase = true) ||
                    GenshinTextFormatter.matchesSearch(characterQuery, ch.name, "")
            }
        }
        if (chars.isEmpty()) return ""
        return buildJsonObject {
            putEnkaSource(enka)
            put("uid", profile.uid)
            put(
                "characters",
                buildJsonArray {
                    chars.forEach { ch ->
                        add(
                            buildJsonObject {
                                put("name", ch.name)
                                put("level", ch.level)
                                put("constellation", ch.constellation)
                                put("max_hp", round(ch.maxHp))
                                put("atk", round(ch.atk))
                                put("def", round(ch.def))
                                put("crit_rate_pct", round(ch.critRate * 1000.0) / 10.0)
                                put("crit_dmg_pct", round(ch.critDmg * 1000.0) / 10.0)
                                put("er_pct", round(ch.energyRecharge * 1000.0) / 10.0)
                                put("em", round(ch.elementalMastery))
                                if (ch.elementalBonusName.isNotBlank() && ch.elementalBonusValue > 0.0) {
                                    put("elemental_bonus", "${ch.elementalBonusName} ${round(ch.elementalBonusValue * 1000.0) / 10.0}%")
                                }
                                put("total_cv", round(ch.totalArtifactCritValue * 10.0) / 10.0)
                                ch.weapon?.let { w ->
                                    put("weapon", "${w.name}(Lv.${w.level}/R${w.refinement}/基础攻击${round(w.baseAtk).toInt()})")
                                }
                            },
                        )
                    }
                },
            )
        }.toString()
    }

    private suspend fun runQueryWiki(args: JsonObject?): ToolExecutionOutput {
        val category = (args?.get("category") as? JsonPrimitive)?.content?.lowercase().orEmpty()
        val query = (args?.get("query") as? JsonPrimitive)?.content?.trim().orEmpty()
        if (query.isBlank()) {
            return ToolExecutionOutput("查询本地图鉴", "关键词为空", """{"items":[]}""")
        }

        val itemsArray = buildJsonArray {
            if (category.isBlank() || category == "character") {
                val chars = wikiDao.observeCharacters().first().map { it.toDomain() }
                    .filter { GenshinTextFormatter.matchesSearch(query, it.name, it.route) }
                    .take(5)
                chars.forEach { c ->
                    add(
                        buildJsonObject {
                            put("type", "character")
                            put("id", c.id)
                            put("name", c.name)
                            put("rarity", c.rarity.stars)
                            put("element", c.element?.displayName ?: "无")
                            put("weapon_type", c.weaponType.displayName)
                            put("region", c.regionDisplayName)
                            put("ascension_stat", c.specialPropName)
                        },
                    )
                }
            }
            if (category.isBlank() || category == "weapon") {
                val weapons = wikiDao.observeWeapons().first().map { it.toDomain() }
                    .filter { GenshinTextFormatter.matchesSearch(query, it.name, it.route) }
                    .take(5)
                weapons.forEach { w ->
                    add(
                        buildJsonObject {
                            put("type", "weapon")
                            put("id", w.id)
                            put("name", w.name)
                            put("rarity", w.rarity.stars)
                            put("weapon_type", w.weaponType.displayName)
                            put("sub_stat", w.specialPropName)
                        },
                    )
                }
            }
            if (category.isBlank() || category == "artifact") {
                val artifacts = wikiDao.observeArtifacts().first().map { it.toDomain() }
                    .filter { GenshinTextFormatter.matchesSearch(query, it.name, it.route) }
                    .take(5)
                artifacts.forEach { a ->
                    add(
                        buildJsonObject {
                            put("type", "artifact")
                            put("id", a.id)
                            put("name", a.name)
                            put("two_piece", a.twoPieceBonus)
                            put("four_piece", a.fourPieceBonus)
                        },
                    )
                }
            }
        }

        return ToolExecutionOutput(
            displayTitle = "查询图鉴：$query",
            resultSummary = "命中 ${itemsArray.size} 条记录",
            jsonPayload = buildJsonObject { put("items", itemsArray) }.toString(),
        )
    }

    private suspend fun runGetAbyssRecord(
        account: MiyousheAccount?,
    ): ToolExecutionOutput {
        if (account == null) return ToolExecutionOutput("查询深渊与战绩", "未登录米游社", """{"status":"not_logged_in"}""")
        val chronicle = playerCacheDao.getBattleChronicle(account.activeGameUid)?.toDomain()
            ?: return ToolExecutionOutput(
                "查询深渊与战绩",
                "尚未同步战绩",
                """{"status":"empty","message":"请提示用户在「我的 → 战绩中心」刷新同步"}""",
            )
        val payload = buildJsonObject {
            put("active_days", chronicle.activeDayNumber)
            put("achievements", chronicle.achievementNumber)
            put("avatar_count", chronicle.avatarNumber)
            put("spiral_abyss_summary", chronicle.spiralAbyssLabel)
            put("role_combat_summary", chronicle.roleCombatSummary)
            chronicle.currentAbyss?.let { ab ->
                put(
                    "current_abyss",
                    buildJsonObject {
                        put("max_floor", ab.maxFloor)
                        put("total_star", ab.totalStar)
                        put("battles", ab.totalBattleTimes)
                    },
                )
            }
        }.toString()
        return ToolExecutionOutput(
            displayTitle = "查询深渊与战绩",
            resultSummary = chronicle.spiralAbyssLabel.ifBlank { "已读取战绩" },
            jsonPayload = payload,
        )
    }

    private suspend fun runGetBuildPlans(): ToolExecutionOutput {
        val plans = buildPlanDao.observePlans().first().map { it.toDomain() }
        if (plans.isEmpty()) {
            return ToolExecutionOutput("查询养成计划", "暂无计划", """{"plans":[],"total_materials":[]}""")
        }
        val aggregated = BuildPlanCalculator.aggregatePlans(plans)
        val payload = buildJsonObject {
            put(
                "plans",
                buildJsonArray {
                    plans.forEach { p ->
                        add(
                            buildJsonObject {
                                put("type", p.targetType.name)
                                put("name", p.targetName)
                                put("level", "${p.currentLevel}->${p.targetLevel}")
                                if (p.targetType.name == "CHARACTER") {
                                    put(
                                        "talents",
                                        "${p.currentNormalLevel}/${p.currentSkillLevel}/${p.currentBurstLevel}->${p.targetNormalLevel}/${p.targetSkillLevel}/${p.targetBurstLevel}",
                                    )
                                }
                            },
                        )
                    }
                },
            )
            put(
                "top_materials",
                buildJsonArray {
                    aggregated.take(15).forEach { m ->
                        add(buildJsonObject { put("name", m.name); put("count", m.count) })
                    }
                },
            )
        }.toString()
        return ToolExecutionOutput(
            displayTitle = "查询养成计划",
            resultSummary = "共 ${plans.size} 项计划",
            jsonPayload = payload,
        )
    }

    private fun parseElementHint(raw: String): ElementType? = when (raw.lowercase()) {
        "pyro", "fire", "火" -> ElementType.PYRO
        "hydro", "water", "水" -> ElementType.HYDRO
        "anemo", "wind", "风" -> ElementType.ANEMO
        "electro", "electric", "雷" -> ElementType.ELECTRO
        "dendro", "grass", "草" -> ElementType.DENDRO
        "cryo", "ice", "冰" -> ElementType.CRYO
        "geo", "rock", "岩" -> ElementType.GEO
        else -> null
    }
}
