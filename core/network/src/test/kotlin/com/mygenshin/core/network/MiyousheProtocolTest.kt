package com.mygenshin.core.network

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MiyousheProtocolTest {

    @Test
    fun `ds2 signs sorted query parameters and body deterministically`() {
        val dsA = MiyousheDsSigner.createDs2(
            body = "",
            queryParams = mapOf("server" to "cn_gf01", "role_id" to "100010001"),
            salt = MiyousheDsSigner.SALT_4X,
            timestampSeconds = 1_700_000_000L,
            randomInt = 123_456,
        )
        val dsB = MiyousheDsSigner.createDs2(
            body = "",
            queryParams = mapOf("role_id" to "100010001", "server" to "cn_gf01"),
            salt = MiyousheDsSigner.SALT_4X,
            timestampSeconds = 1_700_000_000L,
            randomInt = 123_456,
        )
        assertEquals(dsA, dsB)
        val parts = dsA.split(',')
        assertEquals(3, parts.size)
        assertEquals("1700000000", parts[0])
        assertEquals("123456", parts[1])
        assertEquals(32, parts[2].length)
    }

    @Test
    fun `cookie parser extracts v2 tokens and builds clean record header`() {
        val raw = "ltuid_v2=123456; ltoken_v2=v2_abc123; cookie_token_v2=v2_def456; ltmid_v2=mid_xyz;"
        val creds = MiyousheCookieParser.parseCredentials(raw)
        assertNotNull(creds)
        requireNotNull(creds)
        assertEquals("123456", creds.accountId)
        assertEquals("v2_abc123", creds.ltoken)
        assertEquals("v2_def456", creds.cookieToken)
        assertEquals("mid_xyz", creds.mid)

        val header = MiyousheCookieParser.buildRecordCookieHeader(creds)
        assertTrue(header.contains("ltoken_v2=v2_abc123"))
        assertTrue(header.contains("cookie_token_v2=v2_def456"))
        assertTrue(header.contains("mid=mid_xyz"))
    }

    @Test
    fun `cookie parser rejects invalid or empty cookie strings`() {
        assertNull(MiyousheCookieParser.parseCredentials(""))
        assertNull(MiyousheCookieParser.parseCredentials("foo=bar; hello=world"))
    }

    @Test
    fun `device fp and geetest challenge parsers extract expected fields`() {
        val client = MiyousheApiClient()
        val fpData = buildJsonObject {
            put("code", 200)
            put("device_fp", "38d81ede0ecc5")
        }
        assertEquals("38d81ede0ecc5", client.parseDeviceFpFromData(fpData))

        val fpErr = buildJsonObject {
            put("code", 403)
            put("device_fp", "invalid")
        }
        assertEquals("", client.parseDeviceFpFromData(fpErr))

        val gtData = buildJsonObject {
            put("gt", "a1b2c3d4e5f6")
            put("challenge", "9876543210abcdef")
            put("new_captcha", 1)
        }
        val challenge = client.parseGeetestChallenge(gtData, useBbsEndpoint = false)
        assertEquals("a1b2c3d4e5f6", challenge.gt)
        assertEquals("9876543210abcdef", challenge.challenge)
        assertTrue(challenge.newCaptcha)
        assertFalse(challenge.useBbsEndpoint)
    }

    @Test
    fun `mapApiError avoids duplicate retcode suffix and classifies 10041`() {
        val client = MiyousheApiClient()
        val (kindBlank, msgBlank) = client.mapApiError(-1, "")
        assertEquals(com.mygenshin.core.model.MiyousheApiException.Kind.NETWORK_OR_API_ERROR, kindBlank)
        assertEquals("请求失败 (-1)", msgBlank)
        assertFalse(msgBlank.contains("(-1) (-1)"))

        val (_, msgNamed) = client.mapApiError(-1, "param error")
        assertEquals("param error (-1)", msgNamed)

        val (kindVerify, _) = client.mapApiError(10041, "")
        assertEquals(com.mygenshin.core.model.MiyousheApiException.Kind.VERIFICATION_REQUIRED, kindVerify)
    }

    @Test
    fun `card verification requests carry matching x-rpc-challenge_path and is_high=true`() {
        val client = MiyousheApiClient()
        val creds = com.mygenshin.core.model.MiyousheCredentials(
            accountId = "123456",
            mid = "mid_xyz",
            ltoken = "v2_ltoken",
            cookieToken = "v2_cookie",
        )
        val path = "/game_record/app/genshin/api/dailyNote"
        val createReq = client.buildCreateCardVerificationRequest(
            credentials = creds,
            deviceId = "dev-1",
            deviceFp = "38d81ede0ecc5",
            challengePath = path,
        )
        assertEquals("true", createReq.url.queryParameter("is_high"))
        assertEquals("com.mihoyo.hyperion", createReq.header("X-Requested-With"))
        assertEquals("https://webstatic.mihoyo.com/", createReq.header("Referer"))
        assertEquals("https://webstatic.mihoyo.com", createReq.header("Origin"))
        assertEquals("2", createReq.header("x-rpc-challenge_game"))
        assertEquals(path, createReq.header("x-rpc-challenge_path"))
        assertEquals("miyousheluodi", createReq.header("x-rpc-channel"))
        assertEquals(MiyousheDsSigner.APP_VERSION, createReq.header("x-rpc-app_version"))

        val verifyReq = client.buildVerifyVerificationRequest(
            credentials = creds,
            validation = com.mygenshin.core.model.GeetestValidation(
                challenge = "abcdef1234567890abcdef1234567890ab",
                validate = "val123",
                seccode = "val123|jordan",
            ),
            deviceId = "dev-1",
            deviceFp = "38d81ede0ecc5",
            useBbsEndpoint = false,
            challengePath = path,
        )
        assertEquals("POST", verifyReq.method)
        assertEquals("com.mihoyo.hyperion", verifyReq.header("X-Requested-With"))
        assertEquals("2", verifyReq.header("x-rpc-challenge_game"))
        assertEquals(path, verifyReq.header("x-rpc-challenge_path"))
        assertEquals("https://webstatic.mihoyo.com/", verifyReq.header("Referer"))
        assertNotNull(verifyReq.header("DS"))
    }

    @Test
    fun `parses Set-Cookie headers from web QR login and signs user game roles request with DS`() {
        val setCookies = listOf(
            "ltoken_v2=v2_qr_ltoken; Path=/; Domain=.miyoushe.com; HttpOnly; Secure",
            "ltmid_v2=mid_qr_01; Path=/; Domain=.miyoushe.com; HttpOnly",
            "ltuid_v2=1008601; Path=/; Domain=.miyoushe.com",
            "cookie_token_v2=v2_qr_ctoken; Path=/; Domain=.miyoushe.com; HttpOnly",
            "account_mid_v2=mid_qr_01; Path=/; Domain=.miyoushe.com",
            "account_id_v2=1008601; Path=/; Domain=.miyoushe.com",
        )
        val rawCookie = MiyousheCookieParser.parseSetCookieHeaders(setCookies)
        val creds = MiyousheCookieParser.parseCredentials(rawCookie)
        assertNotNull(creds)
        requireNotNull(creds)
        assertEquals("1008601", creds.accountId)
        assertEquals("mid_qr_01", creds.mid)
        assertEquals("v2_qr_ltoken", creds.ltoken)
        assertEquals("v2_qr_ctoken", creds.cookieToken)

        val client = MiyousheApiClient()
        val rolesReq = client.buildUserGameRolesRequest(
            credentials = creds,
            deviceId = "dev-qr-1",
            deviceFp = "38d81ede0ecc5",
        )
        assertNotNull(rolesReq.header("DS"))
        assertEquals("5", rolesReq.header("x-rpc-client_type"))
        assertEquals("hk4e_cn", rolesReq.url.queryParameter("game_biz"))
    }

    @Test
    fun `cookie parser handles quoted values, login_ticket, and v2 stoken pairing`() {
        val quoted = """ltuid_v2="12345"; ltoken_v2="v2_tok"; Path=/"""
        val creds = MiyousheCookieParser.parseCredentials(quoted)
        assertNotNull(creds)
        assertEquals("12345", creds?.accountId)
        assertEquals("v2_tok", creds?.ltoken)

        val ticketPair = MiyousheCookieParser.extractLoginTicket("login_uid=998877; login_ticket=tk_abc123")
        assertEquals("tk_abc123" to "998877", ticketPair)

        val stokenV2Header = MiyousheCookieParser.buildSTokenCookieHeader(
            stoken = "v2_stoken_val",
            mid = "mid_123",
            uid = "10086",
        )
        assertEquals("stoken=v2_stoken_val; mid=mid_123", stokenV2Header)
    }

    @Test
    fun `device fp ext_fields use realistic time diffs, APP_VERSION, and align Cookie DEVICEFP with headers`() {
        val client = MiyousheApiClient()
        val nowMs = 1_750_000_000_000L
        val ext = client.buildDeviceFpExtFields(
            deviceId = "device-uuid-test",
            profile = MiyousheDeviceProfile(),
            nowMs = nowMs,
        )
        assertEquals(MiyousheDsSigner.APP_VERSION, (ext["packageVersion"] as kotlinx.serialization.json.JsonPrimitive).content)
        val installDiff = (ext["appInstallTimeDiff"] as kotlinx.serialization.json.JsonPrimitive).content.toLong()
        val updateDiff = (ext["appUpdateTimeDiff"] as kotlinx.serialization.json.JsonPrimitive).content.toLong()
        val buildTime = (ext["buildTime"] as kotlinx.serialization.json.JsonPrimitive).content.toLong()
        assertTrue(installDiff in 1_000L until 365L * 86_400_000L)
        assertTrue(updateDiff in 1_000L until installDiff)
        assertTrue(buildTime < nowMs - 86_400_000L)

        // Burned public default FP must be rejected
        assertFalse(MiyousheCookieParser.isValidDeviceFp("38d7ee834d1e9"))
        assertTrue(MiyousheCookieParser.isValidDeviceFp(client.deterministicSeedFp("device-uuid-test")))

        // When Cookie carries DEVICEFP, request header must match Cookie DEVICEFP
        val credsWithFp = com.mygenshin.core.model.MiyousheCredentials(
            accountId = "10086",
            mid = "mid_1",
            ltoken = "v2_lt",
            cookieToken = "v2_ct",
            rawCookie = "ltoken_v2=v2_lt; DEVICEFP=38d81ede0ecc5; _MHYUUID=cookie-uuid-99",
        )
        val req = client.buildUserGameRolesRequest(
            credentials = credsWithFp,
            deviceId = "other-dev",
            deviceFp = "38d7faabbccdd",
        )
        assertEquals("38d81ede0ecc5", req.header("x-rpc-device_fp"))
        assertEquals("cookie-uuid-99", req.header("x-rpc-device_id"))
        assertTrue(req.header("Cookie").orEmpty().contains("DEVICEFP=38d81ede0ecc5"))
    }
}
