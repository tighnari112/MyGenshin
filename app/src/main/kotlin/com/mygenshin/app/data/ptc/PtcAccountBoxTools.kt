package com.mygenshin.app.data.ptc

import com.mygenshin.app.data.EnkaProfileResolver
import com.mygenshin.app.data.EnkaResolution
import com.mygenshin.app.data.putEnkaSource
import com.mygenshin.core.database.dao.GachaDao
import com.mygenshin.core.database.dao.PlayerCacheDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.model.ArtifactBuildArchetype
import com.mygenshin.core.model.ArtifactBuildEvaluator
import com.mygenshin.core.model.ArtifactPieceEvalInput
import com.mygenshin.core.model.ArtifactSubstatEvalInput
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.EnkaCharacter
import com.mygenshin.core.model.EnkaProfile
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.ResinEstimator
import com.mygenshin.core.model.TravelerIdResolver
import com.mygenshin.core.model.UigfGachaParser
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.ptc.GsPtcCalculators
import com.mygenshin.core.ptc.PtcHostToolOutcome
import kotlin.math.round
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class PtcAccountBoxTools(
    private val acc: MiyousheAccount?,
    private val enka: EnkaProfileResolver,
    private val snapshot: TurnWikiSnapshot,
    private val playerCacheDao: PlayerCacheDao,
    private val gachaDao: GachaDao,
    private val playerDataRepository: PlayerDataRepository,
    private val wikiRepository: WikiRepository,
) {
    // ======================== Account & Daily Note ========================

    fun accountGetActive(): PtcHostToolOutcome {
        if (acc == null) return PtcHostToolOutcome("""{"logged_in":false}""", "未登录账号")
        val payload = buildJsonObject {
            put("logged_in", true)
            put("uid", acc.activeGameUid)
            put("nickname", acc.activeRoleNickname.ifBlank { acc.nickname })
            put("server", acc.activeServerName)
            put("adventure_rank", acc.activeRoleLevel)
        }.toString()
        return PtcHostToolOutcome(payload, "UID ${acc.activeGameUid}")
    }

    suspend fun accountGetDailyNote(): PtcHostToolOutcome {
        if (acc == null) return PtcHostToolOutcome("""{"status":"not_logged_in"}""", "未登录")
        val note = playerCacheDao.getDailyNote(acc.activeGameUid)?.toDomain()
            ?: return PtcHostToolOutcome("""{"status":"empty"}""", "暂无便笺缓存")
        val now = System.currentTimeMillis()
        val live = ResinEstimator.estimate(note, now)
        val payload = buildJsonObject {
            put("uid", acc.activeGameUid)
            put("current_resin", live.currentResin)
            put("max_resin", live.maxResin)
            put("is_resin_full", live.isResinFull)
            put("remaining_resin_seconds", live.remainingResinSeconds)
            put("estimated_full_text", ResinEstimator.formatEstimatedFullTime(live.estimatedFullAtMillis, now))
            put("commissions_done", note.finishedTaskNum)
            put("commissions_total", note.totalTaskNum)
            put("extra_commission_claimed", note.isExtraTaskRewardReceived)
            put("weekly_boss_discount_remaining", note.remainResinDiscountNum)
            put("weekly_boss_discount_limit", note.resinDiscountNumLimit)
            put("home_coin", live.currentHomeCoin)
            put("max_home_coin", live.maxHomeCoin)
            put("transformer_obtained", note.transformerObtained)
            put("transformer_ready", note.transformerReached)
            put("transformer_recovery", note.transformerRecoveryText)
            put("expedition_count", note.currentExpeditionNum)
            put("expedition_max", note.maxExpeditionNum)
            put(
                "expeditions",
                buildJsonArray {
                    note.expeditions.forEach { exp ->
                        add(
                            buildJsonObject {
                                put("status", exp.status)
                                put("remaining_seconds", exp.remainedTimeSeconds)
                            },
                        )
                    }
                },
            )
            put("synced_ago", live.syncedAgoText)
        }.toString()
        return PtcHostToolOutcome(payload, "树脂 ${live.currentResin}/${live.maxResin}")
    }

    suspend fun accountGetSignInStatus(): PtcHostToolOutcome {
        if (acc == null) return PtcHostToolOutcome("""{"status":"not_logged_in"}""", "未登录")
        val status = playerDataRepository.getSignInStatus(force = false).getOrNull()
            ?.takeIf { it.gameUid == acc.activeGameUid }
            ?: return PtcHostToolOutcome("""{"status":"unavailable"}""", "无法获取签到状态")
        val payload = buildJsonObject {
            put("uid", status.gameUid)
            put("is_signed_today", status.isSignedToday)
            put("total_sign_days", status.totalSignDays)
            put("missed_days", status.missedDays)
            put("today_date", status.todayDate)
            status.todayAward?.let { award ->
                put(
                    "today_award",
                    buildJsonObject {
                        put("name", award.name)
                        put("count", award.count)
                    },
                )
            }
            put("message", status.message)
        }.toString()
        val short = if (status.isSignedToday) "已签到(${status.totalSignDays}天)" else "今日未签到"
        return PtcHostToolOutcome(payload, short)
    }

    // ======================== Box & Enka ========================

    suspend fun boxList(args: JsonObject?): PtcHostToolOutcome {
        val filterEl = parseElement(args.str("element"))
        val filterRarity = args.int("rarity")
        val minLevel = args.int("minLevel", "min_level") ?: 0
        val limit = (args.int("limit") ?: 80).coerceIn(1, 120)

        val requestedUid = args.str("uid")
        val resolution = enka.resolve(requestedUid)
        val enkaProfile = resolution.profile
        val enkaByAvatarId = enkaProfile?.characters?.associateBy { it.avatarId }.orEmpty()

        if (acc == null || (requestedUid.isNotBlank() && requestedUid != acc.activeGameUid)) {
            if (enkaProfile != null && enkaProfile.characters.isNotEmpty()) {
                val filteredEnka = enkaProfile.characters
                    .filter { filterEl == null || it.element == filterEl }
                    .filter { filterRarity == null || it.rarity.stars == filterRarity }
                    .filter { it.level >= minLevel }
                val payload = buildJsonObject {
                    putEnkaSource(resolution)
                    put("uid", enkaProfile.uid)
                    put("total_count", filteredEnka.size)
                    put(
                        "characters",
                        buildJsonArray {
                            filteredEnka.take(limit).forEach { add(serializeEnkaCharacter(it)) }
                        },
                    )
                }.toString()
                return PtcHostToolOutcome(payload, "Enka 展柜 ${filteredEnka.size} 人")
            }
            if (requestedUid.isNotBlank()) {
                return PtcHostToolOutcome("""{"status":"empty","characters":[]}""", "指定 UID 暂无展柜缓存")
            }
            return PtcHostToolOutcome("""{"status":"not_logged_in","characters":[]}""", "未登录")
        }

        val chars = playerCacheDao.getOwnedCharacters(acc.activeGameUid)
            .mapNotNull { it.toDomain() }
            .filter { filterEl == null || it.element == filterEl }
            .filter { filterRarity == null || it.rarity.stars == filterRarity }
            .filter { it.level >= minLevel }
            .sortedWith(
                compareByDescending<com.mygenshin.core.model.OwnedCharacter> { it.level }
                    .thenByDescending { it.rarity.stars }
                    .thenByDescending { it.activedConstellationNum },
            )

        val payload = buildJsonObject {
            put("uid", acc.activeGameUid)
            put("total_count", chars.size)
            if (enkaProfile != null) {
                put("enka_cached_uid", enkaProfile.uid)
                put("enka_showcase_count", enkaProfile.characters.size)
            }
            put(
                "characters",
                buildJsonArray {
                    chars.take(limit).forEach { c ->
                        val totalCv = c.artifacts.sumOf { art ->
                            art.subStats.sumOf { sub ->
                                GsPtcCalculators.cvContribution(sub.propName, GsPtcCalculators.parsePercent(sub.value))
                            }
                        }
                        val enkaMatch = enkaByAvatarId[c.id]
                        add(
                            buildJsonObject {
                                put("id", c.id.toString())
                                put("name", c.name)
                                put("element", c.element?.displayName ?: "无")
                                put("rarity", c.rarity.stars)
                                put("level", c.level)
                                put("constellation", c.activedConstellationNum)
                                put("fetter", c.fetter)
                                c.weapon?.let { w ->
                                    put("weapon", w.name)
                                    put("weapon_level", w.level)
                                    put("weapon_refinement", w.affixLevel)
                                }
                                if (c.artifacts.isNotEmpty()) {
                                    val sets = c.artifacts.groupingBy { it.setName }.eachCount()
                                        .filter { it.key.isNotBlank() && it.value >= 2 }
                                        .entries.joinToString("+") { "${it.key}x${it.value}" }
                                    if (sets.isNotBlank()) put("artifact_sets", sets)
                                    if (totalCv > 0.0) put("artifact_cv", round(totalCv * 10.0) / 10.0)
                                }
                                if (c.skills.isNotEmpty()) {
                                    val activeSkills = c.skills.filter { it.isActive }.ifEmpty { c.skills.take(3) }
                                    if (activeSkills.isNotEmpty()) {
                                        put("skills_text", activeSkills.joinToString(" / ") { "${it.name} Lv.${it.level}" })
                                    }
                                } else if (enkaMatch != null && enkaMatch.skillLevels.isNotEmpty()) {
                                    val labels = listOf("A", "E", "Q")
                                    put(
                                        "skills_text",
                                        enkaMatch.skillLevels.take(3).mapIndexed { i, lv -> "${labels[i]} $lv" }.joinToString(" / "),
                                    )
                                }
                                if (enkaMatch != null) {
                                    put("has_enka_panel", true)
                                    put("enka_max_hp", round(enkaMatch.maxHp))
                                    put("enka_atk", round(enkaMatch.atk))
                                    put("enka_crit_rate_pct", round(enkaMatch.critRate * 1000.0) / 10.0)
                                    put("enka_crit_dmg_pct", round(enkaMatch.critDmg * 1000.0) / 10.0)
                                }
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "共 ${chars.size} 名角色")
    }

    suspend fun boxGetCharacter(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val travelerElement = parseTravelerElementQuery(query)
        val requestedUid = args.str("uid")
        val owned = acc?.takeIf { requestedUid.isBlank() || requestedUid == it.activeGameUid }
            ?.let { playerCacheDao.getOwnedCharacters(it.activeGameUid).mapNotNull { e -> e.toDomain() } }.orEmpty()
        var matched = owned.firstOrNull {
            it.id.toString() == query ||
                it.name.equals(query, ignoreCase = true) ||
                GenshinTextFormatter.matchesSearch(query, it.name, "") ||
                (travelerElement != null && TravelerIdResolver.isTravelerId(it.id.toString()))
        }
        // Auto-sync full Miyoushe detail (weapons/artifacts/skills) once if only summary is cached
        if (matched != null && !matched.hasFullDetail) {
            runCatching { playerDataRepository.refreshOwnedCharacterDetail(matched.id).getOrNull() }
                .getOrNull()
                ?.takeIf { it.gameUid == acc?.activeGameUid && it.id == matched.id }
                ?.let { fresh -> matched = fresh }
        }

        // Resolve Enka showcase (prefer cached, auto-fetch active UID once if missing/outdated)
        val resolution = resolveEnkaProfile(requestedUid, forceRefresh = false)
        val (enkaProfile, enkaRefreshWarning) = resolution
        val enkaMatch = enkaProfile?.characters?.firstOrNull { ch ->
            if (matched != null) {
                ch.avatarId == matched.id || ch.name.equals(matched.name, ignoreCase = true)
            } else {
                ch.avatarId.toString() == query ||
                    ch.name.equals(query, ignoreCase = true) ||
                    GenshinTextFormatter.matchesSearch(query, ch.name, "") ||
                    (travelerElement != null && TravelerIdResolver.isTravelerId(ch.avatarId.toString()))
            }
        }

        if (matched == null) {
            if (enkaMatch != null) {
                val payload = buildJsonObject {
                    putEnkaSource(resolution)
                    put("uid", enkaProfile.uid)
                    put("fetched_at_millis", enkaProfile.fetchedAtMillis)
                    val ageMin = ((System.currentTimeMillis() - enkaProfile.fetchedAtMillis).coerceAtLeast(0L) / 60_000L)
                    put("age_minutes", ageMin)
                    put("is_stale", ageMin > 60L)
                    if (enkaRefreshWarning != null) put("enka_refresh_warning", enkaRefreshWarning)
                    serializeEnkaCharacterFields(enkaMatch, this)
                }.toString()
                return PtcHostToolOutcome(payload, "${enkaMatch.name} Enka 面板 Lv.${enkaMatch.level}")
            }
            if (acc == null) {
                return PtcHostToolOutcome("""{"status":"not_logged_in"}""", "未登录且无 Enka 展柜")
            }
            return ptcStatus("not_owned", "query", query, "未拥有 $query")
        }

        // Resolve untruncated official skill names by skillId from local Wiki cache (Miyoushe truncates names at 8 chars)
        val wikiSkillNamesById = resolveWikiSkillNamesById(matched.id.toString(), matched.element)

        var totalCv = 0.0
        val setCounts = LinkedHashMap<String, Int>()
        val artifactsJson = buildJsonArray {
            matched.artifacts.forEach { art ->
                if (art.setName.isNotBlank()) {
                    setCounts[art.setName] = (setCounts[art.setName] ?: 0) + 1
                }
                val pieceCv = art.subStats.sumOf { sub ->
                    GsPtcCalculators.cvContribution(sub.propName, GsPtcCalculators.parsePercent(sub.value))
                }
                totalCv += pieceCv
                val subsArray = buildJsonArray {
                    art.subStats.forEach { s ->
                        add(
                            buildJsonObject {
                                put("name", s.propName)
                                put("value", s.value)
                                if (s.times > 0) put("rolls", s.times)
                            },
                        )
                    }
                }
                add(
                    buildJsonObject {
                        put("slot", art.posName)
                        put("pos", art.posName)
                        put("set", art.setName)
                        put("rarity", art.rarity.stars)
                        put("level", art.level)
                        put("main_stat", "${art.mainPropName} ${art.mainPropValue}".trim())
                        put("cv", round(pieceCv * 10.0) / 10.0)
                        put("sub_stats", subsArray)
                        put("subs", subsArray)
                    },
                )
            }
        }

        val hasSkills = matched.skills.isNotEmpty() || (enkaMatch?.skillLevels?.isNotEmpty() == true)
        val hasArtifacts = matched.artifacts.isNotEmpty() || (enkaMatch?.artifacts?.isNotEmpty() == true)
        val hasWeapon = matched.weapon != null || enkaMatch?.weapon != null
        val missingFields = buildList {
            if (!hasSkills) add("skills")
            if (!hasArtifacts) add("artifacts")
            if (!hasWeapon) add("weapon")
            if (enkaMatch == null) add("enka_panel")
        }
        val completeness = when {
            hasSkills && hasArtifacts && hasWeapon && enkaMatch != null -> "full_with_enka"
            hasSkills && hasArtifacts && hasWeapon -> "full_miyoushe"
            enkaMatch != null -> "partial_with_enka"
            else -> "summary_only"
        }

        val activeMiyousheLevels = matched.skills.filter { it.isActive }.take(3).map { it.level }
        val enkaLevels = enkaMatch?.skillLevels?.take(3).orEmpty()
        val skillsConflict = activeMiyousheLevels.size == 3 &&
            enkaLevels.size == 3 &&
            activeMiyousheLevels != enkaLevels
        val unleveledArtifactsCount = if (matched.artifacts.isNotEmpty()) {
            matched.artifacts.count { it.level == 0 }
        } else {
            enkaMatch?.artifacts?.count { it.level == 0 } ?: 0
        }
        val equippedArtifactCount = if (matched.artifacts.isNotEmpty()) matched.artifacts.size else (enkaMatch?.artifacts?.size ?: 0)
        val warnings = buildList {
            if (unleveledArtifactsCount > 0) add("已装备圣遗物中有 $unleveledArtifactsCount 件为 Lv.0")
            if (equippedArtifactCount in 1..4) add("仅装备 $equippedArtifactCount/5 件圣遗物")
            if (skillsConflict) {
                add("米游社天赋(${activeMiyousheLevels.joinToString("/")})与 Enka 展柜(${enkaLevels.joinToString("/")})不一致，建议核对最新同步数据")
            }
            if (enkaRefreshWarning != null) add("Enka 刷新未成功，当前使用旧缓存：$enkaRefreshWarning")
        }
        val nowMillis = System.currentTimeMillis()
        val boxAgeMin = ((nowMillis - matched.fetchedAtMillis).coerceAtLeast(0L) / 60_000L)

        val payload = buildJsonObject {
            put("id", matched.id.toString())
            put("name", matched.name)
            put("level", matched.level)
            put("constellation", matched.activedConstellationNum)
            put("fetter", matched.fetter)
            put("element", matched.element?.displayName ?: "无")
            put("data_completeness", completeness)
            put("fetched_at_millis", matched.fetchedAtMillis)
            put("age_minutes", boxAgeMin)
            if (missingFields.isNotEmpty()) {
                put("missing_fields", buildJsonArray { missingFields.forEach { add(JsonPrimitive(it)) } })
            }
            if (unleveledArtifactsCount > 0) put("unleveled_artifacts_count", unleveledArtifactsCount)
            if (skillsConflict) put("skills_conflict", true)
            if (warnings.isNotEmpty()) {
                put("warnings", buildJsonArray { warnings.forEach { add(JsonPrimitive(it)) } })
            }
            put("total_cv", round(totalCv * 10.0) / 10.0)
            if (setCounts.isNotEmpty()) {
                put(
                    "artifact_set_counts",
                    buildJsonObject { setCounts.forEach { (k, v) -> put(k, v) } },
                )
                val activeSets = setCounts.filterValues { it >= 2 }.entries.joinToString("+") { "${it.key}x${it.value}" }
                if (activeSets.isNotBlank()) put("artifact_sets", activeSets)
            }
            if (enkaMatch != null) {
                put("stats", buildEnkaStatsJson(enkaMatch))
            }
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
                put("skills_source", "miyoushe_detail")
                put(
                    "skills",
                    buildJsonArray {
                        matched.skills.forEach { sk ->
                            val fullName = wikiSkillNamesById[sk.skillId]?.takeIf { it.isNotBlank() } ?: sk.name
                            add(
                                buildJsonObject {
                                    put("skill_id", sk.skillId)
                                    put("name", fullName)
                                    put("level", sk.level)
                                    put("is_active", sk.isActive)
                                },
                            )
                        }
                    },
                )
            } else if (enkaMatch != null && enkaMatch.skillLevels.isNotEmpty()) {
                val labels = listOf("普通攻击(A)", "元素战技(E)", "元素爆发(Q)")
                put("skills_source", "enka_showcase")
                put(
                    "skills_text",
                    enkaMatch.skillLevels.take(3).mapIndexed { i, lv -> "${listOf("A", "E", "Q")[i]} $lv" }.joinToString(" / "),
                )
                put(
                    "skills",
                    buildJsonArray {
                        enkaMatch.skillLevels.take(3).forEachIndexed { idx, lv ->
                            add(
                                buildJsonObject {
                                    put("name", labels[idx])
                                    put("level", lv)
                                    put("is_active", true)
                                },
                            )
                        }
                    },
                )
            } else {
                put("skills", buildJsonArray {})
            }
            put("artifacts", artifactsJson)
            if (enkaMatch != null) {
                put("enka_uid", enkaProfile.uid)
                put("enka_fetched_at_millis", enkaProfile.fetchedAtMillis)
                if (enkaRefreshWarning != null) put("enka_refresh_warning", enkaRefreshWarning)
                put("enka_panel", serializeEnkaCharacter(enkaMatch))
            }
        }.toString()
        val suffix = if (enkaMatch != null) " (含 Enka 面板)" else ""
        return PtcHostToolOutcome(payload, "${matched.name} Lv.${matched.level}$suffix")
    }

    suspend fun boxGetEnkaShowcase(args: JsonObject?): PtcHostToolOutcome {
        val requestedUid = args.str("uid")
        val forceRefresh = args.bool("refresh", false)
        val resolution = resolveEnkaProfile(requestedUid, forceRefresh)
        val (profile, errorMsg) = resolution
        if (profile == null) {
            val payload = buildJsonObject {
                put("status", if (errorMsg != null) "fetch_failed" else "empty")
                if (requestedUid.isNotBlank()) put("uid", requestedUid)
                if (errorMsg != null) put("error", errorMsg)
                put("characters", buildJsonArray {})
                put("hint", "请先在「角色 → Enka 展柜查询」或传入 9–10 位 UID 查询公开角色展柜，并确保游戏内已开启展示详情。")
            }.toString()
            return PtcHostToolOutcome(payload, errorMsg ?: "暂无 Enka 展柜数据")
        }

        val payload = buildJsonObject {
            put("status", "ok")
            putEnkaSource(resolution)
            put("uid", profile.uid)
            put("nickname", profile.nickname)
            put("signature", profile.signature)
            put("level", profile.level)
            put("world_level", profile.worldLevel)
            put("achievements", profile.finishAchievementNum)
            put("tower_floor", profile.towerFloorIndex)
            put("tower_level", profile.towerLevelIndex)
            put("fetched_at_millis", profile.fetchedAtMillis)
            put("character_count", profile.characters.size)
            if (errorMsg != null) put("refresh_warning", errorMsg)
            put(
                "characters",
                buildJsonArray {
                    profile.characters.forEach { ch -> add(serializeEnkaCharacter(ch)) }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "Enka 展柜 ${profile.characters.size} 人")
    }

    suspend fun boxGetEnkaCharacter(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val requestedUid = args.str("uid")
        val forceRefresh = args.bool("refresh", false)
        val resolution = resolveEnkaProfile(requestedUid, forceRefresh)
        val (profile, errorMsg) = resolution
        if (profile == null) {
            val payload = buildJsonObject {
                put("status", if (errorMsg != null) "fetch_failed" else "empty")
                if (errorMsg != null) put("error", errorMsg)
                put("query", query)
            }.toString()
            return PtcHostToolOutcome(payload, errorMsg ?: "暂无 Enka 展柜数据")
        }

        val travelerElement = parseTravelerElementQuery(query)
        val matched = profile.characters.firstOrNull { ch ->
            ch.avatarId.toString() == query ||
                ch.name.equals(query, ignoreCase = true) ||
                GenshinTextFormatter.matchesSearch(query, ch.name, "") ||
                (travelerElement != null && TravelerIdResolver.isTravelerId(ch.avatarId.toString()))
        }
        if (matched == null) {
            val payload = buildJsonObject {
                put("status", "not_in_showcase")
                putEnkaSource(resolution)
                put("uid", profile.uid)
                put("query", query)
                put(
                    "available_characters",
                    buildJsonArray { profile.characters.forEach { add(JsonPrimitive(it.name)) } },
                )
            }.toString()
            return PtcHostToolOutcome(payload, "$query 不在 Enka 展柜中")
        }

        val ageMin = ((System.currentTimeMillis() - profile.fetchedAtMillis).coerceAtLeast(0L) / 60_000L)
        val payload = buildJsonObject {
            put("status", "ok")
            putEnkaSource(resolution)
            put("uid", profile.uid)
            put("nickname", profile.nickname)
            put("fetched_at_millis", profile.fetchedAtMillis)
            put("age_minutes", ageMin)
            put("is_stale", ageMin > 60L)
            if (errorMsg != null) put("refresh_warning", errorMsg)
            serializeEnkaCharacterFields(matched, this)
        }.toString()
        return PtcHostToolOutcome(payload, "Enka 面板：${matched.name} Lv.${matched.level}")
    }

    suspend fun boxEvaluateArtifacts(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val requestedUid = args.str("uid")
        val forceRefresh = args.bool("refresh", false)
        val archetypeRaw = args.str("archetype")
        val customWeights = GsPtcCalculators.parseCustomSubstatWeights(args?.get("weights") as? JsonObject)

        val resolution = resolveEnkaProfile(requestedUid, forceRefresh)
        val (profile, errorMsg) = resolution
        if (profile != null) {
            val travelerElement = parseTravelerElementQuery(query)
            val matched = profile.characters.firstOrNull { ch ->
                ch.avatarId.toString() == query ||
                    ch.name.equals(query, ignoreCase = true) ||
                    GenshinTextFormatter.matchesSearch(query, ch.name, "") ||
                    (travelerElement != null && TravelerIdResolver.isTravelerId(ch.avatarId.toString()))
            }
            if (matched != null) {
                val pieces = matched.artifacts.map { art ->
                    ArtifactPieceEvalInput(
                        slotName = art.slotName.ifBlank { art.equipType },
                        setName = art.setName,
                        mainStatName = art.mainStat.propName,
                        subStats = art.subStats.map { sub ->
                            ArtifactSubstatEvalInput(
                                propId = sub.propId,
                                propName = sub.propName,
                                valueText = sub.valueText,
                                rawValue = sub.rawValue,
                            )
                        },
                    )
                }
                val archetype = ArtifactBuildArchetype.parseOrNull(archetypeRaw)
                    ?: ArtifactBuildEvaluator.inferArchetype(
                        characterName = matched.name,
                        maxHp = matched.maxHp,
                        atk = matched.atk,
                        def = matched.def,
                        em = matched.elementalMastery,
                        critRate = matched.critRate,
                        critDmg = matched.critDmg,
                        artifacts = pieces,
                    )
                val evaluated = GsPtcCalculators.evaluateArtifactPieces(
                    pieces = pieces,
                    characterName = matched.name,
                    archetypeRaw = archetype.id,
                    customWeights = customWeights,
                )
                val payload = buildJsonObject {
                    put("status", "ok")
                    putEnkaSource(resolution)
                    put("uid", profile.uid)
                    if (errorMsg != null) put("refresh_warning", errorMsg)
                    evaluated.forEach { (k, v) -> put(k, v) }
                }.toString()
                val summary = (evaluated["summary"] as? JsonPrimitive)?.content ?: "${matched.name} 圣遗物评级"
                return PtcHostToolOutcome(payload, summary)
            }
        }
        return ptcError(
            "未在 Enka 展柜中找到角色「$query」的完整圣遗物副词条（米游社接口不含副词条，请在游戏展柜展示该角色并刷新 Enka）。",
            "$query 缺少副词条数据",
        )
    }

    private suspend fun resolveEnkaProfile(requestedUid: String, forceRefresh: Boolean): EnkaResolution {
        val result = enka.resolve(requestedUid, allowNetwork = true, forceRefresh = forceRefresh)
        return result.copy(profile = result.profile?.let { backfillArtifactSetNamesIfBlank(it) })
    }

    private suspend fun backfillArtifactSetNamesIfBlank(profile: EnkaProfile): EnkaProfile {
        val needsBackfill = profile.characters.any { ch -> ch.artifacts.any { it.setName.isBlank() && it.icon.startsWith("UI_RelicIcon_") } }
        if (!needsBackfill) return profile
        val artifactsById = snapshot.artifacts().associate { it.id to it.name }
        if (artifactsById.isEmpty()) return profile
        return profile.copy(
            characters = profile.characters.map { ch ->
                ch.copy(
                    artifacts = ch.artifacts.map { art ->
                        if (art.setName.isNotBlank()) {
                            art
                        } else {
                            val setId = art.icon.removePrefix("UI_RelicIcon_").substringBefore('_').toIntOrNull()
                            val resolved = setId?.let { artifactsById[it] }.orEmpty()
                            if (resolved.isNotBlank()) art.copy(setName = resolved) else art
                        }
                    },
                )
            },
        )
    }

    private fun serializeEnkaCharacter(ch: EnkaCharacter): JsonObject = buildJsonObject {
        serializeEnkaCharacterFields(ch, this)
    }

    private fun buildEnkaStatsJson(ch: EnkaCharacter): JsonObject = buildJsonObject {
        put("max_hp", round(ch.maxHp))
        put("atk", round(ch.atk))
        put("def", round(ch.def))
        if (ch.baseHp > 0.0) put("base_hp", round(ch.baseHp))
        if (ch.baseAtk > 0.0) put("base_atk", round(ch.baseAtk))
        if (ch.baseDef > 0.0) put("base_def", round(ch.baseDef))
        put("crit_rate_pct", round(ch.critRate * 1000.0) / 10.0)
        put("crit_dmg_pct", round(ch.critDmg * 1000.0) / 10.0)
        put("er_pct", round(ch.energyRecharge * 1000.0) / 10.0)
        put("em", round(ch.elementalMastery))
        if (ch.healingBonus > 0.001) {
            put("healing_bonus_pct", round(ch.healingBonus * 1000.0) / 10.0)
        }
        if (ch.damageBonuses.isNotEmpty()) {
            put(
                "damage_bonuses_pct",
                buildJsonObject {
                    ch.damageBonuses.forEach { (label, value) ->
                        put(label, round(value * 1000.0) / 10.0)
                    }
                },
            )
        }
        if (ch.elementalBonusName.isNotBlank() && ch.elementalBonusValue > 0.0) {
            put("elemental_bonus_name", ch.elementalBonusName)
            put("elemental_bonus_pct", round(ch.elementalBonusValue * 1000.0) / 10.0)
        }
        val summedCv = ch.artifacts.sumOf { it.critValue }.takeIf { it > 0.0 } ?: ch.totalArtifactCritValue
        put("total_cv", round(summedCv * 10.0) / 10.0)
    }

    private fun serializeEnkaCharacterFields(
        ch: EnkaCharacter,
        builder: JsonObjectBuilder,
    ) {
        builder.put("avatar_id", ch.avatarId)
        builder.put("name", ch.name)
        builder.put("element", ch.element?.displayName ?: "无")
        builder.put("rarity", ch.rarity.stars)
        builder.put("level", ch.level)
        builder.put("constellation", ch.constellation)
        builder.put("friendship", ch.friendship)
        builder.put("stats", buildEnkaStatsJson(ch))
        builder.put("max_hp", round(ch.maxHp))
        builder.put("atk", round(ch.atk))
        builder.put("def", round(ch.def))
        if (ch.baseHp > 0.0) builder.put("base_hp", round(ch.baseHp))
        if (ch.baseAtk > 0.0) builder.put("base_atk", round(ch.baseAtk))
        if (ch.baseDef > 0.0) builder.put("base_def", round(ch.baseDef))
        builder.put("crit_rate_pct", round(ch.critRate * 1000.0) / 10.0)
        builder.put("crit_dmg_pct", round(ch.critDmg * 1000.0) / 10.0)
        builder.put("er_pct", round(ch.energyRecharge * 1000.0) / 10.0)
        builder.put("em", round(ch.elementalMastery))
        if (ch.healingBonus > 0.001) {
            builder.put("healing_bonus_pct", round(ch.healingBonus * 1000.0) / 10.0)
        }
        if (ch.skillDepotId > 0) {
            builder.put("skill_depot_id", ch.skillDepotId)
        }
        if (ch.damageBonuses.isNotEmpty()) {
            builder.put(
                "damage_bonuses_pct",
                buildJsonObject {
                    ch.damageBonuses.forEach { (label, value) ->
                        put(label, round(value * 1000.0) / 10.0)
                    }
                },
            )
        }
        if (ch.elementalBonusName.isNotBlank() && ch.elementalBonusValue > 0.0) {
            builder.put("elemental_bonus_name", ch.elementalBonusName)
            builder.put("elemental_bonus_pct", round(ch.elementalBonusValue * 1000.0) / 10.0)
        }
        val summedCv = ch.artifacts.sumOf { it.critValue }.takeIf { it > 0.0 } ?: ch.totalArtifactCritValue
        builder.put("total_cv", round(summedCv * 10.0) / 10.0)
        val unleveledCount = ch.artifacts.count { it.level == 0 }
        if (unleveledCount > 0) {
            builder.put("unleveled_artifacts_count", unleveledCount)
        }
        val enkaWarnings = buildList {
            if (unleveledCount > 0) add("已装备圣遗物中有 $unleveledCount 件为 Lv.0")
            if (ch.artifacts.size in 1..4) add("仅装备 ${ch.artifacts.size}/5 件圣遗物")
        }
        if (enkaWarnings.isNotEmpty()) {
            builder.put("warnings", buildJsonArray { enkaWarnings.forEach { add(JsonPrimitive(it)) } })
        }
        builder.put("skills", buildJsonArray { ch.skillLevels.forEach { add(JsonPrimitive(it)) } })
        val skillLabels = listOf("A", "E", "Q")
        if (ch.skillLevels.isNotEmpty()) {
            builder.put(
                "skills_text",
                ch.skillLevels.take(3).mapIndexed { idx, lv -> "${skillLabels[idx]} $lv" }.joinToString(" / "),
            )
        }
        ch.weapon?.let { w ->
            builder.put("weapon_summary", "${w.name}(Lv.${w.level}/R${w.refinement})")
            builder.put(
                "weapon",
                buildJsonObject {
                    put("item_id", w.itemId)
                    put("name", w.name)
                    put("rarity", w.rarity.stars)
                    put("level", w.level)
                    put("promote_level", w.promoteLevel)
                    put("refinement", w.refinement)
                    put("base_atk", round(w.baseAtk))
                    if (w.subStatName.isNotBlank()) {
                        put("sub_stat_name", w.subStatName)
                        put("sub_stat_value", w.subStatValueText)
                    }
                },
            )
        }
        if (ch.artifacts.isNotEmpty()) {
            val allSetCounts = ch.artifacts.groupingBy { it.setName }.eachCount().filterKeys { it.isNotBlank() }
            if (allSetCounts.isNotEmpty()) {
                builder.put(
                    "artifact_set_counts",
                    buildJsonObject { allSetCounts.forEach { (k, v) -> put(k, v) } },
                )
            }
            val sets = allSetCounts
                .filter { it.value >= 2 }
                .entries.joinToString("+") { "${it.key}x${it.value}" }
            if (sets.isNotBlank()) builder.put("artifact_sets", sets)
            builder.put(
                "artifacts",
                buildJsonArray {
                    ch.artifacts.forEach { art ->
                        add(
                            buildJsonObject {
                                put("slot", art.slotName)
                                put("equip_type", art.equipType)
                                if (art.setName.isNotBlank()) put("set", art.setName)
                                put("rarity", art.rarity.stars)
                                put("level", art.level)
                                put("cv", round(art.critValue * 10.0) / 10.0)
                                put(
                                    "main_stat",
                                    buildJsonObject {
                                        put("prop_id", art.mainStat.propId)
                                        put("name", art.mainStat.propName)
                                        put("value", art.mainStat.valueText)
                                        put("raw_value", art.mainStat.rawValue)
                                    },
                                )
                                put(
                                    "sub_stats",
                                    buildJsonArray {
                                        art.subStats.forEach { sub ->
                                            add(
                                                buildJsonObject {
                                                    put("prop_id", sub.propId)
                                                    put("name", sub.propName)
                                                    put("value", sub.valueText)
                                                    put("raw_value", sub.rawValue)
                                                },
                                            )
                                        }
                                    },
                                )
                            },
                        )
                    }
                },
            )
        }
    }

    private suspend fun resolveWikiSkillNamesById(characterId: String, element: ElementType?): Map<Int, String> {
        val resolvedId = TravelerIdResolver.resolveWikiCharacterId(characterId, element)
        val detail = wikiRepository.getCharacterDetail(resolvedId).getOrNull() ?: return emptyMap()
        return detail.talents
            .filter { it.skillId > 0 && it.name.isNotBlank() }
            .associate { it.skillId to it.name }
    }

    // ======================== Chronicle & Gacha ========================

    suspend fun chronicleGetOverview(): PtcHostToolOutcome {
        if (acc == null) return PtcHostToolOutcome("""{"status":"not_logged_in"}""", "未登录")
        val chronicle = playerCacheDao.getBattleChronicle(acc.activeGameUid)?.toDomain()
            ?: return PtcHostToolOutcome("""{"status":"empty"}""", "未同步战绩")
        val payload = buildJsonObject {
            put("active_days", chronicle.activeDayNumber)
            put("achievements", chronicle.achievementNumber)
            put("avatar_count", chronicle.avatarNumber)
            put("way_points", chronicle.wayPointNumber)
            put("domains", chronicle.domainNumber)
            put("spiral_abyss", chronicle.spiralAbyssLabel)
            put("role_combat", chronicle.roleCombatSummary)
            if (chronicle.worldExplorations.isNotEmpty()) {
                put(
                    "world_explorations",
                    buildJsonArray {
                        chronicle.worldExplorations.forEach { exp ->
                            add(
                                buildJsonObject {
                                    put("name", exp.name)
                                    put("exploration_pct", round(exp.explorationPercentage.toDouble()) / 10.0)
                                    put("level", exp.level)
                                },
                            )
                        }
                    },
                )
            }
        }.toString()
        return PtcHostToolOutcome(payload, chronicle.spiralAbyssLabel.ifBlank { "战绩概览" })
    }

    suspend fun chronicleGetAbyss(args: JsonObject?): PtcHostToolOutcome {
        val schedule = args.str("schedule").lowercase()
        if (acc == null) return PtcHostToolOutcome("""{"status":"not_logged_in"}""", "未登录")
        val chronicle = playerCacheDao.getBattleChronicle(acc.activeGameUid)?.toDomain()
            ?: return PtcHostToolOutcome("""{"status":"empty"}""", "未同步战绩")
        val abyss = if (schedule == "previous") chronicle.previousAbyss else chronicle.currentAbyss
        if (abyss == null) {
            return PtcHostToolOutcome("""{"status":"empty"}""", "暂无深渊数据")
        }
        val payload = buildJsonObject {
            put("schedule", if (schedule == "previous") "previous" else "current")
            put("max_floor", abyss.maxFloor)
            put("total_star", abyss.totalStar)
            put("total_battles", abyss.totalBattleTimes)
            put(
                "floors",
                buildJsonArray {
                    abyss.floors.forEach { f ->
                        add(
                            buildJsonObject {
                                put("floor", f.index)
                                put("star", f.star)
                                put("max_star", f.maxStar)
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "深渊 ${abyss.maxFloor} (${abyss.totalStar}★)")
    }

    suspend fun gachaGetStats(args: JsonObject?): PtcHostToolOutcome {
        val requestedUid = args.str("uid")
        val uid = requestedUid.ifBlank {
            acc?.activeGameUid
                ?: gachaDao.observeTrackedUids().first().firstOrNull().orEmpty()
        }
        if (uid.isBlank()) {
            return PtcHostToolOutcome("""{"status":"empty"}""", "暂无抽卡记录")
        }
        val records = gachaDao.getRecords(uid).map { it.toDomain() }
        if (records.isEmpty()) {
            return ptcStatus("empty", "uid", uid, "暂无抽卡记录")
        }
        val summary = UigfGachaParser.analyze(uid, records)
        val payload = buildJsonObject {
            put("uid", summary.uid)
            put("total_pulls", summary.totalPulls)
            put("total_five_stars", summary.totalFiveStars)
            put(
                "pools",
                buildJsonArray {
                    summary.pools.forEach { pool ->
                        add(
                            buildJsonObject {
                                put("pool", pool.pool.displayName)
                                put("total_pulls", pool.totalPulls)
                                put("current_pity", pool.currentFiveStarPity)
                                put("hard_pity", pool.pool.hardPity)
                                put("five_star_count", pool.fiveStarCount)
                                put("avg_five_star_pity", round(pool.averageFiveStarPity * 10.0) / 10.0)
                                pool.fiftyFiftyWinRate?.let { put("fifty_fifty_win_rate_pct", round(it * 1000.0) / 10.0) }
                                put(
                                    "recent_five_stars",
                                    buildJsonArray {
                                        pool.fiveStarHistory.take(8).forEach { h ->
                                            add(
                                                buildJsonObject {
                                                    put("name", h.record.name)
                                                    put("pity", h.pityUsed)
                                                    put("is_standard_loss", h.isStandardLoss)
                                                },
                                            )
                                        }
                                    },
                                )
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "抽卡 ${summary.totalPulls} 抽")
    }

    private fun parseElement(raw: String): ElementType? = when (raw.lowercase()) {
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
