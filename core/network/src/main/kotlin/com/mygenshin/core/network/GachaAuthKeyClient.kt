package com.mygenshin.core.network

import com.mygenshin.core.model.GachaPoolType
import com.mygenshin.core.model.GachaRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Official CN Genshin Impact gacha history fetcher using a user-provided AuthKey URL
 * (`https://public-operation-hk4e.mihoyo.com/gacha_info/api/getGachaLog?...`).
 *
 * Security:
 * - Strictly restricts requests to verified official MiHoYo / HoYoverse HTTPS gacha endpoints.
 * - Never logs or echoes the `authkey` query parameter in errors.
 */
class GachaAuthKeyClient(
    private val httpClient: OkHttpClient = NetworkClients.standardApi,
    private val json: Json = YattaApiClient.defaultJson(),
) {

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
        )

        for (pool in poolsToFetch) {
            var endId = "0"
            var page = 1
            while (page <= MAX_PAGES_PER_POOL) {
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
                endId = parsed.lastId
                if (parsed.records.size < PAGE_SIZE || endId.isBlank()) break
                page++
                delay(PAGE_DELAY_MS)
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
            val msg = (root["message"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val friendly = when (retcode) {
                -101 -> "抽卡链接 authkey 已过期，请重新在游戏内打开祈愿历史记录获取最新链接"
                -100 -> "抽卡链接 authkey 无效，请检查是否复制完整"
                -110 -> "访问过于频繁，请稍候片刻再试"
                else -> "抽卡接口错误 ($retcode)${if (msg.isNotBlank()) ": $msg" else ""}"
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
            if (!parsed.isHttps || parsed.host.lowercase() !in ALLOWED_GACHA_HOSTS) {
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
