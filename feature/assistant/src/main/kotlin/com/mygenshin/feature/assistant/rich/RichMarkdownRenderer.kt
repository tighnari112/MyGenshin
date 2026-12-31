package com.mygenshin.feature.assistant.rich

import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Item
import com.mygenshin.core.designsystem.theme.GsFontManager
import com.mygenshin.core.designsystem.theme.GsFontPack
import com.mygenshin.core.designsystem.theme.GsSyntaxColors
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsBorder
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiWeapon
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.rememberGsCopyText
import kotlinx.coroutines.delay

private val ParsedRichMarkdownCache = LruCache<String, List<RichBlock>>(64)

internal fun parseCachedRichMarkdown(markdown: String): List<RichBlock> {
    if (markdown.isBlank()) return emptyList()
    ParsedRichMarkdownCache.get(markdown)?.let { return it }
    val parsed = RichMarkdownParser.parse(markdown, isStreaming = false)
    ParsedRichMarkdownCache.put(markdown, parsed)
    return parsed
}

@Composable
internal fun rememberWikiEntityLinks(
    wikiCharacters: List<WikiCharacter>,
    wikiWeapons: List<WikiWeapon>,
    onOpenCharacterDetail: ((String) -> Unit)?,
    onOpenWeaponDetail: ((Int) -> Unit)?,
): WikiEntityLinks? {
    val primary = GsTheme.colorScheme.primary
    return remember(wikiCharacters, wikiWeapons, onOpenCharacterDetail, onOpenWeaponDetail, primary) {
        val styles = TextLinkStyles(
            style = SpanStyle(color = primary.copy(alpha = 0.88f), textDecoration = TextDecoration.Underline),
        )
        val links = buildMap {
            if (onOpenCharacterDetail != null) {
                for ((id, name) in wikiCharacters) {
                    if (name.length < 2 || id.isBlank()) continue
                    put(name, LinkAnnotation.Clickable("character:$id", styles) { onOpenCharacterDetail(id) })
                }
            }
            if (onOpenWeaponDetail != null) {
                for ((id, name) in wikiWeapons) {
                    if (name.length < 2 || id <= 0) continue
                    put(name, LinkAnnotation.Clickable("weapon:$id", styles) { onOpenWeaponDetail(id) })
                }
            }
        }
        if (links.isEmpty()) null else WikiEntityLinks(links)
    }
}

@Composable
internal fun RichMarkdownContent(
    markdown: String,
    isStreaming: Boolean,
    modifier: Modifier = Modifier,
    wikiCharacters: List<WikiCharacter> = emptyList(),
    wikiWeapons: List<WikiWeapon> = emptyList(),
    onOpenCharacterDetail: ((String) -> Unit)? = null,
    onOpenWeaponDetail: ((Int) -> Unit)? = null,
    precomputedEntities: WikiEntityLinks? = null,
) {
    val blocks = if (isStreaming) {
        rememberIncrementalStreamingBlocks(markdown)
    } else {
        remember(markdown) { parseCachedRichMarkdown(markdown) }
    }
    if (blocks.isEmpty()) return
    val entities = precomputedEntities ?: rememberWikiEntityLinks(
        wikiCharacters = wikiCharacters,
        wikiWeapons = wikiWeapons,
        onOpenCharacterDetail = onOpenCharacterDetail,
        onOpenWeaponDetail = onOpenWeaponDetail,
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        blocks.forEach { block ->
            RichBlockView(block = block, entities = entities, isStreaming = isStreaming)
        }
    }
}

/**
 * Caches completed top-level Markdown prefix blocks during streaming and only re-parses
 * the active trailing chunk, turning O(N^2) streaming parses into O(N).
 */
@Composable
private fun rememberIncrementalStreamingBlocks(markdown: String): List<RichBlock> {
    val cache = remember { StreamingMarkdownPrefixCache() }
    return remember(markdown) { cache.parseIncremental(markdown) }
}

internal class StreamingMarkdownPrefixCache {
    private var stablePrefix: String = ""
    private var stableBlocks: List<RichBlock> = emptyList()

    fun parseIncremental(markdown: String): List<RichBlock> {
        if (markdown.isEmpty()) {
            stablePrefix = ""
            stableBlocks = emptyList()
            return emptyList()
        }
        // Reset if stream restarted or text did not append monotonically
        if (stablePrefix.isNotEmpty() && !markdown.startsWith(stablePrefix)) {
            stablePrefix = ""
            stableBlocks = emptyList()
        }
        val splitIndex = findSafeCommitBoundary(markdown, startFrom = stablePrefix.length)
        if (splitIndex > stablePrefix.length) {
            val newlyCompleted = markdown.substring(stablePrefix.length, splitIndex)
            stableBlocks = stableBlocks + RichMarkdownParser.parse(newlyCompleted, isStreaming = false)
            stablePrefix = markdown.substring(0, splitIndex)
        }
        val tail = markdown.substring(stablePrefix.length)
        if (tail.isBlank()) return stableBlocks
        return stableBlocks + RichMarkdownParser.parse(tail, isStreaming = true)
    }

    private fun findSafeCommitBoundary(text: String, startFrom: Int): Int {
        // Scan from the beginning of the uncommitted region while tracking fence/math/HTML state.
        // Because stablePrefix always ends outside any open block, starting at startFrom is exact.
        var fenceChar: Char? = null
        var fenceLen = 0
        var inDollarMath = false
        var inBracketMath = false
        var openHtmlTag: String? = null
        var i = startFrom
        var lastSafe = startFrom
        while (i < text.length) {
            val lineEnd = text.indexOf('\n', i).let { if (it < 0) text.length else it }
            val line = text.substring(i, lineEnd)
            val trimmed = line.trim()
            val inMathBlock = inDollarMath || inBracketMath
            if (!inMathBlock && openHtmlTag == null && (trimmed.startsWith("```") || trimmed.startsWith("~~~"))) {
                val ch = trimmed[0]
                var runLen = 0
                while (runLen < trimmed.length && trimmed[runLen] == ch) runLen++
                if (fenceChar == null) {
                    fenceChar = ch
                    fenceLen = runLen
                } else if (fenceChar == ch && runLen >= fenceLen && trimmed.substring(runLen).isBlank()) {
                    fenceChar = null
                    fenceLen = 0
                }
            } else if (fenceChar == null && openHtmlTag == null && !inBracketMath && trimmed.startsWith("$$")) {
                // Single-line $$...$$ toggles twice; standalone $$ toggles once
                if (trimmed == "$$" || !trimmed.endsWith("$$") || trimmed.length <= 2) {
                    inDollarMath = !inDollarMath
                }
            } else if (fenceChar == null && openHtmlTag == null && !inDollarMath && trimmed.startsWith("\\[")) {
                if (!trimmed.endsWith("\\]") || trimmed.length <= 2) {
                    inBracketMath = true
                }
            } else if (inBracketMath && trimmed.endsWith("\\]")) {
                inBracketMath = false
            } else if (fenceChar == null && !inMathBlock) {
                val activeTag = openHtmlTag
                if (activeTag != null) {
                    if (trimmed.contains("</$activeTag>", ignoreCase = true)) {
                        openHtmlTag = null
                    }
                } else {
                    val startedTag = detectOpeningBlockHtmlTag(trimmed)
                    if (startedTag != null && !trimmed.contains("</$startedTag>", ignoreCase = true)) {
                        openHtmlTag = startedTag
                    } else if (trimmed.isEmpty() && lineEnd < text.length) {
                        // Blank line outside fences/math/HTML/tables/lists is a safe top-level commit boundary
                        val prevLine = previousNonEmptyLine(text, i)
                        val looksLikeTableOrList = prevLine.startsWith("|") ||
                            prevLine.startsWith("- ") ||
                            prevLine.startsWith("* ") ||
                            prevLine.startsWith("+ ") ||
                            prevLine.startsWith(">") ||
                            ORDERED_LIST_PREFIX_REGEX.containsMatchIn(prevLine)
                        if (!looksLikeTableOrList) {
                            lastSafe = lineEnd + 1
                        }
                    }
                }
            }
            i = if (lineEnd < text.length) lineEnd + 1 else text.length
        }
        return lastSafe
    }

    private fun detectOpeningBlockHtmlTag(trimmed: String): String? {
        if (!trimmed.startsWith("<")) return null
        val lower = trimmed.lowercase()
        for (tag in TRACKED_BLOCK_HTML_TAGS) {
            if (lower.startsWith("<$tag>") || lower.startsWith("<$tag ")) {
                return tag
            }
        }
        return null
    }

    companion object {
        private val ORDERED_LIST_PREFIX_REGEX = Regex("^\\d+[.)]\\s+")
        private val TRACKED_BLOCK_HTML_TAGS = listOf("svg", "details", "table", "pre", "div")
    }

    private fun previousNonEmptyLine(text: String, beforeIdx: Int): String {
        var end = (beforeIdx - 1).coerceAtLeast(0)
        while (end > 0 && (text[end] == '\n' || text[end] == '\r')) end--
        val start = text.lastIndexOf('\n', end).let { if (it < 0) 0 else it + 1 }
        return text.substring(start, (end + 1).coerceAtMost(text.length)).trim()
    }
}

@Composable
internal fun RichBlockView(
    block: RichBlock,
    entities: WikiEntityLinks?,
    isStreaming: Boolean = false,
) {
    val colorScheme = GsTheme.colorScheme
    val syntax = GsTheme.colors.syntax
    val bodyStyle = GsTheme.textStyles.body2.copy(
        fontSize = 14.sp,
        lineHeight = 21.sp,
    )

    when (block) {
        is RichBlock.Heading -> {
            val (sizeSp, lineSp) = when (block.level) {
                1 -> 18.sp to 25.sp
                2 -> 16.5.sp to 23.sp
                3 -> 15.sp to 22.sp
                else -> 14.sp to 21.sp
            }
            val headingStyle = GsTheme.emphasized(
                style = GsTheme.textStyles.main.copy(fontSize = sizeSp, lineHeight = lineSp),
                weight = FontWeight.SemiBold,
            )
            RichInlineTextOrMath(
                inlines = block.inlines,
                style = headingStyle,
                textColor = colorScheme.onSurface,
                linkColor = colorScheme.primary,
                syntax = syntax,
                isStreaming = isStreaming,
            )
        }

        is RichBlock.Paragraph -> {
            RichInlineTextOrMath(
                inlines = block.inlines,
                entities = entities,
                style = bodyStyle,
                textColor = colorScheme.onSurface,
                linkColor = colorScheme.primary,
                syntax = syntax,
                isStreaming = isStreaming,
            )
        }

        is RichBlock.BlockQuote -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.tag)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .background(colorScheme.primary),
                )
                Spacer(Modifier.width(10.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    block.blocks.forEach { inner ->
                        RichBlockView(block = inner, entities = entities)
                    }
                }
            }
        }

        is RichBlock.ListBlock -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                block.items.forEachIndexed { idx, item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        val marker = when {
                            item.checked == true -> "☑"
                            item.checked == false -> "☐"
                            block.ordered -> "${item.ordinal ?: (idx + 1)}."
                            else -> "•"
                        }
                        GsText(
                            text = marker,
                            modifier = Modifier.widthIn(min = 20.dp),
                            style = bodyStyle.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = if (item.checked != null) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = if (item.checked == true) {
                                colorScheme.primary
                            } else {
                                colorScheme.onSurfaceVariantSummary
                            },
                        )
                        Spacer(Modifier.width(4.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            RichInlineTextOrMath(
                                inlines = item.inlines,
                                entities = entities,
                                style = bodyStyle,
                                textColor = colorScheme.onSurface,
                                linkColor = colorScheme.primary,
                                syntax = syntax,
                                isStreaming = isStreaming,
                            )
                        }
                    }
                }
            }
        }

        is RichBlock.Table -> {
            RichGfmTableCard(table = block, bodyStyle = bodyStyle, isStreaming = isStreaming)
        }

        is RichBlock.CodeBlock -> {
            RichCodeBlockCard(language = block.language, code = block.code)
        }

        is RichBlock.JsonTreeBlock -> {
            RichJsonTreeCard(rawJson = block.rawJson)
        }

        is RichBlock.MathBlock -> {
            RichMathBlockCard(latex = block.latex, isClosed = block.isClosed)
        }

        is RichBlock.MermaidBlock -> {
            RichMermaidBlockCard(diagram = block.diagram, isClosed = block.isClosed)
        }

        is RichBlock.SvgBlock -> {
            RichSvgBlockCard(svgMarkup = block.svgMarkup, isClosed = block.isClosed)
        }

        is RichBlock.ImageBlock -> {
            RichImageBlockCard(url = block.url, alt = block.alt)
        }

        is RichBlock.DetailsBlock -> {
            RichDetailsDisclosure(block = block, entities = entities)
        }

        RichBlock.HorizontalRule -> {
            Divider(modifier = Modifier.padding(vertical = 4.dp), startIndent = 0.dp, endIndent = 0.dp, color = colorScheme.dividerLine)
        }
    }
}

@Composable
private fun RichInlineTextOrMath(
    inlines: List<RichInline>,
    style: TextStyle,
    textColor: Color,
    linkColor: Color,
    syntax: GsSyntaxColors,
    entities: WikiEntityLinks? = null,
    isStreaming: Boolean = false,
) {
    val needsKatex = remember(inlines, isStreaming) { !isStreaming && hasComplexInlineMath(inlines) }
    if (needsKatex) {
        RichInlineMathParagraph(inlines = inlines)
    } else {
        val fontPack = GsTheme.fontPack
        val uriHandler = LocalUriHandler.current
        val annotated = remember(inlines, textColor, linkColor, syntax, entities, fontPack, uriHandler) {
            buildRichAnnotatedString(
                inlines = inlines,
                entities = entities,
                linkColor = linkColor,
                syntax = syntax,
                fontPack = fontPack,
                onOpenSafeUrl = { url ->
                    if (url.startsWith("https://", ignoreCase = true)) {
                        try {
                            uriHandler.openUri(url)
                        } catch (_: Throwable) {
                            // Ignore when no browser handler is installed
                        }
                    }
                },
            )
        }
        SelectionContainer {
            GsText(
                text = annotated,
                style = style,
                color = textColor,
            )
        }
    }
}

@Composable
private fun RichGfmTableCard(
    table: RichBlock.Table,
    bodyStyle: TextStyle,
    isStreaming: Boolean = false,
) {
    val colorScheme = GsTheme.colorScheme
    val syntax = GsTheme.colors.syntax
    val copyText = rememberGsCopyText("MarkdownTable")
    var copied by remember(table) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_600L)
            copied = false
        }
    }

    val colCount = maxOf(
        table.headers.size,
        table.rows.maxOfOrNull { it.size } ?: 0,
    ).coerceAtLeast(1)

    val containsComplexMath = remember(table, isStreaming) {
        !isStreaming && tableHasComplexInlineMath(table)
    }
    val idealColWidthsDp = remember(table, colCount) {
        List(colCount) { col ->
            val headerW = estimateInlineDisplayWidthDp(table.headers.getOrNull(col).orEmpty())
            val maxRowW = table.rows.maxOfOrNull { row ->
                estimateInlineDisplayWidthDp(row.getOrNull(col).orEmpty())
            } ?: 0f
            val minW = if (col == 0) 74f else 62f
            maxOf(headerW, maxRowW).coerceIn(minW, 184f)
        }
    }

    val markdownCopyText = remember(table, colCount) {
        buildTableMarkdownText(table, colCount)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .gsBorder(1.dp, colorScheme.outline.copy(alpha = 0.35f), GsTheme.shapes.cardInner),
    ) {
        // Table top toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = "表格 · ${table.rows.size}×$colCount",
                modifier = Modifier.weight(1f),
                style = GsTheme.textStyles.footnote2.copy(
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                ),
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
            RichBlockCopyButton(
                copied = copied,
                onClick = {
                    copyText(markdownCopyText)
                    copied = true
                },
            )
        }
        Divider(startIndent = 0.dp, endIndent = 0.dp, color = colorScheme.dividerLine)

        if (containsComplexMath) {
            RichKatexTableBody(
                table = table,
                colCount = colCount,
                modifier = Modifier.fillMaxWidth(),
            )
            return@Column
        }

        // Adaptive table layout: stretches to fill width when narrow, cleanly fits 2-3 col tables
        // without right-edge clipping, and enables smooth horizontal scrolling only for wide tables.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val containerWidthDp = maxWidth.value.coerceAtLeast(180f)
            val dividerTotalDp = (colCount - 1) * 0.5f
            val availableCellsDp = (containerWidthDp - dividerTotalDp).coerceAtLeast(60f * colCount)
            val totalIdealDp = idealColWidthsDp.sum()

            val colWidths = remember(idealColWidthsDp, availableCellsDp, colCount) {
                when {
                    totalIdealDp <= availableCellsDp -> {
                        val scale = availableCellsDp / totalIdealDp.coerceAtLeast(1f)
                        idealColWidthsDp.map { (it * scale).dp }
                    }
                    colCount <= 3 && totalIdealDp <= availableCellsDp * 1.32f -> {
                        val scale = availableCellsDp / totalIdealDp.coerceAtLeast(1f)
                        idealColWidthsDp.map { (it * scale).coerceAtLeast(58f).dp }
                    }
                    else -> idealColWidthsDp.map { it.dp }
                }
            }
            val needsHorizontalScroll =
                colWidths.sumOf { it.value.toDouble() }.toFloat() + dividerTotalDp > containerWidthDp + 1f

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .let { if (needsHorizontalScroll) it.horizontalScroll(rememberScrollState()) else it },
            ) {
                Column {
                    // Header row
                    Row(
                        modifier = Modifier
                            .height(IntrinsicSize.Min)
                            .background(colorScheme.surfaceContainer.copy(alpha = 0.85f)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (c in 0 until colCount) {
                            if (c > 0) {
                                Box(
                                    modifier = Modifier
                                        .width(0.5.dp)
                                        .fillMaxHeight()
                                        .background(colorScheme.dividerLine),
                                )
                            }
                            val cellInlines = table.headers.getOrNull(c).orEmpty()
                            val align = table.alignments.getOrNull(c) ?: TableAlignment.Left
                            TableCellView(
                                inlines = cellInlines,
                                width = colWidths[c],
                                alignment = align,
                                style = GsTheme.emphasized(
                                    bodyStyle.copy(fontSize = 13.sp, lineHeight = 19.sp),
                                    FontWeight.SemiBold,
                                ),
                                textColor = colorScheme.onSurface,
                                linkColor = colorScheme.primary,
                                syntax = syntax,
                            )
                        }
                    }
                    Divider(startIndent = 0.dp, endIndent = 0.dp, color = colorScheme.dividerLine)
                    // Body rows with subtle alternating zebra shading
                    table.rows.forEachIndexed { rowIdx, rowCells ->
                        if (rowIdx > 0) {
                            Divider(startIndent = 0.dp, endIndent = 0.dp, color = colorScheme.dividerLine.copy(alpha = 0.65f))
                        }
                        val rowBg = if (rowIdx % 2 == 1) {
                            colorScheme.surfaceContainer.copy(alpha = 0.45f)
                        } else {
                            Color.Transparent
                        }
                        Row(
                            modifier = Modifier
                                .height(IntrinsicSize.Min)
                                .background(rowBg),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            for (c in 0 until colCount) {
                                if (c > 0) {
                                    Box(
                                        modifier = Modifier
                                            .width(0.5.dp)
                                            .fillMaxHeight()
                                            .background(colorScheme.dividerLine.copy(alpha = 0.65f)),
                                    )
                                }
                                val cellInlines = rowCells.getOrNull(c).orEmpty()
                                val align = table.alignments.getOrNull(c) ?: TableAlignment.Left
                                TableCellView(
                                    inlines = cellInlines,
                                    width = colWidths[c],
                                    alignment = align,
                                    style = bodyStyle.copy(
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    textColor = colorScheme.onSurface,
                                    linkColor = colorScheme.primary,
                                    syntax = syntax,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableCellView(
    inlines: List<RichInline>,
    width: Dp,
    alignment: TableAlignment,
    style: TextStyle,
    textColor: Color,
    linkColor: Color,
    syntax: GsSyntaxColors,
) {
    val textAlign = when (alignment) {
        TableAlignment.Left -> TextAlign.Start
        TableAlignment.Center -> TextAlign.Center
        TableAlignment.Right -> TextAlign.End
    }
    val fontPack = GsTheme.fontPack
    val uriHandler = LocalUriHandler.current
    val annotated = remember(inlines, linkColor, syntax, fontPack, uriHandler) {
        buildRichAnnotatedString(
            inlines = inlines,
            linkColor = linkColor,
            syntax = syntax,
            fontPack = fontPack,
            onOpenSafeUrl = { url ->
                if (url.startsWith("https://", ignoreCase = true)) {
                    try {
                        uriHandler.openUri(url)
                    } catch (_: Throwable) {
                        // Ignore when no browser handler is installed
                    }
                }
            },
        )
    }
    Box(
        modifier = Modifier
            .width(width)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = when (alignment) {
            TableAlignment.Left -> Alignment.CenterStart
            TableAlignment.Center -> Alignment.Center
            TableAlignment.Right -> Alignment.CenterEnd
        },
    ) {
        SelectionContainer {
            GsText(
                text = annotated,
                style = style,
                color = textColor,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun plainTextOfInlines(inlines: List<RichInline>): String = buildString {
    fun visit(node: RichInline) {
        when (node) {
            is RichInline.Text -> append(node.text)
            is RichInline.Bold -> node.children.forEach(::visit)
            is RichInline.Italic -> node.children.forEach(::visit)
            is RichInline.Strikethrough -> node.children.forEach(::visit)
            is RichInline.Underline -> node.children.forEach(::visit)
            is RichInline.Mark -> node.children.forEach(::visit)
            is RichInline.Superscript -> append(node.text)
            is RichInline.Subscript -> append(node.text)
            is RichInline.InlineCode -> append(node.code)
            is RichInline.InlineMath -> append(NativeInlineLatexFormatter.formatPlain(node.latex))
            is RichInline.Link -> append(node.label)
            RichInline.LineBreak -> append(' ')
        }
    }
    inlines.forEach(::visit)
}

private fun estimateInlineDisplayWidthDp(inlines: List<RichInline>): Float {
    val plain = plainTextOfInlines(inlines).trim()
    if (plain.isEmpty()) return 72f
    var width = 22f // horizontal cell padding
    for (ch in plain) {
        width += if (ch.code > 127) 13.5f else 7.8f
    }
    return width
}

private fun buildTableMarkdownText(table: RichBlock.Table, colCount: Int): String = buildString {
    val headerTexts = List(colCount) { c ->
        plainTextOfInlines(table.headers.getOrNull(c).orEmpty()).replace("|", "\\|")
    }
    append("| ").append(headerTexts.joinToString(" | ")).append(" |\n")
    val sep = List(colCount) { c ->
        when (table.alignments.getOrNull(c) ?: TableAlignment.Left) {
            TableAlignment.Left -> ":---"
            TableAlignment.Center -> ":---:"
            TableAlignment.Right -> "---:"
        }
    }
    append("| ").append(sep.joinToString(" | ")).append(" |\n")
    table.rows.forEach { row ->
        val cells = List(colCount) { c ->
            plainTextOfInlines(row.getOrNull(c).orEmpty()).replace("|", "\\|")
        }
        append("| ").append(cells.joinToString(" | ")).append(" |\n")
    }
}.trimEnd()

@Composable
private fun RichDetailsDisclosure(block: RichBlock.DetailsBlock, entities: WikiEntityLinks?) {
    val colorScheme = GsTheme.colorScheme
    var expanded by remember(block.summary) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Item(
            contentPadding = PaddingValues(0.dp),
            onClick = { expanded = !expanded },
            title = { GsText(block.summary, style = GsTheme.textStyles.footnote1) },
            trailing = { GsText(if (expanded) "收起" else "展开", color = colorScheme.primary) },
        )
        if (expanded && block.innerBlocks.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.innerBlocks.forEach { inner ->
                    RichBlockView(block = inner, entities = entities)
                }
            }
        }
    }
}

private fun tableHasComplexInlineMath(table: RichBlock.Table): Boolean =
    table.headers.any(::hasComplexInlineMath) || table.rows.any { row -> row.any(::hasComplexInlineMath) }

private fun hasComplexInlineMath(inlines: List<RichInline>): Boolean = inlines.any { node ->
    when (node) {
        is RichInline.InlineMath -> NativeInlineLatexFormatter.requiresKatexWebView(node.latex)
        is RichInline.Bold -> hasComplexInlineMath(node.children)
        is RichInline.Italic -> hasComplexInlineMath(node.children)
        is RichInline.Strikethrough -> hasComplexInlineMath(node.children)
        is RichInline.Underline -> hasComplexInlineMath(node.children)
        is RichInline.Mark -> hasComplexInlineMath(node.children)
        else -> false
    }
}

// Index by initial character so each position only checks names with a matching prefix.
internal class WikiEntityLinks(links: Map<String, LinkAnnotation.Clickable>) {
    private val byInitial = links.entries.sortedByDescending { it.key.length }.groupBy { it.key.first() }

    fun appendTo(builder: AnnotatedString.Builder, text: String) {
        var start = 0
        var index = 0
        while (index < text.length) {
            // Markdown links already have their own AST node. Leave bare URLs intact too.
            if (text[index] in "hHwW") {
                val url = bareUrl.matchAt(text, index)
                if (url != null) {
                    index = url.range.last + 1
                    continue
                }
            }
            val match = byInitial[text[index]]?.firstOrNull { text.startsWith(it.key, index) }
            if (match == null) {
                index++
                continue
            }
            builder.append(text, start, index)
            builder.withLink(match.value) { append(match.key) }
            index += match.key.length
            start = index
        }
        builder.append(text, start, text.length)
    }

    private companion object {
        val bareUrl = Regex("""(?:https?://|www\.)[^\s<>，。！？；、）]+""", RegexOption.IGNORE_CASE)
    }
}

private fun buildRichAnnotatedString(
    inlines: List<RichInline>,
    linkColor: Color,
    syntax: GsSyntaxColors,
    entities: WikiEntityLinks? = null,
    fontPack: GsFontPack? = null,
    onOpenSafeUrl: ((String) -> Unit)? = null,
): AnnotatedString = buildAnnotatedString {
    val boldWeight = fontPack?.let { GsFontManager.shiftedWeight(FontWeight.SemiBold, it.baseWeight) }
        ?: FontWeight.SemiBold
    val boldFamily = fontPack?.semiBold
    fun appendNode(node: RichInline) {
        when (node) {
            is RichInline.Text -> if (entities == null) append(node.text) else entities.appendTo(this, node.text)
            is RichInline.Bold -> withStyle(SpanStyle(fontWeight = boldWeight, fontFamily = boldFamily)) {
                node.children.forEach(::appendNode)
            }
            is RichInline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                node.children.forEach(::appendNode)
            }
            is RichInline.Strikethrough -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                node.children.forEach(::appendNode)
            }
            is RichInline.Underline -> withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) {
                node.children.forEach(::appendNode)
            }
            is RichInline.Mark -> withStyle(SpanStyle(background = syntax.markBackground)) {
                node.children.forEach(::appendNode)
            }
            is RichInline.Superscript -> withStyle(
                SpanStyle(fontSize = 11.sp, baselineShift = BaselineShift.Superscript),
            ) {
                append(node.text)
            }
            is RichInline.Subscript -> withStyle(
                SpanStyle(fontSize = 11.sp, baselineShift = BaselineShift.Subscript),
            ) {
                append(node.text)
            }
            is RichInline.InlineCode -> withStyle(
                SpanStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.5.sp,
                    background = syntax.inlineCodeBackground,
                ),
            ) {
                append(" ${node.code} ")
            }
            is RichInline.InlineMath -> NativeInlineLatexFormatter.appendTo(this, node.latex)
            is RichInline.Link -> {
                if (node.url.startsWith("https://", ignoreCase = true)) {
                    val styles = TextLinkStyles(
                        style = SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline,
                        ),
                    )
                    if (onOpenSafeUrl != null) {
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = "https-link",
                                styles = styles,
                                linkInteractionListener = { onOpenSafeUrl(node.url) },
                            ),
                        ) {
                            append(node.label)
                        }
                    } else {
                        withLink(LinkAnnotation.Url(url = node.url, styles = styles)) {
                            append(node.label)
                        }
                    }
                } else {
                    append(node.label)
                }
            }
            RichInline.LineBreak -> append("\n")
        }
    }
    inlines.forEach(::appendNode)
}
