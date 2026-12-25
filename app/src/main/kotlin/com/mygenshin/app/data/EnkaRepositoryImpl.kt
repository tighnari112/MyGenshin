package com.mygenshin.app.data

import com.mygenshin.core.database.dao.EnkaDao
import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.model.EnkaProfile
import com.mygenshin.core.model.EnkaRepository
import com.mygenshin.core.network.EnkaApiClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class EnkaRepositoryImpl(
    private val enkaDao: EnkaDao,
    private val wikiDao: WikiDao,
    private val apiClient: EnkaApiClient,
) : EnkaRepository {

    override fun observeSavedProfiles(): Flow<List<EnkaProfile>> =
        enkaDao.observeProfiles().map { list -> list.mapNotNull { it.toDomain() } }

    override fun observeProfile(uid: String): Flow<EnkaProfile?> =
        enkaDao.observeProfile(uid).map { it?.toDomain() }

    override suspend fun fetchShowcase(uid: String, forceRefresh: Boolean): Result<EnkaProfile> =
        runCatching {
            val cleanUid = uid.trim()
            val cached = enkaDao.getProfile(cleanUid)?.toDomain()
            val now = System.currentTimeMillis()
            if (!forceRefresh && cached != null) {
                val ttlMs = cached.ttlSeconds.coerceAtLeast(30) * 1000L
                if (now - cached.fetchedAtMillis < ttlMs) {
                    return@runCatching cached
                }
            }

            val wikiChars = wikiDao.observeCharacters().first()
                .map { it.toDomain() }
                .associateBy { it.id }
            val wikiWeapons = wikiDao.observeWeapons().first()
                .map { it.toDomain() }
                .associateBy { it.id }
            val wikiArtifacts = wikiDao.observeArtifacts().first()
                .map { it.toDomain() }
                .associateBy { it.id }

            val fresh = apiClient.fetchUidProfile(cleanUid, wikiChars, wikiWeapons, wikiArtifacts)
            enkaDao.upsertProfile(fresh.toEntity())
            fresh
        }

    override suspend fun deleteProfile(uid: String) {
        enkaDao.deleteProfile(uid)
    }
}
