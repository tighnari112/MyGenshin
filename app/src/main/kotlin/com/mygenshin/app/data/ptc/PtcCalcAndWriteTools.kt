package com.mygenshin.app.data.ptc

import com.mygenshin.core.database.dao.AiDao
import com.mygenshin.core.database.dao.BuildPlanDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.model.AiTeamMemberSuggestion
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanCalculator
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.GenshinStatCalculator
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.SavedTeamPlan
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.ptc.GsPtcCalculators
import com.mygenshin.core.ptc.PtcHostToolOutcome
import com.mygenshin.core.ptc.PtcWriteAuthorization
import kotlin.math.round
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

internal class PtcCalcAndWriteTools(
    private val snapshot: TurnWikiSnapshot,
    private val authorization: PtcWriteAuthorization,
    private val wikiRepository: WikiRepository,
    private val buildPlanDao: BuildPlanDao,
    private val buildPlanRepository: BuildPlanRepository,
    private val aiDao: AiDao,
) {
    fun artifactCritValue(args: JsonObject?) =
        PtcHostToolOutcome(GsPtcCalculators.computeArtifactCritValue(args).toString(), "计算圣遗物双暴分")

    fun damageExpectation(args: JsonObject?) =
        PtcHostToolOutcome(GsPtcCalculators.computeDamageExpectation(args).toString(), "计算期望伤害")

    fun compareBuilds(args: JsonObject?) =
        PtcHostToolOutcome(GsPtcCalculators.computeBuildComparison(args).toString(), "对比配装伤害收益")

    fun reactionTable(args: JsonObject?) =
        PtcHostToolOutcome(GsPtcCalculators.getReactionTable(args).toString(), "查询等级与反应系数表")

    fun wishPlan(args: JsonObject?) =
        PtcHostToolOutcome(GsPtcCalculators.computeWishPlan(args).toString(), "精确 DP 抽卡概率规划")

    suspend fun characterStats(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val level = (args.int("level") ?: 90).coerceIn(1, 90)
        val ascended = args.bool("ascended", default = false)
        val summary = snapshot.findWikiCharacter(query)
            ?: return ptcError("未找到角色: $query", "角色不存在")
        val detail = wikiRepository.getCharacterDetail(summary.id).getOrNull()
            ?: return ptcError("未能获取角色详情", "详情失败")
        val curve = wikiRepository.getStatCurves("avatar")
        val stats = GenshinStatCalculator.calculateCharacterStats(detail, level, ascended, curve)
        val payload = buildJsonObject {
            put("name", summary.name)
            put("level", stats.level)
            put("ascended", stats.ascended)
            put("base_hp", round(stats.maxHp))
            put("base_atk", round(stats.atk))
            put("base_def", round(stats.def))
            put("ascension_stat", stats.specialPropName)
            put("ascension_value", GenshinStatCalculator.formatPropValue(stats.specialPropType, stats.specialPropValue))
        }.toString()
        return PtcHostToolOutcome(payload, "${summary.name} Lv.$level 面板")
    }

    suspend fun weaponStats(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val level = (args.int("level") ?: 90).coerceIn(1, 90)
        val ascended = args.bool("ascended", default = false)
        val summary = snapshot.findWikiWeapon(query)
            ?: return ptcError("未找到武器: $query", "武器不存在")
        val detail = wikiRepository.getWeaponDetail(summary.id).getOrNull()
            ?: return ptcError("未能获取武器详情", "详情失败")
        val curve = wikiRepository.getStatCurves("weapon")
        val stats = GenshinStatCalculator.calculateWeaponStats(detail, level, ascended, curve)
        val payload = buildJsonObject {
            put("name", summary.name)
            put("level", stats.level)
            put("base_atk", round(stats.baseAtk))
            put("sub_stat", stats.subStatName)
            put("sub_value", GenshinStatCalculator.formatPropValue(stats.subStatType, stats.subStatValue))
        }.toString()
        return PtcHostToolOutcome(payload, "${summary.name} Lv.$level 面板")
    }

    suspend fun buildMaterials(args: JsonObject?): PtcHostToolOutcome {
        val type = args.str("type").lowercase().ifBlank { "character" }
        val query = args.str("query", "name", "id")
        val fromLv = (args.int("from_level", "fromLevel") ?: 1).coerceIn(1, 90)
        val toLv = (args.int("to_level", "toLevel") ?: 90).coerceIn(fromLv, 90)
        val allMaterials = snapshot.materials().associateBy { it.id }

        val reqs = if (type == "weapon") {
            val w = snapshot.findWikiWeapon(query)
                ?: return ptcError("未找到武器: $query", "武器不存在")
            val detail = wikiRepository.getWeaponDetail(w.id).getOrNull()
                ?: return ptcError("武器详情获取失败", "详情失败")
            BuildPlanCalculator.calculateWeaponRequirements(detail, fromLv, toLv, allMaterials)
        } else {
            val c = snapshot.findWikiCharacter(query)
                ?: return ptcError("未找到角色: $query", "角色不存在")
            val detail = wikiRepository.getCharacterDetail(c.id).getOrNull()
                ?: return ptcError("角色详情获取失败", "详情失败")
            BuildPlanCalculator.calculateCharacterRequirements(
                detail = detail,
                fromLevel = fromLv,
                toLevel = toLv,
                fromNormal = (args.int("from_normal", "fromNormal") ?: 1).coerceIn(1, 10),
                toNormal = (args.int("to_normal", "toNormal") ?: 1).coerceIn(1, 10),
                fromSkill = (args.int("from_skill", "fromSkill") ?: 1).coerceIn(1, 10),
                toSkill = (args.int("to_skill", "toSkill") ?: 9).coerceIn(1, 10),
                fromBurst = (args.int("from_burst", "fromBurst") ?: 1).coerceIn(1, 10),
                toBurst = (args.int("to_burst", "toBurst") ?: 9).coerceIn(1, 10),
                materials = allMaterials,
            )
        }

        val payload = buildJsonObject {
            put("query", query)
            put("from_level", fromLv)
            put("to_level", toLv)
            put(
                "materials",
                buildJsonArray {
                    reqs.forEach { m ->
                        add(
                            buildJsonObject {
                                put("name", m.name)
                                put("count", m.count)
                                put("category", m.category)
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "共 ${reqs.size} 种材料")
    }

    // ======================== Plans & Saved Teams (Read + Guarded Write) ========================

    suspend fun planList(): PtcHostToolOutcome {
        val plans = buildPlanDao.observePlans().first().map { it.toDomain() }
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
                                if (p.targetType == BuildPlanTargetType.CHARACTER) {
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
                    aggregated.take(20).forEach { m ->
                        add(buildJsonObject { put("name", m.name); put("count", m.count) })
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "共 ${plans.size} 项计划")
    }

    private suspend fun savePlan(plan: BuildPlan, args: JsonObject?): PtcHostToolOutcome? = writeLock.withLock {
        val existing = buildPlanDao.findByTarget(plan.targetType.name, plan.targetId)?.toDomain()
        val confirmed = args?.get("confirm_overwrite") == JsonPrimitive(true)
        if (existing != null && !authorization.canOverwrite(confirmed)) {
            val result = buildJsonObject {
                put("written", false)
                put("requires_confirmation", true)
                put("name", plan.targetName)
                put("id", plan.targetId)
                put("diff", planDiff(existing, plan))
                put("hint", "已有同目标计划，请用 gs.ui.emit 展示变更并由用户手动确认。")
            }
            return@withLock PtcHostToolOutcome(result.toString(), "已有计划，等待确认", isWrite = true)
        }
        buildPlanRepository.upsertPlan(plan.copy(id = existing?.id ?: 0L))
        null
    }

    suspend fun planAddCharacter(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val all = snapshot.characters()
        val candidates = writeCandidates(query, all.map { WriteTarget(it.id, it.name, it.route) })
        val target = candidates.singleOrNull() ?: return unresolvedTarget(query, candidates)
        val summary = all.first { it.id == target.id }
        val detail = wikiRepository.getCharacterDetail(summary.id).getOrNull()
            ?: return ptcError("未能获取角色详情", "详情失败", isWrite = true)

        val fromLv = (args.int("from_level", "fromLevel") ?: 1).coerceIn(1, 90)
        val toLv = (args.int("to_level", "toLevel") ?: 90).coerceIn(fromLv, 90)
        val fromN = (args.int("from_normal", "fromNormal") ?: 1).coerceIn(1, 10)
        val toN = (args.int("to_normal", "toNormal") ?: fromN).coerceIn(fromN, 10)
        val fromE = (args.int("from_skill", "fromSkill") ?: 1).coerceIn(1, 10)
        val toE = (args.int("to_skill", "toSkill") ?: maxOf(fromE, 9)).coerceIn(fromE, 10)
        val fromQ = (args.int("from_burst", "fromBurst") ?: 1).coerceIn(1, 10)
        val toQ = (args.int("to_burst", "toBurst") ?: maxOf(fromQ, 9)).coerceIn(fromQ, 10)

        val allMaterials = snapshot.materials().associateBy { it.id }
        val reqs = BuildPlanCalculator.calculateCharacterRequirements(
            detail = detail,
            fromLevel = fromLv,
            toLevel = toLv,
            fromNormal = fromN,
            toNormal = toN,
            fromSkill = fromE,
            toSkill = toE,
            fromBurst = fromQ,
            toBurst = toQ,
            materials = allMaterials,
        )
        val plan = BuildPlan(
            targetType = BuildPlanTargetType.CHARACTER,
            targetId = summary.id,
            targetName = summary.name,
            targetIcon = summary.icon,
            rarity = summary.rarity,
            element = summary.element,
            currentLevel = fromLv,
            targetLevel = toLv,
            currentNormalLevel = fromN,
            targetNormalLevel = toN,
            currentSkillLevel = fromE,
            targetSkillLevel = toE,
            currentBurstLevel = fromQ,
            targetBurstLevel = toQ,
            requirements = reqs,
            updatedAtMillis = System.currentTimeMillis(),
        )
        savePlan(plan, args)?.let { return it }
        val payload = buildJsonObject {
            put("written", true)
            put("name", summary.name)
            put("level", "$fromLv->$toLv")
            put("talents", "$fromN/$fromE/$fromQ->$toN/$toE/$toQ")
            put("material_types", reqs.size)
        }.toString()
        return PtcHostToolOutcome(payload, "已写入养成计划：${summary.name}", isWrite = true)
    }

    suspend fun planAddWeapon(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val all = snapshot.weapons()
        val candidates = writeCandidates(query, all.map { WriteTarget(it.id.toString(), it.name, it.route) })
        val target = candidates.singleOrNull() ?: return unresolvedTarget(query, candidates)
        val summary = all.first { it.id.toString() == target.id }
        val detail = wikiRepository.getWeaponDetail(summary.id).getOrNull()
            ?: return ptcError("未能获取武器详情", "详情失败", isWrite = true)

        val fromLv = (args.int("from_level", "fromLevel") ?: 1).coerceIn(1, 90)
        val toLv = (args.int("to_level", "toLevel") ?: 90).coerceIn(fromLv, 90)
        val allMaterials = snapshot.materials().associateBy { it.id }
        val reqs = BuildPlanCalculator.calculateWeaponRequirements(detail, fromLv, toLv, allMaterials)
        val plan = BuildPlan(
            targetType = BuildPlanTargetType.WEAPON,
            targetId = summary.id.toString(),
            targetName = summary.name,
            targetIcon = summary.icon,
            rarity = summary.rarity,
            element = null,
            currentLevel = fromLv,
            targetLevel = toLv,
            requirements = reqs,
            updatedAtMillis = System.currentTimeMillis(),
        )
        savePlan(plan, args)?.let { return it }
        val payload = buildJsonObject {
            put("written", true)
            put("name", summary.name)
            put("level", "$fromLv->$toLv")
            put("material_types", reqs.size)
        }.toString()
        return PtcHostToolOutcome(payload, "已写入武器养成：${summary.name}", isWrite = true)
    }

    suspend fun teamListSaved(): PtcHostToolOutcome {
        val teams = aiDao.observeSavedTeams().first().map { it.toDomain() }
        val payload = buildJsonObject {
            put(
                "teams",
                buildJsonArray {
                    teams.forEach { t ->
                        add(
                            buildJsonObject {
                                put("title", t.title)
                                put("subtitle", t.subtitle)
                                put("members", buildJsonArray { t.members.forEach { add(JsonPrimitive(it.name)) } })
                                put("rotation", t.rotation)
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "已收藏 ${teams.size} 支队伍")
    }

    suspend fun teamSave(args: JsonObject?): PtcHostToolOutcome {
        val title = args.str("title").ifBlank { "推荐配队" }
        val subtitle = args.str("subtitle")
        val rotation = args.str("rotation")
        val substitutes = args.str("substitutes")
        val wikiChars = snapshot.characters()
        val membersArr = args?.get("members") as? JsonArray ?: JsonArray(emptyList())
        if (membersArr.size !in 1..4) {
            return ptcError("配队需提供 1–4 名角色", "保存失败", isWrite = true)
        }
        val targets = wikiChars.map { WriteTarget(it.id, it.name, it.route) }
        val members = membersArr.map { el ->
            val obj = el as? JsonObject
            val query = (el as? JsonPrimitive)?.contentOrNull?.trim() ?: obj.str("id", "name")
            val candidates = writeCandidates(query, targets)
            val target = candidates.singleOrNull() ?: return unresolvedTarget(query, candidates)
            val matched = wikiChars.first { it.id == target.id }
            AiTeamMemberSuggestion(
                name = matched.name,
                roleLabel = obj.str("role", "roleLabel"),
                weaponName = obj.str("weapon", "weaponName"),
                artifactSet = obj.str("artifact", "artifactSet"),
                element = matched.element,
                rarity = matched.rarity,
                icon = matched.icon,
                verifiedCharacterId = matched.id,
                isVerified = true,
            )
        }.distinctBy { it.verifiedCharacterId }
        val tags = args.strList("tags")
        val plan = SavedTeamPlan(
            title = title,
            subtitle = subtitle,
            members = members,
            rotation = rotation,
            substitutes = substitutes,
            tags = tags,
            createdAtMillis = System.currentTimeMillis(),
        )
        val identity = plan.identity()
        val id = writeLock.withLock {
            val duplicate = aiDao.observeSavedTeams().first().firstOrNull { it.toDomain().identity() == identity }
            if (duplicate != null) {
                val receipt = buildJsonObject {
                    put("written", false)
                    put("duplicate", true)
                    put("id", duplicate.id)
                    put("title", duplicate.title)
                }
                return PtcHostToolOutcome(receipt.toString(), "配队已收藏：$title", isWrite = true)
            }
            aiDao.insertSavedTeam(plan.toEntity())
        }
        val payload = buildJsonObject {
            put("written", true)
            put("id", id)
            put("title", title)
            put("members", buildJsonArray { members.forEach { add(JsonPrimitive(it.name)) } })
        }.toString()
        return PtcHostToolOutcome(payload, "已收藏配队：$title", isWrite = true)
    }

    companion object {
        // Shared by all turns, including retries running concurrently in separate bridges.
        private val writeLock = Mutex()
    }
}

private data class WriteTarget(val id: String, val name: String, val route: String)

/** IDs and exact names win. Never choose an arbitrary first hit from a search result. */
private fun writeCandidates(raw: String, targets: List<WriteTarget>): List<WriteTarget> {
    val query = raw.trim()
    if (query.isBlank()) return emptyList()
    return targets.filter { it.id.equals(query, true) }.ifEmpty {
        targets.filter { it.name.equals(query, true) || it.route.equals(query, true) }
    }.ifEmpty {
        targets.filter { GenshinTextFormatter.matchesSearch(query, it.name, it.route) }
    }
}

private fun unresolvedTarget(query: String, candidates: List<WriteTarget>): PtcHostToolOutcome {
    val message = if (candidates.isEmpty()) "请提供有效的名称或 ID" else "请确认目标后使用完整名称或 ID"
    val result = buildJsonObject {
        put("written", false)
        put("query", query)
        put("message", message)
        put("candidates", buildJsonArray {
            candidates.forEach { add(buildJsonObject { put("id", it.id); put("name", it.name) }) }
        })
    }
    return PtcHostToolOutcome(result.toString(), message, isWrite = true, isError = true)
}

private fun planDiff(existing: BuildPlan, proposed: BuildPlan): JsonObject = buildJsonObject {
    fun change(field: String, before: Int, after: Int) {
        if (before != after) put(field, buildJsonObject { put("before", before); put("after", after) })
    }
    change("from_level", existing.currentLevel, proposed.currentLevel)
    change("to_level", existing.targetLevel, proposed.targetLevel)
    if (existing.targetType == BuildPlanTargetType.CHARACTER) {
        change("from_normal", existing.currentNormalLevel, proposed.currentNormalLevel)
        change("to_normal", existing.targetNormalLevel, proposed.targetNormalLevel)
        change("from_skill", existing.currentSkillLevel, proposed.currentSkillLevel)
        change("to_skill", existing.targetSkillLevel, proposed.targetSkillLevel)
        change("from_burst", existing.currentBurstLevel, proposed.currentBurstLevel)
        change("to_burst", existing.targetBurstLevel, proposed.targetBurstLevel)
    }
}

private fun SavedTeamPlan.identity(): Pair<String, Set<String>> {
    val normalizedTitle = java.text.Normalizer.normalize(title, java.text.Normalizer.Form.NFKC)
        .trim().lowercase().replace(Regex("""\s+"""), " ")
    val ids = members.mapTo(mutableSetOf()) {
        it.verifiedCharacterId?.trim()?.lowercase()?.takeIf(String::isNotEmpty) ?: "name:" + it.name.trim().lowercase()
    }
    return normalizedTitle to ids
}
