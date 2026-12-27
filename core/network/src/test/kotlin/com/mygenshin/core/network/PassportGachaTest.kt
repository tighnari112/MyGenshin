package com.mygenshin.core.network

import com.mygenshin.core.model.GenshinGameRole
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.MiyousheCredentials
import com.mygenshin.core.model.PassportChallenge
import com.mygenshin.core.model.PassportOperation
import com.mygenshin.core.model.PassportProof
import com.mygenshin.core.model.PassportRequest
import com.mygenshin.core.model.QrLoginPollResult
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class PassportGachaTest {
    private val role = GenshinGameRole("500123456", "cn_qd01", "世界树", "旅行者", 60)
    private val credentials = MiyousheCredentials("42", mid = "mid1", stoken = "v2_example")

    private fun client(handler: (Request) -> String) = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        Response.Builder().protocol(Protocol.HTTP_1_1).request(request).code(200).message("ok")
            .body(handler(request).toResponseBody()).build()
    }.build()

    private fun Request.payload() = Json.parseToJsonElement(
        Buffer().also { body!!.writeTo(it) }.readUtf8(),
    ).jsonObject

    @Test
    fun passwordAndSmsFieldsUseRandomizedRsaWithNoLineBreaks() {
        val account = "13000000000"
        val input = PassportRequest(PassportOperation.PASSWORD_LOGIN, account, "test-password")
        val password = PassportProtocol.request(input, Request.Builder())
        assertEquals("loginByPassword", password.url.pathSegments.last())
        val body = password.payload()
        assertEquals(setOf("account", "password"), body.keys)
        for (value in body.values) assertEquals(128, Base64.getDecoder().decode(value.jsonPrimitive.content).size)
        assertNotEquals(body, PassportProtocol.request(input, Request.Builder()).payload())
        val sms = PassportRequest(PassportOperation.SMS_LOGIN, account, "001234")
        val request = PassportProtocol.request(sms, Request.Builder())
        assertEquals("loginByMobileCaptcha", request.url.pathSegments.last())
        val payload = request.payload()
        assertEquals("001234", payload["captcha"]!!.jsonPrimitive.content)
        assertEquals("login_by_mobile_captcha", payload["action_type"]!!.jsonPrimitive.content)
        for (field in listOf("area_code", "mobile")) {
            assertEquals(128, Base64.getDecoder().decode(payload[field]!!.jsonPrimitive.content).size)
        }
        assertTrue(runCatching { PassportProtocol.encrypt("密".repeat(40)) }.isFailure)
    }

    @Test
    fun challengeParsesNestedJsonAndReturnsBoundAigisOnlyOnce() {
        val send = PassportRequest(PassportOperation.SEND_SMS, "13000000000")
        val header = """{"session_id":"sid","data":"{\"success\":1,\"use_v4\":true,\"gt\":\"cid\",\"risk_type\":\"slide\"}"}"""
        val denied = """{"retcode":-3101}"""
        val error = runCatching { PassportProtocol.parseResponse(send, denied, header) }.exceptionOrNull() as PassportChallenge
        assertEquals("cid", error.captchaId)
        assertEquals("slide", error.riskType)
        val raw = """{"lot_number":"l","captcha_output":"c","pass_token":"p","gen_time":"1"}"""
        val retry = PassportRequest(send.operation, send.account, proof = PassportProof(error.sessionId, raw))
        val request = PassportProtocol.request(retry, Request.Builder())
        assertEquals("createLoginCaptcha", request.url.pathSegments.last())
        assertEquals(setOf("mobile", "area_code"), request.payload().keys)
        assertEquals("sid;" + Base64.getEncoder().encodeToString(raw.toByteArray()), request.header("x-rpc-aigis"))
        assertNull(PassportProtocol.parseResponse(retry, """{"retcode":0}""", null))
        listOf(retry to header, send to "{}", send to header.replace("cid", "<script>")).forEach { (input, value) ->
            val failure = runCatching { PassportProtocol.parseResponse(input, denied, value) }.exceptionOrNull()
            assertTrue(failure is MiyousheApiException)
        }
    }

    @Test
    fun passwordLoginBindsVerifiedRolesAndFiltersOtherGames() = runBlocking {
        var fpCalls = 0
        val api = MiyousheApiClient(client { request ->
            when (request.url.pathSegments.last()) {
                "getFp" -> {
                    fpCalls++
                    assertEquals("bbs_cn", request.payload()["app_name"]!!.jsonPrimitive.content)
                    """{"retcode":0,"data":{"device_fp":"38d81ede0ecc5"}}"""
                }
                "loginByPassword" -> {
                    assertEquals("38d81ede0ecc5", request.header("x-rpc-device_fp"))
                    assertEquals("2.116.0", request.header("x-rpc-app_version"))
                    assertEquals("2.42.0", request.header("x-rpc-sdk_version"))
                    assertEquals("2", request.header("x-rpc-client_type"))
                    assertEquals("bll8iq97cem8", request.header("x-rpc-app_id"))
                    """{"retcode":0,"data":{"token":{"token":"v2_example"},"user_info":{"mid":"mid1"}}}"""
                }
                "getCookieAccountInfoBySToken" -> {
                    assertEquals("mid=mid1; stoken=v2_example", request.header("Cookie"))
                    """{"retcode":0,"data":{"uid":"42","cookie_token":"v2_c"}}"""
                }
                "exchange" -> """{"retcode":0,"data":{"token":{"token":"v2_l"}}}"""
                "getUserGameRolesByStoken" -> {
                    assertEquals("api-takumi.miyoushe.com", request.url.host)
                    assertEquals("bll8iq97cem8", request.header("x-rpc-verify_key"))
                    assertEquals("stoken=v2_example;mid=mid1;", request.header("Cookie"))
                    checkDs(request, MiyousheDsSigner.SALT_ROLES)
                    """{"retcode":0,"data":{"list":[{"game_biz":"nap_cn","game_uid":"1"},
                        {"game_biz":"hk4e_cn","game_uid":"500123456","region":"cn_qd01","level":60,
                        "region_name":"世界树","nickname":"旅行者"}]}}"""
                }
                else -> error("Unexpected endpoint")
            }
        })
        val login = api.submitPassport(PassportRequest(PassportOperation.PASSWORD_LOGIN, "user", "pass"))!!
        val full = api.exchangeSTokenForCredentials(login.accountId, login.stoken, login.mid)
        assertEquals("42", full.accountId)
        assertEquals("v2_c", full.cookieToken)
        assertEquals("v2_l", full.ltoken)
        assertEquals(listOf(role), api.getUserGenshinRoles(full))
        assertEquals(1, fpCalls)
    }

    @Test
    fun appQrSupportsConfirmedSessionWithoutAid() = runBlocking {
        val api = MiyousheApiClient(client { request ->
            if (request.url.pathSegments.last() == "getFp") {
                """{"retcode":0,"data":{"device_fp":"38d81ede0ecc5"}}"""
            } else {
                assertEquals("ddxf5dufpuyo", request.header("x-rpc-app_id"))
                assertEquals("3", request.header("x-rpc-client_type"))
                when (request.url.pathSegments.last()) {
                    "createQRLogin" -> """{"retcode":0,"data":{"ticket":"abc","url":"https://example.invalid/"}}"""
                    "queryQRLoginStatus" -> {
                        assertEquals("abc", request.payload()["ticket"]!!.jsonPrimitive.content)
                        """{"retcode":0,"data":{"status":"Confirmed","tokens":[{"token":"v2_example"}],"user_info":{"mid":"mid1"}}}"""
                    }
                    else -> error("Unexpected endpoint")
                }
            }
        })
        val confirmed = api.queryQrCode(api.fetchQrCode()) as QrLoginPollResult.Confirmed
        assertEquals("v2_example", confirmed.stoken)
        assertEquals("mid1", confirmed.mid)
    }

    private fun checkDs(request: Request, salt: String) {
        val ds = request.header("DS")!!
        val (seconds, nonce) = ds.split(',')
        assertTrue(nonce.matches(Regex("[a-zA-Z0-9]{6}")))
        assertEquals(ds, MiyousheDsSigner.createDs1(salt, seconds.toLong(), nonce))
    }

    @Test
    fun bindingDsAndGachaUrlMatchCnProtocolAndEncodeOnlyOnce() = runBlocking {
        assertEquals("1700000000,AbC123,db1a1a34e816060b1252ce4a7ca9ce70",
            MiyousheDsSigner.createDs1(MiyousheDsSigner.SALT_GACHA, 1700000000, "AbC123"))
        assertEquals("1700000000,AbC123,bbb9dce2948a5e64c6e4f794ea56c703",
            MiyousheDsSigner.createDs1(MiyousheDsSigner.SALT_ROLES, 1700000000, "AbC123"))
        val auth = GachaAuthKeyClient(client { request ->
            assertEquals("https://api-takumi.mihoyo.com/binding/api/genAuthKey", request.url.toString())
            assertEquals("5", request.header("x-rpc-client_type"))
            assertEquals("mid=mid1; stoken=v2_example", request.header("Cookie"))
            checkDs(request, MiyousheDsSigner.SALT_GACHA)
            assertEquals("""{"auth_appid":"webview_gacha","game_biz":"hk4e_cn","game_uid":"500123456","region":"cn_qd01"}""",
                request.payload().toString())
            """{"retcode":0,"data":{"authkey":"A+/="}}"""
        })
        val link = auth.generateUrl(credentials, role)
        assertEquals("https://public-operation-hk4e.mihoyo.com/gacha_info/api/getGachaLog?win_mode=fullscreen" +
            "&no_joypad_close=1&authkey_ver=1&sign_type=2&auth_appid=webview_gacha&init_type=301&lang=zh-cn" +
            "&device_type=mobile&plat_type=android&region=cn_qd01&authkey=A%2B%2F%3D&game_biz=hk4e_cn" +
            "&gacha_type=301&page=1&size=5&end_id=0", link)
        assertEquals("A+/=", GachaAuthKeyClient.extractAndValidateUrl(link).queryParameter("authkey"))
    }

    @Test
    fun missingAndExpiredSessionsDoNotEchoCredentials() = runBlocking {
        var count = 0
        val auth = GachaAuthKeyClient(client {
            count++
            """{"retcode":-100,"message":"v2_example"}"""
        })
        for (session in listOf(credentials.copy(stoken = ""), credentials.copy(mid = ""), credentials)) {
            val e = runCatching { auth.generateUrl(session, role) }.exceptionOrNull() as MiyousheApiException
            assertEquals(MiyousheApiException.Kind.COOKIE_EXPIRED, e.kind)
            assertFalse(e.message.contains("v2_example"))
        }
        assertEquals(1, count)
    }

    @Test
    fun refreshKeepsDeviceIdSeedAndSeedTimePaired() = runBlocking {
        val payloads = mutableListOf<Map<String, String>>()
        val api = MiyousheApiClient(client { request ->
            val payload = request.payload().mapValues { it.value.jsonPrimitive.content }
            payloads += payload
            """{"retcode":0,"data":{"device_fp":"38d81ede0ecc5"}}"""
        })
        val identity = api.ensureDeviceIdentity()
        assertEquals(identity, api.ensureDeviceIdentity())
        assertEquals(identity, api.ensureDeviceIdentity(forceRefreshFp = true))
        assertEquals(2, payloads.size)
        listOf("seed_id", "seed_time", "device_id", "bbs_device_id").forEach { key ->
            assertTrue(payloads.first().getValue(key).isNotEmpty())
            assertEquals(payloads.first()[key], payloads.last()[key])
        }
        assertEquals(identity.first, payloads.first()["device_id"])
        assertEquals(identity.second, payloads.last()["device_fp"])
    }

    @Test
    fun newDeviceAndMalformedResponsesCannotSucceedOrEchoServerText() {
        val input = PassportRequest(PassportOperation.PASSWORD_LOGIN, "account", "secret")
        for (response in listOf(
            """{"retcode":-3235,"message":"secret"}""",
            """{"retcode":0,"data":{"token":{"token":"secret"},"user_info":{}}}""",
            """{"retcode":-3101}""",
            """{"message":"secret"}""",
            "secret",
        )) {
            val error = runCatching { PassportProtocol.parseResponse(input, response, null) }
                .exceptionOrNull() as MiyousheApiException
            assertFalse(error.message.contains("secret"))
            if (error.retcode == -3235) assertTrue(error.message.contains("短信"))
        }
    }
}
