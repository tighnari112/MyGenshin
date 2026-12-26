package com.mygenshin.app.data.ptc

import com.mygenshin.app.data.EnkaProfileResolver
import com.mygenshin.app.data.EnkaResolution
import com.mygenshin.app.data.putEnkaSource
import com.mygenshin.core.database.dao.CachedStringDetail
import com.mygenshin.core.database.dao.PlayerCacheDao
import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.model.CharacterConstellation
import com.mygenshin.core.model.CharacterTalent
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.GenshinStatCalculator
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.TalentLevelData
import com.mygenshin.core.model.TravelerIdResolver
import com.mygenshin.core.model.WeaponRefinement
import com.mygenshin.core.model.WikiArtifact
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiCharacterDetail
import com.mygenshin.core.model.WikiLinkDefinition
import com.mygenshin.core.model.WikiMechanicIndex
import com.mygenshin.core.model.WikiMechanicMatch
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.model.WikiWeapon
import com.mygenshin.core.model.WikiWeaponDetail
import com.mygenshin.core.network.SnapMetadataApiClient
import com.mygenshin.core.ptc.PtcHostToolOutcome
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.round
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

internal class PtcWikiTools(
    private val snapshot: TurnWikiSnapshot,
    private val wikiDao: WikiDao,
    private val wikiRepository: WikiRepository,
    private val snapClient: SnapMetadataApiClient,
    private val acc: MiyousheAccount?,
    private val enka: EnkaProfileResolver,
    private val playerCacheDao: PlayerCacheDao,
) {
    suspend fun search(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query")
        val category = args.str("category").lowercase()
        if (query.isBlank()) return PtcHostToolOutcome("""{"items":[]}""", "空查询")

        var mechanics = emptyList<WikiMechanicMatch>()
        val items = buildList<JsonObject> {
            val characters = if (category.isBlank() || category == "character") snapshot.characters() else emptyList()
            val weapons = if (category.isBlank() || category == "weapon") snapshot.weapons() else emptyList()
            characters.asSequence()
                .filter { GenshinTextFormatter.matchesSearch(query, it.name, it.route) }
                .take(8)
                .forEach { add(it.searchItem()) }
            weapons.asSequence()
                .filter { GenshinTextFormatter.matchesSearch(query, it.name, it.route) }
                .take(8)
                .forEach { add(it.searchItem()) }
            val artifacts = if (category.isBlank() || category == "artifact") snapshot.artifacts() else emptyList()
            artifacts.asSequence()
                .filter { a ->
                    GenshinTextFormatter.matchesSearch(query, a.name, a.route) ||
                        a.twoPieceBonus.contains(query, ignoreCase = true) ||
                        a.fourPieceBonus.contains(query, ignoreCase = true)
                }
                .take(8)
                .forEach { add(it.searchItem()) }
            if (category == "material") {
                snapshot.materials().asSequence()
                    .filter { GenshinTextFormatter.matchesSearch(query, it.name, it.route) }
                    .take(8)
                    .forEach { m ->
                        add(
                            buildJsonObject {
                                put("type", "material")
                                put("id", m.id)
                                put("name", m.name)
                                put("rarity", m.rarity.stars)
                                put("category", m.typeDisplayName)
                            },
                        )
                    }
            }
            // Keep name hits summary-only. Read each detail table at most once per query.
            val summaryMiss = isEmpty()
            val mechanicQuery = (characters.isNotEmpty() || weapons.isNotEmpty() || artifacts.isNotEmpty()) &&
                WikiMechanicIndex.isMechanicQuery(query)
            if (summaryMiss || mechanicQuery) {
                val rows = if (characters.any { it.hasDetailCached }) cachedCharacterDetails() else emptyList()
                val weaponRows = if (weapons.any { it.hasDetailCached }) {
                    runCatching { wikiDao.getCachedWeaponDetails() }.getOrDefault(emptyList())
                } else emptyList()
                val charsById = characters.associateBy { it.id }
                val weaponsById = weapons.associateBy { it.id }
                if (mechanicQuery) {
                    mechanics = WikiMechanicIndex.searchMechanics(
                        query,
                        rows.mapNotNull { row ->
                            val summary = charsById[row.id] ?: return@mapNotNull null
                            val effects = decodeEffects<CharacterEffects>(row.detailJson) ?: return@mapNotNull null
                            WikiCharacterDetail(
                                summary, talents = effects.talents.map { it.toTalent() },
                                constellations = effects.constellations,
                            )
                        },
                        weaponRows.mapNotNull { row ->
                            val summary = weaponsById[row.id] ?: return@mapNotNull null
                            val effects = decodeEffects<WeaponEffects>(row.detailJson) ?: return@mapNotNull null
                            WikiWeaponDetail(summary, refinements = effects.refinements)
                        },
                        artifacts,
                    )
                    // Keep the original item schema for clients that do not read mechanic_matches.
                    val seen = mapTo(mutableSetOf()) { it["type"] to it["id"] }
                    mechanics.forEach { hit ->
                        val item = when (hit.entityType) {
                            "character" -> charsById[hit.id]?.searchItem(effectMatch = true)
                            "weapon" -> weaponsById[hit.id.toIntOrNull()]?.searchItem(effectMatch = true)
                            "artifact" -> artifacts.firstOrNull { it.id.toString() == hit.id }?.searchItem()
                            else -> null
                        }
                        if (item != null && seen.add(item["type"] to item["id"])) add(item)
                    }
                }
                if (!summaryMiss || mechanics.isNotEmpty()) return@buildList
                // Keep literal matching for unknown terms and legacy/non-decodable cache rows.
                rows.asSequence()
                    .filter { it.detailJson.contains(query, ignoreCase = true) }
                    .mapNotNull { charsById[it.id] }
                    .take(6)
                    .forEach { add(it.searchItem(effectMatch = true)) }
                weaponRows.asSequence()
                    .filter { it.detailJson.contains(query, ignoreCase = true) }
                    .mapNotNull { weaponsById[it.id] }
                    .take(6)
                    .forEach { add(it.searchItem(effectMatch = true)) }
                val hits = when (category) {
                    "" -> searchGlossaryEntries(query, limit = 6, cachedRows = rows)
                    "glossary" -> searchGlossaryEntries(query, limit = 12)
                    else -> emptyList()
                }
                hits.forEach { hit ->
                    add(
                        buildJsonObject {
                            put("type", "glossary")
                            put("key", hit.definition.key)
                            put("name", hit.definition.name)
                            put("description", hit.definition.description)
                            if (hit.ownerId.isNotBlank()) put("owner_id", hit.ownerId)
                            if (hit.ownerName.isNotBlank()) put("owner_name", hit.ownerName)
                        },
                    )
                }
            }
        }
        return PtcHostToolOutcome(
            buildJsonObject {
                put("query", query)
                put("count", items.size)
                put("items", JsonArray(items))
                if (mechanics.isNotEmpty()) {
                    put("mechanic_matches", buildJsonArray {
                        mechanics.forEach { hit ->
                            add(buildJsonObject {
                                put("type", hit.entityType)
                                put("id", hit.id)
                                put("name", hit.name)
                                put("matched_tags", JsonArray(hit.matchedTags.map { JsonPrimitive(it) }))
                                put("snippet", hit.snippet)
                                put("score", hit.score)
                            })
                        }
                    })
                }
            }.toString(),
            "图鉴命中 ${items.size} 条",
        )
    }

    // Skip level tables, ascension data and glossary trees while scanning all cached rows.
    @Serializable
    private data class CharacterEffects(
        val talents: List<TalentEffect> = emptyList(),
        val constellations: List<CharacterConstellation> = emptyList(),
    )

    @Serializable
    private data class TalentEffect(
        val key: String,
        val skillId: Int,
        val type: Int,
        val name: String,
        val description: String,
        val icon: String,
    ) {
        fun toTalent() = CharacterTalent(key, skillId, type, name, description, icon)
    }

    @Serializable
    private data class WeaponEffects(val refinements: List<WeaponRefinement> = emptyList())

    private inline fun <reified T> decodeEffects(raw: String): T? = try {
        ptcJson.decodeFromString<T>(raw)
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun WikiArtifact.searchItem() = buildJsonObject {
        put("type", "artifact")
        put("id", id)
        put("name", name)
        put("two_piece", GenshinTextFormatter.cleanDescription(twoPieceBonus))
        put("four_piece", GenshinTextFormatter.cleanDescription(fourPieceBonus))
    }

    private fun WikiCharacter.searchItem(effectMatch: Boolean = false) = buildJsonObject {
        put("type", "character")
        put("id", id)
        put("name", name)
        put("rarity", rarity.stars)
        put("element", element?.displayName ?: "无")
        put("weapon_type", weaponType.displayName)
        if (effectMatch) {
            put("matched_in", "talents_or_constellations")
        } else {
            put("region", regionDisplayName)
            put("ascension_stat", specialPropName)
        }
    }

    private fun WikiWeapon.searchItem(effectMatch: Boolean = false) = buildJsonObject {
        put("type", "weapon")
        put("id", id)
        put("name", name)
        put("rarity", rarity.stars)
        put("weapon_type", weaponType.displayName)
        put("sub_stat", specialPropName)
        if (effectMatch) put("matched_in", "passive_effect")
    }

    suspend fun getCharacter(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val summary = snapshot.findWikiCharacter(query)
            ?: return ptcNotFound(query, "未找到角色 $query")
        val detail = wikiRepository.getCharacterDetail(summary.id).getOrNull()
            ?: return PtcHostToolOutcome(
                buildJsonObject {
                    put("id", summary.id)
                    put("name", summary.name)
                    put("rarity", summary.rarity.stars)
                    put("element", summary.element?.displayName ?: "无")
                    put("weapon_type", summary.weaponType.displayName)
                    put("ascension_stat", summary.specialPropName)
                }.toString(),
                summary.name,
            )

        val explicitLevels = args?.get("levels")
        val resolution = if (explicitLevels == null || explicitLevels is kotlinx.serialization.json.JsonNull) {
            enka.resolve()
        } else null
        val ownedTalentLevels = if (resolution != null) {
            resolveOwnedTalentLevelsForCharacter(detail.summary.id, resolution)
        } else {
            emptySet()
        }
        val effectiveDefaultLevels = if (ownedTalentLevels.isEmpty()) {
            DEFAULT_TALENT_KEY_LEVELS
        } else {
            DEFAULT_TALENT_KEY_LEVELS + ownedTalentLevels
        }
        val requestedLevels = parseRequestedTalentLevels(explicitLevels, defaultKeyLevels = effectiveDefaultLevels)
        val curve = wikiRepository.getStatCurves("avatar")
        val lv90Stats = if (detail.baseProps.isNotEmpty()) {
            runCatching { GenshinStatCalculator.calculateCharacterStats(detail, 90, true, curve) }.getOrNull()
        } else {
            null
        }
        val materialsMap = if (detail.ascensionMaterialIds.isNotEmpty()) {
            wikiRepository.getMaterialsByIds(detail.ascensionMaterialIds)
        } else {
            emptyMap()
        }

        val payload = buildJsonObject {
            if (resolution?.isOfflineFallback == true && ownedTalentLevels.isNotEmpty()) {
                putEnkaSource(resolution)
                put("enka_uid", resolution.profile?.uid)
            }
            put("id", detail.summary.id)
            put("name", detail.summary.name)
            put("title", detail.title)
            put("rarity", detail.summary.rarity.stars)
            put("element", detail.summary.element?.displayName ?: "无")
            put("weapon_type", detail.summary.weaponType.displayName)
            put("region", detail.summary.regionDisplayName)
            if (detail.affiliation.isNotBlank()) put("affiliation", detail.affiliation)
            if (detail.constellationName.isNotBlank()) put("constellation_name", detail.constellationName)
            put("ascension_stat", detail.summary.specialPropName)
            if (lv90Stats != null) {
                put(
                    "lv90_base_stats",
                    buildJsonObject {
                        put("base_hp", round(lv90Stats.maxHp))
                        put("base_atk", round(lv90Stats.atk))
                        put("base_def", round(lv90Stats.def))
                        put("ascension_stat", lv90Stats.specialPropName)
                        put(
                            "ascension_value",
                            GenshinStatCalculator.formatPropValue(lv90Stats.specialPropType, lv90Stats.specialPropValue),
                        )
                    },
                )
            }
            if (detail.ascensionMaterialIds.isNotEmpty()) {
                put(
                    "ascension_materials",
                    buildJsonArray {
                        detail.ascensionMaterialIds.mapNotNull { materialsMap[it]?.name }.distinct()
                            .forEach { add(JsonPrimitive(it)) }
                    },
                )
            }
            put(
                "talents",
                buildJsonArray {
                    detail.talents
                        .filterNot { it.name.isBlank() && it.description.isBlank() && it.levels.isEmpty() }
                        .forEach { t ->
                            add(
                                buildJsonObject {
                                    put("skill_id", t.skillId)
                                    put("name", t.name)
                                    put("type", t.type)
                                    put("role", talentTypeLabel(t.type))
                                    put("description", GenshinTextFormatter.cleanDescription(t.description))
                                    if (t.levels.isNotEmpty()) {
                                        put("max_level", t.levels.maxOf { it.level })
                                        put(
                                            "available_levels",
                                            buildJsonArray { t.levels.forEach { lv -> add(JsonPrimitive(lv.level)) } },
                                        )
                                        put("multipliers", buildTalentMultipliersJson(t.levels, requestedLevels, includeRawParams = false))
                                    }
                                },
                            )
                        }
                },
            )
            put(
                "constellations",
                buildJsonArray {
                    detail.constellations.forEach { c ->
                        add(
                            buildJsonObject {
                                put("index", c.index)
                                put("name", c.name)
                                put("description", GenshinTextFormatter.cleanDescription(c.description))
                            },
                        )
                    }
                },
            )
            if (detail.linkDefinitions.isNotEmpty()) {
                put(
                    "link_definitions",
                    buildJsonObject {
                        detail.linkDefinitions.values.forEach { def ->
                            put(
                                def.name.ifBlank { def.key },
                                buildJsonObject {
                                    put("key", def.key)
                                    put("description", def.description)
                                },
                            )
                        }
                    },
                )
            }
        }.toString()
        val hasMultipliers = detail.talents.any { it.levels.isNotEmpty() }
        val suffix = if (hasMultipliers) " (含倍率)" else ""
        return PtcHostToolOutcome(payload, "图鉴 ${detail.summary.name}$suffix")
    }

    suspend fun getCharacterMultipliers(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val summary = snapshot.findWikiCharacter(query)
            ?: return ptcNotFound(query, "未找到角色 $query")
        val detail = wikiRepository.getCharacterDetail(summary.id).getOrNull()
            ?: return ptcStatus("detail_unavailable", "name", summary.name, "详情不可用")
        val requestedLevels = parseRequestedTalentLevels(args?.get("levels"), defaultKeyLevels = null)

        val combatTalents = detail.talents.filter { it.levels.isNotEmpty() }
        val payload = buildJsonObject {
            put("id", detail.summary.id)
            put("name", detail.summary.name)
            put("element", detail.summary.element?.displayName ?: "无")
            put("weapon_type", detail.summary.weaponType.displayName)
            put(
                "skills",
                buildJsonArray {
                    combatTalents.forEachIndexed { idx, t ->
                        val slot = when (idx) {
                            0 -> "A"
                            1 -> "E"
                            2 -> "Q"
                            else -> "S${idx + 1}"
                        }
                        add(
                            buildJsonObject {
                                put("slot", slot)
                                put("skill_id", t.skillId)
                                put("name", t.name)
                                put("type", t.type)
                                put("max_level", t.levels.maxOf { it.level })
                                put("levels", buildTalentMultipliersJson(t.levels, requestedLevels, includeRawParams = true))
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "${detail.summary.name} 技能倍率 (${combatTalents.size} 项)")
    }

    private fun parseRequestedTalentLevels(
        raw: kotlinx.serialization.json.JsonElement?,
        defaultKeyLevels: Set<Int>?,
    ): Set<Int>? = when (raw) {
        null, kotlinx.serialization.json.JsonNull -> defaultKeyLevels
        is JsonPrimitive -> {
            val s = raw.contentOrNull?.trim()?.lowercase().orEmpty()
            when {
                s == "all" || s == "*" -> null
                raw.intOrNull != null -> setOf(raw.intOrNull!!)
                else -> defaultKeyLevels
            }
        }
        is JsonArray -> {
            val parsed = raw.mapNotNull { (it as? JsonPrimitive)?.intOrNull }.toSet()
            parsed.takeIf { it.isNotEmpty() } ?: defaultKeyLevels
        }
        else -> defaultKeyLevels
    }

    private fun buildTalentMultipliersJson(
        levels: List<TalentLevelData>,
        requestedLevels: Set<Int>?,
        includeRawParams: Boolean,
    ): JsonObject = buildJsonObject {
        val selected = if (requestedLevels == null) {
            levels
        } else {
            levels.filter { it.level in requestedLevels }.ifEmpty { levels.take(1) }
        }
        selected.forEach { lv ->
            put(
                "Lv.${lv.level}",
                buildJsonObject {
                    lv.descriptions.forEach { template ->
                        val formatted = GenshinTextFormatter.formatTalentRow(template, lv.params)
                        if (formatted != null) {
                            put(formatted.first, formatted.second)
                        }
                    }
                    if (includeRawParams && lv.params.isNotEmpty()) {
                        put(
                            "_params",
                            buildJsonArray {
                                lv.params.forEach { p -> add(JsonPrimitive(round(p * 10000.0) / 10000.0)) }
                            },
                        )
                    }
                },
            )
        }
    }

    private fun talentTypeLabel(type: Int): String = when (type) {
        0 -> "战斗天赋"
        1 -> "元素爆发/冲刺"
        2 -> "固有天赋"
        else -> "天赋"
    }

    suspend fun getWeapon(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val summary = snapshot.findWikiWeapon(query)
            ?: return ptcNotFound(query, "未找到武器 $query")
        val detail = wikiRepository.getWeaponDetail(summary.id).getOrNull()
            ?: return PtcHostToolOutcome(
                buildJsonObject {
                    put("id", summary.id)
                    put("name", summary.name)
                    put("rarity", summary.rarity.stars)
                    put("weapon_type", summary.weaponType.displayName)
                    put("sub_stat", summary.specialPropName)
                }.toString(),
                summary.name,
            )
        val curve = wikiRepository.getStatCurves("weapon")
        val maxLv = detail.promotes.maxOfOrNull { it.unlockMaxLevel } ?: 90
        val maxStats = if (detail.baseProps.isNotEmpty()) {
            runCatching { GenshinStatCalculator.calculateWeaponStats(detail, maxLv, false, curve) }.getOrNull()
        } else {
            null
        }
        val materialsMap = if (detail.ascensionMaterialIds.isNotEmpty()) {
            wikiRepository.getMaterialsByIds(detail.ascensionMaterialIds)
        } else {
            emptyMap()
        }
        val payload = buildJsonObject {
            put("id", detail.summary.id)
            put("name", detail.summary.name)
            put("rarity", detail.summary.rarity.stars)
            put("weapon_type", detail.summary.weaponType.displayName)
            put("sub_stat", detail.summary.specialPropName)
            if (maxStats != null) {
                put("max_level", maxStats.level)
                put("base_atk", round(maxStats.baseAtk))
                if (maxStats.subStatType != "NONE" && maxStats.subStatType.isNotBlank()) {
                    put(
                        "sub_value",
                        GenshinStatCalculator.formatPropValue(maxStats.subStatType, maxStats.subStatValue),
                    )
                }
            }
            if (detail.description.isNotBlank()) put("description", detail.description)
            put("affix_name", detail.affixName)
            put(
                "refinements",
                buildJsonArray {
                    detail.refinements.forEach { r ->
                        add(
                            buildJsonObject {
                                put("level", r.level)
                                put("description", GenshinTextFormatter.cleanDescription(r.description))
                            },
                        )
                    }
                },
            )
            if (detail.ascensionMaterialIds.isNotEmpty()) {
                put(
                    "ascension_materials",
                    buildJsonArray {
                        detail.ascensionMaterialIds.mapNotNull { materialsMap[it]?.name }.distinct()
                            .forEach { add(JsonPrimitive(it)) }
                    },
                )
            }
        }.toString()
        return PtcHostToolOutcome(payload, "图鉴 ${detail.summary.name}")
    }

    suspend fun getArtifact(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "id")
        val art = snapshot.artifacts().firstOrNull {
            it.id.toString() == query ||
                it.name.equals(query, ignoreCase = true) ||
                GenshinTextFormatter.matchesSearch(query, it.name, it.route)
        } ?: return ptcNotFound(query, "未找到圣遗物")
        val detail = wikiRepository.getArtifactDetail(art.id).getOrNull()
        val summary = detail?.summary ?: art
        val payload = buildJsonObject {
            put("id", summary.id)
            put("name", summary.name)
            put("max_rarity", summary.maxRarity.stars)
            put("two_piece", GenshinTextFormatter.cleanDescription(summary.twoPieceBonus))
            put("four_piece", GenshinTextFormatter.cleanDescription(summary.fourPieceBonus))
            if (detail != null && detail.pieces.isNotEmpty()) {
                put(
                    "pieces",
                    buildJsonArray {
                        detail.pieces.forEach { p ->
                            add(
                                buildJsonObject {
                                    put("slot", p.slotName)
                                    put("name", p.name)
                                },
                            )
                        }
                    },
                )
            }
        }.toString()
        return PtcHostToolOutcome(payload, summary.name)
    }

    suspend fun getDailyDomains(args: JsonObject?): PtcHostToolOutcome {
        val rawDay = args.str("day").lowercase()
        val mats = snapshot.materials().associateBy { it.id }
        if (rawDay == "all") {
            val allDomains = wikiDao.observeAllDailyDomains().first().map { it.toDomain() }
            val payload = buildJsonObject {
                put("day", "全周")
                put(
                    "domains",
                    buildJsonArray {
                        allDomains.forEach { d ->
                            add(
                                buildJsonObject {
                                    put("day", d.dayOfWeek.displayName)
                                    put("city", d.cityName)
                                    put("name", d.name)
                                    put(
                                        "materials",
                                        buildJsonArray {
                                            d.rewardMaterialIds.mapNotNull { mats[it]?.name }.distinct()
                                                .forEach { add(JsonPrimitive(it)) }
                                        },
                                    )
                                },
                            )
                        }
                    },
                )
            }.toString()
            return PtcHostToolOutcome(payload, "全周 ${allDomains.size} 条秘境")
        }
        val dayKey = parseDayOfWeek(rawDay) ?: currentGenshinServerDay()
        val domains = wikiDao.observeDailyDomains(dayKey.apiKey).first().map { it.toDomain() }
        val payload = buildJsonObject {
            put("day", dayKey.displayName)
            put(
                "domains",
                buildJsonArray {
                    domains.forEach { d ->
                        add(
                            buildJsonObject {
                                put("city", d.cityName)
                                put("name", d.name)
                                put(
                                    "materials",
                                    buildJsonArray {
                                        d.rewardMaterialIds.mapNotNull { mats[it]?.name }.distinct()
                                            .forEach { add(JsonPrimitive(it)) }
                                    },
                                )
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "${dayKey.displayName} ${domains.size} 秘境")
    }

    suspend fun getEvents(): PtcHostToolOutcome {
        val events = wikiRepository.fetchGameEvents(forceRefresh = false).getOrDefault(emptyList())
        val payload = buildJsonObject {
            put(
                "events",
                buildJsonArray {
                    events.take(12).forEach { ev ->
                        add(
                            buildJsonObject {
                                put("title", ev.subtitle.ifBlank { ev.title })
                                put("is_wish_banner", ev.isWishBanner)
                                put("start_time", ev.startTime)
                                put("end_time", ev.endTime)
                            },
                        )
                    }
                },
            )
        }.toString()
        return PtcHostToolOutcome(payload, "活动 ${events.size} 条")
    }

    private data class GlossaryHit(
        val definition: WikiLinkDefinition,
        val ownerId: String = "",
        val ownerName: String = "",
    )

    suspend fun searchGlossary(args: JsonObject?): PtcHostToolOutcome {
        val query = args.str("query", "name", "term")
        val characterFilter = args.str("character", "owner")
        if (query.isBlank() && characterFilter.isBlank()) {
            return PtcHostToolOutcome("""{"query":"","count":0,"items":[]}""", "空术语查询")
        }
        val hits = searchGlossaryEntries(query, characterFilter = characterFilter, limit = 16)
        val payload = buildJsonObject {
            put("query", query)
            if (characterFilter.isNotBlank()) put("character", characterFilter)
            put("count", hits.size)
            put(
                "items",
                buildJsonArray {
                    hits.forEach { hit ->
                        add(
                            buildJsonObject {
                                put("key", hit.definition.key)
                                put("name", hit.definition.name)
                                put("description", hit.definition.description)
                                if (hit.ownerId.isNotBlank()) put("owner_id", hit.ownerId)
                                if (hit.ownerName.isNotBlank()) put("owner_name", hit.ownerName)
                            },
                        )
                    }
                },
            )
            if (hits.isEmpty()) {
                put("hint", "内置术语词典未命中，请调用 gs.wiki.searchEncyclopedia('$query') 搜索 BWIKI 权威机制词条。")
            }
        }.toString()
        return PtcHostToolOutcome(payload, "术语命中 ${hits.size} 条")
    }

    @Serializable
    private data class GlossaryFields(val linkDefinitions: Map<String, WikiLinkDefinition> = emptyMap())

    private suspend fun cachedCharacterDetails() =
        runCatching { wikiDao.getCachedCharacterDetails() }.getOrDefault(emptyList())

    private suspend fun searchGlossaryEntries(
        query: String,
        characterFilter: String = "",
        limit: Int,
        cachedRows: List<CachedStringDetail>? = null,
    ): List<GlossaryHit> {
        val clean = query.trim()
        val charQuery = characterFilter.trim()
        if (clean.isEmpty() && charQuery.isEmpty()) return emptyList()
        val allChars = snapshot.characters()
        val charsByNumericId = allChars.associateBy { TravelerIdResolver.numericCharacterId(it.id) ?: -1 }
        val targetOwnerNumericId = if (charQuery.isNotBlank()) {
            snapshot.findWikiCharacter(charQuery)?.let { TravelerIdResolver.numericCharacterId(it.id) }
        } else {
            null
        }

        val merged = LinkedHashMap<String, GlossaryHit>()
        // 1. Local cached character link_definitions (already parameter-resolved when healed)
        val byId = allChars.associateBy { it.id }
        val rows = cachedRows ?: if (allChars.any { it.hasDetailCached }) cachedCharacterDetails() else emptyList()
        rows.forEach { row ->
            val owner = byId[row.id] ?: return@forEach
            if (targetOwnerNumericId != null && TravelerIdResolver.numericCharacterId(row.id) != targetOwnerNumericId) {
                return@forEach
            }
            val raw = row.detailJson
            if (clean.isNotEmpty() && !raw.contains(clean, ignoreCase = true)) return@forEach
            val detail = runCatching { ptcJson.decodeFromString<GlossaryFields>(raw) }.getOrNull() ?: return@forEach
            detail.linkDefinitions.values.forEach { def ->
                val matchesQuery = clean.isEmpty() ||
                    def.name.contains(clean, ignoreCase = true) ||
                    def.description.contains(clean, ignoreCase = true)
                if (matchesQuery) {
                    merged.putIfAbsent(
                        def.key,
                        GlossaryHit(
                            definition = def,
                            ownerId = owner.id,
                            ownerName = owner.name,
                        ),
                    )
                }
            }
        }
        // 2. Snap.Metadata global HyperLinkName.json (128+ official game glossary terms)
        val hyperLinks = runCatching { snapClient.fetchHyperLinks() }.getOrDefault(emptyList())
        hyperLinks.forEach { def ->
            val matchesQuery = clean.isEmpty() ||
                def.name.contains(clean, ignoreCase = true) ||
                def.description.contains(clean, ignoreCase = true)
            if (!matchesQuery) return@forEach
            val numericKey = def.key.removePrefix("N").toIntOrNull()
            val derivedOwnerId = if (numericKey != null && numericKey in 10_000_000..19_999_999) {
                10_000_000 + (numericKey - 10_000_000) / 10_000
            } else {
                null
            }
            val ownerChar = derivedOwnerId?.let { charsByNumericId[it] }
            if (targetOwnerNumericId != null && derivedOwnerId != targetOwnerNumericId) return@forEach
            merged.putIfAbsent(
                def.key,
                GlossaryHit(
                    definition = def,
                    ownerId = ownerChar?.id.orEmpty(),
                    ownerName = ownerChar?.name.orEmpty(),
                ),
            )
        }
        return merged.values
            .sortedByDescending { if (clean.isNotEmpty() && it.definition.name.contains(clean, ignoreCase = true)) 2 else 1 }
            .take(limit)
            .map { hit ->
                if (hit.definition.description.contains("{PARAM#")) {
                    val resolved = runCatching { snapClient.resolveHyperLink(hit.definition) }.getOrDefault(hit.definition)
                    hit.copy(definition = resolved)
                } else {
                    hit
                }
            }
    }

    private suspend fun resolveOwnedTalentLevelsForCharacter(
        wikiCharacterId: String,
        resolution: EnkaResolution,
    ): Set<Int> {
        val numericId = TravelerIdResolver.numericCharacterId(wikiCharacterId) ?: return emptySet()
        val out = LinkedHashSet<Int>()
        if (acc != null) {
            playerCacheDao.getOwnedCharacters(acc.activeGameUid)
                .mapNotNull { it.toDomain() }
                .firstOrNull { it.id == numericId }
                ?.skills
                ?.filter { it.isActive && it.level > 0 }
                ?.forEach { out += it.level }
        }
        val enkaProfile = resolution.profile
        enkaProfile?.characters
            ?.firstOrNull { it.avatarId == numericId }
            ?.skillLevels
            ?.filter { it > 0 }
            ?.forEach { out += it }
        return out
    }

    private fun parseDayOfWeek(raw: String): DayOfWeekKey? = when (raw.lowercase()) {
        "monday", "mon", "周一", "星期一", "1" -> DayOfWeekKey.MONDAY
        "tuesday", "tue", "周二", "星期二", "2" -> DayOfWeekKey.TUESDAY
        "wednesday", "wed", "周三", "星期三", "3" -> DayOfWeekKey.WEDNESDAY
        "thursday", "thu", "周四", "星期四", "4" -> DayOfWeekKey.THURSDAY
        "friday", "fri", "周五", "星期五", "5" -> DayOfWeekKey.FRIDAY
        "saturday", "sat", "周六", "星期六", "6" -> DayOfWeekKey.SATURDAY
        "sunday", "sun", "周日", "星期日", "7" -> DayOfWeekKey.SUNDAY
        else -> null
    }

    private fun currentGenshinServerDay(): DayOfWeekKey {
        val serverTime = ZonedDateTime.now(ZoneId.of("Asia/Shanghai")).minusHours(4)
        return when (serverTime.dayOfWeek) {
            DayOfWeek.MONDAY -> DayOfWeekKey.MONDAY
            DayOfWeek.TUESDAY -> DayOfWeekKey.TUESDAY
            DayOfWeek.WEDNESDAY -> DayOfWeekKey.WEDNESDAY
            DayOfWeek.THURSDAY -> DayOfWeekKey.THURSDAY
            DayOfWeek.FRIDAY -> DayOfWeekKey.FRIDAY
            DayOfWeek.SATURDAY -> DayOfWeekKey.SATURDAY
            DayOfWeek.SUNDAY -> DayOfWeekKey.SUNDAY
            null -> DayOfWeekKey.MONDAY
        }
    }

    companion object {
        private val DEFAULT_TALENT_KEY_LEVELS = setOf(1, 6, 8, 9, 10, 12, 13)
    }
}
