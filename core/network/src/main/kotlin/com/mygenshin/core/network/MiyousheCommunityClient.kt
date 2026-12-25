package com.mygenshin.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class ObcSearchHit(
    val id: String,
    val title: String,
    val summary: String,
    val channel: String,
)

data class ObcEntryExcerpt(
    val id: String,
    val title: String,
    val desc: String,
    val content: String,
    val totalChars: Int,
    val truncated: Boolean,
    val offset: Int = 0,
    val nextOffset: Int? = null,
)

data class CommunityPostHit(
    val postId: String,
    val title: String,
    val author: String,
    val likes: Int,
    val replies: Int,
    val createdAtEpochSec: Long,
    val snippet: String,
)

data class CommunityPostExcerpt(
    val postId: String,
    val title: String,
    val author: String,
    val likes: Int,
    val replies: Int,
    val content: String,
    val totalChars: Int,
    val truncated: Boolean,
    val offset: Int = 0,
    val nextOffset: Int? = null,
)

/**
 * Zero-key, read-only client for public Genshin Impact CN official & community knowledge endpoints:
 * 1. Miyoushe Observatory Wiki (观测枢 Wiki: `ys_obc` search + `hoyowiki/genshin/wapi/entry_page`)
 * 2. Miyoushe Genshin BBS public theorycrafting & guide posts (`bbs-api.miyoushe.com/post/wapi/`)
 *
 * Requires NO login cookies, NO third-party search API key, and NO anti-bot bypass.
 */
class MiyousheCommunityClient(
    private val httpClient: OkHttpClient = YattaApiClient.defaultOkHttpClient(),
    private val json: Json = YattaApiClient.defaultJson(),
) {
    private data class CachedText(
        val title: String,
        val meta1: String, // desc or author
        val metaInt1: Int,
        val metaInt2: Int,
        val cleanedText: String,
        val fetchedAtMillis: Long,
    )

    private val cacheMutex = Mutex()
    private val obcCache = LinkedHashMap<String, CachedText>()
    private val postCache = LinkedHashMap<String, CachedText>()

    // ======================== 1. Miyoushe Observatory (OBC) Wiki ========================

    suspend fun searchObcWiki(query: String, limit: Int = 6): List<ObcSearchHit> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val maxResults = limit.coerceIn(1, 12)
        val url = OBC_SEARCH_URL.toHttpUrl().newBuilder()
            .addQueryParameter("app_sn", "ys_obc")
            .addQueryParameter("keyword", clean)
            .build()
        val root = executeGetJson(url.toString(), referer = OBC_REFERER)
        if (root.int("retcode", -1) != 0) {
            throw IOException("观测枢搜索失败 (${root.str("message").ifBlank { "retcode=${root.int("retcode")}" }})")
        }
        val list = (root["data"] as? JsonObject)?.get("list") as? JsonArray ?: return@withContext emptyList()
        parseObcSearchHits(list).take(maxResults)
    }

    suspend fun fetchObcEntry(
        entryId: String,
        keyword: String = "",
        offset: Int = 0,
        maxChars: Int = DEFAULT_MAX_CHARS,
    ): ObcEntryExcerpt = withContext(Dispatchers.IO) {
        val cleanId = entryId.trim()
        require(cleanId.isNotEmpty()) { "观测枢词条 ID 不能为空" }
        val now = System.currentTimeMillis()
        val cached = cacheMutex.withLock {
            obcCache[cleanId]?.takeIf { now - it.fetchedAtMillis < CACHE_TTL_MS }
        }
        val entry = cached ?: run {
            val url = OBC_ENTRY_URL.toHttpUrl().newBuilder()
                .addQueryParameter("entry_page_id", cleanId)
                .build()
            val root = executeGetJson(url.toString(), referer = OBC_REFERER)
            if (root.int("retcode", -1) != 0) {
                throw IOException("观测枢词条读取失败 (${root.str("message").ifBlank { "retcode=${root.int("retcode")}" }})")
            }
            val page = (root["data"] as? JsonObject)?.get("page") as? JsonObject
                ?: throw IOException("观测枢词条 #$cleanId 不存在")
            val title = page.str("name").ifBlank { "词条 #$cleanId" }
            val desc = cleanRichHtml(page.str("desc"))
            val modules = page["modules"] as? JsonArray
            val bodyText = extractObcModulesText(modules, json)
            val created = CachedText(
                title = title,
                meta1 = desc,
                metaInt1 = 0,
                metaInt2 = 0,
                cleanedText = bodyText,
                fetchedAtMillis = now,
            )
            cacheMutex.withLock {
                if (obcCache.size >= 32) {
                    obcCache.keys.firstOrNull()?.let { obcCache.remove(it) }
                }
                obcCache[cleanId] = created
            }
            created
        }

        val (slice, truncated, nextOffset, appliedOffset) = sliceContent(
            cleaned = entry.cleanedText,
            keyword = keyword.trim(),
            offset = offset,
            maxChars = maxChars.coerceIn(800, 16_000),
        )
        ObcEntryExcerpt(
            id = cleanId,
            title = entry.title,
            desc = entry.meta1,
            content = slice,
            totalChars = entry.cleanedText.length,
            truncated = truncated,
            offset = appliedOffset,
            nextOffset = nextOffset,
        )
    }

    // ======================== 2. Miyoushe Genshin BBS Public Posts ========================

    suspend fun searchCommunityPosts(query: String, limit: Int = 6): List<CommunityPostHit> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        val maxResults = limit.coerceIn(1, 12)
        val url = BBS_SEARCH_URL.toHttpUrl().newBuilder()
            .addQueryParameter("gids", "2")
            .addQueryParameter("size", maxResults.coerceAtLeast(8).toString())
            .addQueryParameter("keyword", clean)
            .build()
        val root = executeGetJson(url.toString(), referer = BBS_REFERER)
        if (root.int("retcode", -1) != 0) {
            throw IOException("米游社帖子搜索失败 (${root.str("message").ifBlank { "retcode=${root.int("retcode")}" }})")
        }
        val posts = (root["data"] as? JsonObject)?.get("posts") as? JsonArray ?: return@withContext emptyList()
        parseCommunityPostHits(posts)
            .sortedByDescending { it.likes }
            .take(maxResults)
    }

    suspend fun fetchCommunityPost(
        postId: String,
        keyword: String = "",
        offset: Int = 0,
        maxChars: Int = DEFAULT_MAX_CHARS,
    ): CommunityPostExcerpt = withContext(Dispatchers.IO) {
        val cleanId = postId.trim()
        require(cleanId.isNotEmpty()) { "帖子 ID 不能为空" }
        val now = System.currentTimeMillis()
        val cached = cacheMutex.withLock {
            postCache[cleanId]?.takeIf { now - it.fetchedAtMillis < CACHE_TTL_MS }
        }
        val entry = cached ?: run {
            val url = BBS_POST_FULL_URL.toHttpUrl().newBuilder()
                .addQueryParameter("gids", "2")
                .addQueryParameter("post_id", cleanId)
                .build()
            val root = executeGetJson(url.toString(), referer = BBS_REFERER)
            if (root.int("retcode", -1) != 0) {
                throw IOException("米游社帖子读取失败 (${root.str("message").ifBlank { "retcode=${root.int("retcode")}" }})")
            }
            val wrap = (root["data"] as? JsonObject)?.get("post") as? JsonObject
                ?: throw IOException("未找到帖子 #$cleanId")
            val postObj = wrap["post"] as? JsonObject ?: throw IOException("帖子数据缺失")
            val userObj = wrap["user"] as? JsonObject
            val statObj = wrap["stat"] as? JsonObject
            val title = postObj.str("subject").ifBlank { "帖子 #$cleanId" }
            val author = userObj?.str("nickname").orEmpty()
            val likes = statObj?.int("like_num") ?: 0
            val replies = statObj?.int("reply_num") ?: 0
            val rawHtml = postObj.str("content")
            val cleaned = cleanRichHtml(rawHtml).ifBlank {
                extractStructuredContentText(postObj.str("structured_content"), json)
            }
            val created = CachedText(
                title = title,
                meta1 = author,
                metaInt1 = likes,
                metaInt2 = replies,
                cleanedText = cleaned,
                fetchedAtMillis = now,
            )
            cacheMutex.withLock {
                if (postCache.size >= 32) {
                    postCache.keys.firstOrNull()?.let { postCache.remove(it) }
                }
                postCache[cleanId] = created
            }
            created
        }

        val (slice, truncated, nextOffset, appliedOffset) = sliceContent(
            cleaned = entry.cleanedText,
            keyword = keyword.trim(),
            offset = offset,
            maxChars = maxChars.coerceIn(800, 16_000),
        )
        CommunityPostExcerpt(
            postId = cleanId,
            title = entry.title,
            author = entry.meta1,
            likes = entry.metaInt1,
            replies = entry.metaInt2,
            content = slice,
            totalChars = entry.cleanedText.length,
            truncated = truncated,
            offset = appliedOffset,
            nextOffset = nextOffset,
        )
    }

    private fun executeGetJson(url: String, referer: String): JsonObject {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", referer)
            .header("Origin", referer.trimEnd('/'))
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("HTTP ${resp.code} for $url")
            }
            val body = resp.body.string()
            if (body.isBlank()) throw IOException("响应内容为空")
            return json.parseToJsonElement(body).jsonObject
        }
    }

    companion object {
        private const val OBC_SEARCH_URL = "https://api-takumi.mihoyo.com/common/blackboard/ys_obc/v1/search/content"
        private const val OBC_ENTRY_URL = "https://api-takumi-static.mihoyo.com/hoyowiki/genshin/wapi/entry_page"
        private const val BBS_SEARCH_URL = "https://bbs-api.miyoushe.com/post/wapi/searchPosts"
        private const val BBS_POST_FULL_URL = "https://bbs-api.miyoushe.com/post/wapi/getPostFull"
        private const val OBC_REFERER = "https://bbs.mihoyo.com/"
        private const val BBS_REFERER = "https://www.miyoushe.com/"
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36"
        private const val CACHE_TTL_MS = 15 * 60 * 1000L
        private const val DEFAULT_MAX_CHARS = 10_000

        private val BLOCK_BREAK_REGEX = Regex("""</?(?:p|div|li|tr|h[1-6]|blockquote|section|hr)[^>]*>""", RegexOption.IGNORE_CASE)
        private val CELL_BREAK_REGEX = Regex("""</t[dh]>""", RegexOption.IGNORE_CASE)
        private val BR_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
        private val SCRIPT_STYLE_REGEX = Regex("""<(?:script|style)[^>]*>.*?</(?:script|style)>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val MULTI_SPACE_REGEX = Regex("""[ \t\u3000]{2,}""")
        private val MULTI_NEWLINE_REGEX = Regex("""\n{3,}""")
        private val KEYWORD_SPLIT_REGEX = Regex("""[\s,，、/+|]+""")

        internal fun parseObcSearchHits(list: JsonArray): List<ObcSearchHit> = list.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val title = obj.str("title").trim()
            if (id.isEmpty() || title.isEmpty()) return@mapNotNull null
            val channels = obj["channels"] as? JsonArray
            val chName = (channels?.firstOrNull() as? JsonObject)?.str("name").orEmpty()
            ObcSearchHit(
                id = id,
                title = title,
                summary = cleanRichHtml(obj.str("summary")).take(160),
                channel = chName,
            )
        }

        internal fun parseCommunityPostHits(posts: JsonArray): List<CommunityPostHit> = posts.mapNotNull { el ->
            val wrap = el as? JsonObject ?: return@mapNotNull null
            val post = wrap["post"] as? JsonObject ?: return@mapNotNull null
            val user = wrap["user"] as? JsonObject
            val stat = wrap["stat"] as? JsonObject
            val postId = post.str("post_id").trim()
            val title = post.str("subject").trim()
            if (postId.isEmpty() || title.isEmpty()) return@mapNotNull null
            val rawSnippet = post.str("content")
            val snippet = cleanRichHtml(rawSnippet)
                .replace("\n", " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
                .take(200)
            CommunityPostHit(
                postId = postId,
                title = title,
                author = user?.str("nickname").orEmpty(),
                likes = stat?.int("like_num") ?: 0,
                replies = stat?.int("reply_num") ?: 0,
                createdAtEpochSec = post.long("created_at"),
                snippet = snippet,
            )
        }

        internal fun cleanRichHtml(raw: String): String {
            if (raw.isBlank()) return ""
            return raw
                .replace("\r\n", "\n")
                .replace(SCRIPT_STYLE_REGEX, "")
                .replace(BR_REGEX, "\n")
                .replace(CELL_BREAK_REGEX, " | ")
                .replace(BLOCK_BREAK_REGEX, "\n")
                .replace(HTML_TAG_REGEX, "")
                .replace("&nbsp;", " ")
                .replace("&#160;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&mdash;", "—")
                .lines()
                .map { it.replace(MULTI_SPACE_REGEX, " ").trim() }
                .filter { it.isNotEmpty() && it != "[图片]" }
                .joinToString("\n")
                .replace(MULTI_NEWLINE_REGEX, "\n\n")
                .trim()
        }

        /**
         * Recursively extracts readable text from Miyoushe OBC `entry_page.modules[]` JSON blocks.
         */
        internal fun extractObcModulesText(modules: JsonArray?, json: Json): String {
            if (modules == null || modules.isEmpty()) return ""
            val sb = StringBuilder()
            for (modEl in modules) {
                val mod = modEl as? JsonObject ?: continue
                val modName = mod.str("name").trim()
                val modText = StringBuilder()
                val components = mod["components"] as? JsonArray ?: continue
                for (compEl in components) {
                    val comp = compEl as? JsonObject ?: continue
                    val dataStr = comp.str("data")
                    if (dataStr.isBlank()) continue
                    val parsed = runCatching { json.parseToJsonElement(dataStr) }.getOrNull() ?: continue
                    collectReadableJsonText(parsed, modText, depth = 0)
                }
                val cleanedMod = modText.toString().trim()
                if (cleanedMod.isNotEmpty()) {
                    if (modName.isNotEmpty()) {
                        sb.append("## ").append(modName).append('\n')
                    }
                    sb.append(cleanedMod).append("\n\n")
                }
            }
            return sb.toString().replace(MULTI_NEWLINE_REGEX, "\n\n").trim()
        }

        private fun collectReadableJsonText(el: JsonElement, out: StringBuilder, depth: Int) {
            if (depth > 8 || out.length > 40_000) return
            when (el) {
                is JsonObject -> {
                    // Key-value pair common in OBC attribute cards
                    val k = (el["key"] as? JsonPrimitive)?.contentOrNull?.trim()
                    val v = el["value"]
                    if (!k.isNullOrEmpty() && v is JsonArray) {
                        val vals = v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.let(::cleanRichHtml) }
                            .filter { it.isNotEmpty() }
                        if (vals.isNotEmpty()) {
                            out.append(k).append("：").append(vals.joinToString(" / ")).append('\n')
                            return
                        }
                    }
                    for ((prop, child) in el.entries) {
                        if (prop in SKIP_JSON_KEYS) continue
                        if (child is JsonPrimitive && child.isString) {
                            val s = child.contentOrNull.orEmpty()
                            if (s.startsWith("http://") || s.startsWith("https://")) continue
                            if (prop in TEXT_JSON_KEYS || s.contains("<p") || s.length >= 12) {
                                val cleaned = cleanRichHtml(s)
                                if (cleaned.isNotEmpty()) {
                                    out.append(cleaned).append('\n')
                                }
                            }
                        } else {
                            collectReadableJsonText(child, out, depth + 1)
                        }
                    }
                }
                is JsonArray -> {
                    el.forEach { collectReadableJsonText(it, out, depth + 1) }
                }
                else -> Unit
            }
        }

        internal fun extractStructuredContentText(rawJson: String, json: Json): String {
            if (rawJson.isBlank()) return ""
            val arr = runCatching { json.parseToJsonElement(rawJson) as? JsonArray }.getOrNull() ?: return ""
            val sb = StringBuilder()
            for (el in arr) {
                val obj = el as? JsonObject ?: continue
                val insert = obj["insert"]
                if (insert is JsonPrimitive && insert.isString) {
                    sb.append(insert.content)
                }
            }
            return sb.toString()
                .replace(MULTI_SPACE_REGEX, " ")
                .replace(MULTI_NEWLINE_REGEX, "\n\n")
                .trim()
        }

        internal data class SliceResult(
            val text: String,
            val truncated: Boolean,
            val nextOffset: Int?,
            val appliedOffset: Int,
        )

        internal fun sliceContent(
            cleaned: String,
            keyword: String,
            offset: Int,
            maxChars: Int,
        ): SliceResult {
            val safeOffset = offset.coerceIn(0, cleaned.length)
            if (keyword.isBlank()) {
                val slice = cleaned.substring(safeOffset, (safeOffset + maxChars).coerceAtMost(cleaned.length))
                val next = if (safeOffset + slice.length < cleaned.length) safeOffset + slice.length else null
                return SliceResult(slice, next != null, next, safeOffset)
            }
            if (cleaned.length <= maxChars) {
                return SliceResult(cleaned, false, null, 0)
            }
            val terms = keyword.split(KEYWORD_SPLIT_REGEX).map { it.trim() }.filter { it.isNotEmpty() }
            if (terms.isEmpty()) {
                val slice = cleaned.take(maxChars)
                return SliceResult(slice, cleaned.length > maxChars, slice.length.takeIf { it < cleaned.length }, 0)
            }
            val lines = cleaned.lines()
            val keep = BooleanArray(lines.size)
            var hits = 0
            for (i in lines.indices) {
                if (terms.any { lines[i].contains(it, ignoreCase = true) }) {
                    hits++
                    val from = (i - 2).coerceAtLeast(0)
                    val to = (i + 4).coerceAtMost(lines.lastIndex)
                    for (k in from..to) keep[k] = true
                }
            }
            if (hits == 0) {
                val slice = cleaned.take(maxChars)
                return SliceResult(slice, true, slice.length, 0)
            }
            val sb = StringBuilder()
            var last = -2
            for (i in lines.indices) {
                if (!keep[i]) continue
                if (last >= 0 && i > last + 1) sb.appendLine("…")
                sb.appendLine(lines[i])
                last = i
                if (sb.length >= maxChars) break
            }
            val res = sb.toString().trim().take(maxChars)
            return SliceResult(res, true, null, 0)
        }

        private val SKIP_JSON_KEYS = setOf(
            "icon_url", "img_url", "image_url", "header_img_url", "id", "ep_id",
            "component_id", "style", "layout", "color", "font_color", "bg_color",
        )
        private val TEXT_JSON_KEYS = setOf(
            "rich_text", "text", "title", "desc", "description", "content", "summary", "name", "tab_name",
        )

        private fun JsonObject.str(key: String): String =
            (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

        private fun JsonObject.int(key: String, default: Int = 0): Int =
            (this[key] as? JsonPrimitive)?.intOrNull ?: default

        private fun JsonObject.long(key: String, default: Long = 0L): Long =
            (this[key] as? JsonPrimitive)?.longOrNull ?: default
    }
}
