package com.mygenshin.feature.assistant.rich

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mygenshin.core.designsystem.theme.GsSyntaxColors
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun RichMarkdownContent(
    markdown: String,
    isStreaming: Boolean,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown, isStreaming) {
        RichMarkdownParser.parse(markdown, isStreaming = isStreaming)
    }
    if (blocks.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        blocks.forEach { block ->
            RichBlockView(block = block)
        }
    }
}

@Composable
private fun RichBlockView(block: RichBlock) {
    val colorScheme = MiuixTheme.colorScheme
    val syntax = GsTheme.colors.syntax
    val bodyStyle = MiuixTheme.textStyles.body2.copy(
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
                style = MiuixTheme.textStyles.main.copy(fontSize = sizeSp, lineHeight = lineSp),
                weight = FontWeight.SemiBold,
            )
            RichInlineTextOrMath(
                inlines = block.inlines,
                style = headingStyle,
                textColor = colorScheme.onSurface,
                linkColor = colorScheme.primary,
                syntax = syntax,
            )
        }

        is RichBlock.Paragraph -> {
            RichInlineTextOrMath(
                inlines = block.inlines,
                style = bodyStyle,
                textColor = colorScheme.onSurface,
                linkColor = colorScheme.primary,
                syntax = syntax,
            )
        }

        is RichBlock.BlockQuote -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min)
                    .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.tag)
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
                        RichBlockView(block = inner)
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
                        Text(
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
                                style = bodyStyle,
                                textColor = colorScheme.onSurface,
                                linkColor = colorScheme.primary,
                                syntax = syntax,
                            )
                        }
                    }
                }
            }
        }

        is RichBlock.Table -> {
            RichGfmTableCard(table = block, bodyStyle = bodyStyle)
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
            RichDetailsDisclosure(block = block)
        }

        RichBlock.HorizontalRule -> {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .height(1.dp)
                    .background(colorScheme.dividerLine),
            )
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
) {
    val containsMath = remember(inlines) { hasInlineMath(inlines) }
    if (containsMath) {
        RichInlineMathParagraph(inlines = inlines)
    } else {
        val annotated = remember(inlines, textColor, linkColor, syntax) {
            buildRichAnnotatedString(
                inlines = inlines,
                linkColor = linkColor,
                syntax = syntax,
            )
        }
        SelectionContainer {
            Text(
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
) {
    val colorScheme = MiuixTheme.colorScheme
    val syntax = GsTheme.colors.syntax
    val colCount = maxOf(
        table.headers.size,
        table.rows.maxOfOrNull { it.size } ?: 0,
    ).coerceAtLeast(1)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(GsTheme.shapes.cardInner)
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .squircleBorder(1.dp, colorScheme.outline.copy(alpha = 0.35f), GsTheme.shapes.cardInner)
            .horizontalScroll(rememberScrollState()),
    ) {
        Column {
            // Header row
            Row(
                modifier = Modifier
                    .background(colorScheme.surfaceContainer)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (c in 0 until colCount) {
                    val cellInlines = table.headers.getOrNull(c).orEmpty()
                    val align = table.alignments.getOrNull(c) ?: TableAlignment.Left
                    TableCellView(
                        inlines = cellInlines,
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
            // Body rows
            table.rows.forEach { rowCells ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colorScheme.dividerLine),
                )
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    for (c in 0 until colCount) {
                        val cellInlines = rowCells.getOrNull(c).orEmpty()
                        val align = table.alignments.getOrNull(c) ?: TableAlignment.Left
                        TableCellView(
                            inlines = cellInlines,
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

@Composable
private fun TableCellView(
    inlines: List<RichInline>,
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
    val annotated = remember(inlines, linkColor, syntax) {
        buildRichAnnotatedString(inlines, linkColor, syntax)
    }
    Box(
        modifier = Modifier
            .widthIn(min = 84.dp, max = 200.dp)
            .padding(horizontal = 8.dp),
    ) {
        SelectionContainer {
            Text(
                text = annotated,
                style = style,
                color = textColor,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun RichDetailsDisclosure(block: RichBlock.DetailsBlock) {
    val colorScheme = MiuixTheme.colorScheme
    var expanded by remember(block.summary) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .squircleClip(GsTheme.shapes.cardInner)
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .squircleClip(GsTheme.shapes.tag)
                .clickable { expanded = !expanded }
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (expanded) "▾ " else "▸ ",
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.primary,
            )
            Text(
                text = block.summary,
                modifier = Modifier.weight(1f),
                style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
        }
        if (expanded && block.innerBlocks.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                block.innerBlocks.forEach { inner ->
                    RichBlockView(block = inner)
                }
            }
        }
    }
}

private fun hasInlineMath(inlines: List<RichInline>): Boolean = inlines.any { node ->
    when (node) {
        is RichInline.InlineMath -> true
        is RichInline.Bold -> hasInlineMath(node.children)
        is RichInline.Italic -> hasInlineMath(node.children)
        is RichInline.Strikethrough -> hasInlineMath(node.children)
        is RichInline.Underline -> hasInlineMath(node.children)
        is RichInline.Mark -> hasInlineMath(node.children)
        else -> false
    }
}

private fun buildRichAnnotatedString(
    inlines: List<RichInline>,
    linkColor: Color,
    syntax: GsSyntaxColors,
): AnnotatedString = buildAnnotatedString {
    fun appendNode(node: RichInline) {
        when (node) {
            is RichInline.Text -> append(node.text)
            is RichInline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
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
            is RichInline.InlineMath -> withStyle(
                SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
            ) {
                append(node.latex)
            }
            is RichInline.Link -> {
                withLink(
                    LinkAnnotation.Url(
                        url = node.url,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                            ),
                        ),
                    ),
                ) {
                    append(node.label)
                }
            }
            RichInline.LineBreak -> append("\n")
        }
    }
    inlines.forEach(::appendNode)
}
