package com.mygenshin.app.data

import com.mygenshin.core.database.dao.GachaDao
import com.mygenshin.core.database.entity.GachaRecordEntity
import com.mygenshin.core.network.GachaAuthKeyClient
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GachaAccountSyncTest {
    @Test
    fun mixedUidPagesAreRejectedBeforeAnyWrite() = runBlocking {
        val written = mutableListOf<GachaRecordEntity>()
        val dao = object : GachaDao {
            override fun observeTrackedUids() = flowOf(emptyList<String>())
            override fun observeRecords(uid: String) = flowOf(emptyList<GachaRecordEntity>())
            override suspend fun getRecords(uid: String) = emptyList<GachaRecordEntity>()
            override suspend fun upsertRecords(records: List<GachaRecordEntity>) { written += records }
            override suspend fun deleteByUid(uid: String) = Unit
        }
        val pools = mutableListOf<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val pool = checkNotNull(request.url.queryParameter("gacha_type"))
            pools += pool
            assertEquals("A+/=", request.url.queryParameter("authkey"))
            assertEquals("20", request.url.queryParameter("size"))
            val uid = if (pool == "100") "50001" else "10001"
            val body = """{"retcode":0,"data":{"list":[{"uid":"$uid","name":"剑","id":"$pool"}]}}"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("ok").body(body.toResponseBody()).build()
        }.build()
        val repo = GachaRepositoryImpl(dao, GachaAuthKeyClient(http))
        val result = repo.importFromAuthKeyUrl(
            "https://public-operation-hk4e.mihoyo.com/gacha_info/api/getGachaLog?authkey=A%2B%2F%3D&size=5",
            expectedUid = "10001",
        )
        assertEquals(listOf("301", "302", "200", "500", "100"), pools)
        assertTrue(result.isFailure)
        assertTrue(written.isEmpty())
    }
}
