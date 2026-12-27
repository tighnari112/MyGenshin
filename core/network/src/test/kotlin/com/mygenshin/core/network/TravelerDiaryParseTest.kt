package com.mygenshin.core.network

import com.mygenshin.core.model.TravelerDiaryDetailType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TravelerDiaryParseTest {

    private val client = MiyousheApiClient()
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `parseTravelerDiarySummary parses day, month, rate, and sorted non-zero sources`() {
        val raw = """
            {
              "uid": 100000001,
              "region": "cn_gf01",
              "nickname": "旅行者",
              "date": "2026-12-20",
              "month": 12,
              "optional_month": [10, 11, 12],
              "data_month": 12,
              "data_last_month": 11,
              "day_data": {
                "current_primogems": 120,
                "current_mora": 54000,
                "last_primogems": 60,
                "last_mora": 120000
              },
              "month_data": {
                "current_primogems": 8000,
                "current_mora": 6250000,
                "last_primogems": 6400,
                "last_mora": 5800000,
                "primogems_rate": 25,
                "mora_rate": 8,
                "group_by": [
                  {"action_id": 1, "action": "每日活跃", "num": 1200, "percent": 15},
                  {"action_id": 3, "action": "活动奖励", "num": 4400, "percent": 55},
                  {"action_id": 0, "action": "其他", "num": 0, "percent": 0}
                ]
              }
            }
        """.trimIndent()

        val summary = client.parseTravelerDiarySummary(json.parseToJsonElement(raw).jsonObject)

        assertEquals("100000001", summary.uid)
        assertEquals("cn_gf01", summary.region)
        assertEquals(listOf(10, 11, 12), summary.optionalMonths)
        assertEquals(120, summary.todayPrimogems)
        assertEquals(8000, summary.monthPrimogems)
        assertEquals(50.0, summary.equivalentPulls, 0.001)
        assertEquals(1600, summary.primogemsDelta)
        assertEquals(400, summary.dailyAveragePrimogems)
        assertEquals(2, summary.nonZeroSources.size)
        assertEquals("活动奖励", summary.nonZeroSources[0].actionName)
        assertEquals("每日活跃", summary.nonZeroSources[1].actionName)
    }

    @Test
    fun `parseTravelerDiaryDetail parses records and computes hasMore from pageSize`() {
        val raw = """
            {
              "uid": 100000001,
              "region": "cn_gf01",
              "page": 1,
              "list": [
                {"action_id": 26, "action": "委托奖励", "time": "2026-12-27 10:12:04", "num": 20},
                {"action_id": 27, "action": "每日委托额外奖励", "time": "2026-12-27 10:15:30", "num": 40}
              ]
            }
        """.trimIndent()

        val pageFull = client.parseTravelerDiaryDetail(
            data = json.parseToJsonElement(raw).jsonObject,
            month = 12,
            type = TravelerDiaryDetailType.PRIMOGEMS,
            page = 1,
            pageSize = 2,
        )
        assertEquals(2, pageFull.records.size)
        assertEquals("委托奖励", pageFull.records[0].actionName)
        assertEquals(40, pageFull.records[1].amount)
        assertTrue(pageFull.hasMore)

        val pageLast = client.parseTravelerDiaryDetail(
            data = json.parseToJsonElement(raw).jsonObject,
            month = 12,
            type = TravelerDiaryDetailType.PRIMOGEMS,
            page = 1,
            pageSize = 20,
        )
        assertFalse(pageLast.hasMore)
    }
}
