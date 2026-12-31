package com.mygenshin.feature.assistant.rich

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

enum class TableAlignment { Left, Center, Right }

data class RichListItem(
    val inlines: List<RichInline>,
    val checked: Boolean? = null, // non-null for GFM task list items
    val ordinal: Int? = null,
)

sealed interface RichBlock {
    data class Heading(val level: Int, val inlines: List<RichInline>) : RichBlock
    data class Paragraph(val inlines: List<RichInline>) : RichBlock
    data class BlockQuote(val blocks: List<RichBlock>) : RichBlock
    data class ListBlock(val ordered: Boolean, val items: List<RichListItem>) : RichBlock
    data class Table(
        val headers: List<List<RichInline>>,
        val alignments: List<TableAlignment>,
        val rows: List<List<List<RichInline>>>,
    ) : RichBlock

    data class CodeBlock(
        val language: String,
        val code: String,
        val isClosed: Boolean = true,
    ) : RichBlock

    data class JsonTreeBlock(
        val rawJson: String,
        val isClosed: Boolean = true,
    ) : RichBlock

    data class MathBlock(
        val latex: String,
        val isClosed: Boolean = true,
    ) : RichBlock

    data class MermaidBlock(
        val diagram: String,
        val isClosed: Boolean = true,
    ) : RichBlock

    data class SvgBlock(
        val svgMarkup: String,
        val isClosed: Boolean = true,
    ) : RichBlock

    data class ImageBlock(
        val url: String,
        val alt: String,
    ) : RichBlock

    data class DetailsBlock(
        val summary: String,
        val innerBlocks: List<RichBlock>,
    ) : RichBlock

    data object HorizontalRule : RichBlock
}

sealed interface RichInline {
    data class Text(val text: String) : RichInline
    data class Bold(val children: List<RichInline>) : RichInline
    data class Italic(val children: List<RichInline>) : RichInline
    data class Strikethrough(val children: List<RichInline>) : RichInline
    data class Underline(val children: List<RichInline>) : RichInline
    data class Mark(val children: List<RichInline>) : RichInline
    data class Superscript(val text: String) : RichInline
    data class Subscript(val text: String) : RichInline
    data class InlineCode(val code: String) : RichInline
    data class InlineMath(val latex: String) : RichInline
    data class Link(val label: String, val url: String) : RichInline
    data object LineBreak : RichInline
}

/**
 * Pure-Kotlin Markdown / GFM / LaTeX / Code / SVG / Mermaid / JSON / Image / safe HTML subset
 * AST parser designed for streaming AI chat messages.
 */
object RichMarkdownParser {

    private val jsonParser = Json { ignoreUnknownKeys = true; isLenient = true }

    private val DANGEROUS_HTML = Regex(
        """<(script|style|iframe|object|embed)\b[^>]*>[\s\S]*?</\1>""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val FENCE_START = Regex("""^\s*(`{3,}|~{3,})\s*([A-Za-z0-9_+#.-]*)\s*$""")
    private val HEADING_REGEX = Regex("""^\s*(#{1,6})\s+(.*)$""")
    private val HR_REGEX = Regex("""^\s*([-*_])(?:\s*\1){2,}\s*$""")
    private val UNORDERED_ITEM = Regex("""^\s*[-*+]\s+(.*)$""")
    private val TASK_ITEM = Regex("""^\s*[-*+]\s+\[([ xX])]\s+(.*)$""")
    private val ORDERED_ITEM = Regex("""^\s*(\d+)[.)]\s+(.*)$""")
    private val STANDALONE_IMAGE = Regex("""^\s*!\[([^]]*)]\(([^)\s]+)(?:\s+"[^"]*")?\)\s*$""")
    private val HTML_IMG_STANDALONE = Regex(
        """^\s*<img\b[^>]*\bsrc\s*=\s*["']([^"']+)["'][^>]*>\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val HTML_IMG_ALT = Regex("""\balt\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val HTML_HR = Regex("""^\s*<hr\s*/?>\s*$""", RegexOption.IGNORE_CASE)
    private val HTML_HEADING = Regex("""^\s*<h([1-6])\b[^>]*>([\s\S]*?)</h\1>\s*$""", RegexOption.IGNORE_CASE)
    private val HTML_PARAGRAPH = Regex("""^\s*<p\b[^>]*>([\s\S]*?)</p>\s*$""", RegexOption.IGNORE_CASE)
    private val TABLE_SEPARATOR = Regex("""^\s*\|?\s*:?-{2,}:?(?:\s*\|\s*:?-{2,}:?)*\s*\|?\s*$""")
    private val INLINE_BR = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val INLINE_ANCHOR = Regex(
        """<a\b[^>]*\bhref\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)</a>""",
        RegexOption.IGNORE_CASE,
    )
    private val INLINE_STYLE_TAG = Regex(
        """<(b|strong|i|em|u|s|del|code|mark|sup|sub)\b[^>]*>([\s\S]*?)</\1>""",
        RegexOption.IGNORE_CASE,
    )
    private val INLINE_SPAN = Regex("""</?span\b[^>]*>""", RegexOption.IGNORE_CASE)
    private const val MAX_RECURSION_DEPTH = 16

    fun parse(rawInput: String, isStreaming: Boolean = false): List<RichBlock> {
        if (rawInput.isBlank()) return emptyList()
        val sanitized = DANGEROUS_HTML.replace(rawInput.replace("\r\n", "\n"), "")
        val lines = normalizeGluedHeadings(sanitized.split('\n'))
        return parseLines(lines, isStreaming, depth = 0)
    }

    /**
     * Recovers Markdown headings accidentally glued onto the end of a preceding sentence
     * (e.g. `真实面板做分析。## 一、先说结论` from multi-round tool-call outputs) while leaving
     * code fences, math blocks, inline code, inline math, and URL anchors untouched.
     */
    private fun normalizeGluedHeadings(rawLines: List<String>): List<String> {
        val out = ArrayList<String>(rawLines.size)
        var inFenceChar: Char? = null
        var inFenceLen = 0
        var inMathBlock = false
        var inSvgBlock = false

        for (line in rawLines) {
            val trimmed = line.trim()
            if (inFenceChar != null) {
                out += line
                if (trimmed.length >= inFenceLen && trimmed.all { it == inFenceChar }) {
                    inFenceChar = null
                    inFenceLen = 0
                }
                continue
            }
            if (inMathBlock) {
                out += line
                if (trimmed == "$$" || trimmed.endsWith("$$") || trimmed == "\\]" || trimmed.endsWith("\\]")) {
                    inMathBlock = false
                }
                continue
            }
            if (inSvgBlock) {
                out += line
                if (line.contains("</svg>", ignoreCase = true)) {
                    inSvgBlock = false
                }
                continue
            }

            val fenceMatch = FENCE_START.matchEntire(line)
            if (fenceMatch != null) {
                inFenceChar = fenceMatch.groupValues[1].first()
                inFenceLen = fenceMatch.groupValues[1].length
                out += line
                continue
            }
            if ((trimmed.startsWith("$$") && !(trimmed.length > 4 && trimmed.endsWith("$$"))) ||
                (trimmed.startsWith("\\[") && !(trimmed.length > 4 && trimmed.endsWith("\\]")))
            ) {
                inMathBlock = true
                out += line
                continue
            }
            if (trimmed.startsWith("<svg", ignoreCase = true) && !line.contains("</svg>", ignoreCase = true)) {
                inSvgBlock = true
                out += line
                continue
            }

            if (line.contains('#') && !trimmed.startsWith("#") && !trimmed.startsWith("|")) {
                splitInlineGluedHeadings(line, out)
            } else {
                out += line
            }
        }
        return out
    }

    private fun splitInlineGluedHeadings(line: String, out: MutableList<String>) {
        var segStart = 0
        var i = 0
        var inBacktick = false
        var inDollar = false
        val n = line.length

        while (i < n) {
            val ch = line[i]
            if (ch == '\\' && i + 1 < n) {
                i += 2
                continue
            }
            if (ch == '`') {
                inBacktick = !inBacktick
                i++
                continue
            }
            if (!inBacktick && ch == '$') {
                inDollar = !inDollar
                i++
                continue
            }
            if (!inBacktick && !inDollar && ch == '#' && i > segStart) {
                // Count heading hashes (#..######) followed by whitespace and visible title text
                var hashEnd = i
                while (hashEnd < n && line[hashEnd] == '#' && hashEnd - i < 6) {
                    hashEnd++
                }
                val hashCount = hashEnd - i
                val hasFollowingSpace = hashEnd < n && (line[hashEnd] == ' ' || line[hashEnd] == '\t')
                val hasTitleAfter = hasFollowingSpace && line.substring(hashEnd).isNotBlank()
                if (hashCount in 1..6 && hasTitleAfter) {
                    // Look back past optional horizontal spaces for sentence-ending punctuation
                    var prev = i - 1
                    while (prev >= segStart && (line[prev] == ' ' || line[prev] == '\t')) {
                        prev--
                    }
                    if (prev >= segStart && line[prev] in GLUED_HEADING_PRECEDING_CHARS) {
                        val prefix = line.substring(segStart, prev + 1).trimEnd()
                        if (prefix.isNotEmpty()) {
                            out += prefix
                        }
                        segStart = i
                        i = hashEnd
                        continue
                    }
                }
            }
            i++
        }
        val tail = line.substring(segStart)
        if (tail.isNotEmpty() || segStart == 0) {
            out += tail
        }
    }

    private val GLUED_HEADING_PRECEDING_CHARS = setOf(
        '。', '！', '？', '；', '：', '）', '】', '」', '』', '.', '!', '?',
    )

    private fun parseLines(lines: List<String>, isStreaming: Boolean, depth: Int = 0): List<RichBlock> {
        if (depth >= MAX_RECURSION_DEPTH) {
            val plain = lines.joinToString("\n").trim()
            return if (plain.isEmpty()) emptyList() else listOf(RichBlock.Paragraph(listOf(RichInline.Text(plain))))
        }
        val blocks = mutableListOf<RichBlock>()
        var i = 0
        val n = lines.size

        while (i < n) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // 1. Fenced code / mermaid / svg / latex / json
            val fenceMatch = FENCE_START.matchEntire(line)
            if (fenceMatch != null) {
                val fenceMarker = fenceMatch.groupValues[1]
                val fenceChar = fenceMarker.first()
                val fenceLen = fenceMarker.length
                val lang = fenceMatch.groupValues[2].trim().lowercase()
                val codeLines = mutableListOf<String>()
                var closed = false
                i++
                while (i < n) {
                    val endTrim = lines[i].trim()
                    if (endTrim.length >= fenceLen && endTrim.all { it == fenceChar }) {
                        closed = true
                        i++
                        break
                    }
                    codeLines += lines[i]
                    i++
                }
                val content = codeLines.joinToString("\n")
                val effectiveClosed = closed || !isStreaming
                blocks += buildFencedBlock(lang, content, effectiveClosed)
                continue
            }

            // 2. Display Math block: $$ ... $$ or \[ ... \]
            if (trimmed.startsWith("$$") || trimmed.startsWith("\\[")) {
                val isDollar = trimmed.startsWith("$$")
                val startMarker = if (isDollar) "$$" else "\\["
                val endMarker = if (isDollar) "$$" else "\\]"
                // Single-line $$ expr $$ or \[ expr \]
                if (trimmed.length > startMarker.length + endMarker.length && trimmed.endsWith(endMarker)) {
                    val expr = trimmed.removePrefix(startMarker).removeSuffix(endMarker).trim()
                    if (expr.isNotEmpty()) {
                        blocks += RichBlock.MathBlock(expr, isClosed = true)
                    }
                    i++
                    continue
                }
                val mathLines = mutableListOf<String>()
                val firstRemainder = trimmed.removePrefix(startMarker).trim()
                if (firstRemainder.isNotEmpty()) mathLines += firstRemainder
                var closed = false
                i++
                while (i < n) {
                    val t = lines[i].trim()
                    if (t == endMarker || t.endsWith(endMarker)) {
                        val before = t.removeSuffix(endMarker).trim()
                        if (before.isNotEmpty()) mathLines += before
                        closed = true
                        i++
                        break
                    }
                    mathLines += lines[i]
                    i++
                }
                blocks += RichBlock.MathBlock(
                    latex = mathLines.joinToString("\n").trim(),
                    isClosed = closed || !isStreaming,
                )
                continue
            }

            // 3. Inline/multi-line HTML <svg>...</svg>
            if (trimmed.startsWith("<svg", ignoreCase = true)) {
                val svgLines = mutableListOf<String>()
                var closed = false
                while (i < n) {
                    svgLines += lines[i]
                    if (lines[i].contains("</svg>", ignoreCase = true)) {
                        closed = true
                        i++
                        break
                    }
                    i++
                }
                blocks += RichBlock.SvgBlock(
                    svgMarkup = svgLines.joinToString("\n").trim(),
                    isClosed = closed || !isStreaming,
                )
                continue
            }

            // 4. HTML <details><summary>...</summary>...</details>
            if (trimmed.startsWith("<details", ignoreCase = true)) {
                val detailLines = mutableListOf<String>()
                var closed = false
                while (i < n) {
                    detailLines += lines[i]
                    if (lines[i].contains("</details>", ignoreCase = true)) {
                        closed = true
                        i++
                        break
                    }
                    i++
                }
                val raw = detailLines.joinToString("\n")
                val summaryMatch = Regex("""<summary\b[^>]*>([\s\S]*?)</summary>""", RegexOption.IGNORE_CASE)
                    .find(raw)
                val summary = summaryMatch?.groupValues?.get(1)?.let(::stripHtmlTags)?.trim()
                    ?.ifBlank { "查看详情" } ?: "查看详情"
                val innerRaw = raw
                    .replaceFirst(Regex("""^[\s\S]*?<details\b[^>]*>""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""<summary\b[^>]*>[\s\S]*?</summary>""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""</details>\s*$""", RegexOption.IGNORE_CASE), "")
                    .trim()
                val innerBlocks = parseLines(innerRaw.split('\n'), isStreaming && !closed, depth + 1)
                blocks += RichBlock.DetailsBlock(summary = summary, innerBlocks = innerBlocks)
                continue
            }

            // 5. HTML <table>...</table>
            if (trimmed.startsWith("<table", ignoreCase = true)) {
                val tableLines = mutableListOf<String>()
                while (i < n) {
                    tableLines += lines[i]
                    if (lines[i].contains("</table>", ignoreCase = true)) {
                        i++
                        break
                    }
                    i++
                }
                parseHtmlTable(tableLines.joinToString("\n"))?.let { blocks += it }
                continue
            }

            // 6. Horizontal rule (Markdown or HTML <hr>)
            if (HR_REGEX.matches(line) || HTML_HR.matches(line)) {
                blocks += RichBlock.HorizontalRule
                i++
                continue
            }

            // 7. Standalone image (Markdown or HTML <img>)
            val imgMatch = STANDALONE_IMAGE.matchEntire(line)
            if (imgMatch != null) {
                blocks += RichBlock.ImageBlock(
                    alt = imgMatch.groupValues[1].trim(),
                    url = imgMatch.groupValues[2].trim(),
                )
                i++
                continue
            }
            val htmlImg = HTML_IMG_STANDALONE.matchEntire(line)
            if (htmlImg != null) {
                val alt = HTML_IMG_ALT.find(line)?.groupValues?.get(1)?.trim().orEmpty()
                blocks += RichBlock.ImageBlock(url = htmlImg.groupValues[1].trim(), alt = alt)
                i++
                continue
            }

            // 8. Heading (Markdown # or HTML <h1>..<h6>)
            val headingMatch = HEADING_REGEX.matchEntire(line)
            if (headingMatch != null) {
                blocks += RichBlock.Heading(
                    level = headingMatch.groupValues[1].length.coerceIn(1, 6),
                    inlines = parseInlines(headingMatch.groupValues[2].trim()),
                )
                i++
                continue
            }
            val htmlHeading = HTML_HEADING.matchEntire(line)
            if (htmlHeading != null) {
                blocks += RichBlock.Heading(
                    level = htmlHeading.groupValues[1].toIntOrNull()?.coerceIn(1, 6) ?: 3,
                    inlines = parseInlines(htmlHeading.groupValues[2].trim()),
                )
                i++
                continue
            }

            // 9. Blockquote (>)
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < n && lines[i].trim().startsWith(">")) {
                    quoteLines += lines[i].trim().removePrefix(">").removePrefix(" ")
                    i++
                }
                blocks += RichBlock.BlockQuote(parseLines(quoteLines, isStreaming, depth + 1))
                continue
            }

            // 10. GFM Pipe Table
            if (i + 1 < n && line.contains('|') && TABLE_SEPARATOR.matches(lines[i + 1])) {
                val headerCells = splitTableRow(line).map { parseInlines(it) }
                val alignments = splitTableRow(lines[i + 1]).map { sep ->
                    val s = sep.trim()
                    when {
                        s.startsWith(":") && s.endsWith(":") -> TableAlignment.Center
                        s.endsWith(":") -> TableAlignment.Right
                        else -> TableAlignment.Left
                    }
                }
                i += 2
                val rows = mutableListOf<List<List<RichInline>>>()
                while (i < n) {
                    val rowLine = lines[i]
                    if (rowLine.trim().isEmpty() || !rowLine.contains('|')) break
                    rows += splitTableRow(rowLine).map { parseInlines(it) }
                    i++
                }
                blocks += RichBlock.Table(
                    headers = headerCells,
                    alignments = alignments,
                    rows = rows,
                )
                continue
            }

            // 11. Unordered / Task List
            if (TASK_ITEM.matches(line) || UNORDERED_ITEM.matches(line)) {
                val items = mutableListOf<RichListItem>()
                while (i < n) {
                    val cur = lines[i]
                    val task = TASK_ITEM.matchEntire(cur)
                    val bullet = UNORDERED_ITEM.matchEntire(cur)
                    when {
                        task != null -> {
                            items += RichListItem(
                                inlines = parseInlines(task.groupValues[2].trim()),
                                checked = task.groupValues[1].equals("x", ignoreCase = true),
                            )
                            i++
                        }
                        bullet != null -> {
                            items += RichListItem(
                                inlines = parseInlines(bullet.groupValues[1].trim()),
                                checked = null,
                            )
                            i++
                        }
                        else -> break
                    }
                }
                blocks += RichBlock.ListBlock(ordered = false, items = items)
                continue
            }

            // 12. Ordered List
            if (ORDERED_ITEM.matches(line)) {
                val items = mutableListOf<RichListItem>()
                while (i < n) {
                    val m = ORDERED_ITEM.matchEntire(lines[i]) ?: break
                    items += RichListItem(
                        inlines = parseInlines(m.groupValues[2].trim()),
                        ordinal = m.groupValues[1].toIntOrNull(),
                    )
                    i++
                }
                blocks += RichBlock.ListBlock(ordered = true, items = items)
                continue
            }

            // 13. Simple HTML <p>...</p>
            val htmlP = HTML_PARAGRAPH.matchEntire(line)
            if (htmlP != null) {
                blocks += RichBlock.Paragraph(parseInlines(htmlP.groupValues[1].trim()))
                i++
                continue
            }

            // 14. Standard Paragraph (merge consecutive plain lines until next block starter)
            val paraLines = mutableListOf<String>()
            while (i < n) {
                val cur = lines[i]
                if (paraLines.isNotEmpty() && isBlockStarter(lines, i)) break
                paraLines += cur
                i++
            }
            val merged = paraLines.joinToString("\n").trim()
            if (merged.isNotEmpty()) {
                blocks += RichBlock.Paragraph(parseInlines(merged))
            }
        }

        return blocks
    }

    private fun isBlockStarter(lines: List<String>, index: Int): Boolean {
        val line = lines[index]
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return true
        if (FENCE_START.matches(line)) return true
        if (trimmed.startsWith("$$") || trimmed.startsWith("\\[")) return true
        if (trimmed.startsWith("<svg", ignoreCase = true)) return true
        if (trimmed.startsWith("<details", ignoreCase = true)) return true
        if (trimmed.startsWith("<table", ignoreCase = true)) return true
        if (HR_REGEX.matches(line) || HTML_HR.matches(line)) return true
        if (STANDALONE_IMAGE.matches(line) || HTML_IMG_STANDALONE.matches(line)) return true
        if (HEADING_REGEX.matches(line) || HTML_HEADING.matches(line)) return true
        if (trimmed.startsWith(">")) return true
        if (TASK_ITEM.matches(line) || UNORDERED_ITEM.matches(line) || ORDERED_ITEM.matches(line)) return true
        if (index + 1 < lines.size && line.contains('|') && TABLE_SEPARATOR.matches(lines[index + 1])) return true
        return false
    }

    private fun buildFencedBlock(lang: String, content: String, isClosed: Boolean): RichBlock = when (lang) {
        "mermaid" -> RichBlock.MermaidBlock(diagram = content.trim(), isClosed = isClosed)
        "svg" -> RichBlock.SvgBlock(svgMarkup = content.trim(), isClosed = isClosed)
        "latex", "tex", "math" -> RichBlock.MathBlock(latex = content.trim(), isClosed = isClosed)
        "json", "json-tree", "jsonc" -> {
            val trimmed = content.trim()
            val isStructuredJson = isClosed && runCatching {
                val el = jsonParser.parseToJsonElement(trimmed)
                el is JsonObject || el is JsonArray
            }.getOrDefault(false)
            if (isStructuredJson) {
                RichBlock.JsonTreeBlock(rawJson = trimmed, isClosed = true)
            } else {
                RichBlock.CodeBlock(language = lang.ifBlank { "json" }, code = content, isClosed = isClosed)
            }
        }
        else -> RichBlock.CodeBlock(language = lang, code = content, isClosed = isClosed)
    }

    private fun splitTableRow(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.substring(1)
        if (s.endsWith("|") && !isEscapedPipeAtEnd(s)) s = s.substring(0, s.length - 1)
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var i = 0
        val n = s.length
        var inBacktick = false
        var inDollarMath = false
        while (i < n) {
            val ch = s[i]
            if (ch == '`') {
                inBacktick = !inBacktick
                cur.append(ch)
                i++
                continue
            }
            if (!inBacktick && ch == '\\' && i + 1 < n) {
                val next = s[i + 1]
                // Only unescape `\|` as a literal pipe inside a table cell.
                // Preserve all other backslashes so LaTeX commands (`\times`, `\frac`, `\approx`, `\(`, `\)`) stay intact!
                if (next == '|') {
                    cur.append('|')
                    i += 2
                    continue
                }
                cur.append(ch).append(next)
                i += 2
                continue
            }
            if (!inBacktick && ch == '$') {
                // Toggle inline math state (supports both `$` and `$$`)
                if (i + 1 < n && s[i + 1] == '$') {
                    inDollarMath = !inDollarMath
                    cur.append("$$")
                    i += 2
                } else {
                    inDollarMath = !inDollarMath
                    cur.append(ch)
                    i++
                }
                continue
            }
            if (!inBacktick && !inDollarMath && ch == '|') {
                cells += cur.toString().trim()
                cur.setLength(0)
                i++
                continue
            }
            cur.append(ch)
            i++
        }
        cells += cur.toString().trim()
        return cells
    }

    private fun isEscapedPipeAtEnd(s: String): Boolean {
        if (s.length < 2 || !s.endsWith("|")) return false
        var backslashes = 0
        var idx = s.length - 2
        while (idx >= 0 && s[idx] == '\\') {
            backslashes++
            idx--
        }
        return backslashes % 2 == 1
    }

    private fun parseHtmlTable(rawHtml: String): RichBlock.Table? {
        val rowRegex = Regex("""<tr\b[^>]*>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
        val cellRegex = Regex("""<(t[hd])\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
        val allRows = rowRegex.findAll(rawHtml).map { rowMatch ->
            cellRegex.findAll(rowMatch.groupValues[1]).map { cell ->
                val isHeader = cell.groupValues[1].equals("th", ignoreCase = true)
                isHeader to parseInlines(cell.groupValues[2].trim())
            }.toList()
        }.filter { it.isNotEmpty() }.toList()
        if (allRows.isEmpty()) return null
        val firstRow = allRows.first()
        val hasExplicitHeader = firstRow.any { it.first }
        val headers = if (hasExplicitHeader) {
            firstRow.map { it.second }
        } else {
            firstRow.map { it.second }
        }
        val bodyRows = allRows.drop(1).map { r -> r.map { it.second } }
        return RichBlock.Table(
            headers = headers,
            alignments = List(headers.size) { TableAlignment.Left },
            rows = bodyRows,
        )
    }

    fun parseInlines(text: String, depth: Int = 0): List<RichInline> {
        if (text.isEmpty()) return emptyList()
        if (depth >= MAX_RECURSION_DEPTH) return listOf(RichInline.Text(decodeHtmlEntities(text)))
        val result = mutableListOf<RichInline>()
        val buf = StringBuilder()
        var i = 0
        val n = text.length

        fun flushBuf() {
            if (buf.isNotEmpty()) {
                result += RichInline.Text(decodeHtmlEntities(buf.toString()))
                buf.setLength(0)
            }
        }

        while (i < n) {
            // Backslash escape for markdown chars
            if (text[i] == '\\' && i + 1 < n) {
                val next = text[i + 1]
                // Inline LaTeX \( ... \) or inline \[ ... \] (e.g. inside table cells)
                if (next == '(' || next == '[') {
                    val closing = if (next == '(') "\\)" else "\\]"
                    val close = text.indexOf(closing, i + 2)
                    if (close > i + 2) {
                        flushBuf()
                        result += RichInline.InlineMath(text.substring(i + 2, close).trim())
                        i = close + 2
                        continue
                    }
                }
                if (next in "*_`~[]()\\#$") {
                    buf.append(next)
                    i += 2
                    continue
                }
            }

            // Inline code `...`
            if (text[i] == '`') {
                val close = text.indexOf('`', i + 1)
                if (close > i + 1) {
                    flushBuf()
                    result += RichInline.InlineCode(text.substring(i + 1, close))
                    i = close + 1
                    continue
                }
            }

            // Inline $$...$$ (e.g. inside table cells or list items)
            if (text.startsWith("$$", i) && i + 2 < n) {
                val close = text.indexOf("$$", i + 2)
                if (close > i + 2) {
                    val expr = text.substring(i + 2, close).trim()
                    if (expr.isNotEmpty()) {
                        flushBuf()
                        result += RichInline.InlineMath(expr)
                        i = close + 2
                        continue
                    }
                }
            }

            // Inline LaTeX $...$ (avoid $$ and currency like $5)
            if (text[i] == '$' && (i + 1 < n && text[i + 1] != '$') && (i == 0 || text[i - 1] != '$')) {
                val close = findClosingInlineDollar(text, i + 1)
                if (close > i + 1) {
                    val expr = text.substring(i + 1, close)
                    if (isLikelyLatex(expr)) {
                        flushBuf()
                        result += RichInline.InlineMath(expr.trim())
                        i = close + 1
                        continue
                    }
                }
            }

            // Safe HTML inline tags (hoisted regexes with matchAt — zero per-char compilation/substring churn)
            if (text[i] == '<') {
                val brMatch = INLINE_BR.matchAt(text, i)
                if (brMatch != null) {
                    flushBuf()
                    result += RichInline.LineBreak
                    i = brMatch.range.last + 1
                    continue
                }
                val aMatch = INLINE_ANCHOR.matchAt(text, i)
                if (aMatch != null) {
                    flushBuf()
                    val url = aMatch.groupValues[1].trim()
                    val label = decodeHtmlEntities(stripHtmlTags(aMatch.groupValues[2]).ifBlank { url })
                    if (isSafeExternalUrl(url)) {
                        result += RichInline.Link(label = label, url = url)
                    } else {
                        result += RichInline.Text(label)
                    }
                    i = aMatch.range.last + 1
                    continue
                }
                val tagMatch = INLINE_STYLE_TAG.matchAt(text, i)
                if (tagMatch != null) {
                    flushBuf()
                    val tag = tagMatch.groupValues[1].lowercase()
                    val inner = tagMatch.groupValues[2]
                    result += when (tag) {
                        "b", "strong" -> RichInline.Bold(parseInlines(inner, depth + 1))
                        "i", "em" -> RichInline.Italic(parseInlines(inner, depth + 1))
                        "u" -> RichInline.Underline(parseInlines(inner, depth + 1))
                        "s", "del" -> RichInline.Strikethrough(parseInlines(inner, depth + 1))
                        "code" -> RichInline.InlineCode(decodeHtmlEntities(inner))
                        "mark" -> RichInline.Mark(parseInlines(inner, depth + 1))
                        "sup" -> RichInline.Superscript(decodeHtmlEntities(stripHtmlTags(inner)))
                        "sub" -> RichInline.Subscript(decodeHtmlEntities(stripHtmlTags(inner)))
                        else -> RichInline.Text(decodeHtmlEntities(stripHtmlTags(inner)))
                    }
                    i = tagMatch.range.last + 1
                    continue
                }
                val spanMatch = INLINE_SPAN.matchAt(text, i)
                if (spanMatch != null) {
                    i = spanMatch.range.last + 1
                    continue
                }
            }

            // Markdown link [label](url)
            if (text[i] == '[') {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(i + 1, closeBracket)
                        val url = text.substring(closeBracket + 2, closeParen).trim()
                        if (isSafeExternalUrl(url)) {
                            flushBuf()
                            result += RichInline.Link(label = label, url = url)
                            i = closeParen + 1
                            continue
                        }
                    }
                }
            }

            // Bold **...** or __...__
            if ((text.startsWith("**", i) || text.startsWith("__", i)) && i + 2 < n) {
                val delim = text.substring(i, i + 2)
                val close = text.indexOf(delim, i + 2)
                if (close > i + 2) {
                    flushBuf()
                    result += RichInline.Bold(parseInlines(text.substring(i + 2, close), depth + 1))
                    i = close + 2
                    continue
                }
            }

            // Strikethrough ~~...~~
            if (text.startsWith("~~", i) && i + 2 < n) {
                val close = text.indexOf("~~", i + 2)
                if (close > i + 2) {
                    flushBuf()
                    result += RichInline.Strikethrough(parseInlines(text.substring(i + 2, close), depth + 1))
                    i = close + 2
                    continue
                }
            }

            // Italic *...* (avoid matching list bullets or stray spaces)
            if (text[i] == '*' && i + 1 < n && !text[i + 1].isWhitespace()) {
                val close = text.indexOf('*', i + 1)
                if (close > i + 1 && !text[close - 1].isWhitespace()) {
                    flushBuf()
                    result += RichInline.Italic(parseInlines(text.substring(i + 1, close), depth + 1))
                    i = close + 1
                    continue
                }
            }

            buf.append(text[i])
            i++
        }

        flushBuf()
        return result
    }

    private fun findClosingInlineDollar(text: String, start: Int): Int {
        var i = start
        while (i < text.length) {
            if (text[i] == '\\') {
                i += 2
                continue
            }
            if (text[i] == '\n') return -1
            if (text[i] == '$') return i
            i++
        }
        return -1
    }

    private fun isLikelyLatex(expr: String): Boolean {
        if (expr.isBlank()) return false
        if (expr.first().isWhitespace() || expr.last().isWhitespace()) return false
        // Reject pure currency like "$50" or "$12.99"
        if (expr.all { it.isDigit() || it == '.' || it == ',' }) return false
        return true
    }

    private fun isSafeExternalUrl(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true)

    private fun stripHtmlTags(raw: String): String =
        raw.replace(Regex("<[^>]+>"), "")

    private fun decodeHtmlEntities(raw: String): String = raw
        .replace("&nbsp;", " ")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
}
