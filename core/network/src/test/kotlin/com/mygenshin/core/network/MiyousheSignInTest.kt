package com.mygenshin.core.network

import com.mygenshin.core.model.SignInAward
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiyousheSignInTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `createDs1 produces deterministic t,r,md5 signature with LK2 salt`() {
        val ds = MiyousheDsSigner.createDs1(
            salt = MiyousheDsSigner.SALT_LK2,
            timestampSeconds = 1_700_000_000L,
            randomStr = "abc123",
        )
        val parts = ds.split(",")
        assertEquals(3, parts.size)
        assertEquals("1700000000", parts[0])
        assertEquals("abc123", parts[1])
        assertEquals(32, parts[2].length)
        assertEquals(
            MiyousheDsSigner.md5Hex("salt=${MiyousheDsSigner.SALT_LK2}&t=1700000000&r=abc123"),
            parts[2],
        )
    }

    @Test
    fun `parseSignInStatus maps unsigned and signed awards accurately`() {
        val client = MiyousheApiClient()
        val awards = listOf(
            SignInAward("冒险家的经验", 3, "icon1"),
            SignInAward("精锻用良矿", 3, "icon2"),
            SignInAward("摩拉", 5000, "icon3"),
            SignInAward("原石", 20, "icon4"),
        )

        val unsignedData = json.parseToJsonElement(
            """{"total_sign_day":3,"today":"2026-12-25","is_sign":false,"sign_cnt_missed":2}""",
        ).jsonObject
        val unsignedStatus = client.parseSignInStatus("100010001", unsignedData, awards)
        assertFalse(unsignedStatus.isSignedToday)
        assertEquals(3, unsignedStatus.totalSignDays)
        assertEquals("原石", unsignedStatus.todayAward?.name)
        assertEquals(20, unsignedStatus.todayAward?.count)

        val signedData = json.parseToJsonElement(
            """{"total_sign_day":4,"today":"2026-12-25","is_sign":true,"sign_cnt_missed":2}""",
        ).jsonObject
        val signedStatus = client.parseSignInStatus("100010001", signedData, awards)
        assertTrue(signedStatus.isSignedToday)
        assertEquals(4, signedStatus.totalSignDays)
        assertEquals("原石", signedStatus.todayAward?.name)
    }
}
