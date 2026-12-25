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
    fun `card verification requests align with current CN Hyperion headers and is_high=false`() {
        val client = MiyousheApiClient()
        val creds = com.mygenshin.core.model.MiyousheCredentials(
            accountId = "123456",
            mid = "mid_xyz",
            ltoken = "v2_ltoken",
            cookieToken = "v2_cookie",
        )
        val createReq = client.buildCreateCardVerificationRequest(
            credentials = creds,
            deviceId = "dev-1",
            deviceFp = "38d81ede0ecc5",
        )
        assertEquals("false", createReq.url.queryParameter("is_high"))
        assertEquals("com.mihoyo.hyperion", createReq.header("X-Requested-With"))
        assertEquals("https://webstatic.mihoyo.com/", createReq.header("Referer"))
        assertEquals("https://webstatic.mihoyo.com", createReq.header("Origin"))
        assertEquals("2", createReq.header("x-rpc-challenge_game"))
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
        )
        assertEquals("POST", verifyReq.method)
        assertEquals("com.mihoyo.hyperion", verifyReq.header("X-Requested-With"))
        assertEquals("2", verifyReq.header("x-rpc-challenge_game"))
        assertEquals("https://webstatic.mihoyo.com/", verifyReq.header("Referer"))
        assertNotNull(verifyReq.header("DS"))
    }
}
