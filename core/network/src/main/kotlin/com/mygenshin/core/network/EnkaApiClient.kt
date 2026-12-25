package com.mygenshin.core.network

import com.mygenshin.core.model.EnkaArtifact
import com.mygenshin.core.model.EnkaArtifactStat
import com.mygenshin.core.model.EnkaCharacter
import com.mygenshin.core.model.EnkaProfile
import com.mygenshin.core.model.EnkaWeapon
import com.mygenshin.core.model.GenshinStatCalculator
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WikiArtifact
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiWeapon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.Locale

class EnkaApiClient(
    private val httpClient: OkHttpClient = YattaApiClient.defaultOkHttpClient(),
    private val json: Json = YattaApiClient.defaultJson(),
) {

    suspend fun fetchUidProfile(
        uid: String,
        wikiCharactersById: Map<String, WikiCharacter>,
        wikiWeaponsById: Map<Int, WikiWeapon>,
        wikiArtifactsById: Map<Int, WikiArtifact> = emptyMap(),
        skillOrderByAvatarKey: Map<String, List<Int>> = emptyMap(),
    ): EnkaProfile = withContext(Dispatchers.IO) {
        val cleanUid = uid.trim()
        require(cleanUid.length in 9..10 && cleanUid.all { it.isDigit() }) {
            "请输入有效的 9–10 位原神 UID"
        }
        val req = Request.Builder()
            .url("https://enka.network/api/uid/$cleanUid")
            .get()
            .header("User-Agent", "MyGenshin-Android/0.1 (EnkaShowcase)")
            .header("Accept", "application/json")
            .build()

        httpClient.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                val msg = when (response.code) {
                    400 -> "UID 格式无效（400）"
                    404 -> "未找到该玩家或账号不存在（404）"
                    424 -> "游戏服务器维护中，请稍后再试（424）"
                    429 -> "Enka 请求频率受限，请稍等片刻再试（429）"
                    500, 503 -> "Enka 服务暂时不可用（${response.code}）"
                    else -> "Enka 查询失败（HTTP ${response.code}）"
                }
                throw IOException(msg)
            }
            val body = response.body.string()
            parseEnkaResponse(
                cleanUid,
                body,
                wikiCharactersById,
                wikiWeaponsById,
                wikiArtifactsById,
                skillOrderByAvatarKey,
            )
        }
    }

    internal fun parseEnkaResponse(
        uid: String,
        bodyJson: String,
        wikiCharactersById: Map<String, WikiCharacter>,
        wikiWeaponsById: Map<Int, WikiWeapon>,
        wikiArtifactsById: Map<Int, WikiArtifact> = emptyMap(),
        skillOrderByAvatarKey: Map<String, List<Int>> = emptyMap(),
    ): EnkaProfile {
        val root = json.parseToJsonElement(bodyJson).jsonObject
        val player = root["playerInfo"] as? JsonObject
            ?: throw IOException("Enka 响应缺少 playerInfo 字段")

        val avatars = (root["avatarInfoList"] as? JsonArray)?.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            parseAvatar(obj, wikiCharactersById, wikiWeaponsById, wikiArtifactsById, skillOrderByAvatarKey)
        }.orEmpty()

        return EnkaProfile(
            uid = uid,
            nickname = player.str("nickname").ifBlank { "旅行者" },
            signature = player.str("signature"),
            level = player.int("level"),
            worldLevel = player.int("worldLevel"),
            finishAchievementNum = player.int("finishAchievementNum"),
            towerFloorIndex = player.int("towerFloorIndex"),
            towerLevelIndex = player.int("towerLevelIndex"),
            ttlSeconds = root.int("ttl", 60),
            characters = avatars,
            fetchedAtMillis = System.currentTimeMillis(),
            parserVersion = EnkaProfile.CURRENT_PARSER_VERSION,
        )
    }

    private fun parseAvatar(
        obj: JsonObject,
        wikiCharactersById: Map<String, WikiCharacter>,
        wikiWeaponsById: Map<Int, WikiWeapon>,
        wikiArtifactsById: Map<Int, WikiArtifact>,
        skillOrderByAvatarKey: Map<String, List<Int>>,
    ): EnkaCharacter? {
        val avatarId = obj.int("avatarId")
        if (avatarId == 0) return null
        val skillDepotId = obj.int("skillDepotId")
        val travelerElementSlug = travelerElementSlugFromDepot(skillDepotId)
        val resolvedWikiKey = if (travelerElementSlug != null) "$avatarId-$travelerElementSlug" else avatarId.toString()
        val wikiChar = if (travelerElementSlug != null) {
            wikiCharactersById[resolvedWikiKey]
                ?: wikiCharactersById[avatarId.toString()]
                ?: wikiCharactersById.entries.firstOrNull { it.key.startsWith("$avatarId-") }?.value
        } else {
            wikiCharactersById[avatarId.toString()]
                ?: wikiCharactersById.entries.firstOrNull { it.key.startsWith("$avatarId-") }?.value
        }

        val propMap = obj["propMap"] as? JsonObject
        val level = ((propMap?.get("4001") as? JsonObject)?.str("val")?.toIntOrNull()) ?: 1
        val constellation = (obj["talentIdList"] as? JsonArray)?.size ?: 0
        val friendship = (obj["fetterInfo"] as? JsonObject)?.int("expLevel") ?: 0
        val isTraveler = avatarId == 10000005 || avatarId == 10000007
        val rawSkillMap = (obj["skillLevelMap"] as? JsonObject)
            ?.entries
            ?.mapNotNull { (k, v) ->
                val sid = k.toIntOrNull() ?: return@mapNotNull null
                val lv = (v as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
                sid to lv
            }
            ?.toMap()
            .orEmpty()

        // Prefer authoritative Wiki combat skillId order [A, E, Q] whenever available;
        // fall back to generic order (placing Traveler 6-digit normal attack first) if uncached.
        val knownOrder = skillOrderByAvatarKey[resolvedWikiKey]
            ?: skillOrderByAvatarKey[avatarId.toString()]
        val orderedSkillPairs = if (!knownOrder.isNullOrEmpty()) {
            val fromMetadata = knownOrder.mapNotNull { sid -> rawSkillMap[sid]?.let { sid to it } }
            val remaining = rawSkillMap.entries
                .filter { (sid, _) -> sid !in knownOrder }
                .sortedBy { it.key }
                .map { it.key to it.value }
            (fromMetadata + remaining).take(3)
        } else {
            rawSkillMap.entries
                .sortedWith(
                    compareBy<Map.Entry<Int, Int>> { (sid, _) ->
                        if (isTraveler && sid in 100540..100559) 0 else 1
                    }.thenBy { it.key },
                )
                .map { it.key to it.value }
                .take(3)
        }.toMutableList()

        // Apply constellation/passive extra skill levels (e.g., C3/C5 +3, Tartaglia A +1).
        // Across all Genshin avatars, ProudSkillGroupId % 100 is 30/31 (A), 32 (E), 39 (Q).
        val extraLevelMap = obj["proudSkillExtraLevelMap"] as? JsonObject
        if (extraLevelMap != null && orderedSkillPairs.isNotEmpty()) {
            for ((groupKey, valEl) in extraLevelMap.entries) {
                val groupId = groupKey.toIntOrNull() ?: continue
                val bonus = (valEl as? JsonPrimitive)?.intOrNull ?: continue
                if (bonus <= 0) continue
                val slotIndex = when (groupId % 100) {
                    30, 31 -> 0
                    32 -> 1
                    39 -> 2
                    else -> -1
                }
                if (slotIndex in orderedSkillPairs.indices) {
                    val (sid, baseLv) = orderedSkillPairs[slotIndex]
                    orderedSkillPairs[slotIndex] = sid to (baseLv + bonus)
                }
            }
        }
        val skillLevels = orderedSkillPairs.map { it.second }
        val skillLevelById = orderedSkillPairs.toMap()

        val fight = obj["fightPropMap"] as? JsonObject
        val baseHp = fight.double("1")
        val baseAtk = fight.double("4")
        val baseDef = fight.double("7")
        val maxHp = fight.double("2000").takeIf { it > 0.0 } ?: baseHp
        val atk = fight.double("2001").takeIf { it > 0.0 } ?: baseAtk
        val def = fight.double("2002").takeIf { it > 0.0 } ?: baseDef
        val critRate = fight.double("20")
        val critDmg = fight.double("22")
        val er = fight.double("23")
        val healingBonus = fight.double("26")
        val em = fight.double("28")

        val bonusCandidates = listOf(
            "40" to "火伤加成",
            "41" to "雷伤加成",
            "42" to "水伤加成",
            "43" to "草伤加成",
            "44" to "风伤加成",
            "45" to "岩伤加成",
            "46" to "冰伤加成",
            "30" to "物伤加成",
        )
        val nonZeroBonuses = LinkedHashMap<String, Double>()
        for ((k, label) in bonusCandidates) {
            val v = fight.double(k)
            if (v > 0.001) {
                nonZeroBonuses[label] = v
            }
        }
        val topBonus = nonZeroBonuses.entries
            .maxByOrNull { it.value }
            ?.takeIf { it.value > 0.01 }

        var weapon: EnkaWeapon? = null
        val artifacts = mutableListOf<EnkaArtifact>()
        val equipList = obj["equipList"] as? JsonArray
        equipList?.forEach { el ->
            val eq = el as? JsonObject ?: return@forEach
            val itemId = eq.int("itemId")
            val flat = eq["flat"] as? JsonObject ?: return@forEach
            when (flat.str("itemType")) {
                "ITEM_WEAPON" -> weapon = parseWeapon(itemId, eq["weapon"] as? JsonObject, flat, wikiWeaponsById)
                "ITEM_RELIQUARY" -> parseArtifact(itemId, eq["reliquary"] as? JsonObject, flat, wikiArtifactsById)?.let { artifacts += it }
            }
        }
        val sortedArtifacts = artifacts.sortedBy { slotSortOrder(it.equipType) }
        val totalCv = sortedArtifacts.sumOf { it.critValue }

        return EnkaCharacter(
            avatarId = avatarId,
            name = wikiChar?.name ?: "角色 #$avatarId",
            element = wikiChar?.element,
            rarity = wikiChar?.rarity ?: Rarity.FIVE,
            icon = wikiChar?.icon ?: "",
            level = level,
            friendship = friendship,
            constellation = constellation,
            maxHp = maxHp,
            atk = atk,
            def = def,
            critRate = critRate,
            critDmg = critDmg,
            energyRecharge = er,
            elementalMastery = em,
            elementalBonusName = topBonus?.key.orEmpty(),
            elementalBonusValue = topBonus?.value ?: 0.0,
            skillLevels = skillLevels,
            weapon = weapon,
            artifacts = sortedArtifacts,
            totalArtifactCritValue = totalCv,
            skillDepotId = skillDepotId,
            baseHp = baseHp,
            baseAtk = baseAtk,
            baseDef = baseDef,
            healingBonus = healingBonus,
            damageBonuses = nonZeroBonuses,
            skillLevelById = skillLevelById,
        )
    }

    private fun parseWeapon(
        itemId: Int,
        weaponObj: JsonObject?,
        flat: JsonObject,
        wikiWeaponsById: Map<Int, WikiWeapon>,
    ): EnkaWeapon {
        val wikiWeapon = wikiWeaponsById[itemId]
        val affixMap = weaponObj?.get("affixMap") as? JsonObject
        val affixRaw = affixMap?.values?.firstOrNull()?.let { (it as? JsonPrimitive)?.intOrNull } ?: 0
        val statsArr = flat["weaponStats"] as? JsonArray
        val firstStat = statsArr?.getOrNull(0) as? JsonObject
        val secondStat = statsArr?.getOrNull(1) as? JsonObject
        val subPropId = secondStat?.str("appendPropId").orEmpty()
        val subRaw = secondStat?.double("statValue") ?: 0.0

        return EnkaWeapon(
            itemId = itemId,
            name = wikiWeapon?.name ?: "武器 #$itemId",
            icon = wikiWeapon?.icon?.takeIf { it.isNotBlank() } ?: flat.str("icon"),
            rarity = wikiWeapon?.rarity ?: parseRarity(flat.int("rankLevel", 4)),
            level = weaponObj?.int("level", 1) ?: 1,
            promoteLevel = weaponObj?.int("promoteLevel", 0) ?: 0,
            refinement = (affixRaw + 1).coerceIn(1, 5),
            baseAtk = firstStat?.double("statValue") ?: 0.0,
            subStatName = if (subPropId.isBlank()) "" else GenshinTextFormatter.fightPropDisplayName(subPropId),
            subStatValueText = if (subPropId.isBlank()) "" else formatEnkaFlatStat(subPropId, subRaw),
        )
    }

    private fun parseArtifact(
        itemId: Int,
        relObj: JsonObject?,
        flat: JsonObject,
        wikiArtifactsById: Map<Int, WikiArtifact>,
    ): EnkaArtifact? {
        val equipType = flat.str("equipType")
        val icon = flat.str("icon")
        val setId = icon.removePrefix("UI_RelicIcon_").substringBefore('_').toIntOrNull()
        val setName = setId?.let { wikiArtifactsById[it]?.name }.orEmpty()
        val mainObj = flat["reliquaryMainstat"] as? JsonObject ?: return null
        val mainPropId = mainObj.str("mainPropId")
        val mainRaw = mainObj.double("statValue")
        val mainStat = EnkaArtifactStat(
            propId = mainPropId,
            propName = GenshinTextFormatter.fightPropDisplayName(mainPropId),
            valueText = formatEnkaFlatStat(mainPropId, mainRaw),
            rawValue = mainRaw,
        )

        var cv = 0.0
        val subs = (flat["reliquarySubstats"] as? JsonArray)?.mapNotNull { el ->
            val s = el as? JsonObject ?: return@mapNotNull null
            val propId = s.str("appendPropId")
            val rawVal = s.double("statValue")
            when (propId) {
                "FIGHT_PROP_CRITICAL" -> cv += rawVal * 2.0
                "FIGHT_PROP_CRITICAL_HURT" -> cv += rawVal
            }
            EnkaArtifactStat(
                propId = propId,
                propName = GenshinTextFormatter.fightPropDisplayName(propId),
                valueText = formatEnkaFlatStat(propId, rawVal),
                rawValue = rawVal,
            )
        }.orEmpty()

        return EnkaArtifact(
            itemId = itemId,
            equipType = equipType,
            slotName = slotDisplayName(equipType),
            setName = setName,
            icon = icon,
            rarity = parseRarity(flat.int("rankLevel", 5)),
            level = ((relObj?.int("level", 1) ?: 1) - 1).coerceAtLeast(0),
            mainStat = mainStat,
            subStats = subs,
            critValue = cv,
        )
    }

    private fun formatEnkaFlatStat(propId: String, rawValue: Double): String =
        GenshinStatCalculator.formatEnkaFlatStat(propId, rawValue)

    private fun slotDisplayName(equipType: String): String = when (equipType) {
        "EQUIP_BRACER" -> "生之花"
        "EQUIP_NECKLACE" -> "死之羽"
        "EQUIP_SHOES" -> "时之沙"
        "EQUIP_RING" -> "空之杯"
        "EQUIP_DRESS" -> "理之冠"
        else -> "圣遗物"
    }

    private fun slotSortOrder(equipType: String): Int = when (equipType) {
        "EQUIP_BRACER" -> 1
        "EQUIP_NECKLACE" -> 2
        "EQUIP_SHOES" -> 3
        "EQUIP_RING" -> 4
        "EQUIP_DRESS" -> 5
        else -> 9
    }

    private fun travelerElementSlugFromDepot(skillDepotId: Int): String? = when (skillDepotId) {
        502, 702 -> "pyro"
        503, 703 -> "hydro"
        504, 704 -> "anemo"
        505, 705 -> "cryo"
        506, 706 -> "geo"
        507, 707 -> "electro"
        508, 708 -> "dendro"
        else -> null
    }

    private fun parseRarity(stars: Int): Rarity = when (stars) {
        5 -> Rarity.FIVE
        4 -> Rarity.FOUR
        3 -> Rarity.THREE
        2 -> Rarity.TWO
        else -> Rarity.ONE
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content.orEmpty()

    private fun JsonObject.int(key: String, default: Int = 0): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: default

    private fun JsonObject?.double(key: String, default: Double = 0.0): Double =
        (this?.get(key) as? JsonPrimitive)?.doubleOrNull ?: default
}
