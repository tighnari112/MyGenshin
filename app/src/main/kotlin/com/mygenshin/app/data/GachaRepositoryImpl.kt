package com.mygenshin.app.data

import com.mygenshin.core.database.dao.GachaDao
import com.mygenshin.core.database.mapper.toDomain
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.model.GachaRecord
import com.mygenshin.core.model.GachaRepository
import com.mygenshin.core.model.UigfGachaParser
import com.mygenshin.core.network.GachaAuthKeyClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class GachaRepositoryImpl(
    private val gachaDao: GachaDao,
    private val authKeyClient: GachaAuthKeyClient = GachaAuthKeyClient(),
) : GachaRepository {

    override fun observeTrackedUids(): Flow<List<String>> = gachaDao.observeTrackedUids()

    override fun observeRecords(uid: String): Flow<List<GachaRecord>> =
        gachaDao.observeRecords(uid).map { list -> list.map { it.toDomain() } }

    override suspend fun importUigfJson(rawJson: String): Result<Int> = runCatching {
        val batches = withContext(Dispatchers.Default) {
            UigfGachaParser.parseImport(rawJson)
        }
        if (batches.isEmpty()) {
            error("未解析到有效的 UIGF v4 / v3 / v2 抽卡记录")
        }
        val allEntities = withContext(Dispatchers.Default) {
            batches.flatMap { batch -> batch.records.map { it.toEntity() } }
        }
        withContext(Dispatchers.IO) {
            gachaDao.upsertRecordsAtomically(allEntities)
        }
        allEntities.size
    }

    override suspend fun importFromAuthKeyUrl(
        rawInput: String,
        expectedUid: String?,
        onProgress: (String) -> Unit,
    ): Result<Int> = runCatching {
        val records = authKeyClient.fetchAllPools(rawInput, onProgress)
        if (expectedUid != null && records.any { it.uid != expectedUid }) {
            error("抽卡记录 UID 与选定的角色不符，已取消写入")
        }
        if (records.isEmpty()) {
            error("未从该链接获取到任何抽卡记录，可能已超过 6 个月/1 年查询期限或链接无效")
        }
        val entities = withContext(Dispatchers.Default) {
            records.map { it.toEntity() }
        }
        withContext(Dispatchers.IO) {
            gachaDao.upsertRecordsAtomically(entities)
        }
        entities.size
    }

    override suspend fun exportUigfV4Json(uid: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val records = gachaDao.getRecords(uid).map { it.toDomain() }
            if (records.isEmpty()) {
                error("UID $uid 暂无可导出的抽卡记录")
            }
            UigfGachaParser.exportUigfV4(uid = uid, records = records)
        }
    }

    override suspend fun clearUidRecords(uid: String) {
        withContext(Dispatchers.IO) {
            gachaDao.deleteByUid(uid)
        }
    }
}
