package com.mygenshin.core.network

import com.mygenshin.core.model.GachaPoolType
import com.mygenshin.core.model.GachaRecord
import com.mygenshin.core.model.GenshinGameRole
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.MiyousheCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * CN account authorization and Genshin Impact gacha history import from official URLs
 * (`https://public-operation-hk4e.mihoyo.com/gacha_info/api/getGachaLog?...`).
 *
 * Security:
 * - Strictly restricts requests to verified official MiHoYo / HoYoverse HTTPS gacha endpoints.
 * - Never logs or echoes the `authkey` query parameter in errors.
 */
class GachaAuthKeyClient(
    httpClient: OkHttpClient = NetworkClients.standardApi,
    private val json: Json = YattaApiClient.defaultJson(),
) {

    private val httpClient = httpClient.newBuilder().followRedirects(false).build()

    suspend fun generateUrl(credentials: MiyousheCredentials, role: GenshinGameRole): String =
        withContext(Dispatchers.IO) {
            if (credentials.stoken.isBlank() || credentials.mid.isBlank()) {
                throw MiyousheApiException(
                    MiyousheApiException.Kind.COOKIE_EXPIRED,
                    message = "此账号缺少抽卡授权，请用扫码、短信或密码重新登录",
                )
            }
            require(role.server.startsWith("cn_") && role.gameUid.toLongOrNull() != null)
            val payload = buildJsonObject {
                put("auth_appid", "webview_gacha")
                put("game_biz", "hk4e_cn")
                put("game_uid", role.gameUid)
                put("region", role.server)
            }
            val request = Request.Builder()
                .url("https://api-takumi.mihoyo.com/binding/api/genAuthKey")
                .header("User-Agent", PassportProtocol.USER_AGENT)
                .header("Cookie", "mid=${credentials.mid}; stoken=${credentials.stoken}")
                .header("x-rpc-client_type", "5")
                .header("x-rpc-app_version", PassportProtocol.APP_VERSION)
                .header("DS", MiyousheDsSigner.bindingDs(MiyousheDsSigner.SALT_GACHA))
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val root = httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("抽卡授权接口 HTTP ${response.code}")
                val raw = response.body.string()
                runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
                    ?: throw IOException("抽卡授权响应异常")
            }
            val code = root.str("retcode").toIntOrNull()
            if (code != 0) {
                throw MiyousheApiException(
                    when (code) {
                        -100, -101, 10001 -> MiyousheApiException.Kind.COOKIE_EXPIRED
                        -110, 10101 -> MiyousheApiException.Kind.RATE_LIMITED
                        else -> MiyousheApiException.Kind.NETWORK_OR_API_ERROR
                    },
                    code ?: -1,
                    when (code) {
                        -100, -101, 10001 -> "抽卡授权已失效，请用扫码、短信或密码重新登录"
                        -110, 10101 -> "获取抽卡授权过于频繁，请稍后再试"
                        else -> "未能获取抽卡授权（${code ?: "响应异常"}），请重新登录或稍后再试"
                    },
                )
            }
            val key = (root["data"] as? JsonObject)?.str("authkey").orEmpty()
            if (key.isEmpty()) throw IOException("未返回抽卡授权")
            "https://public-operation-hk4e.mihoyo.com/gacha_info/api/getGachaLog".toHttpUrl().newBuilder()
                .addQueryParameter("win_mode", "fullscreen")
                .addQueryParameter("no_joypad_close", "1")
                .addQueryParameter("authkey_ver", "1")
                .addQueryParameter("sign_type", "2")
                .addQueryParameter("auth_appid", "webview_gacha")
                .addQueryParameter("init_type", "301")
                .addQueryParameter("lang", "zh-cn")
                .addQueryParameter("device_type", "mobile")
                .addQueryParameter("plat_type", "android")
                .addQueryParameter("region", role.server)
                .addQueryParameter("authkey", key)
                .addQueryParameter("game_biz", "hk4e_cn")
                .addQueryParameter("gacha_type", "301")
                .addQueryParameter("page", "1")
                .addQueryParameter("size", "5")
                .addQueryParameter("end_id", "0")
                .build().toString()
        }

    suspend fun fetchAllPools(
        rawInput: String,
        onProgress: (String) -> Unit = {},
    ): List<GachaRecord> = withContext(Dispatchers.IO) {
        val baseUrl = extractAndValidateUrl(rawInput)
        val allRecords = mutableListOf<GachaRecord>()
        val poolsToFetch = listOf(
            GachaPoolType.CHARACTER_EVENT,
            GachaPoolType.WEAPON_EVENT,
            GachaPoolType.PERMANENT,
            GachaPoolType.CHRONICLED,
            GachaPoolType.NOVICE,
        )

        for (pool in poolsToFetch) {
            var endId = "0"
            var page = 1
            while (page <= MAX_PAGES_PER_POOL) {
                if (page > 1 || pool != poolsToFetch.first()) delay(PAGE_DELAY_MS)
                onProgress("正在拉取 ${pool.displayName}（第 $page 页，已获取 ${allRecords.size} 条）…")
                val pageUrl = buildPageUrl(baseUrl, pool.uigfCode, page, endId)
                val req = Request.Builder()
                    .url(pageUrl)
                    .get()
                    .header("User-Agent", USER_AGENT)
                    .build()
                val bodyStr = httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("抽卡记录接口 HTTP ${resp.code}")
                    }
                    resp.body.string()
                }
                val parsed = parseGachaLogPage(bodyStr, fallbackGachaType = pool.uigfCode)
                if (parsed.records.isEmpty()) break
                allRecords += parsed.records
                if (parsed.records.size < PAGE_SIZE) break
                if (parsed.lastId == endId || page == MAX_PAGES_PER_POOL) {
                    throw IOException("抽卡记录分页异常，已停止同步")
                }
                endId = parsed.lastId
                page++
            }
        }
        allRecords
    }

    internal data class GachaPageResult(
        val records: List<GachaRecord>,
        val lastId: String,
    )

    internal fun parseGachaLogPage(bodyStr: String, fallbackGachaType: String): GachaPageResult {
        val root = runCatching { json.parseToJsonElement(bodyStr).jsonObject }.getOrNull()
            ?: throw IOException("抽卡记录返回非法的 JSON 格式")
        val retcode = (root["retcode"] as? JsonPrimitive)?.intOrNull ?: -1
        if (retcode != 0) {
            val friendly = when (retcode) {
                -101 -> "抽卡链接 authkey 已过期，请重新在游戏内打开祈愿历史记录获取最新链接"
                -100 -> "抽卡链接 authkey 无效，请检查是否复制完整"
                -110 -> "访问过于频繁，请稍候片刻再试"
                else -> "抽卡接口错误 ($retcode)"
            }
            throw IOException(friendly)
        }
        val dataObj = root["data"] as? JsonObject ?: return GachaPageResult(emptyList(), "")
        val list = dataObj["list"] as? JsonArray ?: return GachaPageResult(emptyList(), "")
        val records = list.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj.str("id")
            val uid = obj.str("uid")
            val name = obj.str("name")
            if (id.isBlank() || uid.isBlank() || name.isBlank()) return@mapNotNull null
            val gachaType = obj.str("gacha_type").ifBlank { fallbackGachaType }
            val uigfType = if (gachaType == "400") "301" else gachaType
            val rank = obj.str("rank_type").toIntOrNull()?.coerceIn(3, 5) ?: 3
            GachaRecord(
                id = id,
                uid = uid,
                gachaType = gachaType,
                uigfGachaType = uigfType,
                itemId = obj.str("item_id"),
                name = name,
                itemType = obj.str("item_type").ifBlank { "角色" },
                rankType = rank,
                time = obj.str("time"),
            )
        }
        val lastId = records.lastOrNull()?.id.orEmpty()
        return GachaPageResult(records, lastId)
    }

    private fun buildPageUrl(baseUrl: HttpUrl, gachaType: String, page: Int, endId: String): HttpUrl =
        baseUrl.newBuilder()
            .setQueryParameter("gacha_type", gachaType)
            .setQueryParameter("page", page.toString())
            .setQueryParameter("size", PAGE_SIZE.toString())
            .setQueryParameter("end_id", endId)
            .build()

    private fun JsonObject.str(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

    companion object {
        private const val PAGE_SIZE = 20
        private const val MAX_PAGES_PER_POOL = 200
        private const val PAGE_DELAY_MS = 260L
        private const val USER_AGENT = "MyGenshin/1.0"

        private val URL_EXTRACT_REGEX = Regex("""https://[^\s"'<>]+""")
        private val ALLOWED_GACHA_HOSTS = setOf(
            "public-operation-hk4e.mihoyo.com",
            "hk4e-api.mihoyo.com",
            "public-operation-hk4e-sg.hoyoverse.com",
            "hk4e-api-os.hoyoverse.com",
        )

        fun looksLikeGachaUrl(rawInput: String): Boolean {
            val candidate = URL_EXTRACT_REGEX.find(rawInput)?.value ?: return false
            return candidate.contains("authkey=", ignoreCase = true)
        }

        fun extractAndValidateUrl(rawInput: String): HttpUrl {
            val extracted = URL_EXTRACT_REGEX.find(rawInput.trim())?.value
                ?: throw IllegalArgumentException("未检测到有效的 HTTPS 抽卡记录链接")
            val parsed = extracted.toHttpUrlOrNull()
                ?: throw IllegalArgumentException("抽卡记录链接格式无法解析")
            if (!parsed.isHttps || parsed.port != 443 || parsed.username.isNotEmpty() ||
                parsed.password.isNotEmpty() || parsed.host.lowercase() !in ALLOWED_GACHA_HOSTS) {
                throw IllegalArgumentException("仅支持米哈游官方抽卡记录域名（${parsed.host} 不在安全白名单内）")
            }
            if (parsed.queryParameter("authkey").isNullOrBlank()) {
                throw IllegalArgumentException("链接缺少 authkey 参数，请确保完整复制抽卡链接")
            }
            val apiPath = "/gacha_info/api/getGachaLog"
            return parsed.newBuilder()
                .encodedPath(apiPath)
                .fragment(null)
                .build()
        }
    }
}
