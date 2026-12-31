package com.mygenshin.app.data

import com.mygenshin.core.database.dao.EnkaDao
import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.model.EnkaProfile
import com.mygenshin.core.model.EnkaRepository
import com.mygenshin.core.model.WikiCharacterDetail
import com.mygenshin.core.model.suspendRunCatching
import com.mygenshin.core.network.EnkaApiClient
import com.mygenshin.core.network.YattaApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

class EnkaRepositoryImpl(
    private val enkaDao: EnkaDao,
    private val wikiDao: WikiDao,
    private val apiClient: EnkaApiClient,
    private val json: Json = YattaApiClient.defaultJson(),
) : EnkaRepository {

    override fun observeSavedProfiles(): Flow<List<EnkaProfile>> =
        enkaDao.observeProfiles().map { list -> list.mapNotNull { it.toDomain() } }

    override fun observeProfile(uid: String): Flow<EnkaProfile?> =
        enkaDao.observeProfile(uid).map { it?.toDomain() }

    override suspend fun fetchShowcase(uid: String, forceRefresh: Boolean): Result<EnkaProfile> =
        withContext(Dispatchers.Default) {
            suspendRunCatching {
                val cleanUid = uid.trim()
                val cached = enkaDao.getProfile(cleanUid)?.toDomain()
                val now = System.currentTimeMillis()
                if (!forceRefresh && cached != null && cached.parserVersion >= EnkaProfile.CURRENT_PARSER_VERSION) {
                    val ttlMs = cached.ttlSeconds.coerceAtLeast(30) * 1000L
                    if (now - cached.fetchedAtMillis < ttlMs) {
                        return@suspendRunCatching cached
                    }
                }

                val wikiChars = wikiDao.getCharacterSummaries()
                    .map { it.toDomain() }
                    .associateBy { it.id }
                val wikiWeapons = wikiDao.getWeaponSummaries()
                    .map { it.toDomain() }
                    .associateBy { it.id }
                val wikiArtifacts = wikiDao.getArtifactSummaries()
                    .map { it.toDomain() }
                    .associateBy { it.id }
                val skillOrderByAvatarKey = wikiDao.getCachedCharacterDetails()
                    .mapNotNull { row ->
                        val detail = runCatching { json.decodeFromString<WikiCharacterDetail>(row.detailJson) }.getOrNull()
                            ?: return@mapNotNull null
                        val combatSkillIds = detail.talents
                            .filter { it.levels.isNotEmpty() && it.skillId > 0 }
                            .map { it.skillId }
                        if (combatSkillIds.isEmpty()) null else row.id to combatSkillIds
                    }
                    .toMap()

                val fresh = apiClient.fetchUidProfile(
                    uid = cleanUid,
                    wikiCharactersById = wikiChars,
                    wikiWeaponsById = wikiWeapons,
                    wikiArtifactsById = wikiArtifacts,
                    skillOrderByAvatarKey = skillOrderByAvatarKey,
                )
                enkaDao.upsertProfile(fresh.toEntity())
                fresh
            }
        }

    override suspend fun deleteProfile(uid: String) {
        enkaDao.deleteProfile(uid)
    }
}
