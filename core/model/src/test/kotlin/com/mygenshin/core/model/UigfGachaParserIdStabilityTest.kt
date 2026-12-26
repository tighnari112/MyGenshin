package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class UigfGachaParserIdStabilityTest {

    @Test
    fun `missing record ids derive deterministic order-independent ids across re-imports`() {
        val orderA = """
            {
              "info": { "uid": "100010001", "uigf_version": "v3.0" },
              "list": [
                { "gacha_type": "301", "time": "2026-01-01 12:00:00", "name": "芙宁娜", "rank_type": "5" },
                { "gacha_type": "301", "time": "2026-01-01 12:00:01", "name": "班尼特", "rank_type": "4" }
              ]
            }
        """.trimIndent()
        val orderB = """
            {
              "info": { "uid": "100010001", "uigf_version": "v3.0" },
              "list": [
                { "gacha_type": "301", "time": "2026-01-01 12:00:01", "name": "班尼特", "rank_type": "4" },
                { "gacha_type": "301", "time": "2026-01-01 12:00:00", "name": "芙宁娜", "rank_type": "5" }
              ]
            }
        """.trimIndent()

        val mapA = UigfGachaParser.parseImport(orderA).single().records.associateBy { it.name }
        val mapB = UigfGachaParser.parseImport(orderB).single().records.associateBy { it.name }

        assertEquals(mapA["芙宁娜"]!!.id, mapB["芙宁娜"]!!.id)
        assertEquals(mapA["班尼特"]!!.id, mapB["班尼特"]!!.id)
        assertNotEquals(mapA["芙宁娜"]!!.id, mapA["班尼特"]!!.id)
    }

    @Test
    fun `duplicate identical entries without ids within the same second still get distinct deterministic ids`() {
        val raw = """
            {
              "info": { "uid": "100010001", "uigf_version": "v3.0" },
              "list": [
                { "gacha_type": "301", "time": "2026-01-01 12:00:00", "name": "冷刃", "rank_type": "3" },
                { "gacha_type": "301", "time": "2026-01-01 12:00:00", "name": "冷刃", "rank_type": "3" }
              ]
            }
        """.trimIndent()
        val records = UigfGachaParser.parseImport(raw).single().records
        assertEquals(2, records.size)
        assertNotEquals(records[0].id, records[1].id)
    }
}
