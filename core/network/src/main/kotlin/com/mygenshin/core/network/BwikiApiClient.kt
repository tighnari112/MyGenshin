package com.mygenshin.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class BwikiSearchHit(
    val title: String,
    val snippet: String,
)

data class BwikiSectionMeta(
    val heading: String,
    val offset: Int,
    val length: Int,
)

data class BwikiPageExcerpt(
    val title: String,
    val matchedKeyword: String,
    val content: String,
    val totalChars: Int,
    val truncated: Boolean,
    val offset: Int = 0,
    val nextOffset: Int? = null,
    val sections: List<BwikiSectionMeta> = emptyList(),
)

/**
 * Lightweight read-only client for Bilibili Genshin Wiki (BWIKI) public MediaWiki API.
 *
 * Supplies authoritative Chinese game mechanics, elemental reaction formulas (including 6.x/7.x
 * Lunar & Star-shining reactions such as 星扩散 / 星超导 / 极星辉域 / 星辉风旋), in-game tutorials,
 * ICD rules, and damage multiplier documentation that structured entity APIs (Yatta / Snap) omit.
 */
class BwikiApiClient(
    private val httpClient: OkHttpClient = YattaApiClient.defaultOkHttpClient(),
    private val json: Json = YattaApiClient.defaultJson(),
    private val apiUrl: String = DEFAULT_API_URL,
) {
    private data class CachedPage(
        val title: String,
        val cleanedText: String,
        val fetchedAtMillis: Long,
    )

    private val cacheMutex = Mutex()
    private val pageCache = LinkedHashMap<String, CachedPage>()

    suspend fun searchPages(query: String, limit: Int = 6): List<BwikiSearchHit> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()
        val maxResults = limit.coerceIn(1, 12)
        val primaryHits = runCatching { executeSingleSearch(cleanQuery, maxResults) }.getOrDefault(emptyList())
        val ordered = LinkedHashMap<String, BwikiSearchHit>()
        // Always prioritize exact-query MediaWiki relevance order; exact/substring title hits rise first
        primaryHits
            .sortedByDescending { hit ->
                when {
                    hit.title.equals(cleanQuery, ignoreCase = true) -> 2
                    hit.title.contains(cleanQuery, ignoreCase = true) -> 1
                    else -> 0
                }
            }
            .forEach { ordered.putIfAbsent(it.title, it) }

        // Only invoke degraded fallback queries when the primary exact query had sparse hits (< 3)
        if (ordered.size < 3) {
            val fallbacks = buildSearchFallbackQueries(cleanQuery).drop(1)
            val fallbackPool = LinkedHashMap<String, BwikiSearchHit>()
            for (q in fallbacks) {
                val batch = runCatching { executeSingleSearch(q, maxResults) }.getOrDefault(emptyList())
                batch.forEach { hit ->
                    if (!ordered.containsKey(hit.title)) {
                        fallbackPool.putIfAbsent(hit.title, hit)
                    }
                }
                if (ordered.size + fallbackPool.size >= maxResults * 2) break
            }
            fallbackPool.values
                .sortedByDescending { hit ->
                    var score = 0
                    fallbacks.forEach { t ->
                        if (hit.title.equals(t, ignoreCase = true)) score += 40
                        else if (hit.title.contains(t, ignoreCase = true)) score += 20
                    }
                    score
                }
                .forEach { ordered.putIfAbsent(it.title, it) }
        }
        ordered.values.take(maxResults)
    }

    private fun executeSingleSearch(query: String, limit: Int): List<BwikiSearchHit> {
        val url = apiUrl.toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("list", "search")
            .addQueryParameter("srsearch", query)
            .addQueryParameter("srlimit", limit.toString())
            .addQueryParameter("format", "json")
            .build()
        val root = executeGetJson(url.toString())
        val searchArr = (root["query"] as? JsonObject)?.get("search") as? JsonArray ?: return emptyList()
        return searchArr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val title = (obj["title"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (title.isEmpty()) return@mapNotNull null
            val rawSnippet = (obj["snippet"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            BwikiSearchHit(
                title = title,
                snippet = stripHtmlTags(rawSnippet).replace(MULTI_SPACE_REGEX, " ").trim(),
            )
        }
    }

    suspend fun fetchPageContent(
        title: String,
        keyword: String = "",
        section: String = "",
        offset: Int = 0,
        maxChars: Int = DEFAULT_MAX_CHARS,
    ): BwikiPageExcerpt = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "词条标题不能为空" }
        val now = System.currentTimeMillis()
        val cached = cacheMutex.withLock {
            pageCache[cleanTitle]?.takeIf { now - it.fetchedAtMillis < PAGE_CACHE_TTL_MS }
        }
        val (resolvedTitle, cleaned) = if (cached != null) {
            cached.title to cached.cleanedText
        } else {
            val url = apiUrl.toHttpUrl().newBuilder()
                .addQueryParameter("action", "query")
                .addQueryParameter("prop", "revisions")
                .addQueryParameter("rvprop", "content")
                .addQueryParameter("rvslots", "main")
                .addQueryParameter("redirects", "1")
                .addQueryParameter("titles", cleanTitle)
                .addQueryParameter("format", "json")
                .build()
            val root = executeGetJson(url.toString())
            val pagesObj = (root["query"] as? JsonObject)?.get("pages") as? JsonObject
                ?: throw IOException("BWIKI 返回缺少 pages 字段")
            val firstPage = pagesObj.values.firstOrNull() as? JsonObject
                ?: throw IOException("BWIKI 未找到词条：$cleanTitle")
            if (firstPage.containsKey("missing")) {
                throw IOException("BWIKI 不存在词条：$cleanTitle")
            }
            val actualTitle = (firstPage["title"] as? JsonPrimitive)?.contentOrNull?.ifBlank { cleanTitle } ?: cleanTitle
            val revisions = firstPage["revisions"] as? JsonArray
            val rev0 = revisions?.firstOrNull() as? JsonObject
            val slots = rev0?.get("slots") as? JsonObject
            val mainSlot = slots?.get("main") as? JsonObject
            val rawWikitext = (mainSlot?.get("*") as? JsonPrimitive)?.contentOrNull
                ?: (rev0?.get("*") as? JsonPrimitive)?.contentOrNull
                ?: ""
            val cleanText = cleanWikitext(rawWikitext)
            cacheMutex.withLock {
                if (pageCache.size >= 32) {
                    val oldestKey = pageCache.keys.firstOrNull()
                    if (oldestKey != null) pageCache.remove(oldestKey)
                }
                pageCache[cleanTitle] = CachedPage(actualTitle, cleanText, now)
                if (actualTitle != cleanTitle) {
                    pageCache[actualTitle] = CachedPage(actualTitle, cleanText, now)
                }
            }
            actualTitle to cleanText
        }

        val boundedMax = maxChars.coerceIn(800, 18_000)
        val sectionsMeta = extractSectionIndex(cleaned)
        val safeOffset = offset.coerceIn(0, cleaned.length)
        val cleanSection = section.trim()
        val cleanKeyword = keyword.trim()

        val (excerpt, truncated, nextOffset) = when {
            cleanSection.isNotEmpty() -> {
                val (sText, sTrunc) = extractBySectionHeading(cleaned, cleanSection, boundedMax)
                Triple(sText, sTrunc, null)
            }
            safeOffset > 0 && cleanKeyword.isEmpty() -> {
                val slice = cleaned.substring(safeOffset, (safeOffset + boundedMax).coerceAtMost(cleaned.length))
                val next = if (safeOffset + slice.length < cleaned.length) safeOffset + slice.length else null
                Triple(slice, next != null, next)
            }
            else -> {
                val (kText, kTrunc) = extractRelevantSections(
                    cleaned = cleaned,
                    keyword = cleanKeyword,
                    maxChars = boundedMax,
                )
                val next = if (cleanKeyword.isEmpty() && kTrunc) kText.length else null
                Triple(kText, kTrunc, next)
            }
        }
        BwikiPageExcerpt(
            title = resolvedTitle,
            matchedKeyword = cleanSection.ifBlank { cleanKeyword },
            content = excerpt,
            totalChars = cleaned.length,
            truncated = truncated,
            offset = if (cleanSection.isEmpty() && cleanKeyword.isEmpty()) safeOffset else 0,
            nextOffset = nextOffset,
            sections = sectionsMeta,
        )
    }

    private fun executeGetJson(url: String): JsonObject {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "MyGenshin-Android/0.1 (BwikiClient)")
            .header("Accept", "application/json")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("BWIKI 请求失败 (HTTP ${resp.code})")
            }
            val body = resp.body.string()
            if (body.isBlank()) throw IOException("BWIKI 返回为空")
            return json.parseToJsonElement(body).jsonObject
        }
    }

    companion object {
        const val DEFAULT_API_URL = "https://wiki.biligame.com/ys/api.php"
        private const val PAGE_CACHE_TTL_MS = 15 * 60 * 1000L
        private const val DEFAULT_MAX_CHARS = 14_000

        private val COMMENT_REGEX = Regex("""<!--.*?-->""", setOf(RegexOption.DOT_MATCHES_ALL))
        private val REF_REGEX = Regex("""<ref[^>]*>.*?</ref>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        private val REF_SELF_REGEX = Regex("""<ref[^>]*/>""", RegexOption.IGNORE_CASE)
        private val BR_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
        private val SUB_REGEX = Regex("""<sub>(.*?)</sub>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val COLOR_TEMPLATE_REGEX = Regex("""\{\{颜色\|[^|{}]*\|([^{}|]+?)(?:\|[^{}]*)?\}\}""")
        private val SINGLE_COLOR_TEMPLATE_REGEX = Regex("""\{\{颜色\|([^{}|]+?)\}\}""")
        private val EFFECT_OR_ICON_TEMPLATE_REGEX = Regex("""\{\{(?:效果|图标)\|([^{}|]+?)(?:\|[^{}]*)?\}\}""")
        private val CARD_ICON_TEMPLATE_REGEX = Regex("""\{\{卡牌图标\|[^{}|]*\|[^{}|]*\|([^{}|]+?)(?:\|[^{}]*)?\}\}""")
        private val INFO_TEMPLATE_REGEX = Regex("""\{\{#info:([^{}|]+?)(?:\|[^{}]*)?\}\}""")
        private val TUTORIAL_BLOCK_REGEX = Regex("""\{\{教程/列[\s\S]*?\|教程说明=([\s\S]*?)\n\}\}""")
        private val WIKI_LINK_LABEL_REGEX = Regex("""\[\[(?:[^|\]]+\|)+([^\]]+)\]\]""")
        private val WIKI_LINK_PLAIN_REGEX = Regex("""\[\[([^\]]+)\]\]""")
        private val FILE_LINK_REGEX = Regex("""\[\[(?:File|文件):[^\]]+\]\]""", RegexOption.IGNORE_CASE)
        private val QUOTE_MARKUP_REGEX = Regex("""'{2,5}""")
        private val TABLE_OPEN_REGEX = Regex("""^\{\|.*$""", RegexOption.MULTILINE)
        private val TABLE_CLOSE_REGEX = Regex("""^\|\}$""", RegexOption.MULTILINE)
        private val TABLE_ROW_SEP_REGEX = Regex("""^\|-.*$""", RegexOption.MULTILINE)
        private val TABLE_ATTR_PREFIX_REGEX = Regex("""^[|!]\s*(?:(?:rowspan|colspan|style|class|align|width)=[^\n|]+\s*)+\|""", RegexOption.MULTILINE)
        private val SIMPLE_TEMPLATE_REGEX = Regex("""\{\{[^{}]*\}\}""")
        private val MULTI_SPACE_REGEX = Regex("""[ \t]{2,}""")
        private val MULTI_NEWLINE_REGEX = Regex("""\n{3,}""")
        private val HEADING_LINE_REGEX = Regex("""^(={2,5})\s*(.+?)\s*\1\s*$""")
        private val SEARCH_SPLIT_REGEX = Regex("""[\s,，、/+|]+""")
        private val GENERIC_SEARCH_SUFFIXES = listOf("反应规则", "伤害公式", "反应公式", "计算公式", "反应", "公式", "机制", "规则", "教程", "系数", "倍率", "效果", "词条", "定义")
        private val GENERIC_STOP_TOKENS = setOf("反应", "公式", "机制", "规则", "教程", "系数", "倍率", "效果", "怎么算", "是什么", "定义", "伤害", "等级", "元素", "角色", "武器")

        /**
         * MediaWiki Chinese `srsearch` uses strict AND matching across whitespace and does not
         * segment compound nouns (e.g. `"X 教程"` returns `[]` even when `"教程：元素反应：X"` exists).
         * Generates ordered fallback queries used ONLY when the exact primary query yields < 3 hits.
         */
        internal fun buildSearchFallbackQueries(rawQuery: String): List<String> {
            val clean = rawQuery.trim()
            if (clean.isEmpty()) return emptyList()
            val out = LinkedHashSet<String>()
            out += clean
            val tokens = clean.split(SEARCH_SPLIT_REGEX).map { it.trim() }.filter { it.length >= 2 }
            if (tokens.size > 1) {
                tokens
                    .filterNot { it in GENERIC_STOP_TOKENS }
                    .sortedByDescending { it.length }
                    .forEach { tok ->
                        out += tok
                        trimGenericSuffix(tok)?.let { out += it }
                    }
            } else {
                trimGenericSuffix(clean)?.let { out += it }
            }
            return out.take(4).toList()
        }

        private fun trimGenericSuffix(term: String): String? {
            for (suffix in GENERIC_SEARCH_SUFFIXES) {
                if (term.length > suffix.length + 1 && term.endsWith(suffix)) {
                    val stem = term.removeSuffix(suffix).trim()
                    if (stem.length >= 2 && stem !in GENERIC_STOP_TOKENS) {
                        return stem
                    }
                }
            }
            return null
        }

        internal fun stripHtmlTags(raw: String): String = raw
            .replace("&nbsp;", " ")
            .replace("&#160;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace(HTML_TAG_REGEX, "")

        /**
         * Strips MediaWiki markup, CSS/HTML wrappers, and BWIKI templates into concise readable text
         * while preserving formulas, tables, headings, and tutorial descriptions.
         */
        internal fun cleanWikitext(raw: String): String {
            if (raw.isBlank()) return ""
            var text = raw.replace("\r\n", "\n")
                .replace(COMMENT_REGEX, "")
                .replace(REF_REGEX, "")
                .replace(REF_SELF_REGEX, "")
                .replace(FILE_LINK_REGEX, "")

            // Convert BWIKI tutorial blocks inline so surrounding prose/tables on mixed pages are preserved
            var tutorialIdx = 0
            text = TUTORIAL_BLOCK_REGEX.replace(text) { m ->
                tutorialIdx += 1
                "\n【教程 $tutorialIdx】${m.groupValues[1].trim()}\n"
            }

            text = text
                .replace(BR_REGEX, "\n")
                .replace(SUB_REGEX) { "（${it.groupValues[1]}）" }
                .replace(COLOR_TEMPLATE_REGEX) { it.groupValues[1] }
                .replace(SINGLE_COLOR_TEMPLATE_REGEX) { it.groupValues[1] }
                .replace(EFFECT_OR_ICON_TEMPLATE_REGEX) { it.groupValues[1] }
                .replace(CARD_ICON_TEMPLATE_REGEX) { it.groupValues[1] }
                .replace(INFO_TEMPLATE_REGEX) { "（${it.groupValues[1]}）" }
                .replace(WIKI_LINK_LABEL_REGEX) { it.groupValues[1] }
                .replace(WIKI_LINK_PLAIN_REGEX) { it.groupValues[1] }
                .replace(QUOTE_MARKUP_REGEX, "")
                .replace(TABLE_OPEN_REGEX, "")
                .replace(TABLE_CLOSE_REGEX, "")
                .replace(TABLE_ROW_SEP_REGEX, "---")
                .replace(TABLE_ATTR_PREFIX_REGEX, "| ")

            // Iteratively unwrap any remaining nested leaf templates
            repeat(5) {
                val next = text.replace(SIMPLE_TEMPLATE_REGEX, "")
                if (next == text) return@repeat
                text = next
            }

            text = stripHtmlTags(text)
                .lines()
                .map { line ->
                    val trimmed = line.trim()
                    when {
                        trimmed == "---" -> "---"
                        trimmed.startsWith("!") -> "| " + trimmed.removePrefix("!").trim().replace("!!", " | ")
                        trimmed.startsWith("|") -> "| " + trimmed.removePrefix("|").trim().replace("||", " | ")
                        else -> trimmed
                    }
                }
                .filterNot { it.startsWith("[[Category:") || it.startsWith("[[分类:") }
                .joinToString("\n")
                .replace(MULTI_SPACE_REGEX, " ")
                .replace(MULTI_NEWLINE_REGEX, "\n\n")
                .trim()

            return text
        }

        private data class ParsedSection(
            val level: Int,
            val heading: String,
            val body: String,
            val offset: Int,
        )

        private fun parseSections(cleaned: String): List<ParsedSection> {
            val sections = mutableListOf<ParsedSection>()
            var currentHeading = "导语"
            var currentLevel = 1
            var currentOffset = 0
            val currentBody = StringBuilder()
            var cursor = 0
            val lines = cleaned.lines()
            for ((lineIdx, line) in lines.withIndex()) {
                val hm = HEADING_LINE_REGEX.matchEntire(line.trim())
                if (hm != null) {
                    if (currentBody.isNotEmpty() || sections.isNotEmpty()) {
                        val bodyStr = currentBody.toString().trim()
                        if (bodyStr.isNotEmpty() || currentHeading != "导语") {
                            sections += ParsedSection(currentLevel, currentHeading, bodyStr, currentOffset)
                        }
                        currentBody.clear()
                    }
                    currentLevel = hm.groupValues[1].length
                    currentHeading = hm.groupValues[2].trim()
                    currentOffset = cursor
                } else {
                    currentBody.appendLine(line)
                }
                cursor += line.length + if (lineIdx < lines.lastIndex) 1 else 0
            }
            val tail = currentBody.toString().trim()
            if (tail.isNotEmpty() || sections.isEmpty()) {
                sections += ParsedSection(currentLevel, currentHeading, tail, currentOffset)
            }
            return sections
        }

        internal fun extractSectionIndex(cleaned: String): List<BwikiSectionMeta> =
            parseSections(cleaned).map { s ->
                BwikiSectionMeta(
                    heading = s.heading,
                    offset = s.offset,
                    length = s.heading.length + s.body.length,
                )
            }

        internal fun extractBySectionHeading(
            cleaned: String,
            sectionQuery: String,
            maxChars: Int = DEFAULT_MAX_CHARS,
        ): Pair<String, Boolean> {
            val sections = parseSections(cleaned)
            val q = sectionQuery.trim()
            if (q.isEmpty() || sections.isEmpty()) {
                return cleaned.take(maxChars) to (cleaned.length > maxChars)
            }
            val selectedIndices = LinkedHashSet<Int>()
            for (i in sections.indices) {
                val sec = sections[i]
                if (sec.heading.equals(q, ignoreCase = true) || sec.heading.contains(q, ignoreCase = true)) {
                    selectedIndices += i
                    // Include immediate child subsections (higher heading level number)
                    var j = i + 1
                    while (j < sections.size && sections[j].level > sec.level) {
                        selectedIndices += j
                        j++
                    }
                }
            }
            if (selectedIndices.isEmpty()) {
                return extractRelevantSections(cleaned, q, maxChars)
            }
            val assembled = selectedIndices.sorted().joinToString("\n\n") { idx ->
                val s = sections[idx]
                "## ${s.heading}\n${s.body}"
            }
            return if (assembled.length <= maxChars) {
                assembled to (selectedIndices.size < sections.size)
            } else {
                assembled.take(maxChars) to true
            }
        }

        /**
         * Extracts the most relevant sections for [keyword] when a wiki article is longer than [maxChars].
         * Heading matches take top priority; giant non-heading-matched sections (such as long intros)
         * are trimmed to matching context windows so specific target subsections are never crowded out.
         */
        internal fun extractRelevantSections(
            cleaned: String,
            keyword: String,
            maxChars: Int = DEFAULT_MAX_CHARS,
        ): Pair<String, Boolean> {
            if (keyword.isBlank()) {
                return if (cleaned.length <= maxChars) {
                    cleaned to false
                } else {
                    cleaned.take(maxChars) to true
                }
            }

            val sections = parseSections(cleaned)
            val terms = keyword.split(SEARCH_SPLIT_REGEX)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (terms.isEmpty()) {
                return cleaned.take(maxChars) to (cleaned.length > maxChars)
            }

            val scored = sections.mapIndexed { idx, sec ->
                val exactHeading = terms.any { sec.heading.equals(it, ignoreCase = true) }
                val headingHits = terms.count { sec.heading.contains(it, ignoreCase = true) }
                val bodyHits = terms.count { sec.body.contains(it, ignoreCase = true) }
                val isHeadingMatched = exactHeading || headingHits > 0
                val score = (if (exactHeading) 100 else 0) + headingHits * 50 + bodyHits * 5
                Triple(idx, isHeadingMatched, score)
            }.filter { it.third > 0 }
                .sortedWith(compareByDescending<Triple<Int, Boolean, Int>> { it.third }.thenBy { it.first })

            if (scored.isEmpty()) {
                return if (cleaned.length <= maxChars) {
                    cleaned to false
                } else {
                    cleaned.take(maxChars) to true
                }
            }

            val renderedByIdx = LinkedHashMap<Int, String>()
            var accLen = 0
            for ((idx, isHeadingMatched, _) in scored) {
                val sec = sections[idx]
                val bodyText = if (!isHeadingMatched && sec.body.length > 1_200) {
                    extractKeywordLineWindows(sec.body, terms, maxWindowChars = 1_100)
                } else {
                    sec.body
                }
                val chunk = "## ${sec.heading}\n$bodyText"
                if (accLen > 0 && accLen + chunk.length + 2 > maxChars) continue
                renderedByIdx[idx] = chunk
                accLen += chunk.length + 2
                // If heading matched, also pull its immediate child subsections if budget allows
                if (isHeadingMatched) {
                    var child = idx + 1
                    while (child < sections.size && sections[child].level > sec.level) {
                        if (child !in renderedByIdx) {
                            val cSec = sections[child]
                            val cChunk = "### ${cSec.heading}\n${cSec.body}"
                            if (accLen + cChunk.length + 2 <= maxChars) {
                                renderedByIdx[child] = cChunk
                                accLen += cChunk.length + 2
                            }
                        }
                        child++
                    }
                }
            }

            if (renderedByIdx.isEmpty()) {
                val top = sections[scored.first().first]
                val rendered = "## ${top.heading}\n${top.body}".take(maxChars)
                return rendered to true
            }

            val assembled = renderedByIdx.entries
                .sortedBy { it.key }
                .joinToString("\n\n") { it.value }
            return if (assembled.length <= maxChars) {
                assembled to (renderedByIdx.size < sections.size)
            } else {
                assembled.take(maxChars) to true
            }
        }

        private fun extractKeywordLineWindows(body: String, terms: List<String>, maxWindowChars: Int): String {
            val lines = body.lines()
            val keep = BooleanArray(lines.size)
            for (i in lines.indices) {
                if (terms.any { lines[i].contains(it, ignoreCase = true) }) {
                    val from = (i - 2).coerceAtLeast(0)
                    val to = (i + 3).coerceAtMost(lines.lastIndex)
                    for (k in from..to) keep[k] = true
                }
            }
            val sb = StringBuilder()
            var lastKept = -2
            for (i in lines.indices) {
                if (!keep[i]) continue
                if (lastKept >= 0 && i > lastKept + 1) sb.appendLine("…")
                sb.appendLine(lines[i])
                lastKept = i
                if (sb.length >= maxWindowChars) break
            }
            return sb.toString().trim().take(maxWindowChars).ifBlank { body.take(maxWindowChars) }
        }
    }
}
