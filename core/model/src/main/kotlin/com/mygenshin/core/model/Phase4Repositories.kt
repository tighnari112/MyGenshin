package com.mygenshin.core.model

import kotlinx.coroutines.flow.Flow

interface GachaRepository {
    fun observeTrackedUids(): Flow<List<String>>
    fun observeRecords(uid: String): Flow<List<GachaRecord>>

    suspend fun importUigfJson(rawJson: String): Result<Int>
    suspend fun exportUigfV4Json(uid: String): Result<String>
    suspend fun clearUidRecords(uid: String)
}

interface EnkaRepository {
    fun observeSavedProfiles(): Flow<List<EnkaProfile>>
    fun observeProfile(uid: String): Flow<EnkaProfile?>

    suspend fun fetchShowcase(uid: String, forceRefresh: Boolean = false): Result<EnkaProfile>
    suspend fun deleteProfile(uid: String)
}
