package com.mygenshin.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GachaAuthKeyClientTest {

    @Test
    fun `extractAndValidateUrl accepts official CN URL embedded in pasted text and normalizes path`() {
        val pasted = """
            复制的链接：https://public-operation-hk4e.mihoyo.com/hk4e/event/e20190909gacha-v3/index.html?authkey_ver=1&authkey=abc123XYZ&game_biz=hk4e_cn#/log
        """.trimIndent()
        assertTrue(GachaAuthKeyClient.looksLikeGachaUrl(pasted))
        val normalized = GachaAuthKeyClient.extractAndValidateUrl(pasted)
        assertEquals("public-operation-hk4e.mihoyo.com", normalized.host)
        assertEquals("/gacha_info/api/getGachaLog", normalized.encodedPath)
        assertEquals("abc123XYZ", normalized.queryParameter("authkey"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `extractAndValidateUrl blocks untrusted third-party host`() {
        GachaAuthKeyClient.extractAndValidateUrl("https://evil.example.com/gacha_info/api/getGachaLog?authkey=secret")
    }

    @Test
    fun `parseGachaLogPage maps 400 banner to 301 UIGF pool and preserves cursor id`() {
        val client = GachaAuthKeyClient()
        val json = """
            {
              "retcode": 0,
              "message": "OK",
              "data": {
                "list": [
                  {
                    "uid": "100010001",
                    "gacha_type": "400",
                    "item_id": "",
                    "time": "2026-12-20 18:00:00",
                    "name": "芙宁娜",
                    "item_type": "角色",
                    "rank_type": "5",
                    "id": "17000000000000001"
                  }
                ]
              }
            }
        """.trimIndent()
        val page = client.parseGachaLogPage(json, fallbackGachaType = "301")
        assertEquals(1, page.records.size)
        assertEquals("301", page.records[0].uigfGachaType)
        assertEquals("400", page.records[0].gachaType)
        assertEquals(5, page.records[0].rankType)
        assertEquals("17000000000000001", page.lastId)
        assertFalse(GachaAuthKeyClient.looksLikeGachaUrl("""{"info":{"uid":"100010001"}}"""))
    }
}
