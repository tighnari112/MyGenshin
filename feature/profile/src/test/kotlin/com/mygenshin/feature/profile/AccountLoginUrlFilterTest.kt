package com.mygenshin.feature.profile

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountLoginUrlFilterTest {

    @Test
    fun `allows official HTTPS MiHoYo, Miyoushe, and Geetest origins`() {
        assertTrue(isAllowedMiyousheLoginUrl("https://m.miyoushe.com/ys/"))
        assertTrue(isAllowedMiyousheLoginUrl("https://user.mihoyo.com/#/login/captcha"))
        assertTrue(isAllowedMiyousheLoginUrl("https://passport-api.mihoyo.com/account/ma-cn-passport"))
        assertTrue(isAllowedMiyousheLoginUrl("https://static.geetest.com/static/js/gt.0.5.2.js"))
        assertTrue(isAllowedMiyousheLoginUrl("https://api.geevisit.com/get.php"))
    }

    @Test
    fun `rejects HTTP, lookalike hosts, arbitrary external domains, and non-web schemes`() {
        assertFalse(isAllowedMiyousheLoginUrl("http://m.miyoushe.com/ys/"))
        assertFalse(isAllowedMiyousheLoginUrl("https://evil-mihoyo.com/login"))
        assertFalse(isAllowedMiyousheLoginUrl("https://mihoyo.com.attacker.tld/"))
        assertFalse(isAllowedMiyousheLoginUrl("https://example.com/"))
        assertFalse(isAllowedMiyousheLoginUrl("file:///data/data/com.mygenshin.app/shared_prefs/mygenshin_secure_creds.xml"))
        assertFalse(isAllowedMiyousheLoginUrl("javascript:alert(1)"))
        assertFalse(isAllowedMiyousheLoginUrl("mihoyobbs://open"))
        assertFalse(isAllowedMiyousheLoginUrl(""))
        assertFalse(isAllowedMiyousheLoginUrl(null))
    }
}
