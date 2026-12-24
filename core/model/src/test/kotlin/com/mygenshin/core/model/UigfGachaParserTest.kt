package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UigfGachaParserTest {

    @Test
    fun `imports UIGF v4, calculates pity and 50-50 win rate, and exports valid UIGF v4`() {
        val sampleV4 = """
            {
              "info": {"version": "v4.0", "export_app": "SnapHutao"},
              "hk4e": [
                {
                  "uid": "100010001",
                  "list": [
                    {"id": "1", "gacha_type": "301", "uigf_gacha_type": "301", "name": "黑缨枪", "item_type": "武器", "rank_type": "3", "time": "2026-01-01 10:00:01"},
                    {"id": "2", "gacha_type": "400", "uigf_gacha_type": "301", "name": "刻晴", "item_type": "角色", "rank_type": "5", "time": "2026-01-01 10:00:02"},
                    {"id": "3", "gacha_type": "301", "uigf_gacha_type": "301", "name": "行秋", "item_type": "角色", "rank_type": "4", "time": "2026-01-01 10:00:03"},
                    {"id": "4", "gacha_type": "301", "uigf_gacha_type": "301", "name": "芙宁娜", "item_type": "角色", "rank_type": "5", "time": "2026-01-01 10:00:04"},
                    {"id": "5", "gacha_type": "301", "uigf_gacha_type": "301", "name": "黑缨枪", "item_type": "武器", "rank_type": "3", "time": "2026-01-01 10:00:05"},
                    {"id": "6", "gacha_type": "301", "uigf_gacha_type": "301", "name": "那维莱特", "item_type": "角色", "rank_type": "5", "time": "2026-01-01 10:00:06"},
                    {"id": "7", "gacha_type": "301", "uigf_gacha_type": "301", "name": "黑缨枪", "item_type": "武器", "rank_type": "3", "time": "2026-01-01 10:00:07"}
                  ]
                }
              ]
            }
        """.trimIndent()

        val batches = UigfGachaParser.parseImport(sampleV4)
        assertEquals(1, batches.size)
        assertEquals("100010001", batches[0].uid)
        assertEquals(7, batches[0].records.size)

        val summary = UigfGachaParser.analyze("100010001", batches[0].records)
        assertEquals(7, summary.totalPulls)
        assertEquals(3, summary.totalFiveStars)

        val charPool = summary.pools.first { it.pool == GachaPoolType.CHARACTER_EVENT }
        assertEquals(1, charPool.currentFiveStarPity) // pull #7
        assertEquals(3, charPool.fiveStarCount)
        assertEquals(2.0, charPool.averageFiveStarPity, 0.01) // 2, 2, 2
        // Pull #2 = Keqing (50/50 loss -> next guaranteed), Pull #4 = Furina (guaranteed), Pull #6 = Neuvillette (50/50 win) -> 1/2 = 0.5
        assertNotNull(charPool.fiftyFiftyWinRate)
        assertEquals(0.5, charPool.fiftyFiftyWinRate!!, 0.001)
        assertFalse(charPool.fiveStarHistory[0].isStandardLoss) // Neuvillette (newest)
        assertTrue(charPool.fiveStarHistory[2].isStandardLoss) // Keqing (oldest)

        // Round-trip export
        val exported = UigfGachaParser.exportUigfV4("100010001", batches[0].records)
        val reimported = UigfGachaParser.parseImport(exported)
        assertEquals(1, reimported.size)
        assertEquals(7, reimported[0].records.size)
    }

    @Test
    fun `imports legacy UIGF v2 and v3 json seamlessly`() {
        val legacy = """
            {
              "info": {"uid": "200020002", "uigf_version": "v3.0"},
              "list": [
                {"id": "10", "gacha_type": "302", "name": "薙草之稻光", "item_type": "武器", "rank_type": "5", "time": "2026-02-01 12:00:00"}
              ]
            }
        """.trimIndent()
        val batches = UigfGachaParser.parseImport(legacy)
        assertEquals(1, batches.size)
        assertEquals("200020002", batches[0].uid)
        assertEquals("302", batches[0].records[0].uigfGachaType)
    }
}
