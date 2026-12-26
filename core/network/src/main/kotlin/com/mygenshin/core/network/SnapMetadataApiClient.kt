package com.mygenshin.core.network

import com.mygenshin.core.model.ArtifactPiece
import com.mygenshin.core.model.CharacterConstellation
import com.mygenshin.core.model.CharacterTalent
import com.mygenshin.core.model.ElementType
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
import com.mygenshin.core.model.WikiWeapon
import com.mygenshin.core.model.WikiWeaponDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.time.OffsetDateTime

/**
 * Snap.Hutao-compatible Genshin CHS metadata client backed by `Snap.Metadata` mirrors.
 *
 * Complements [YattaApiClient] with multi-mirror resilience and full up-to-date ExcelBinOutput
 * structures (especially newly released characters/weapons whose talents, constellations,
 * multipliers, or hyperlinks lag behind on single-source wikis).
 */
class SnapMetadataApiClient(
    private val httpClient: OkHttpClient = defaultSnapOkHttpClient(),
    private val json: Json = YattaApiClient.defaultJson(),
    private val mirrorBaseUrls: List<String> = DEFAULT_MIRROR_BASES,
) {
    private val cacheMutex = Mutex()
    private val proudParamsCache = BoundedLruTtlCache<Int, Map<Int, List<Double>>>(
        maxEntries = 48,
        maxBytes = 2L * 1024L * 1024L,
        ttlMillis = 30L * 60_000L,
        sizeEstimator = { map -> map.values.sumOf { it.size.toLong() * 8L + 32L } + 64L },
    )
    @Volatile
    private var preferredMirrorIndex: Int = 0
    private var metaIndexCache: Map<String, String>? = null
    private var avatarPromotesById: Map<Int, List<PromoteTier>>? = null
    private var weaponPromotesById: Map<Int, List<PromoteTier>>? = null
    private var weaponsRawCache: List<JsonObject>? = null
    private var reliquarySetsRawCache: List<JsonObject>? = null
    private var reliquariesRawCache: List<JsonObject>? = null
    private var hyperLinksById: Map<Int, WikiLinkDefinition>? = null

    suspend fun clearSessionCaches() {
        cacheMutex.withLock {
            metaIndexCache = null
            avatarPromotesById = null
            weaponPromotesById = null
            weaponsRawCache = null
            reliquarySetsRawCache = null
            reliquariesRawCache = null
            hyperLinksById = null
        }
        proudParamsCache.clear()
    }

    suspend fun fetchMetaAvatarIds(): Set<String> {
        val meta = loadMetaIndex()
        return meta.keys
            .filter { it.startsWith("Avatar/") }
            .map { it.removePrefix("Avatar/") }
            .toSet()
    }

    suspend fun fetchHyperLinks(): List<WikiLinkDefinition> =
        loadHyperLinks().values.toList()

    suspend fun fetchCharacterProudParams(id: String): Map<Int, List<Double>> {
        val numericId = TravelerIdResolver.numericCharacterId(id) ?: return emptyMap()
        proudParamsCache.get(numericId)?.let { return it }
        val avatarObj = fetchJsonElement("Avatar/$numericId.json").jsonObject
        val parsed = extractProudParamsMap(avatarObj["SkillDepot"] as? JsonObject)
        if (parsed.isNotEmpty()) {
            proudParamsCache.put(numericId, parsed)
        }
        return parsed
    }

    /**
     * Universally resolves any `{PARAM#P<proudId>|<idx>S<scale>[:fmt]}` templates inside a
     * [WikiLinkDefinition] by deriving the owning character ID (`10000000 + proudId / 10000`)
     * from ExcelBinOutput ProudId conventions and lazily loading that avatar's Proud parameters.
     */
    suspend fun resolveHyperLink(def: WikiLinkDefinition): WikiLinkDefinition {
        if (!def.description.contains("{PARAM#")) return def
        val avatarIds = extractReferencedAvatarIds(def.description)
        if (avatarIds.isEmpty()) return def
        val combinedParams = LinkedHashMap<Int, List<Double>>()
        for (avatarId in avatarIds) {
            val params = runCatching { fetchCharacterProudParams(avatarId.toString()) }.getOrDefault(emptyMap())
            combinedParams.putAll(params)
        }
        if (combinedParams.isEmpty()) return def
        val resolvedDesc = resolveParamPlaceholders(def.description, combinedParams)
        return if (resolvedDesc == def.description) def else def.copy(description = resolvedDesc)
    }

    suspend fun fetchCharacterDetail(id: String): WikiCharacterDetail {
        val numericId = TravelerIdResolver.numericCharacterId(id)?.toString()
            ?: throw IOException("Snap.Metadata 不支持非数字角色 ID: $id")
        val avatarObj = fetchJsonElement("Avatar/$numericId.json").jsonObject
        val promotes = loadAvatarPromotes()
        val hyperLinks = runCatching { loadHyperLinks() }.getOrDefault(emptyMap())
        return parseAvatarDetail(
            requestedId = id,
            obj = avatarObj,
            avatarPromotesById = promotes,
            hyperLinksById = hyperLinks,
        )
    }

    suspend fun fetchWeapons(): List<WikiWeapon> {
        val weapons = loadWeaponsRaw()
        return weapons.mapNotNull { parseWeaponSummary(it) }
            .sortedWith(
                compareByDescending<WikiWeapon> { it.rarity.stars }
                    .thenBy { it.name },
            )
    }

    suspend fun fetchWeaponDetail(id: Int): WikiWeaponDetail {
        val weapons = loadWeaponsRaw()
        val obj = weapons.firstOrNull { it.int("Id") == id }
            ?: throw IOException("Snap.Metadata 未找到武器 #$id")
        val promotes = loadWeaponPromotes()
        return parseWeaponDetail(obj, promotes)
    }

    suspend fun fetchArtifacts(): List<WikiArtifact> {
        val sets = loadReliquarySetsRaw()
        return sets.mapNotNull { parseArtifactSummary(it) }
            .sortedWith(
                compareByDescending<WikiArtifact> { it.maxRarity.stars }
                    .thenByDescending { it.sortOrder }
                    .thenBy { it.name },
            )
    }

    suspend fun fetchArtifactDetail(id: Int): WikiArtifactDetail {
        val sets = loadReliquarySetsRaw()
        val setObj = sets.firstOrNull { it.int("SetId") == id }
            ?: throw IOException("Snap.Metadata 未找到圣遗物套装 #$id")
        val reliquaries = loadReliquariesRaw()
        return parseArtifactDetail(setObj, reliquaries)
    }

    suspend fun fetchStatCurve(kind: String): StatCurveTable {
        val path = if (kind == "weapon") "WeaponCurve.json" else "AvatarCurve.json"
        val arr = fetchJsonElement(path).jsonArray
        return parseStatCurve(kind, arr)
    }

    // ======================== Pure Parsers (Unit-Testable) ========================

    internal fun parseAvatarDetail(
        requestedId: String,
        obj: JsonObject,
        avatarPromotesById: Map<Int, List<PromoteTier>>,
        hyperLinksById: Map<Int, WikiLinkDefinition>,
    ): WikiCharacterDetail {
        val id = obj.int("Id")
        val promoteId = obj.int("PromoteId")
        val name = obj.str("Name").ifBlank { TravelerIdResolver.fallbackCharacterName(requestedId, null) }
        val icon = obj.str("Icon")
        val quality = parseRarity(obj.int("Quality", 5))
        val weaponType = parseWeaponType(obj.int("Weapon", 1))
        val fetter = obj["FetterInfo"] as? JsonObject
        val visionStr = fetter?.str("VisionBefore")?.ifBlank { fetter.str("VisionAfter") }.orEmpty()
        val element = parseVisionElement(visionStr)
        val assocCode = fetter?.int("Association", 0) ?: 0
        val (regionKey, regionName) = mapAssociation(assocCode, fetter?.str("Native").orEmpty())
        val promotes = avatarPromotesById[promoteId].orEmpty()
        val specialProp = detectSpecialProp(promotes)
        val releaseTs = parseIsoTimestampSeconds(obj.str("BeginTime"))
        val route = icon.removePrefix("UI_AvatarIcon_").ifBlank { name }

        val summary = WikiCharacter(
            id = if (TravelerIdResolver.isTravelerId(requestedId)) {
                TravelerIdResolver.resolveWikiCharacterId(requestedId, element)
            } else {
                id.toString()
            },
            name = name,
            element = element,
            weaponType = weaponType,
            rarity = quality,
            region = regionKey,
            regionDisplayName = regionName,
            specialProp = specialProp,
            specialPropName = GenshinTextFormatter.fightPropDisplayName(specialProp),
            icon = icon,
            route = route,
            releaseTimestamp = releaseTs,
            hasDetailCached = true,
        )

        val baseValue = obj["BaseValue"] as? JsonObject
        val hpBase = baseValue?.double("HpBase") ?: 0.0
        val atkBase = baseValue?.double("AttackBase") ?: 0.0
        val defBase = baseValue?.double("DefenseBase") ?: 0.0
        val baseProps = (obj["GrowCurves"] as? JsonArray)?.mapNotNull { el ->
            val gc = el as? JsonObject ?: return@mapNotNull null
            val propType = mapFightProperty(gc.int("Type")) ?: return@mapNotNull null
            val curveName = mapAvatarCurveName(gc.int("Value"))
            val initVal = when (propType) {
                "FIGHT_PROP_BASE_HP" -> hpBase
                "FIGHT_PROP_BASE_ATTACK" -> atkBase
                "FIGHT_PROP_BASE_DEFENSE" -> defBase
                else -> 0.0
            }
            UpgradeProp(propType = propType, initValue = initVal, curveType = curveName)
        }.orEmpty()

        val skillDepot = obj["SkillDepot"] as? JsonObject
        val proudParamsById = extractProudParamsMap(skillDepot)
        val talents = mutableListOf<CharacterTalent>()
        var talentOrder = 0
        (skillDepot?.get("Skills") as? JsonArray)?.forEach { el ->
            val sObj = el as? JsonObject ?: return@forEach
            val parsed = parseSkill(key = (talentOrder++).toString(), obj = sObj, type = 0)
            if (parsed.name.isNotBlank() || parsed.description.isNotBlank() || parsed.levels.isNotEmpty()) {
                talents += parsed
            }
        }
        (skillDepot?.get("EnergySkill") as? JsonObject)?.let { energyObj ->
            val parsed = parseSkill(key = (talentOrder++).toString(), obj = energyObj, type = 1)
            if (parsed.name.isNotBlank() || parsed.description.isNotBlank() || parsed.levels.isNotEmpty()) {
                talents += parsed
            }
        }
        (skillDepot?.get("Inherents") as? JsonArray)?.forEach { el ->
            val pObj = el as? JsonObject ?: return@forEach
            val pName = pObj.str("Name")
            if (pName.isNotBlank()) {
                talents += CharacterTalent(
                    key = (talentOrder++).toString(),
                    skillId = pObj.int("Id"),
                    type = 2,
                    name = pName,
                    description = GenshinTextFormatter.cleanDescriptionKeepingLinks(pObj.str("Description")),
                    icon = pObj.str("Icon"),
                    levels = emptyList(),
                )
            }
        }

        val constellations = (skillDepot?.get("Talents") as? JsonArray)
            ?.mapIndexedNotNull { idx, el ->
                val cObj = el as? JsonObject ?: return@mapIndexedNotNull null
                val cName = cObj.str("Name")
                if (cName.isBlank()) return@mapIndexedNotNull null
                CharacterConstellation(
                    index = idx + 1,
                    name = cName,
                    description = GenshinTextFormatter.cleanDescriptionKeepingLinks(cObj.str("Description")),
                    icon = cObj.str("Icon"),
                )
            }.orEmpty()

        val linkDefinitions = LinkedHashMap<String, WikiLinkDefinition>()
        talents.forEach { t ->
            if (t.skillId > 0) {
                val prefix = if (t.type == 2) "P" else "S"
                val key = "$prefix${t.skillId}"
                linkDefinitions[key] = WikiLinkDefinition(
                    key = key,
                    name = t.name,
                    description = GenshinTextFormatter.cleanDescription(t.description),
                )
            }
        }
        val allTexts = buildList {
            talents.forEach { add(it.description) }
            constellations.forEach { add(it.description) }
        }
        for (text in allTexts) {
            for (match in LINK_KEY_REGEX.findAll(text)) {
                val fullKey = match.groupValues[1]
                if (fullKey.startsWith("N") && !linkDefinitions.containsKey(fullKey)) {
                    val numericKey = fullKey.drop(1).toIntOrNull()
                    val found = numericKey?.let { hyperLinksById[it] }
                    if (found != null) {
                        linkDefinitions[fullKey] = found.copy(
                            key = fullKey,
                            description = resolveParamPlaceholders(found.description, proudParamsById),
                        )
                    }
                }
            }
        }

        val cultivationIds = (obj["CultivationItems"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
            .orEmpty()

        return WikiCharacterDetail(
            summary = summary,
            title = fetter?.str("Title").orEmpty(),
            detail = GenshinTextFormatter.cleanDescription(
                fetter?.str("Detail")?.ifBlank { obj.str("Description") }.orEmpty(),
            ),
            constellationName = fetter?.str("ConstellationBefore")
                ?.ifBlank { fetter.str("ConstellationAfter") }.orEmpty(),
            affiliation = fetter?.str("Native").orEmpty(),
            cvChinese = TravelerIdResolver.sanitizeCvName(fetter?.str("CvChinese")),
            cvJapanese = TravelerIdResolver.sanitizeCvName(fetter?.str("CvJapanese")),
            birthdayMonth = fetter?.int("BirthMonth") ?: 0,
            birthdayDay = fetter?.int("BirthDay") ?: 0,
            baseProps = baseProps,
            promotes = promotes,
            talents = talents,
            constellations = constellations,
            ascensionMaterialIds = cultivationIds,
            linkDefinitions = linkDefinitions,
        )
    }

    private fun parseSkill(key: String, obj: JsonObject, type: Int): CharacterTalent {
        val proud = obj["Proud"] as? JsonObject
        val descriptions = (proud?.get("Descriptions") as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content }
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val levels = (proud?.get("Parameters") as? JsonArray)
            ?.mapNotNull { el ->
                val lvObj = el as? JsonObject ?: return@mapNotNull null
                val lv = lvObj.int("Level")
                if (lv <= 0) return@mapNotNull null
                val params = (lvObj["Parameters"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }
                    .orEmpty()
                TalentLevelData(
                    level = lv,
                    descriptions = descriptions,
                    params = params,
                )
            }
            ?.sortedBy { it.level }
            .orEmpty()

        return CharacterTalent(
            key = key,
            skillId = obj.int("Id"),
            type = type,
            name = obj.str("Name"),
            description = GenshinTextFormatter.cleanDescriptionKeepingLinks(obj.str("Description")),
            icon = obj.str("Icon"),
            levels = levels,
        )
    }

    internal fun parseWeaponSummary(obj: JsonObject): WikiWeapon? {
        val id = obj.int("Id")
        val name = obj.str("Name")
        if (id == 0 || name.isBlank()) return null
        val growCurves = obj["GrowCurves"] as? JsonArray
        val subCurve = growCurves?.getOrNull(1) as? JsonObject
        val subProp = subCurve?.let { mapFightProperty(it.int("Type")) } ?: "NONE"
        val icon = obj.str("Icon")
        return WikiWeapon(
            id = id,
            name = name,
            weaponType = parseWeaponType(obj.int("WeaponType", 1)),
            rarity = parseRarity(obj.int("RankLevel", 3)),
            specialProp = subProp,
            specialPropName = GenshinTextFormatter.fightPropDisplayName(subProp),
            icon = icon,
            route = icon.removePrefix("UI_EquipIcon_").ifBlank { name },
        )
    }

    internal fun parseWeaponDetail(
        obj: JsonObject,
        weaponPromotesById: Map<Int, List<PromoteTier>>,
    ): WikiWeaponDetail {
        val summary = parseWeaponSummary(obj)?.copy(hasDetailCached = true)
            ?: throw IOException("Snap.Metadata 武器数据缺少核心字段")
        val promoteId = obj.int("PromoteId")
        val baseProps = (obj["GrowCurves"] as? JsonArray)?.mapNotNull { el ->
            val gc = el as? JsonObject ?: return@mapNotNull null
            val propType = mapFightProperty(gc.int("Type")) ?: return@mapNotNull null
            val curveName = mapWeaponCurveName(gc.int("Value"))
            val initVal = gc.double("InitValue")
            UpgradeProp(propType = propType, initValue = initVal, curveType = curveName)
        }.orEmpty()

        val affixObj = obj["Affix"] as? JsonObject
        val affixName = affixObj?.str("Name").orEmpty()
        val refinements = (affixObj?.get("Descriptions") as? JsonArray)
            ?.mapNotNull { el ->
                val dObj = el as? JsonObject ?: return@mapNotNull null
                val lv = dObj.int("Level") + 1
                val desc = GenshinTextFormatter.cleanDescription(dObj.str("Description"))
                if (desc.isBlank()) null else WeaponRefinement(level = lv, description = desc)
            }
            ?.sortedBy { it.level }
            .orEmpty()

        val cultivationIds = (obj["CultivationItems"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
            .orEmpty()

        return WikiWeaponDetail(
            summary = summary,
            description = GenshinTextFormatter.cleanDescription(obj.str("Description")),
            affixName = affixName,
            refinements = refinements,
            baseProps = baseProps,
            promotes = weaponPromotesById[promoteId].orEmpty(),
            ascensionMaterialIds = cultivationIds,
        )
    }

    internal fun parseArtifactSummary(obj: JsonObject): WikiArtifact? {
        val setId = obj.int("SetId")
        val name = obj.str("Name")
        val icon = obj.str("Icon")
        if (setId == 0 || name.isBlank()) return null
        val descriptions = (obj["Descriptions"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content }
            .orEmpty()
        val twoPiece = GenshinTextFormatter.cleanDescription(descriptions.getOrNull(0).orEmpty())
        val fourPiece = GenshinTextFormatter.cleanDescription(descriptions.getOrNull(1).orEmpty())
        val maxRarity = if (setId >= 15000) Rarity.FIVE else Rarity.FOUR
        return WikiArtifact(
            id = setId,
            name = name,
            maxRarity = maxRarity,
            twoPieceBonus = twoPiece,
            fourPieceBonus = fourPiece,
            icon = icon,
            route = name,
            sortOrder = setId,
        )
    }

    internal fun parseArtifactDetail(
        setObj: JsonObject,
        allReliquaries: List<JsonObject>,
    ): WikiArtifactDetail {
        val summary = parseArtifactSummary(setObj)?.copy(hasDetailCached = true)
            ?: throw IOException("Snap.Metadata 圣遗物套装数据缺少核心字段")
        val matching = allReliquaries.filter { it.int("SetId") == summary.id }
        val pieces = listOf(
            1 to ("EQUIP_BRACER" to "生之花"),
            2 to ("EQUIP_NECKLACE" to "死之羽"),
            3 to ("EQUIP_SHOES" to "时之沙"),
            4 to ("EQUIP_RING" to "空之杯"),
            5 to ("EQUIP_DRESS" to "理之冠"),
        ).mapNotNull { (equipCode, slotMeta) ->
            val pObj = matching.firstOrNull { it.int("EquipType") == equipCode }
                ?: return@mapNotNull null
            ArtifactPiece(
                slotKey = slotMeta.first,
                slotName = slotMeta.second,
                name = pObj.str("Name"),
                description = GenshinTextFormatter.cleanDescription(pObj.str("Description")),
                icon = pObj.str("Icon"),
            )
        }
        return WikiArtifactDetail(summary = summary, pieces = pieces)
    }

    internal fun parsePromoteTable(arr: JsonArray, isWeapon: Boolean): Map<Int, List<PromoteTier>> {
        val caps = if (isWeapon) WEAPON_PROMOTE_CAPS else AVATAR_PROMOTE_CAPS
        val grouped = LinkedHashMap<Int, MutableList<PromoteTier>>()
        for (el in arr) {
            val obj = el as? JsonObject ?: continue
            val id = obj.int("Id")
            val level = obj.int("Level")
            val addProps = LinkedHashMap<String, Double>()
            (obj["AddProperties"] as? JsonArray)?.forEach { pEl ->
                val pObj = pEl as? JsonObject ?: return@forEach
                val propName = mapFightProperty(pObj.int("Type")) ?: return@forEach
                addProps[propName] = pObj.double("Value")
            }
            val unlockCap = caps.getOrElse(level) { 90 }
            grouped.getOrPut(id) { mutableListOf() } += PromoteTier(
                promoteLevel = level,
                unlockMaxLevel = unlockCap,
                addProps = addProps,
            )
        }
        grouped.values.forEach { list -> list.sortBy { it.promoteLevel } }
        return grouped
    }

    internal fun parseStatCurve(kind: String, arr: JsonArray): StatCurveTable {
        val curves = LinkedHashMap<Int, Map<String, Double>>()
        for (el in arr) {
            val obj = el as? JsonObject ?: continue
            val level = obj.int("Level")
            if (level <= 0) continue
            val map = LinkedHashMap<String, Double>()
            (obj["Curves"] as? JsonArray)?.forEach { cEl ->
                val cObj = cEl as? JsonObject ?: return@forEach
                val code = cObj.int("Type")
                val value = cObj.double("Value")
                val name = if (kind == "weapon") mapWeaponCurveName(code) else mapAvatarCurveName(code)
                map[name] = value
            }
            curves[level] = map
        }
        return StatCurveTable(kind = kind, levelCurves = curves)
    }

    // ======================== Cached Resource Loaders ========================

    private suspend fun loadMetaIndex(): Map<String, String> = cacheMutex.withLock {
        metaIndexCache?.let { return it }
        val obj = fetchJsonElement("Meta.json").jsonObject
        val parsed = obj.entries.associate { (k, v) -> k to ((v as? JsonPrimitive)?.content.orEmpty()) }
        metaIndexCache = parsed
        parsed
    }

    private suspend fun loadAvatarPromotes(): Map<Int, List<PromoteTier>> = cacheMutex.withLock {
        avatarPromotesById?.let { return it }
        val arr = fetchJsonElement("AvatarPromote.json").jsonArray
        val parsed = parsePromoteTable(arr, isWeapon = false)
        avatarPromotesById = parsed
        parsed
    }

    private suspend fun loadWeaponPromotes(): Map<Int, List<PromoteTier>> = cacheMutex.withLock {
        weaponPromotesById?.let { return it }
        val arr = fetchJsonElement("WeaponPromote.json").jsonArray
        val parsed = parsePromoteTable(arr, isWeapon = true)
        weaponPromotesById = parsed
        parsed
    }

    private suspend fun loadWeaponsRaw(): List<JsonObject> = cacheMutex.withLock {
        weaponsRawCache?.let { return it }
        val arr = fetchJsonElement("Weapon.json").jsonArray
        val parsed = arr.mapNotNull { it as? JsonObject }
        weaponsRawCache = parsed
        parsed
    }

    private suspend fun loadReliquarySetsRaw(): List<JsonObject> = cacheMutex.withLock {
        reliquarySetsRawCache?.let { return it }
        val arr = fetchJsonElement("ReliquarySet.json").jsonArray
        val parsed = arr.mapNotNull { it as? JsonObject }
        reliquarySetsRawCache = parsed
        parsed
    }

    private suspend fun loadReliquariesRaw(): List<JsonObject> = cacheMutex.withLock {
        reliquariesRawCache?.let { return it }
        val arr = fetchJsonElement("Reliquary.json").jsonArray
        val parsed = arr.mapNotNull { it as? JsonObject }
        reliquariesRawCache = parsed
        parsed
    }

    private suspend fun loadHyperLinks(): Map<Int, WikiLinkDefinition> = cacheMutex.withLock {
        hyperLinksById?.let { return it }
        val arr = fetchJsonElement("HyperLinkName.json").jsonArray
        val map = LinkedHashMap<Int, WikiLinkDefinition>()
        for (el in arr) {
            val obj = el as? JsonObject ?: continue
            val id = obj.int("Id")
            if (id <= 0) continue
            map[id] = WikiLinkDefinition(
                key = "N$id",
                name = GenshinTextFormatter.cleanDescription(obj.str("Name")),
                description = GenshinTextFormatter.cleanDescription(obj.str("Description")),
            )
        }
        hyperLinksById = map
        map
    }

    private suspend fun fetchJsonElement(relativePath: String): JsonElement = withContext(Dispatchers.IO) {
        var lastError: Throwable? = null
        val count = mirrorBaseUrls.size
        val start = preferredMirrorIndex.coerceIn(0, (count - 1).coerceAtLeast(0))
        for (offset in 0 until count) {
            val idx = (start + offset) % count
            val base = mirrorBaseUrls[idx]
            val url = "${base.trimEnd('/')}/${relativePath.trimStart('/')}"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "MyGenshin-Android/0.1 (SnapMetadata)")
                .header("Accept", "application/json")
                .build()
            try {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = IOException("HTTP ${resp.code} for $url")
                        return@use
                    }
                    val body = resp.body.string()
                    if (body.isBlank()) {
                        lastError = IOException("Empty response for $url")
                        return@use
                    }
                    preferredMirrorIndex = idx
                    return@withContext json.parseToJsonElement(body)
                }
            } catch (e: Throwable) {
                lastError = e
            }
        }
        throw lastError ?: IOException("Snap.Metadata 所有镜像源均不可达 ($relativePath)")
    }

    // ======================== Enum & Value Mappers ========================

    private fun detectSpecialProp(promotes: List<PromoteTier>): String {
        val last = promotes.lastOrNull() ?: return "NONE"
        return last.addProps.entries.firstOrNull { (k, v) ->
            k != "FIGHT_PROP_BASE_HP" &&
                k != "FIGHT_PROP_BASE_ATTACK" &&
                k != "FIGHT_PROP_BASE_DEFENSE" &&
                v > 0.0
        }?.key ?: "NONE"
    }

    private fun parseIsoTimestampSeconds(iso: String): Long {
        if (iso.isBlank()) return 0L
        return runCatching { OffsetDateTime.parse(iso).toEpochSecond() }.getOrDefault(0L)
    }

    private fun parseRarity(stars: Int): Rarity = when (stars) {
        5 -> Rarity.FIVE
        4 -> Rarity.FOUR
        3 -> Rarity.THREE
        2 -> Rarity.TWO
        else -> Rarity.ONE
    }

    private fun parseWeaponType(code: Int): WeaponType = when (code) {
        1 -> WeaponType.SWORD
        10 -> WeaponType.CATALYST
        11 -> WeaponType.CLAYMORE
        12 -> WeaponType.BOW
        13 -> WeaponType.POLEARM
        else -> WeaponType.SWORD
    }

    private fun parseVisionElement(vision: String): ElementType? = when (vision.trim()) {
        "火", "Pyro" -> ElementType.PYRO
        "水", "Hydro" -> ElementType.HYDRO
        "风", "Anemo" -> ElementType.ANEMO
        "雷", "Electro" -> ElementType.ELECTRO
        "草", "Dendro" -> ElementType.DENDRO
        "冰", "Cryo" -> ElementType.CRYO
        "岩", "Geo" -> ElementType.GEO
        else -> null
    }

    private fun mapAssociation(code: Int, nativeFallback: String): Pair<String, String> = when (code) {
        1 -> "MONDSTADT" to "蒙德"
        2 -> "LIYUE" to "璃月"
        3 -> "MAINACTOR" to "异乡"
        4 -> "FATUI" to "愚人众"
        5 -> "INAZUMA" to "稻妻"
        6 -> "RANGER" to "异界"
        7 -> "SUMERU" to "须弥"
        8 -> "FONTAINE" to "枫丹"
        9 -> "NATLAN" to "纳塔"
        12 -> "NODKRAI" to "挪德卡莱"
        15 -> "SNEZHNAYA" to "至冬"
        else -> "UNKNOWN" to nativeFallback.ifBlank { "提瓦特" }
    }

    private fun mapFightProperty(code: Int): String? = when (code) {
        1 -> "FIGHT_PROP_BASE_HP"
        2 -> "FIGHT_PROP_HP"
        3 -> "FIGHT_PROP_HP_PERCENT"
        4 -> "FIGHT_PROP_BASE_ATTACK"
        5 -> "FIGHT_PROP_ATTACK"
        6 -> "FIGHT_PROP_ATTACK_PERCENT"
        7 -> "FIGHT_PROP_BASE_DEFENSE"
        8 -> "FIGHT_PROP_DEFENSE"
        9 -> "FIGHT_PROP_DEFENSE_PERCENT"
        20 -> "FIGHT_PROP_CRITICAL"
        22 -> "FIGHT_PROP_CRITICAL_HURT"
        23 -> "FIGHT_PROP_CHARGE_EFFICIENCY"
        26 -> "FIGHT_PROP_HEAL_ADD"
        28 -> "FIGHT_PROP_ELEMENT_MASTERY"
        30 -> "FIGHT_PROP_PHYSICAL_ADD_HURT"
        40 -> "FIGHT_PROP_FIRE_ADD_HURT"
        41 -> "FIGHT_PROP_ELEC_ADD_HURT"
        42 -> "FIGHT_PROP_WATER_ADD_HURT"
        43 -> "FIGHT_PROP_GRASS_ADD_HURT"
        44 -> "FIGHT_PROP_WIND_ADD_HURT"
        45 -> "FIGHT_PROP_ROCK_ADD_HURT"
        46 -> "FIGHT_PROP_ICE_ADD_HURT"
        else -> null
    }

    private fun mapAvatarCurveName(code: Int): String = when (code) {
        21 -> "GROW_CURVE_HP_S5"
        22 -> "GROW_CURVE_HP_S4"
        31 -> "GROW_CURVE_ATTACK_S5"
        32 -> "GROW_CURVE_ATTACK_S4"
        else -> "SNAP_AVATAR_CURVE_$code"
    }

    private fun mapWeaponCurveName(code: Int): String = when (code) {
        1101 -> "GROW_CURVE_ATTACK_101"
        1102 -> "GROW_CURVE_ATTACK_102"
        1103 -> "GROW_CURVE_ATTACK_103"
        1104 -> "GROW_CURVE_ATTACK_104"
        1105 -> "GROW_CURVE_ATTACK_105"
        1201 -> "GROW_CURVE_ATTACK_201"
        1202 -> "GROW_CURVE_ATTACK_202"
        1203 -> "GROW_CURVE_ATTACK_203"
        1204 -> "GROW_CURVE_ATTACK_204"
        1205 -> "GROW_CURVE_ATTACK_205"
        1301 -> "GROW_CURVE_ATTACK_301"
        1302 -> "GROW_CURVE_ATTACK_302"
        1303 -> "GROW_CURVE_ATTACK_303"
        1304 -> "GROW_CURVE_ATTACK_304"
        1305 -> "GROW_CURVE_ATTACK_305"
        2101 -> "GROW_CURVE_CRITICAL_101"
        2201 -> "GROW_CURVE_CRITICAL_201"
        2301 -> "GROW_CURVE_CRITICAL_301"
        else -> "SNAP_WEAPON_CURVE_$code"
    }

    private fun extractProudParamsMap(skillDepot: JsonObject?): Map<Int, List<Double>> {
        if (skillDepot == null) return emptyMap()
        val map = LinkedHashMap<Int, List<Double>>()
        fun collectFromObj(obj: JsonObject?) {
            val proud = obj?.get("Proud") as? JsonObject ?: return
            (proud["Parameters"] as? JsonArray)?.forEach { el ->
                val lvObj = el as? JsonObject ?: return@forEach
                val id = lvObj.int("Id")
                val params = (lvObj["Parameters"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }
                    .orEmpty()
                if (id > 0 && params.isNotEmpty()) {
                    map[id] = params
                }
            }
        }
        (skillDepot["Inherents"] as? JsonArray)?.forEach { collectFromObj(it as? JsonObject) }
        (skillDepot["Skills"] as? JsonArray)?.forEach { collectFromObj(it as? JsonObject) }
        collectFromObj(skillDepot["EnergySkill"] as? JsonObject)
        return map
    }

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.content.orEmpty()

    private fun JsonObject.int(key: String, default: Int = 0): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: default

    private fun JsonObject.double(key: String, default: Double = 0.0): Double =
        (this[key] as? JsonPrimitive)?.doubleOrNull ?: default

    companion object {
        private val AVATAR_PROMOTE_CAPS = intArrayOf(20, 40, 50, 60, 70, 80, 90)
        private val WEAPON_PROMOTE_CAPS = intArrayOf(20, 40, 50, 60, 70, 80, 90)
        private val LINK_KEY_REGEX = Regex("""\{LINK#([A-Za-z0-9_]+)\}""")
        private val HYPERLINK_PARAM_REGEX = Regex("""\{PARAM#P(\d+)\|(\d+)S(\d+)(?::([A-Za-z0-9]+))?\}""")

        /**
         * Resolves Snap/Yatta HyperLink parameter templates like `{PARAM#P1402201|3S1:I}` or
         * `{PARAM#P1132101|5S100}` against a character's ProudSkill parameter map.
         */
        fun resolveParamPlaceholders(
            text: String,
            proudParamsById: Map<Int, List<Double>>,
        ): String {
            if (text.isBlank() || !text.contains("{PARAM#") || proudParamsById.isEmpty()) return text
            return HYPERLINK_PARAM_REGEX.replace(text) { m ->
                val proudId = m.groupValues[1].toIntOrNull() ?: return@replace m.value
                val paramIndex = (m.groupValues[2].toIntOrNull() ?: return@replace m.value) - 1
                val scale = m.groupValues[3].toDoubleOrNull() ?: 1.0
                val fmt = m.groupValues[4].uppercase()
                val rawVal = proudParamsById[proudId]?.getOrNull(paramIndex) ?: return@replace m.value
                val scaled = rawVal * scale
                when (fmt) {
                    "I" -> kotlin.math.round(scaled).toLong().toString()
                    "F1" -> String.format(java.util.Locale.US, "%.1f", scaled)
                    "F2" -> String.format(java.util.Locale.US, "%.2f", scaled)
                    "P" -> "${kotlin.math.round(scaled * 100.0).toLong()}%"
                    "F1P" -> String.format(java.util.Locale.US, "%.1f%%", scaled * 100.0)
                    else -> {
                        val rounded = kotlin.math.round(scaled)
                        if (kotlin.math.abs(scaled - rounded) < 1e-6) {
                            rounded.toLong().toString()
                        } else {
                            String.format(java.util.Locale.US, "%.2f", scaled).trimEnd('0').trimEnd('.')
                        }
                    }
                }
            }
        }

        internal fun extractReferencedAvatarIds(text: String): Set<Int> {
            if (!text.contains("{PARAM#")) return emptySet()
            val out = LinkedHashSet<Int>()
            for (m in HYPERLINK_PARAM_REGEX.findAll(text)) {
                val proudId = m.groupValues[1].toIntOrNull() ?: continue
                val avatarShort = proudId / 10_000
                if (avatarShort in 1..9999) {
                    out += 10_000_000 + avatarShort
                }
            }
            return out
        }

        private fun defaultSnapOkHttpClient(): OkHttpClient = NetworkClients.snapMetadata

        val DEFAULT_MIRROR_BASES: List<String> = listOf(
            "https://cdn.jsdelivr.net/gh/wangdage12/Snap.Metadata@main/Genshin/CHS",
            "https://ghfast.top/https://raw.githubusercontent.com/wangdage12/Snap.Metadata/main/Genshin/CHS",
            "https://raw.githubusercontent.com/wangdage12/Snap.Metadata/main/Genshin/CHS",
        )
    }
}
