package com.mygenshin.app.data

import com.mygenshin.core.database.entity.MiyousheAccountEntity
import com.mygenshin.core.database.mapper.toEntity
import com.mygenshin.core.model.AiContextChip
import com.mygenshin.core.model.EnkaCharacter
import com.mygenshin.core.model.EnkaProfile
import com.mygenshin.core.model.GachaRecord
import com.mygenshin.core.model.Rarity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiContextSummaryTest {
    private val uid = "100000001"
    private val active = MiyousheAccountEntity("account", "", "", uid, "", "", "", 1, "[]", true, 0)

    @Test
    fun signedOutGachaDoesNotReadAnotherTrackedUid() = runBlocking {
        val executor = LocalGenshinToolExecutor(stub { _, _ -> null }, stub(), stub(), stub(), gachaDao = stub())
        assertTrue("未绑定" in executor.buildAttachedContextSummary(listOf(AiContextChip.GachaStats)))
    }

    @Test
    fun activeGachaUsesLatestRecordsAndSharedCharacterPity() = runBlocking {
        val five = GachaRecord("1", uid, "301", "301", name = "刻晴", itemType = "角色", rankType = 5, time = "2026-01-01")
        val next = five.copy(id = "2", gachaType = "400", name = "西风剑", itemType = "武器", rankType = 4, time = "2026-01-02")
        val executor = LocalGenshinToolExecutor(
            stub { _, _ -> active }, stub(), stub(), stub(),
            gachaDao = stub { method, args ->
                assertEquals("getRecords", method)
                assertEquals(uid, args.first())
                listOf(five.toEntity(), next.toEntity())
            },
        )
        val summary = executor.buildAttachedContextSummary(listOf(AiContextChip.GachaStats))
        assertTrue("2026-01-02" in summary && "已垫 1 抽" in summary && "刻晴" in summary)
    }

    @Test
    fun showcaseReadsOnlyActiveCachedProfile() = runBlocking {
        val character = EnkaCharacter(
            10000042, "刻晴", null, Rarity.FIVE, "", 90, 10, 2,
            18000.0, 2100.0, 700.0, 0.75, 1.8, 1.2, 80.0,
        )
        val executor = LocalGenshinToolExecutor(
            stub { _, _ -> active }, stub(), stub(), stub(),
            enkaDao = stub { method, args ->
                assertEquals("getProfile", method)
                assertEquals(uid, args.first())
                EnkaProfile(uid, "test", characters = listOf(character)).toEntity()
            },
        )
        val summary = executor.buildAttachedContextSummary(listOf(AiContextChip.EnkaShowcase))
        assertTrue("刻晴" in summary && "crit_rate_pct" in summary && "75.0" in summary)
    }
}
