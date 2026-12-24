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
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.model.WikiSyncStatus
import com.mygenshin.core.model.WikiWeapon
import com.mygenshin.core.model.WikiWeaponDetail
import com.mygenshin.core.network.YattaApiClient
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class OfflineFirstWikiRepository(
    private val wikiDao: WikiDao,
    private val apiClient: YattaApiClient,
    private val prefsStore: AppPreferencesStore,
    private val json: Json = YattaApiClient.defaultJson(),
) : WikiRepository {

    private val syncMutex = Mutex()
    private val _syncStatus = MutableStateFlow<WikiSyncStatus>(WikiSyncStatus.Idle)
    override val syncStatus: StateFlow<WikiSyncStatus> = _syncStatus.asStateFlow()
    private var cachedEvents: List<GameEvent> = emptyList()
    private var eventsFetchedAtMillis: Long = 0L

    override fun observeCharacters(): Flow<List<WikiCharacter>> =
        wikiDao.observeCharacters().map { list -> list.map { it.toDomain() } }

    override fun observeWeapons(): Flow<List<WikiWeapon>> =
        wikiDao.observeWeapons().map { list -> list.map { it.toDomain() } }

    override fun observeArtifacts(): Flow<List<WikiArtifact>> =
        wikiDao.observeArtifacts().map { list -> list.map { it.toDomain() } }

    override fun observeMaterials(): Flow<List<WikiMaterial>> =
        wikiDao.observeMaterials().map { list -> list.map { it.toDomain() } }

    override fun observeDailyDomains(day: DayOfWeekKey): Flow<List<DailyDomain>> =
        wikiDao.observeDailyDomains(day.apiKey).map { list -> list.map { it.toDomain() } }

    override fun observeAllDailyDomains(): Flow<List<DailyDomain>> =
        wikiDao.observeAllDailyDomains().map { list -> list.map { it.toDomain() } }

    override fun observeLastSyncTimeMillis(): Flow<Long> = prefsStore.lastWikiSyncMillis

    override suspend fun syncMetadataIfEmpty(): Result<Unit> {
        if (wikiDao.countCharacters() > 0) {
            return Result.success(Unit)
        }
        return forceSyncMetadata()
    }

    override suspend fun forceSyncMetadata(): Result<Unit> = syncMutex.withLock {
        _syncStatus.value = WikiSyncStatus.Syncing("正在同步原神中文图鉴元数据…")
        return runCatching {
            coroutineScope {
                val charsDeferred = async { apiClient.fetchCharacters() }
                val weaponsDeferred = async { apiClient.fetchWeapons() }
                val artifactsDeferred = async { apiClient.fetchArtifacts() }
                val materialsDeferred = async { apiClient.fetchMaterials() }
                val domainsDeferred = async { apiClient.fetchDailyDomains() }
                val avatarCurveDeferred = async { apiClient.fetchStatCurve("avatar") }
                val weaponCurveDeferred = async { apiClient.fetchStatCurve("weapon") }

                val characters = charsDeferred.await()
                val weapons = weaponsDeferred.await()
                val artifacts = artifactsDeferred.await()
                val materials = materialsDeferred.await()
                val domains = domainsDeferred.await()
                val avatarCurve = avatarCurveDeferred.await()
                val weaponCurve = weaponCurveDeferred.await()

                val cachedCharDetails = wikiDao.getCachedCharacterDetails().associate { it.id to it.detailJson }
                val cachedWeaponDetails = wikiDao.getCachedWeaponDetails().associate { it.id to it.detailJson }
                val cachedArtifactDetails = wikiDao.getCachedArtifactDetails().associate { it.id to it.detailJson }

                wikiDao.upsertCharacters(characters.map { it.toEntity(cachedCharDetails[it.id]) })
                wikiDao.upsertWeapons(weapons.map { it.toEntity(cachedWeaponDetails[it.id]) })
                wikiDao.upsertArtifacts(artifacts.map { it.toEntity(cachedArtifactDetails[it.id]) })
                wikiDao.upsertMaterials(materials.map { it.toEntity() })
                wikiDao.clearDailyDomains()
                wikiDao.upsertDailyDomains(domains.map { it.toEntity() })
                wikiDao.upsertStatCurves(
                    listOf(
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

    override suspend fun getCharacterDetail(id: String, forceRefresh: Boolean): Result<WikiCharacterDetail> {
        val resolvedId = TravelerIdResolver.resolveWikiCharacterId(id)
        val localEntity = wikiDao.getCharacter(resolvedId)
        if (!forceRefresh) {
            val cached = localEntity?.detailJson
            if (!cached.isNullOrBlank()) {
                runCatching { json.decodeFromString<WikiCharacterDetail>(cached) }
                    .onSuccess { detail ->
                        if (!TravelerIdResolver.isStaleOrBrokenDetail(detail)) {
                            return Result.success(detail)
                        }
                    }
            }
        }
        return runCatching {
            val detail = apiClient.fetchCharacterDetail(resolvedId)
            wikiDao.updateCharacterDetail(resolvedId, json.encodeToString(detail))
            detail
        }.recoverCatching { err ->
            val summary = localEntity?.toDomain()
            if (summary != null && err.message?.contains("HTTP 404") == true) {
                WikiCharacterDetail(
                    summary = summary,
                    detail = "该角色的详细天赋与突破数据尚未发布，当前展示基础图鉴档案。",
                )
            } else {
                throw err
            }
        }
    }

    override suspend fun getWeaponDetail(id: Int, forceRefresh: Boolean): Result<WikiWeaponDetail> {
        val localEntity = wikiDao.getWeapon(id)
        if (!forceRefresh) {
            val cached = localEntity?.detailJson
            if (!cached.isNullOrBlank()) {
                runCatching { json.decodeFromString<WikiWeaponDetail>(cached) }
                    .onSuccess { return Result.success(it) }
            }
        }
        return runCatching {
            val detail = apiClient.fetchWeaponDetail(id)
            wikiDao.updateWeaponDetail(id, json.encodeToString(detail))
            detail
        }.recoverCatching { err ->
            val summary = localEntity?.toDomain()
            if (summary != null && err.message?.contains("HTTP 404") == true) {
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
                    .onSuccess { return Result.success(it) }
            }
        }
        return runCatching {
            val detail = apiClient.fetchArtifactDetail(id)
            wikiDao.updateArtifactDetail(id, json.encodeToString(detail))
            detail
        }
    }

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
        val now = System.currentTimeMillis()
        if (!forceRefresh && cachedEvents.isNotEmpty() && now - eventsFetchedAtMillis < 15 * 60 * 1000L) {
            return Result.success(cachedEvents)
        }
        return runCatching {
            val fresh = apiClient.fetchGameEvents()
            cachedEvents = fresh
            eventsFetchedAtMillis = System.currentTimeMillis()
            fresh
        }.recoverCatching { err ->
            if (cachedEvents.isNotEmpty()) cachedEvents else throw err
        }
    }
}
