package com.mygenshin.core.model

import kotlinx.coroutines.flow.Flow

interface GachaRepository {
    fun observeTrackedUids(): Flow<List<String>>
    fun observeRecords(uid: String): Flow<List<GachaRecord>>

    suspend fun importUigfJson(rawJson: String): Result<Int>
    suspend fun importFromAuthKeyUrl(
        rawInput: String,
        expectedUid: String? = null,
        onProgress: (String) -> Unit = {},
    ): Result<Int> = Result.failure(UnsupportedOperationException("当前环境不支持抽卡链接拉取"))
    suspend fun exportUigfV4Json(uid: String): Result<String>
    suspend fun clearUidRecords(uid: String)
}

interface EnkaRepository {
    fun observeSavedProfiles(): Flow<List<EnkaProfile>>
    fun observeProfile(uid: String): Flow<EnkaProfile?>

    suspend fun fetchShowcase(uid: String, forceRefresh: Boolean = false): Result<EnkaProfile>
    suspend fun deleteProfile(uid: String)
}
