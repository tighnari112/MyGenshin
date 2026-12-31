package com.mygenshin.app.data

import com.mygenshin.core.database.AppPreferencesStore
import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.database.entity.StatCurveEntity
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.model.DailyDomain
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.GameEvent
import com.mygenshin.core.model.StatCurveTable
import com.mygenshin.core.model.TravelerIdResolver
import com.mygenshin.core.model.WikiArtifact
import com.mygenshin.core.model.WikiArtifactDetail
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiCharacterDetail
import com.mygenshin.core.model.WikiMaterial
import com.mygenshin.core.model.WikiMechanicIndex
import com.mygenshin.core.model.WikiMechanicMatch
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.model.WikiSyncStatus
import com.mygenshin.core.model.WikiWeapon
import com.mygenshin.core.model.WikiWeaponDetail
import com.mygenshin.core.model.suspendRunCatching
import com.mygenshin.core.network.SnapMetadataApiClient
import com.mygenshin.core.network.YattaApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class OfflineFirstWikiRepository(
    private val wikiDao: WikiDao,
    private val apiClient: YattaApiClient,
    private val prefsStore: AppPreferencesStore,
    private val snapClient: SnapMetadataApiClient = SnapMetadataApiClient(),
    private val json: Json = YattaApiClient.defaultJson(),
) : WikiRepository {

    private data class EventsCache(
        val events: List<GameEvent> = emptyList(),
        val fetchedAtMillis: Long = 0L,
    )

    private val syncMutex = Mutex()
    private val _syncStatus = MutableStateFlow<WikiSyncStatus>(WikiSyncStatus.Idle)
    override val syncStatus: StateFlow<WikiSyncStatus> = _syncStatus.asStateFlow()
    @Volatile
    private var eventsCache: EventsCache = EventsCache()

    override fun observeCharacters(): Flow<List<WikiCharacter>> =
        wikiDao.observeCharacterSummaries().map { list -> list.map { it.toDomain() } }

    override fun observeWeapons(): Flow<List<WikiWeapon>> =
        wikiDao.observeWeaponSummaries().map { list -> list.map { it.toDomain() } }

    override fun observeArtifacts(): Flow<List<WikiArtifact>> =
        wikiDao.observeArtifactSummaries().map { list -> list.map { it.toDomain() } }

    override fun observeMaterials(): Flow<List<WikiMaterial>> =
        wikiDao.observeMaterials().map { list -> list.map { it.toDomain() } }

    override fun observeDailyDomains(day: DayOfWeekKey): Flow<List<DailyDomain>> =
        wikiDao.observeDailyDomains(day.apiKey).map { list -> list.map { it.toDomain() } }

    override fun observeAllDailyDomains(): Flow<List<DailyDomain>> =
        wikiDao.observeAllDailyDomains().map { list -> list.map { it.toDomain() } }

    override fun observeLastSyncTimeMillis(): Flow<Long> = prefsStore.lastWikiSyncMillis

    override suspend fun searchCachedMechanics(query: String, limit: Int): List<WikiMechanicMatch> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return withContext(Dispatchers.Default) {
            val charDetails = wikiDao.getCachedCharacterDetails().mapNotNull { row ->
                runCatching { json.decodeFromString<WikiCharacterDetail>(row.detailJson) }.getOrNull()
            }
            val weaponDetails = wikiDao.getCachedWeaponDetails().mapNotNull { row ->
                runCatching { json.decodeFromString<WikiWeaponDetail>(row.detailJson) }.getOrNull()
            }
            val artifacts = wikiDao.observeArtifactSummaries().first().map { it.toDomain() }
            WikiMechanicIndex.searchMechanics(
                query = trimmed,
                characterDetails = charDetails,
                weaponDetails = weaponDetails,
                artifacts = artifacts,
                limit = limit,
            )
        }
    }

    override suspend fun syncMetadataIfEmpty(): Result<Unit> {
        if (wikiDao.countCharacters() > 0) {
            return Result.success(Unit)
        }
        return forceSyncMetadata()
    }

    override suspend fun forceSyncMetadata(): Result<Unit> = withContext(Dispatchers.Default) {
        syncMutex.withLock {
            _syncStatus.value = WikiSyncStatus.Syncing("正在同步原神中文图鉴（Yatta + Snap.Metadata 双源融合）…")
            suspendRunCatching {
            snapClient.clearSessionCaches()
            coroutineScope {
                val charsDeferred = async { runCatching { apiClient.fetchCharacters() }.getOrNull() }
                val weaponsDeferred = async { runCatching { apiClient.fetchWeapons() }.getOrNull() }
                val artifactsDeferred = async { runCatching { apiClient.fetchArtifacts() }.getOrNull() }
                val materialsDeferred = async { runCatching { apiClient.fetchMaterials() }.getOrDefault(emptyList()) }
                val domainsDeferred = async { runCatching { apiClient.fetchDailyDomains() }.getOrDefault(emptyList()) }
                val avatarCurveDeferred = async {
                    runCatching { apiClient.fetchStatCurve("avatar") }
                        .recoverCatching { snapClient.fetchStatCurve("avatar") }
                        .getOrThrow()
                }
                val weaponCurveDeferred = async {
                    runCatching { apiClient.fetchStatCurve("weapon") }
                        .recoverCatching { snapClient.fetchStatCurve("weapon") }
                        .getOrThrow()
                }

                // Supplemental Snap.Metadata catalog (parallel, non-fatal if GitHub/mirror temporarily throttled)
                val snapMetaAvatarIdsDeferred = async {
                    runCatching { snapClient.fetchMetaAvatarIds() }.getOrDefault(emptySet())
                }
                val snapWeaponsDeferred = async {
                    runCatching { snapClient.fetchWeapons() }.getOrDefault(emptyList())
                }
                val snapArtifactsDeferred = async {
                    runCatching { snapClient.fetchArtifacts() }.getOrDefault(emptyList())
                }

                val yattaChars = charsDeferred.await().orEmpty()
                val yattaWeapons = weaponsDeferred.await().orEmpty()
                val yattaArtifacts = artifactsDeferred.await().orEmpty()
                val materials = materialsDeferred.await()
                val domains = domainsDeferred.await()
                val avatarCurve = avatarCurveDeferred.await()
                val weaponCurve = weaponCurveDeferred.await()

                val snapMetaAvatarIds = snapMetaAvatarIdsDeferred.await()
                val snapWeapons = snapWeaponsDeferred.await()
                val snapArtifacts = snapArtifactsDeferred.await()

                if (yattaChars.isEmpty() && snapMetaAvatarIds.isEmpty()) {
                    throw IllegalStateException("图鉴主源与 Snap.Metadata 镜像均暂时不可达，请检查网络")
                }

                val supplementalCharDetails = LinkedHashMap<String, String>()

                // Merge supplemental Snap.Metadata characters that Yatta hasn't indexed yet
                val yattaCharNumericIds = yattaChars.mapNotNull { TravelerIdResolver.numericCharacterId(it.id)?.toString() }.toSet()
                val missingSnapAvatarIds = snapMetaAvatarIds
                    .filter { it !in yattaCharNumericIds && !TravelerIdResolver.isTravelerId(it) }
                    .sortedDescending()
                    .take(64)
                val supplementalChars = mutableListOf<WikiCharacter>()
                for (missingId in missingSnapAvatarIds) {
                    runCatching { snapClient.fetchCharacterDetail(missingId) }
                        .onSuccess { detail ->
                            supplementalChars += detail.summary
                            supplementalCharDetails[detail.summary.id] = json.encodeToString(detail)
                        }
                }
                val mergedCharacters = (yattaChars + supplementalChars)
                    .distinctBy { it.id }
                    .sortedWith(
                        compareByDescending<WikiCharacter> { it.rarity.stars }
                            .thenByDescending { it.releaseTimestamp }
                            .thenBy { it.name },
                    )

                // Merge weapons (Yatta primary + Snap.Metadata backfill for newer weapons)
                val mergedWeaponsById = LinkedHashMap<Int, WikiWeapon>()
                yattaWeapons.forEach { mergedWeaponsById[it.id] = it }
                snapWeapons.forEach { snapW ->
                    mergedWeaponsById.putIfAbsent(snapW.id, snapW)
                }
                val mergedWeapons = mergedWeaponsById.values.sortedWith(
                    compareByDescending<WikiWeapon> { it.rarity.stars }
                        .thenBy { it.name },
                )

                // Merge artifacts (Yatta primary + Snap.Metadata backfill & missing bonus descriptions)
                val mergedArtifactsById = LinkedHashMap<Int, WikiArtifact>()
                yattaArtifacts.forEach { mergedArtifactsById[it.id] = it }
                snapArtifacts.forEach { snapA ->
                    val existing = mergedArtifactsById[snapA.id]
                    if (existing == null) {
                        mergedArtifactsById[snapA.id] = snapA
                    } else if (existing.twoPieceBonus.isBlank() && snapA.twoPieceBonus.isNotBlank()) {
                        mergedArtifactsById[snapA.id] = existing.copy(
                            twoPieceBonus = snapA.twoPieceBonus,
                            fourPieceBonus = existing.fourPieceBonus.ifBlank { snapA.fourPieceBonus },
                        )
                    }
                }
                val mergedArtifacts = mergedArtifactsById.values.sortedWith(
                    compareByDescending<WikiArtifact> { it.maxRarity.stars }
                        .thenByDescending { it.sortOrder }
                        .thenBy { it.name },
                )

                // Single atomic Room transaction: preserves concurrent detailJson fetches & swaps daily domains atomically
                wikiDao.syncMetadataAtomically(
                    characters = mergedCharacters.map { it.toEntity(supplementalCharDetails[it.id]) },
                    weapons = mergedWeapons.map { it.toEntity(null) },
                    artifacts = mergedArtifacts.map { it.toEntity(null) },
                    materials = materials.map { it.toEntity() },
                    dailyDomains = domains.map { it.toEntity() },
                    statCurves = listOf(
                        StatCurveEntity("avatar", json.encodeToString(avatarCurve)),
                        StatCurveEntity("weapon", json.encodeToString(weaponCurve)),
                    ),
                )

                val now = System.currentTimeMillis()
                prefsStore.saveLastWikiSyncMillis(now)
                _syncStatus.value = WikiSyncStatus.Success(now)
            }
        }.onFailure { err ->
            _syncStatus.value = WikiSyncStatus.Error(err.message ?: "同步图鉴失败，请检查网络")
        }
        }
    }

    override suspend fun getCharacterDetail(id: String, forceRefresh: Boolean): Result<WikiCharacterDetail> {
        val resolvedId = TravelerIdResolver.resolveWikiCharacterId(id)
        val localEntity = wikiDao.getCharacter(resolvedId)
        if (!forceRefresh) {
            val cached = localEntity?.detailJson
            if (!cached.isNullOrBlank()) {
                runCatching { json.decodeFromString<WikiCharacterDetail>(cached) }
                    .onSuccess { detail ->
                        val incomplete = detail.talents.isEmpty() ||
                            detail.constellations.isEmpty() ||
                            detail.baseProps.isEmpty()
                        if (!TravelerIdResolver.isStaleOrBrokenDetail(detail) && !incomplete) {
                            val healed = healCharacterDetailIfNeeded(resolvedId, detail)
                            if (healed != detail) {
                                wikiDao.updateCharacterDetail(resolvedId, json.encodeToString(healed))
                            }
                            return Result.success(healed)
                        }
                    }
            }
        }
        return runCatching {
            val yattaDetail = runCatching { apiClient.fetchCharacterDetail(resolvedId) }.getOrNull()
            val needsSnapSupplement = yattaDetail == null ||
                yattaDetail.talents.isEmpty() ||
                yattaDetail.constellations.isEmpty() ||
                yattaDetail.baseProps.isEmpty() ||
                yattaDetail.promotes.isEmpty()

            val merged = if (needsSnapSupplement && !TravelerIdResolver.isTravelerId(resolvedId)) {
                val snapDetail = runCatching { snapClient.fetchCharacterDetail(resolvedId) }.getOrNull()
                when {
                    yattaDetail != null && snapDetail != null -> mergeCharacterDetails(yattaDetail, snapDetail)
                    snapDetail != null -> snapDetail
                    yattaDetail != null -> yattaDetail
                    else -> throw IllegalStateException("Yatta 与 Snap.Metadata 均未查到角色 #$resolvedId")
                }
            } else {
                yattaDetail ?: snapClient.fetchCharacterDetail(resolvedId)
            }
            val finalDetail = healCharacterDetailIfNeeded(resolvedId, merged)
            wikiDao.updateCharacterDetail(resolvedId, json.encodeToString(finalDetail))
            finalDetail
        }.recoverCatching { err ->
            val summary = localEntity?.toDomain()
            if (summary != null) {
                WikiCharacterDetail(
                    summary = summary,
                    detail = "该角色的详细天赋与突破数据尚未发布，当前展示基础图鉴档案。",
                )
            } else {
                throw err
            }
        }
    }

    private suspend fun healCharacterDetailIfNeeded(
        resolvedId: String,
        detail: WikiCharacterDetail,
    ): WikiCharacterDetail {
        val cleanedTalents = detail.talents.filterNot {
            it.name.isBlank() && it.description.isBlank() && it.levels.isEmpty()
        }
        val mergedLinks = LinkedHashMap(detail.linkDefinitions)
        // Cross-enrich any `{LINK#N...}` keys present in talent/constellation descriptions that Yatta omitted
        val missingNumericLinkIds = buildSet {
            val texts = cleanedTalents.map { it.description } + detail.constellations.map { it.description }
            for (t in texts) {
                for (m in LINK_TAG_REGEX.findAll(t)) {
                    val key = m.groupValues[1]
                    if (key.startsWith("N") && !mergedLinks.containsKey(key)) {
                        key.drop(1).toIntOrNull()?.let { add(it) }
                    }
                }
            }
        }
        if (missingNumericLinkIds.isNotEmpty()) {
            val globalLinks = runCatching { snapClient.fetchHyperLinks() }
                .getOrDefault(emptyList())
                .associateBy { it.key }
            for (id in missingNumericLinkIds) {
                val key = "N$id"
                globalLinks[key]?.let { mergedLinks[key] = it }
            }
        }
        val hasRawParam = mergedLinks.values.any { it.description.contains("{PARAM#") }
        val resolvedLinks = if (hasRawParam) {
            val resolvedMap = LinkedHashMap<String, com.mygenshin.core.model.WikiLinkDefinition>(mergedLinks.size)
            for ((k, def) in mergedLinks) {
                resolvedMap[k] = if (def.description.contains("{PARAM#")) {
                    runCatching { snapClient.resolveHyperLink(def) }.getOrDefault(def)
                } else {
                    def
                }
            }
            resolvedMap
        } else {
            mergedLinks
        }
        return if (cleanedTalents.size != detail.talents.size || resolvedLinks != detail.linkDefinitions) {
            detail.copy(talents = cleanedTalents, linkDefinitions = resolvedLinks)
        } else {
            detail
        }
    }

    override suspend fun getWeaponDetail(id: Int, forceRefresh: Boolean): Result<WikiWeaponDetail> {
        val localEntity = wikiDao.getWeapon(id)
        val expectedType = localEntity?.toDomain()?.weaponType
        if (!forceRefresh) {
            val cached = localEntity?.detailJson
            if (!cached.isNullOrBlank()) {
                runCatching { json.decodeFromString<WikiWeaponDetail>(cached) }
                    .onSuccess { detail ->
                        val incomplete = detail.baseProps.isEmpty() ||
                            (detail.summary.rarity.stars >= 3 && detail.refinements.isEmpty())
                        if (!incomplete) {
                            // Auto-heal stale cached weapon details that previously misparsed Chinese type strings as SWORD
                            if (expectedType != null && detail.summary.weaponType != expectedType) {
                                val healed = detail.copy(summary = detail.summary.copy(weaponType = expectedType))
                                wikiDao.updateWeaponDetail(id, json.encodeToString(healed))
                                return Result.success(healed)
                            }
                            return Result.success(detail)
                        }
                    }
            }
        }
        return runCatching {
            val yattaDetail = runCatching { apiClient.fetchWeaponDetail(id) }.getOrNull()
            val needsSnap = yattaDetail == null ||
                yattaDetail.baseProps.isEmpty() ||
                yattaDetail.promotes.isEmpty() ||
                (yattaDetail.summary.rarity.stars >= 3 && yattaDetail.refinements.isEmpty())
            val finalDetail = if (needsSnap) {
                val snapDetail = runCatching { snapClient.fetchWeaponDetail(id) }.getOrNull()
                when {
                    yattaDetail != null && snapDetail != null -> yattaDetail.copy(
                        description = yattaDetail.description.ifBlank { snapDetail.description },
                        affixName = yattaDetail.affixName.ifBlank { snapDetail.affixName },
                        refinements = yattaDetail.refinements.ifEmpty { snapDetail.refinements },
                        baseProps = yattaDetail.baseProps.ifEmpty { snapDetail.baseProps },
                        promotes = yattaDetail.promotes.ifEmpty { snapDetail.promotes },
                        ascensionMaterialIds = yattaDetail.ascensionMaterialIds.ifEmpty { snapDetail.ascensionMaterialIds },
                    )
                    snapDetail != null -> snapDetail
                    yattaDetail != null -> yattaDetail
                    else -> throw IllegalStateException("Yatta 与 Snap.Metadata 均未查到武器 #$id")
                }
            } else {
                yattaDetail
            }
            wikiDao.updateWeaponDetail(id, json.encodeToString(finalDetail))
            finalDetail
        }.recoverCatching { err ->
            val summary = localEntity?.toDomain()
            if (summary != null) {
                WikiWeaponDetail(
                    summary = summary,
                    description = "该武器的详细精炼与突破数据尚未发布，当前展示基础图鉴档案。",
                )
            } else {
                throw err
            }
        }
    }

    override suspend fun getArtifactDetail(id: Int, forceRefresh: Boolean): Result<WikiArtifactDetail> {
        if (!forceRefresh) {
            val cached = wikiDao.getArtifact(id)?.detailJson
            if (!cached.isNullOrBlank()) {
                runCatching { json.decodeFromString<WikiArtifactDetail>(cached) }
                    .onSuccess { if (it.pieces.isNotEmpty()) return Result.success(it) }
            }
        }
        return runCatching {
            val yattaDetail = runCatching { apiClient.fetchArtifactDetail(id) }.getOrNull()
            val finalDetail = if (yattaDetail == null || yattaDetail.pieces.isEmpty()) {
                runCatching { snapClient.fetchArtifactDetail(id) }.getOrNull()
                    ?: yattaDetail
                    ?: throw IllegalStateException("未查到圣遗物套装 #$id")
            } else {
                yattaDetail
            }
            wikiDao.updateArtifactDetail(id, json.encodeToString(finalDetail))
            finalDetail
        }
    }

    private fun mergeCharacterDetails(
        primary: WikiCharacterDetail,
        supplement: WikiCharacterDetail,
    ): WikiCharacterDetail = primary.copy(
        summary = primary.summary.copy(
            element = primary.summary.element ?: supplement.summary.element,
            region = primary.summary.region.ifBlank { supplement.summary.region },
            regionDisplayName = primary.summary.regionDisplayName.ifBlank { supplement.summary.regionDisplayName },
            specialProp = if (primary.summary.specialProp == "NONE" || primary.summary.specialProp.isBlank()) {
                supplement.summary.specialProp
            } else {
                primary.summary.specialProp
            },
            specialPropName = if (primary.summary.specialPropName == "无副属性" || primary.summary.specialPropName.isBlank()) {
                supplement.summary.specialPropName
            } else {
                primary.summary.specialPropName
            },
            hasDetailCached = true,
        ),
        title = primary.title.ifBlank { supplement.title },
        detail = primary.detail.ifBlank { supplement.detail },
        constellationName = primary.constellationName.ifBlank { supplement.constellationName },
        affiliation = primary.affiliation.ifBlank { supplement.affiliation },
        cvChinese = primary.cvChinese.ifBlank { supplement.cvChinese },
        cvJapanese = primary.cvJapanese.ifBlank { supplement.cvJapanese },
        birthdayMonth = if (primary.birthdayMonth > 0) primary.birthdayMonth else supplement.birthdayMonth,
        birthdayDay = if (primary.birthdayDay > 0) primary.birthdayDay else supplement.birthdayDay,
        baseProps = primary.baseProps.ifEmpty { supplement.baseProps },
        promotes = primary.promotes.ifEmpty { supplement.promotes },
        talents = primary.talents.ifEmpty { supplement.talents },
        constellations = primary.constellations.ifEmpty { supplement.constellations },
        ascensionMaterialIds = primary.ascensionMaterialIds.ifEmpty { supplement.ascensionMaterialIds },
        linkDefinitions = supplement.linkDefinitions + primary.linkDefinitions,
    )

    override suspend fun getStatCurves(kind: String): StatCurveTable? {
        val cached = wikiDao.getStatCurve(kind)?.curveJson
        if (!cached.isNullOrBlank()) {
            runCatching { json.decodeFromString<StatCurveTable>(cached) }
                .onSuccess { return it }
        }
        return runCatching {
            val fresh = apiClient.fetchStatCurve(kind)
            wikiDao.upsertStatCurves(listOf(StatCurveEntity(kind, json.encodeToString(fresh))))
            fresh
        }.getOrNull()
    }

    override suspend fun getMaterialsByIds(ids: Collection<Int>): Map<Int, WikiMaterial> {
        if (ids.isEmpty()) return emptyMap()
        return wikiDao.getMaterialsByIds(ids.distinct()).associate { it.id to it.toDomain() }
    }

    override suspend fun fetchGameEvents(forceRefresh: Boolean): Result<List<GameEvent>> {
        val snap = eventsCache
        val now = System.currentTimeMillis()
        if (!forceRefresh && snap.events.isNotEmpty() && now - snap.fetchedAtMillis < 15 * 60 * 1000L) {
            return Result.success(snap.events)
        }
        return suspendRunCatching {
            val fresh = apiClient.fetchGameEvents()
            eventsCache = EventsCache(events = fresh, fetchedAtMillis = System.currentTimeMillis())
            fresh
        }.recoverCatching { err ->
            if (err is kotlinx.coroutines.CancellationException) throw err
            val latest = eventsCache.events
            if (latest.isNotEmpty()) latest else throw err
        }
    }

    companion object {
        private val LINK_TAG_REGEX = Regex("""\{LINK#([A-Za-z0-9_]+)\}""")
    }
}
