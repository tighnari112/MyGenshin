package com.mygenshin.core.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface WikiRepository {
    val syncStatus: StateFlow<WikiSyncStatus>

    fun observeCharacters(): Flow<List<WikiCharacter>>
    fun observeWeapons(): Flow<List<WikiWeapon>>
    fun observeArtifacts(): Flow<List<WikiArtifact>>
    fun observeMaterials(): Flow<List<WikiMaterial>>
    fun observeDailyDomains(day: DayOfWeekKey): Flow<List<DailyDomain>>
    fun observeAllDailyDomains(): Flow<List<DailyDomain>>
    fun observeLastSyncTimeMillis(): Flow<Long>

    suspend fun syncMetadataIfEmpty(): Result<Unit>
    suspend fun forceSyncMetadata(): Result<Unit>

    suspend fun getCharacterDetail(id: String, forceRefresh: Boolean = false): Result<WikiCharacterDetail>
    suspend fun getWeaponDetail(id: Int, forceRefresh: Boolean = false): Result<WikiWeaponDetail>
    suspend fun getArtifactDetail(id: Int, forceRefresh: Boolean = false): Result<WikiArtifactDetail>
    suspend fun getStatCurves(kind: String): StatCurveTable?
    suspend fun getMaterialsByIds(ids: Collection<Int>): Map<Int, WikiMaterial>
    suspend fun fetchGameEvents(forceRefresh: Boolean = false): Result<List<GameEvent>>
    suspend fun searchCachedMechanics(query: String, limit: Int = 30): List<WikiMechanicMatch> = emptyList()
}

interface BuildPlanRepository {
    fun observePlans(): Flow<List<BuildPlan>>
    suspend fun upsertPlan(plan: BuildPlan): Long
    suspend fun deletePlan(id: Long)
}
