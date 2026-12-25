package com.mygenshin.core.network

import com.mygenshin.core.model.ArtifactPiece
import com.mygenshin.core.model.CharacterConstellation
import com.mygenshin.core.model.CharacterTalent
import com.mygenshin.core.model.DailyDomain
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.GameEvent
import com.mygenshin.core.model.GenshinTextFormatter
import com.mygenshin.core.model.PromoteTier
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.StatCurveTable
import com.mygenshin.core.model.TalentLevelData
import com.mygenshin.core.model.TravelerIdResolver
import com.mygenshin.core.model.UpgradeProp
import com.mygenshin.core.model.WeaponRefinement
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiArtifact
import com.mygenshin.core.model.WikiArtifactDetail
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiCharacterDetail
import com.mygenshin.core.model.WikiLinkDefinition
import com.mygenshin.core.model.WikiMaterial
import com.mygenshin.core.model.WikiWeapon
import com.mygenshin.core.model.WikiWeaponDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class YattaApiClient(
    private val httpClient: OkHttpClient = defaultOkHttpClient(),
    private val json: Json = defaultJson(),
) {

    suspend fun fetchCharacters(): List<WikiCharacter> {
        val data = fetchDataObject("$BASE_CHS/avatar")
        val items = data["items"]?.jsonObject ?: return emptyList()
        return items.entries.mapNotNull { (key, element) ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            parseCharacterSummary(key, obj)
        }.sortedWith(
            compareByDescending<WikiCharacter> { it.rarity.stars }
                .thenByDescending { it.releaseTimestamp }
                .thenBy { it.name },
        )
    }

    suspend fun fetchCharacterDetail(id: String): WikiCharacterDetail {
        val resolvedId = TravelerIdResolver.resolveWikiCharacterId(id)
        val obj = fetchDataObject("$BASE_CHS/avatar/$resolvedId")
        val summary = parseCharacterSummary(resolvedId, obj).copy(hasDetailCached = true)
        val fetter = obj["fetter"] as? JsonObject
        val cv = fetter?.get("cv") as? JsonObject
        val birthday = obj["birthday"] as? JsonArray
        val upgrade = obj["upgrade"] as? JsonObject

        val baseProps = parseUpgradeProps(upgrade?.get("prop") as? JsonArray)
        val promotes = parsePromoteTiers(upgrade?.get("promote") as? JsonArray)

        val talentsObj = obj["talent"] as? JsonObject
        val talents = talentsObj?.entries
            ?.sortedBy { it.key.toIntOrNull() ?: Int.MAX_VALUE }
            ?.mapNotNull { (key, el) ->
                val tObj = el as? JsonObject ?: return@mapNotNull null
                val promoteMap = tObj["promote"] as? JsonObject
                val levels = promoteMap?.entries
                    ?.mapNotNull { (lvKey, lvEl) ->
                        val lvObj = lvEl as? JsonObject ?: return@mapNotNull null
                        val level = lvObj.intOrDefault("level", lvKey.toIntOrNull() ?: 0)
                        val descList = (lvObj["description"] as? JsonArray)
                            ?.mapNotNull { (it as? JsonPrimitive)?.content }
                            ?.filter { it.isNotBlank() }
                            .orEmpty()
                        val paramsList = (lvObj["params"] as? JsonArray)
                            ?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }
                            .orEmpty()
                        TalentLevelData(
                            level = level,
                            coinCost = lvObj.intOrDefault("coinCost", 0),
                            costItems = parseIntIntMap(lvObj["costItems"] as? JsonObject),
                            descriptions = descList,
                            params = paramsList,
                        )
                    }
                    ?.sortedBy { it.level }
                    .orEmpty()

                val tName = tObj.stringOrEmpty("name")
                val tDesc = GenshinTextFormatter.cleanDescriptionKeepingLinks(tObj.stringOrEmpty("description"))
                if (tName.isBlank() && tDesc.isBlank() && levels.isEmpty()) {
                    return@mapNotNull null
                }

                CharacterTalent(
                    key = key,
                    skillId = tObj.intOrDefault("skillId", 0),
                    type = tObj.intOrDefault("type", 0),
                    name = tName,
                    description = tDesc,
                    icon = tObj.stringOrEmpty("icon"),
                    levels = levels,
                )
            }.orEmpty()

        val constObj = obj["constellation"] as? JsonObject
        val constellations = constObj?.entries
            ?.sortedBy { it.key.toIntOrNull() ?: Int.MAX_VALUE }
            ?.mapIndexedNotNull { idx, (_, el) ->
                val cObj = el as? JsonObject ?: return@mapIndexedNotNull null
                CharacterConstellation(
                    index = idx + 1,
                    name = cObj.stringOrEmpty("name"),
                    description = GenshinTextFormatter.cleanDescriptionKeepingLinks(cObj.stringOrEmpty("description")),
                    icon = cObj.stringOrEmpty("icon"),
                )
            }.orEmpty()

        val linkDefinitions = LinkedHashMap<String, WikiLinkDefinition>()
        val effectsInfo = (obj["dictionary"] as? JsonObject)?.get("effectsInfo") as? JsonObject
        effectsInfo?.entries?.forEach { (linkKey, el) ->
            val infoObj = el as? JsonObject ?: return@forEach
            val name = infoObj.stringOrEmpty("name")
            val desc = GenshinTextFormatter.cleanDescription(infoObj.stringOrEmpty("description"))
            if (name.isNotBlank() || desc.isNotBlank()) {
                linkDefinitions[linkKey] = WikiLinkDefinition(
                    key = linkKey,
                    name = name.ifBlank { linkKey },
                    description = desc,
                )
            }
        }
        talents.forEach { talent ->
            if (talent.skillId > 0) {
                val sKey = "S${talent.skillId}"
                linkDefinitions.putIfAbsent(
                    sKey,
                    WikiLinkDefinition(
                        key = sKey,
                        name = talent.name,
                        description = GenshinTextFormatter.cleanDescription(talent.description),
                    ),
                )
            }
        }

        val ascensionIds = (obj["ascension"] as? JsonObject)
            ?.keys
            ?.mapNotNull { it.toIntOrNull() }
            .orEmpty()

        return WikiCharacterDetail(
            summary = summary,
            title = fetter?.stringOrEmpty("title").orEmpty(),
            detail = GenshinTextFormatter.cleanDescription(fetter?.stringOrEmpty("detail")),
            constellationName = fetter?.stringOrEmpty("constellation").orEmpty(),
            affiliation = fetter?.stringOrEmpty("native").orEmpty(),
            cvChinese = TravelerIdResolver.sanitizeCvName(cv?.stringOrEmpty("CHS")),
            cvJapanese = TravelerIdResolver.sanitizeCvName(cv?.stringOrEmpty("JP")),
            birthdayMonth = (birthday?.getOrNull(0) as? JsonPrimitive)?.intOrNull ?: 0,
            birthdayDay = (birthday?.getOrNull(1) as? JsonPrimitive)?.intOrNull ?: 0,
            baseProps = baseProps,
            promotes = promotes,
            talents = talents,
            constellations = constellations,
            ascensionMaterialIds = ascensionIds,
            linkDefinitions = linkDefinitions,
        )
    }

    suspend fun fetchWeapons(): List<WikiWeapon> {
        val data = fetchDataObject("$BASE_CHS/weapon")
        val items = data["items"]?.jsonObject ?: return emptyList()
        return items.entries.mapNotNull { (key, element) ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            parseWeaponSummary(key.toIntOrNull() ?: return@mapNotNull null, obj)
        }.sortedWith(
            compareByDescending<WikiWeapon> { it.rarity.stars }
                .thenBy { it.name },
        )
    }

    suspend fun fetchWeaponDetail(id: Int): WikiWeaponDetail {
        val obj = fetchDataObject("$BASE_CHS/weapon/$id")
        val summary = parseWeaponSummary(id, obj).copy(hasDetailCached = true)
        val upgrade = obj["upgrade"] as? JsonObject
        val baseProps = parseUpgradeProps(upgrade?.get("prop") as? JsonArray)
        val promotes = parsePromoteTiers(upgrade?.get("promote") as? JsonArray)

        var affixName = ""
        val refinements = mutableListOf<WeaponRefinement>()
        val affixObj = obj["affix"] as? JsonObject
        val firstAffix = affixObj?.values?.firstOrNull() as? JsonObject
        if (firstAffix != null) {
            affixName = firstAffix.stringOrEmpty("name")
            val upMap = firstAffix["upgrade"] as? JsonObject
            upMap?.entries
                ?.sortedBy { it.key.toIntOrNull() ?: Int.MAX_VALUE }
                ?.forEachIndexed { index, (_, descEl) ->
                    val raw = (descEl as? JsonPrimitive)?.content.orEmpty()
                    refinements += WeaponRefinement(
                        level = index + 1,
                        description = GenshinTextFormatter.cleanDescription(raw),
                    )
                }
        }

        val ascensionIds = (obj["ascension"] as? JsonObject)
            ?.keys
            ?.mapNotNull { it.toIntOrNull() }
            .orEmpty()

        return WikiWeaponDetail(
            summary = summary,
            description = GenshinTextFormatter.cleanDescription(obj.stringOrEmpty("description")),
            affixName = affixName,
            refinements = refinements,
            baseProps = baseProps,
            promotes = promotes,
            ascensionMaterialIds = ascensionIds,
        )
    }

    suspend fun fetchArtifacts(): List<WikiArtifact> {
        val data = fetchDataObject("$BASE_CHS/reliquary")
        val items = data["items"]?.jsonObject ?: return emptyList()
        return items.entries.mapNotNull { (key, element) ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            parseArtifactSummary(key.toIntOrNull() ?: return@mapNotNull null, obj)
        }.sortedWith(
            compareByDescending<WikiArtifact> { it.maxRarity.stars }
                .thenByDescending { it.sortOrder }
                .thenBy { it.name },
        )
    }

    suspend fun fetchArtifactDetail(id: Int): WikiArtifactDetail {
        val obj = fetchDataObject("$BASE_CHS/reliquary/$id")
        val summary = parseArtifactSummary(id, obj).copy(hasDetailCached = true)
        val suitObj = obj["suit"] as? JsonObject
        val slotOrder = listOf(
            "EQUIP_BRACER" to "生之花",
            "EQUIP_NECKLACE" to "死之羽",
            "EQUIP_SHOES" to "时之沙",
            "EQUIP_RING" to "空之杯",
            "EQUIP_DRESS" to "理之冠",
        )
        val pieces = slotOrder.mapNotNull { (slotKey, slotName) ->
            val pObj = suitObj?.get(slotKey) as? JsonObject ?: return@mapNotNull null
            ArtifactPiece(
                slotKey = slotKey,
                slotName = slotName,
                name = pObj.stringOrEmpty("name"),
                description = GenshinTextFormatter.cleanDescription(pObj.stringOrEmpty("description")),
                icon = pObj.stringOrEmpty("icon"),
            )
        }
        return WikiArtifactDetail(summary = summary, pieces = pieces)
    }

    suspend fun fetchMaterials(): List<WikiMaterial> {
        val data = fetchDataObject("$BASE_CHS/material")
        val items = data["items"]?.jsonObject ?: return emptyList()
        return items.entries.mapNotNull { (key, element) ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.intOrDefault("id", key.toIntOrNull() ?: return@mapNotNull null)
            val type = obj.stringOrEmpty("type")
            WikiMaterial(
                id = id,
                name = obj.stringOrEmpty("name"),
                type = type,
                typeDisplayName = GenshinTextFormatter.materialTypeDisplayName(type),
                rarity = parseRarity(obj.intOrDefault("rank", 1)),
                icon = obj.stringOrEmpty("icon"),
                route = obj.stringOrEmpty("route"),
            )
        }.sortedWith(
            compareByDescending<WikiMaterial> { it.rarity.stars }
                .thenBy { it.type }
                .thenBy { it.id },
        )
    }

    suspend fun fetchDailyDomains(): List<DailyDomain> {
        val data = fetchDataObject("$BASE_CHS/dailyDungeon")
        val result = mutableListOf<DailyDomain>()
        for ((dayKey, dayEl) in data.entries) {
            val day = DayOfWeekKey.fromApiKey(dayKey) ?: continue
            val domainsObj = dayEl as? JsonObject ?: continue
            for ((_, dEl) in domainsObj.entries) {
                val dObj = dEl as? JsonObject ?: continue
                val id = dObj.intOrDefault("id", 0)
                if (id == 0) continue
                val cityId = dObj.intOrDefault("city", 0)
                val rewards = (dObj["reward"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
                    ?.filter { it > 1000 } // Exclude generic adventure EXP/Mora/friendship IDs (102, 105, 202)
                    .orEmpty()
                result += DailyDomain(
                    id = id,
                    dayOfWeek = day,
                    name = dObj.stringOrEmpty("name"),
                    cityId = cityId,
                    cityName = GenshinTextFormatter.cityDisplayName(cityId),
                    rewardMaterialIds = rewards,
                )
            }
        }
        return result
    }

    suspend fun fetchStatCurve(kind: String): StatCurveTable {
        val endpoint = if (kind == "weapon") "$BASE_STATIC/weaponCurve" else "$BASE_STATIC/avatarCurve"
        val data = fetchDataObject(endpoint)
        val curves = LinkedHashMap<Int, Map<String, Double>>()
        for ((lvKey, lvEl) in data.entries) {
            val level = lvKey.toIntOrNull() ?: continue
            val curveInfos = (lvEl as? JsonObject)?.get("curveInfos") as? JsonObject ?: continue
            val map = LinkedHashMap<String, Double>()
            for ((curveName, valEl) in curveInfos.entries) {
                val d = (valEl as? JsonPrimitive)?.doubleOrNull ?: continue
                map[curveName] = d
            }
            curves[level] = map
        }
        return StatCurveTable(kind = kind, levelCurves = curves)
    }

    private suspend fun fetchDataObject(url: String): JsonObject = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "MyGenshin-Android/0.1")
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} for $url")
            }
            val body = response.body?.string().orEmpty()
            val root = json.parseToJsonElement(body).jsonObject
            root["data"]?.jsonObject ?: throw IOException("Missing 'data' field in response from $url")
        }
    }

    private fun parseCharacterSummary(fallbackId: String, obj: JsonObject): WikiCharacter {
        val id = (obj["id"] as? JsonPrimitive)?.content ?: fallbackId
        val region = obj.stringOrEmpty("region")
        val specialProp = obj.stringOrEmpty("specialProp")
        return WikiCharacter(
            id = id,
            name = TravelerIdResolver.fallbackCharacterName(id, obj.stringOrEmpty("name")),
            element = parseElement(obj.stringOrEmpty("element")),
            weaponType = parseWeaponType(obj.stringOrEmpty("weaponType")),
            rarity = parseRarity(obj.intOrDefault("rank", 4)),
            region = region,
            regionDisplayName = GenshinTextFormatter.regionDisplayName(region),
            specialProp = specialProp,
            specialPropName = GenshinTextFormatter.fightPropDisplayName(specialProp),
            icon = obj.stringOrEmpty("icon"),
            route = obj.stringOrEmpty("route"),
            releaseTimestamp = obj.longOrDefault("release", 0L),
        )
    }

    private fun parseWeaponSummary(id: Int, obj: JsonObject): WikiWeapon {
        val specialProp = obj.stringOrEmpty("specialProp")
        return WikiWeapon(
            id = obj.intOrDefault("id", id),
            name = obj.stringOrEmpty("name"),
            weaponType = parseWeaponType(obj.stringOrEmpty("type")),
            rarity = parseRarity(obj.intOrDefault("rank", 3)),
            specialProp = specialProp,
            specialPropName = GenshinTextFormatter.fightPropDisplayName(specialProp),
            icon = obj.stringOrEmpty("icon"),
            route = obj.stringOrEmpty("route"),
        )
    }

    private fun parseArtifactSummary(id: Int, obj: JsonObject): WikiArtifact {
        val levels = (obj["levelList"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
            .orEmpty()
        val maxStar = levels.maxOrNull() ?: 4
        val affixValues = (obj["affixList"] as? JsonObject)
            ?.entries
            ?.sortedBy { it.key }
            ?.mapNotNull { (it.value as? JsonPrimitive)?.content }
            ?.map { GenshinTextFormatter.cleanDescription(it) }
            .orEmpty()
        return WikiArtifact(
            id = obj.intOrDefault("id", id),
            name = obj.stringOrEmpty("name"),
            maxRarity = parseRarity(maxStar),
            twoPieceBonus = affixValues.getOrNull(0).orEmpty(),
            fourPieceBonus = affixValues.getOrNull(1).orEmpty(),
            icon = obj.stringOrEmpty("icon"),
            route = obj.stringOrEmpty("route"),
            sortOrder = obj.intOrDefault("sortOrder", 0),
        )
    }

    private fun parseUpgradeProps(arr: JsonArray?): List<UpgradeProp> = arr?.mapNotNull { el ->
        val pObj = el as? JsonObject ?: return@mapNotNull null
        val propType = pObj.stringOrEmpty("propType")
        if (propType.isBlank()) return@mapNotNull null
        UpgradeProp(
            propType = propType,
            initValue = (pObj["initValue"] as? JsonPrimitive)?.doubleOrNull ?: 0.0,
            curveType = pObj.stringOrEmpty("type"),
        )
    }.orEmpty()

    private fun parsePromoteTiers(arr: JsonArray?): List<PromoteTier> = arr?.mapNotNull { el ->
        val pObj = el as? JsonObject ?: return@mapNotNull null
        PromoteTier(
            promoteLevel = pObj.intOrDefault("promoteLevel", 0),
            unlockMaxLevel = pObj.intOrDefault("unlockMaxLevel", 20),
            requiredPlayerLevel = pObj.intOrDefault("requiredPlayerLevel", 0),
            coinCost = pObj.intOrDefault("coinCost", 0),
            costItems = parseIntIntMap(pObj["costItems"] as? JsonObject),
            addProps = parseStringDoubleMap(pObj["addProps"] as? JsonObject),
        )
    }.orEmpty().sortedBy { it.promoteLevel }

    private fun parseIntIntMap(obj: JsonObject?): Map<Int, Int> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<Int, Int>()
        for ((k, v) in obj.entries) {
            val id = k.toIntOrNull() ?: continue
            val count = (v as? JsonPrimitive)?.intOrNull ?: continue
            out[id] = count
        }
        return out
    }

    private fun parseStringDoubleMap(obj: JsonObject?): Map<String, Double> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, Double>()
        for ((k, v) in obj.entries) {
            val value = (v as? JsonPrimitive)?.doubleOrNull ?: continue
            out[k] = value
        }
        return out
    }

    private fun parseElement(raw: String): ElementType? = when (raw) {
        "Fire" -> ElementType.PYRO
        "Water" -> ElementType.HYDRO
        "Wind" -> ElementType.ANEMO
        "Electric" -> ElementType.ELECTRO
        "Grass" -> ElementType.DENDRO
        "Ice" -> ElementType.CRYO
        "Rock" -> ElementType.GEO
        else -> null
    }

    internal fun parseWeaponTypeOrNull(raw: String): WeaponType? = when (raw.trim()) {
        "WEAPON_SWORD_ONE_HAND", "单手剑", "Sword" -> WeaponType.SWORD
        "WEAPON_CLAYMORE", "双手剑", "Claymore" -> WeaponType.CLAYMORE
        "WEAPON_POLE", "长柄武器", "Polearm" -> WeaponType.POLEARM
        "WEAPON_BOW", "弓", "Bow" -> WeaponType.BOW
        "WEAPON_CATALYST", "法器", "Catalyst" -> WeaponType.CATALYST
        else -> null
    }

    internal fun parseWeaponType(raw: String): WeaponType =
        parseWeaponTypeOrNull(raw) ?: WeaponType.SWORD

    private fun parseRarity(stars: Int): Rarity = when (stars) {
        5 -> Rarity.FIVE
        4 -> Rarity.FOUR
        3 -> Rarity.THREE
        2 -> Rarity.TWO
        else -> Rarity.ONE
    }

    private fun JsonObject.stringOrEmpty(key: String): String {
        val el: JsonElement = this[key] ?: return ""
        if (el is JsonNull) return ""
        return (el as? JsonPrimitive)?.content.orEmpty()
    }

    private fun JsonObject.intOrDefault(key: String, default: Int): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: default

    private fun JsonObject.longOrDefault(key: String, default: Long): Long =
        (this[key] as? JsonPrimitive)?.longOrNull ?: default

    suspend fun fetchGameEvents(): List<GameEvent> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(URL_CN_ANNOUNCEMENTS)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36")
            .build()
        val bodyText = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("活动公告接口 HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }
        val root = json.parseToJsonElement(bodyText).jsonObject
        val data = root["data"] as? JsonObject ?: return@withContext emptyList()
        val groups = data["list"] as? JsonArray ?: return@withContext emptyList()
        val activityGroup = groups
            .mapNotNull { it as? JsonObject }
            .firstOrNull { it.intOrDefault("type_id", 0) == 1 }
            ?: return@withContext emptyList()
        val items = activityGroup["list"] as? JsonArray ?: return@withContext emptyList()
        items.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val annId = obj.intOrDefault("ann_id", 0)
            val title = obj.stringOrEmpty("title").trim()
            if (annId == 0 || title.isBlank()) return@mapNotNull null
            val subtitle = obj.stringOrEmpty("subtitle").trim()
            val tagLabel = obj.stringOrEmpty("tag_label").trim()
            val isWish = title.contains("祈愿") || subtitle.contains("祈愿") || subtitle.contains("概率UP")
            GameEvent(
                annId = annId,
                title = title,
                subtitle = subtitle,
                bannerUrl = obj.stringOrEmpty("banner").trim(),
                startTime = obj.stringOrEmpty("start_time").trim(),
                endTime = obj.stringOrEmpty("end_time").trim(),
                tagLabel = tagLabel,
                isWishBanner = isWish,
            )
        }
    }

    companion object {
        private const val BASE_CHS = "https://gi.yatta.moe/api/v2/chs"
        private const val BASE_STATIC = "https://gi.yatta.moe/api/v2/static"
        private const val URL_CN_ANNOUNCEMENTS =
            "https://hk4e-api.mihoyo.com/common/hk4e_cn/announcement/api/getAnnList" +
                "?game=hk4e&game_biz=hk4e_cn&lang=zh-cn&bundle_id=hk4e_cn&platform=pc&region=cn_gf01&level=55&uid=100000000"

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()

        fun defaultJson(): Json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
