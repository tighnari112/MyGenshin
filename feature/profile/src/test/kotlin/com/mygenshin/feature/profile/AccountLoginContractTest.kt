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

    @Test
    fun `mergeCookieStrings skips empty cookie values so valid tokens are not shadowed`() {
        val merged = mergeCookieStrings(
            "ltoken_v2=; _MHYUUID=uuid1",
            "ltoken_v2=\"v2_real_token\"; cookie_token_v2=v2_cookie",
        )
        assertEquals("_MHYUUID=uuid1; ltoken_v2=v2_real_token; cookie_token_v2=v2_cookie", merged)
        assert(hasMiyousheAuthCookie(merged))
        assert(!hasMiyousheAuthCookie("_MHYUUID=uuid1; DEVICEFP=abc"))
    }

    @Test
    fun `decodeJsCookieString unescapes WebView evaluateJavascript output`() {
        assertEquals(
            "ltuid_v2=1001; ltoken_v2=v2_abc",
            decodeJsCookieString("\"ltuid_v2\\u003d1001; ltoken_v2\\u003dv2_abc\""),
        )
        assertEquals("", decodeJsCookieString("null"))
        assertEquals("", decodeJsCookieString("\"\""))
    }
}
