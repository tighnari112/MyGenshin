package com.mygenshin.feature.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class AccountLoginContractTest {

    @Test
    fun `mergeCookieStrings combines cookies from multiple domains and deduplicates names`() {
        val merged = mergeCookieStrings(
            "ltoken=abc; ltuid=10001; account_mid_v2=mid",
            "account_id=10001; cookie_token=xyz; ltoken=ignored",
            "   ",
        )

        assertEquals(
            "ltoken=abc; ltuid=10001; account_mid_v2=mid; account_id=10001; cookie_token=xyz",
            merged,
        )
    }

    @Test
    fun `mergeCookieStrings ignores blank segments and handles empty input`() {
        assertEquals("", mergeCookieStrings())
        assertEquals("ltoken=abc", mergeCookieStrings("; ltoken=abc ; "))
    }
}
