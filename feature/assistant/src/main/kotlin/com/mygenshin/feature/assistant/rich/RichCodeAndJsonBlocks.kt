package com.mygenshin.feature.assistant.rich

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsSyntaxColors
import com.mygenshin.core.designsystem.theme.GsTheme
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val prettyJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    prettyPrint = true
}

private val CODE_KEYWORDS = setOf(
    "fun", "val", "var", "class", "object", "interface", "enum", "sealed", "data",
    "if", "else", "when", "for", "while", "do", "return", "break", "continue",
    "try", "catch", "finally", "throw", "import", "package", "private", "public",
    "internal", "override", "suspend", "async", "await", "function", "const", "let",
    "export", "default", "from", "new", "this", "super", "extends", "implements",
    "def", "lambda", "with", "as", "pass", "yield", "raise", "in", "not", "and", "or",
    "select", "where", "insert", "update", "delete", "create", "table", "join", "group", "order",
    "true", "false", "null", "None", "True", "False", "undefined",
)

private val CODE_TOKEN_REGEX = Regex(
    """(//[^\n]*|#[^\n]*|/\*[\s\S]*?\*/)|("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`)|(\b\d+(?:\.\d+)?\b)|(\b[A-Za-z_][A-Za-z0-9_]*\b)""",
)

internal fun highlightCode(
    code: String,
    syntax: GsSyntaxColors,
    baseColor: androidx.compose.ui.graphics.Color,
): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in CODE_TOKEN_REGEX.findAll(code)) {
        if (match.range.first > cursor) {
            withStyle(SpanStyle(color = baseColor)) {
                append(code.substring(cursor, match.range.first))
            }
        }
        val token = match.value
        val color = when {
            match.groups[1] != null -> syntax.comment
            match.groups[2] != null -> syntax.string
            match.groups[3] != null -> syntax.number
            token == "true" || token == "false" || token == "True" || token == "False" -> syntax.boolean
            token == "null" || token == "None" || token == "undefined" -> syntax.nullToken
            token in CODE_KEYWORDS -> syntax.keyword
            token.firstOrNull()?.isUpperCase() == true -> syntax.typeName
            else -> baseColor
        }
        val weight = if (token in CODE_KEYWORDS) FontWeight.Medium else FontWeight.Normal
        withStyle(SpanStyle(color = color, fontWeight = weight)) {
            append(token)
        }
        cursor = match.range.last + 1
    }
    if (cursor < code.length) {
        withStyle(SpanStyle(color = baseColor)) {
            append(code.substring(cursor))
        }
    }
}

@Composable
internal fun RichCodeBlockCard(
    language: String,
    code: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    val syntax = GsTheme.colors.syntax
    val clipboard = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_600L)
            copied = false
        }
    }

    val highlighted = remember(code, syntax, colorScheme.onSurface) {
        highlightCode(code, syntax, colorScheme.onSurface)
    }
    val lines = remember(code) { code.split('\n') }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleClip(GsTheme.shapes.cardInner)
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .squircleBorder(1.dp, colorScheme.outline.copy(alpha = 0.35f), GsTheme.shapes.cardInner),
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = language.ifBlank { "code" }.uppercase(),
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                ),
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
            RichBlockCopyButton(
                copied = copied,
                onClick = {
                    clipboard.setText(AnnotatedString(code))
                    copied = true
                },
            )
        }

        // Scrollable code body
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (lines.size >= 2) {
                Column(modifier = Modifier.padding(end = 10.dp)) {
                    lines.indices.forEach { idx ->
                        Text(
                            text = (idx + 1).toString(),
                            style = MiuixTheme.textStyles.footnote2.copy(
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                fontFamily = FontFamily.Monospace,
                                fontFeatureSettings = "tnum",
                            ),
                            color = colorScheme.onSurfaceVariantSummary.copy(alpha = 0.55f),
                        )
                    }
                }
            }
            SelectionContainer {
                Text(
                    text = highlighted,
                    style = MiuixTheme.textStyles.footnote1.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        fontFamily = FontFamily.Monospace,
                    ),
                )
            }
        }
    }
}

@Composable
internal fun RichJsonTreeCard(
    rawJson: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    var showSource by remember(rawJson) { mutableStateOf(false) }
    var copied by remember(rawJson) { mutableStateOf(false) }
    var defaultExpanded by remember(rawJson) { mutableStateOf(true) }
    val expandedMap = remember(rawJson) { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_600L)
            copied = false
        }
    }

    val parsed = remember(rawJson) {
        runCatching { prettyJson.parseToJsonElement(rawJson) }.getOrNull()
    }
    if (parsed == null) {
        RichCodeBlockCard(language = "json", code = rawJson, modifier = modifier)
        return
    }
    val prettyText = remember(parsed) {
        runCatching { prettyJson.encodeToString(JsonElement.serializer(), parsed) }.getOrDefault(rawJson)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleClip(GsTheme.shapes.cardInner)
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .squircleBorder(1.dp, colorScheme.outline.copy(alpha = 0.35f), GsTheme.shapes.cardInner),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "JSON TREE",
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                ),
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
            if (!showSource) {
                RichHeaderChip(
                    label = if (defaultExpanded) "全收起" else "全展开",
                    onClick = {
                        defaultExpanded = !defaultExpanded
                        expandedMap.clear()
                    },
                )
            }
            RichHeaderChip(
                label = if (showSource) "树视图" else "源码",
                onClick = { showSource = !showSource },
            )
            RichBlockCopyButton(
                copied = copied,
                onClick = {
                    clipboard.setText(AnnotatedString(prettyText))
                    copied = true
                },
            )
        }

        if (showSource) {
            val syntax = GsTheme.colors.syntax
            val highlighted = remember(prettyText, syntax, colorScheme.onSurface) {
                highlightCode(prettyText, syntax, colorScheme.onSurface)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                SelectionContainer {
                    Text(
                        text = highlighted,
                        style = MiuixTheme.textStyles.footnote1.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                JsonTreeNodeView(
                    path = "$",
                    keyLabel = null,
                    element = parsed,
                    depth = 0,
                    defaultExpanded = defaultExpanded,
                    expandedMap = expandedMap,
                )
            }
        }
    }
}

@Composable
private fun JsonTreeNodeView(
    path: String,
    keyLabel: String?,
    element: JsonElement,
    depth: Int,
    defaultExpanded: Boolean,
    expandedMap: MutableMap<String, Boolean>,
) {
    val colorScheme = MiuixTheme.colorScheme
    val syntax = GsTheme.colors.syntax
    val clipboard = LocalClipboardManager.current
    val indent = (depth * 14).dp
    val monoStyle = MiuixTheme.textStyles.footnote1.copy(
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        fontFamily = FontFamily.Monospace,
    )

    when (element) {
        is JsonObject -> {
            val isExpanded = expandedMap[path] ?: (defaultExpanded && depth < 2)
            Row(
                modifier = Modifier
                    .padding(start = indent)
                    .squircleClip(6.dp)
                    .clickable { expandedMap[path] = !isExpanded }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isExpanded) "▾ " else "▸ ",
                    style = monoStyle,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                if (keyLabel != null) {
                    Text(
                        text = "\"$keyLabel\"",
                        style = monoStyle.copy(fontWeight = FontWeight.Medium),
                        color = syntax.jsonKey,
                    )
                    Text(
                        text = ": ",
                        style = monoStyle,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                Text(
                    text = if (isExpanded) "{" else "{ ${element.size} 项 }",
                    style = monoStyle,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
            if (isExpanded) {
                element.entries.forEach { (k, v) ->
                    JsonTreeNodeView(
                        path = "$path.$k",
                        keyLabel = k,
                        element = v,
                        depth = depth + 1,
                        defaultExpanded = defaultExpanded,
                        expandedMap = expandedMap,
                    )
                }
                Text(
                    text = "}",
                    modifier = Modifier.padding(start = indent + 16.dp),
                    style = monoStyle,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }

        is JsonArray -> {
            val isExpanded = expandedMap[path] ?: (defaultExpanded && depth < 2)
            Row(
                modifier = Modifier
                    .padding(start = indent)
                    .squircleClip(6.dp)
                    .clickable { expandedMap[path] = !isExpanded }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isExpanded) "▾ " else "▸ ",
                    style = monoStyle,
                    color = colorScheme.onSurfaceVariantSummary,
                )
                if (keyLabel != null) {
                    Text(
                        text = "\"$keyLabel\"",
                        style = monoStyle.copy(fontWeight = FontWeight.Medium),
                        color = syntax.jsonKey,
                    )
                    Text(
                        text = ": ",
                        style = monoStyle,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                Text(
                    text = if (isExpanded) "[" else "[ ${element.size} 项 ]",
                    style = monoStyle,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
            if (isExpanded) {
                element.forEachIndexed { idx, item ->
                    JsonTreeNodeView(
                        path = "$path[$idx]",
                        keyLabel = idx.toString(),
                        element = item,
                        depth = depth + 1,
                        defaultExpanded = defaultExpanded,
                        expandedMap = expandedMap,
                    )
                }
                Text(
                    text = "]",
                    modifier = Modifier.padding(start = indent + 16.dp),
                    style = monoStyle,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }

        is JsonNull -> {
            JsonLeafRow(
                indent = indent,
                keyLabel = keyLabel,
                valueText = "null",
                valueColor = syntax.nullToken,
                monoStyle = monoStyle,
                onCopy = { clipboard.setText(AnnotatedString("null")) },
            )
        }

        is JsonPrimitive -> {
            val (display, valueColor) = when {
                element.isString -> "\"${element.content}\"" to syntax.string
                element.booleanOrNull != null -> element.content to syntax.boolean
                element.doubleOrNull != null -> element.content to syntax.number
                else -> element.content to colorScheme.onSurface
            }
            JsonLeafRow(
                indent = indent,
                keyLabel = keyLabel,
                valueText = display,
                valueColor = valueColor,
                monoStyle = monoStyle,
                onCopy = { clipboard.setText(AnnotatedString(element.content)) },
            )
        }
    }
}

@Composable
private fun JsonLeafRow(
    indent: androidx.compose.ui.unit.Dp,
    keyLabel: String?,
    valueText: String,
    valueColor: androidx.compose.ui.graphics.Color,
    monoStyle: androidx.compose.ui.text.TextStyle,
    onCopy: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val syntax = GsTheme.colors.syntax
    Row(
        modifier = Modifier
            .padding(start = indent + 14.dp)
            .squircleClip(6.dp)
            .clickable(onClick = onCopy)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (keyLabel != null) {
            Text(
                text = "\"$keyLabel\"",
                style = monoStyle.copy(fontWeight = FontWeight.Medium),
                color = syntax.jsonKey,
                maxLines = 1,
            )
            Text(
                text = ": ",
                style = monoStyle,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        Text(
            text = valueText,
            style = monoStyle,
            color = valueColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun RichHeaderChip(
    label: String,
    onClick: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    Text(
        text = label,
        modifier = Modifier
            .squircleClip(GsTheme.shapes.tag)
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        style = MiuixTheme.textStyles.footnote2,
        color = colorScheme.onSurfaceVariantSummary,
        maxLines = 1,
    )
}

@Composable
internal fun RichBlockCopyButton(
    copied: Boolean,
    onClick: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    Box(
        modifier = Modifier
            .size(28.dp)
            .squircleClip(8.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = rememberSymbolPainter(
                symbol = if (copied) GsIcons.Check else GsIcons.Copy,
                weight = SymbolWeights.Regular,
            ),
            contentDescription = if (copied) "已复制" else "复制",
            modifier = Modifier.size(15.dp),
            tint = if (copied) colorScheme.primary else colorScheme.onSurfaceVariantSummary,
        )
    }
}
