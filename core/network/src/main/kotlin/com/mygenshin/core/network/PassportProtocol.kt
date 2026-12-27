package com.mygenshin.core.network

import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.MiyousheCredentials
import com.mygenshin.core.model.PassportChallenge
import com.mygenshin.core.model.PassportOperation
import com.mygenshin.core.model.PassportProof
import com.mygenshin.core.model.PassportRequest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher

/** CN passport app protocol. Independent of the daily-note and sign-in client versions. */
internal object PassportProtocol {
    const val APP_VERSION = "2.116.0"
    const val SDK_VERSION = "2.42.0"
    const val USER_AGENT = "Mozilla/5.0 miHoYoBBS/$APP_VERSION MyGenshin/1.0"
    const val APP_BASE = "https://passport-api.mihoyo.com/account/ma-cn-passport/app/"
    private const val SEND_SMS = "https://passport-api.mihoyo.com/account/ma-cn-verifier/verifier/createLoginCaptcha"
    private const val PUBLIC_KEY =
        "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDDvekdPMHN3AYhm/vktJT+YJr7cI5DcsNKqdsx5DZX0gDuWFuIjzdwButrIYPNmRJ1G8ybDIF7oDW2eEpm5sMbL9zs9ExXCdvqrn51qELbqj0XxtMTIpaCHFSI50PfPpTFV9Xt/hmyVwokoOXFlAEgCn+QCgGs52bFoYMtyi+xEQIDAQAB"

    private val publicKey by lazy {
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_KEY)))
    }

    internal fun encrypt(value: String): String {
        val bytes = value.toByteArray()
        try {
            if (bytes.size !in 1..117) fail("账号或密码长度不正确")
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, publicKey)
            return Base64.getEncoder().encodeToString(cipher.doFinal(bytes))
        } finally {
            bytes.fill(0)
        }
    }

    fun request(input: PassportRequest, builder: Request.Builder): Request {
        val url = when (input.operation) {
            PassportOperation.SEND_SMS -> SEND_SMS
            PassportOperation.SMS_LOGIN -> APP_BASE + "loginByMobileCaptcha"
            PassportOperation.PASSWORD_LOGIN -> APP_BASE + "loginByPassword"
        }
        val body = buildJsonObject {
            if (input.operation == PassportOperation.PASSWORD_LOGIN) {
                put("account", encrypt(input.account))
                put("password", encrypt(input.secret))
            } else {
                require(input.account.matches(Regex("1[0-9]{10}")))
                put("mobile", encrypt(input.account))
                put("area_code", encrypt("+86"))
                if (input.operation == PassportOperation.SMS_LOGIN) {
                    require(input.secret.matches(Regex("[0-9]{6}")))
                    put("action_type", "login_by_mobile_captcha")
                    put("captcha", input.secret)
                }
            }
        }
        if (input.operation != PassportOperation.SEND_SMS) builder.header("x-rpc-sys_version", "16.1")
        if (input.operation != PassportOperation.SMS_LOGIN || input.proof != null) {
            builder.header("x-rpc-aigis", input.proof?.let(::aigis).orEmpty())
        }
        return builder.url(url).post(body.toString().toRequestBody("application/json".toMediaType())).build()
    }

    fun headers(builder: Request.Builder, deviceId: String, qr: Boolean = false): Request.Builder {
        builder.header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .header("x-rpc-device_id", deviceId)
            .header("x-rpc-app_id", if (qr) "ddxf5dufpuyo" else MiyousheDsSigner.BBS_APP_ID)
            .header("x-rpc-client_type", if (qr) "3" else "2")
        if (!qr) {
            builder.header("x-rpc-game_biz", "bbs_cn")
                .header("x-rpc-app_version", APP_VERSION)
                .header("x-rpc-sdk_version", SDK_VERSION)
                .header("x-rpc-account_version", SDK_VERSION)
        }
        return builder
    }

    private fun aigis(proof: PassportProof): String {
        val result = parseObject(proof.validationJson)
        require(proof.sessionId.matches(identifier))
        require(listOf("lot_number", "captcha_output", "pass_token", "gen_time").all { result.str(it).isNotBlank() })
        return proof.sessionId + ";" + Base64.getEncoder().encodeToString(proof.validationJson.toByteArray())
    }

    private val identifier = Regex("[a-zA-Z0-9_.:-]{1,256}")

    private fun parseObject(raw: String): JsonObject =
        runCatching { Json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: fail("登录响应异常，请重试")

    private fun JsonObject.str(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun parseResponse(input: PassportRequest, raw: String, aigis: String?): MiyousheCredentials? {
        val root = parseObject(raw)
        when (val code = root.str("retcode").toIntOrNull()) {
            0 -> Unit
            -3235 -> fail("新设备需要验证身份，请切换到短信登录", code)
            -3101 -> {
                if (input.proof != null || aigis.isNullOrBlank()) fail("安全验证未通过，请重新操作", code)
                val header = parseObject(aigis)
                val data = header["data"] as? JsonObject ?: parseObject(header.str("data"))
                val session = header.str("session_id")
                val gt = data.str("gt")
                val risk = data.str("risk_type")
                if (data.str("success") != "1" || data.str("use_v4") != "true" ||
                    !session.matches(identifier) || !gt.matches(identifier) || (risk.isNotEmpty() && !risk.matches(identifier))
                ) fail("此验证方式暂不支持，请尝试扫码登录", code)
                throw PassportChallenge(session, gt, risk)
            }
            null -> fail("登录响应异常，请重试")
            else -> fail("请求失败（$code），请检查登录信息或稍后再试", code)
        }
        if (input.operation == PassportOperation.SEND_SMS) return null
        val data = root["data"] as? JsonObject ?: fail("登录凭证缺失")
        val info = data["user_info"] as? JsonObject ?: fail("登录账号信息缺失")
        val token = (data["token"] as? JsonObject)?.str("token").orEmpty()
        val mid = info.str("mid")
        if (token.isBlank() || mid.isBlank()) fail("未取得抽卡授权，请尝试扫码登录")
        return MiyousheCredentials(accountId = info.str("aid"), mid = mid, stoken = token)
    }

    private fun fail(message: String, code: Int = 0): Nothing =
        throw MiyousheApiException(MiyousheApiException.Kind.NETWORK_OR_API_ERROR, code, message)
}
