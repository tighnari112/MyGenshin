package com.mygenshin.core.genui.renderer

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.genui.canvas.GenUiCanvasView
import com.mygenshin.core.genui.protocol.JsonPointer
import com.mygenshin.core.genui.state.DynamicValueEvaluator
import com.mygenshin.core.genui.state.GenUiLiveSurfaceState
import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsElementChip
import com.mygenshin.core.ui.GsNetworkImage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

internal data class GenUiRenderContext(
    val surface: GenUiLiveSurfaceState,
    val wikiIndex: GenUiWikiIndex,
    val budget: GenUiBudgetConfig,
    val completedActionKeys: Set<String>,
    val onUserInput: (path: String, value: JsonElement) -> Unit,
    val onGestureAction: (sourceComponentId: String, actionName: String, context: JsonObject) -> Unit,
    val onLocalFunctionCall: (fnName: String, payload: JsonObject) -> Unit = { _, _ -> },
)

@Composable
internal fun GenUiRenderNode(
    nodeId: String,
    scopePrefix: String,
    depth: Int,
    expandedCounter: IntArray,
    ctx: GenUiRenderContext,
    modifier: Modifier = Modifier,
) {
    if (depth > ctx.budget.maxTreeDepth) return
    if (expandedCounter[0] >= ctx.budget.maxExpandedNodes) return
    val node = ctx.surface.componentsById[nodeId] ?: return
    expandedCounter[0]++

    when (node.component) {
        // ---------------- Layout Primitives ----------------
        "Column" -> RenderColumn(node, scopePrefix, depth, expandedCounter, ctx, modifier)
        "Row" -> RenderRow(node, scopePrefix, depth, expandedCounter, ctx, modifier)
        "Grid" -> RenderGrid(node, scopePrefix, depth, expandedCounter, ctx, modifier)
        "Card" -> RenderCard(node, scopePrefix, depth, expandedCounter, ctx, modifier)
        "Tabs" -> RenderTabs(node, scopePrefix, depth, expandedCounter, ctx, modifier)
        "Collapsible" -> RenderCollapsible(node, scopePrefix, depth, expandedCounter, ctx, modifier)
        "List" -> RenderList(node, scopePrefix, depth, expandedCounter, ctx, modifier)
        "Divider" -> HorizontalDivider(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp))
        "Spacer" -> {
            val dp = (node.props["size"] as? JsonPrimitive)?.intOrNull?.coerceIn(2, 48) ?: 8
            Spacer(modifier = Modifier.height(dp.dp))
        }
        // ---------------- Display Primitives ----------------
        "Heading" -> RenderHeading(node, scopePrefix, ctx, modifier)
        "Text" -> RenderText(node, scopePrefix, ctx, modifier)
        "MetricGrid" -> RenderMetricGrid(node, scopePrefix, ctx, modifier)
        "ProgressBar" -> RenderProgressBar(node, scopePrefix, ctx, modifier)
        "Badge" -> RenderBadge(node, scopePrefix, ctx, modifier)
        "ChipGroup" -> RenderChipGroup(node, scopePrefix, ctx, modifier)
        "Callout" -> RenderCallout(node, scopePrefix, ctx, modifier)
        "DataTable" -> RenderDataTable(node, scopePrefix, ctx, modifier)
        "Image" -> RenderImage(node, scopePrefix, ctx, modifier)
        // ---------------- Interactive Controls ----------------
        "Button" -> RenderButton(node, scopePrefix, ctx, modifier)
        "Slider" -> RenderSlider(node, scopePrefix, ctx, modifier)
        "Switch" -> RenderSwitch(node, scopePrefix, ctx, modifier)
        "CheckBox" -> RenderCheckBox(node, scopePrefix, ctx, modifier)
        "TextField" -> RenderTextField(node, scopePrefix, ctx, modifier)
        "ChoicePicker" -> RenderChoicePicker(node, scopePrefix, ctx, modifier)
        "Stepper" -> RenderStepper(node, scopePrefix, ctx, modifier)
        // ---------------- Verified Genshin Domain Presenters ----------------
        "GsCharacterBadge" -> RenderGsCharacterBadge(node, scopePrefix, ctx, modifier)
        "GsCharacterCard" -> RenderGsCharacterCard(node, scopePrefix, ctx, modifier)
        "GsWeaponBadge" -> RenderGsWeaponBadge(node, scopePrefix, ctx, modifier)
        "GsArtifactStrip" -> RenderGsArtifactStrip(node, scopePrefix, ctx, modifier)
        "GsTeamRoster" -> RenderGsTeamRoster(node, scopePrefix, ctx, modifier)
        "GsMaterialList" -> RenderGsMaterialList(node, scopePrefix, ctx, modifier)
        // ---------------- L3 / L4 Renderers ----------------
        "CanvasView" -> GenUiCanvasView(
            node = node,
            dataModel = ctx.surface.dataModel,
            scopePrefix = scopePrefix,
            budget = ctx.budget,
            onTapAction = { actionName, context ->
                ctx.onGestureAction(node.id, actionName, context)
            },
            modifier = modifier,
        )
        "ArtifactCard" -> RenderArtifactCoverCard(node, scopePrefix, ctx, modifier)
        else -> RenderFallbackUnknownComponent(node, modifier)
    }
}

private fun resolveChildrenList(
    node: GenUiComponentNode,
    dataModel: JsonObject,
    scopePrefix: String,
): List<Pair<String, String>> {
    val result = mutableListOf<Pair<String, String>>()
    (node.props["child"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { cid ->
        result += cid to scopePrefix
    }
    when (val childrenEl = node.props["children"]) {
        is JsonArray -> {
            childrenEl.forEach { el ->
                val cid = (el as? JsonPrimitive)?.contentOrNull
                if (!cid.isNullOrBlank()) result += cid to scopePrefix
            }
        }
        is JsonObject -> {
            val templateId = (childrenEl["componentId"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val listPath = (childrenEl["path"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (templateId.isNotBlank() && listPath.isNotBlank()) {
                val resolved = JsonPointer.resolvePath(listPath, scopePrefix)
                val arr = JsonPointer.get(dataModel, resolved) as? JsonArray
                val count = arr?.size ?: 0
                for (i in 0 until count) {
                    result += templateId to "$resolved/$i"
                }
            }
        }
        else -> Unit
    }
    return result
}

@Composable
private fun RenderColumn(
    node: GenUiComponentNode,
    scopePrefix: String,
    depth: Int,
    expandedCounter: IntArray,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val gap = (node.props["gap"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 24) ?: 8
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap.dp),
    ) {
        children.forEach { (cid, childScope) ->
            GenUiRenderNode(cid, childScope, depth + 1, expandedCounter, ctx)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RenderRow(
    node: GenUiComponentNode,
    scopePrefix: String,
    depth: Int,
    expandedCounter: IntArray,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val gap = (node.props["gap"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 24) ?: 8
    val wrap = (node.props["wrap"] as? JsonPrimitive)?.booleanOrNull ?: false
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix)
    if (wrap) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap.dp),
            verticalArrangement = Arrangement.spacedBy(gap.dp),
        ) {
            children.forEach { (cid, childScope) ->
                GenUiRenderNode(cid, childScope, depth + 1, expandedCounter, ctx)
            }
        }
    } else {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            children.forEach { (cid, childScope) ->
                Box(modifier = Modifier.weight(1f)) {
                    GenUiRenderNode(cid, childScope, depth + 1, expandedCounter, ctx, Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun RenderGrid(
    node: GenUiComponentNode,
    scopePrefix: String,
    depth: Int,
    expandedCounter: IntArray,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val columns = (node.props["columns"] as? JsonPrimitive)?.intOrNull?.coerceIn(2, 4) ?: 2
    val gap = (node.props["gap"] as? JsonPrimitive)?.intOrNull?.coerceIn(4, 20) ?: 8
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap.dp),
    ) {
        children.chunked(columns).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(gap.dp),
                verticalAlignment = Alignment.Top,
            ) {
                rowItems.forEach { (cid, childScope) ->
                    Box(modifier = Modifier.weight(1f)) {
                        GenUiRenderNode(cid, childScope, depth + 1, expandedCounter, ctx)
                    }
                }
                repeat(columns - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun GenUiNestedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val shape = GsTheme.shapes.cardInner
    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleClip(shape)
            .squircleBackground(colorScheme.surfaceContainer, shape)
            .squircleBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.35f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun RenderCard(
    node: GenUiComponentNode,
    scopePrefix: String,
    depth: Int,
    expandedCounter: IntArray,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val title = DynamicValueEvaluator.resolveString(node.props["title"], ctx.surface.dataModel, scopePrefix)
    val subtitle = DynamicValueEvaluator.resolveString(node.props["subtitle"], ctx.surface.dataModel, scopePrefix)
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix)
    GenUiNestedCard(modifier = modifier) {
        if (title.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.headline2, FontWeight.SemiBold),
                    color = MiuixTheme.colorScheme.onSurface,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        children.forEach { (cid, childScope) ->
            GenUiRenderNode(cid, childScope, depth + 1, expandedCounter, ctx)
        }
    }
}

@Composable
private fun RenderTabs(
    node: GenUiComponentNode,
    scopePrefix: String,
    depth: Int,
    expandedCounter: IntArray,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val tabDefs = (node.props["tabs"] as? JsonArray)?.mapNotNull { el ->
        val obj = el as? JsonObject ?: return@mapNotNull null
        val label = DynamicValueEvaluator.resolveString(obj["label"], ctx.surface.dataModel, scopePrefix)
        val childId = (obj["child"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (label.isBlank() || childId.isBlank()) null else label to childId
    }.orEmpty()
    if (tabDefs.isEmpty()) return

    val selectedPath = (node.props["selectedPath"] as? JsonPrimitive)?.contentOrNull
    var localIndex by remember(node.id, tabDefs.size) { mutableIntStateOf(0) }
    val boundIndex = if (!selectedPath.isNullOrBlank()) {
        val resolved = JsonPointer.resolvePath(selectedPath, scopePrefix)
        (JsonPointer.get(ctx.surface.dataModel, resolved) as? JsonPrimitive)?.intOrNull ?: localIndex
    } else {
        localIndex
    }.coerceIn(0, tabDefs.lastIndex)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TabRow(
            tabs = tabDefs.map { it.first },
            selectedTabIndex = boundIndex,
            onTabSelected = { next ->
                localIndex = next
                if (!selectedPath.isNullOrBlank()) {
                    ctx.onUserInput(JsonPointer.resolvePath(selectedPath, scopePrefix), JsonPrimitive(next))
                }
            },
        )
        GenUiRenderNode(tabDefs[boundIndex].second, scopePrefix, depth + 1, expandedCounter, ctx)
    }
}

@Composable
private fun RenderCollapsible(
    node: GenUiComponentNode,
    scopePrefix: String,
    depth: Int,
    expandedCounter: IntArray,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val title = DynamicValueEvaluator.resolveString(node.props["title"], ctx.surface.dataModel, scopePrefix)
        .ifBlank { "展开详情" }
    val defaultExpanded = (node.props["expanded"] as? JsonPrimitive)?.booleanOrNull ?: false
    var expanded by remember(node.id) { mutableStateOf(defaultExpanded) }
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix)
    val colorScheme = MiuixTheme.colorScheme

    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .squircleBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.45f), GsTheme.shapes.cardInner)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .squircleClip(GsTheme.shapes.chip)
                .clickable { expanded = !expanded }
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = GsTheme.emphasized(MiuixTheme.textStyles.body2, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
            Text(
                text = if (expanded) "收起" else "展开",
                style = MiuixTheme.textStyles.footnote2,
                color = colorScheme.primary,
            )
        }
        if (expanded) {
            children.forEach { (cid, childScope) ->
                GenUiRenderNode(cid, childScope, depth + 1, expandedCounter, ctx)
            }
        }
    }
}

@Composable
private fun RenderList(
    node: GenUiComponentNode,
    scopePrefix: String,
    depth: Int,
    expandedCounter: IntArray,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val gap = (node.props["gap"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 24) ?: 8
    val dividers = (node.props["dividers"] as? JsonPrimitive)?.booleanOrNull ?: false
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap.dp),
    ) {
        children.forEachIndexed { idx, (cid, childScope) ->
            GenUiRenderNode(cid, childScope, depth + 1, expandedCounter, ctx)
            if (dividers && idx < children.lastIndex) {
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun RenderHeading(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val text = DynamicValueEvaluator.resolveString(node.props["text"], ctx.surface.dataModel, scopePrefix)
    if (text.isBlank()) return
    val level = (node.props["level"] as? JsonPrimitive)?.intOrNull?.coerceIn(1, 3) ?: 2
    val style = when (level) {
        1 -> GsTheme.emphasized(MiuixTheme.textStyles.headline1, FontWeight.SemiBold)
        3 -> GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium)
        else -> GsTheme.emphasized(MiuixTheme.textStyles.headline2, FontWeight.SemiBold)
    }
    Text(
        text = text,
        style = style,
        color = MiuixTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun RenderText(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val text = DynamicValueEvaluator.resolveString(node.props["text"], ctx.surface.dataModel, scopePrefix)
    if (text.isBlank()) return
    val tone = (node.props["tone"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    val tabular = (node.props["tabular"] as? JsonPrimitive)?.booleanOrNull ?: false
    val colorScheme = MiuixTheme.colorScheme
    val color = when (tone) {
        "muted" -> colorScheme.onSurfaceVariantSummary
        "primary" -> colorScheme.primary
        "error" -> colorScheme.error
        else -> colorScheme.onSurface
    }
    val baseStyle = MiuixTheme.textStyles.body2
    val style = if (tabular) baseStyle.copy(fontFeatureSettings = "tnum") else baseStyle
    Text(
        text = text,
        style = style,
        color = color,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun RenderMetricGrid(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val columns = (node.props["columns"] as? JsonPrimitive)?.intOrNull?.coerceIn(2, 4) ?: 3
    val resolvedItems = DynamicValueEvaluator.resolveElement(node.props["items"], ctx.surface.dataModel, scopePrefix) as? JsonArray
        ?: return
    val colorScheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        resolvedItems.chunked(columns).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { el ->
                    val obj = el as? JsonObject
                    val label = DynamicValueEvaluator.resolveString(obj?.get("label"), ctx.surface.dataModel, scopePrefix)
                    val value = DynamicValueEvaluator.resolveString(obj?.get("value"), ctx.surface.dataModel, scopePrefix)
                    val unit = DynamicValueEvaluator.resolveString(obj?.get("unit"), ctx.surface.dataModel, scopePrefix)
                    val tone = (obj?.get("tone") as? JsonPrimitive)?.contentOrNull.orEmpty()
                    val valColor = when (tone) {
                        "primary" -> colorScheme.primary
                        "error" -> colorScheme.error
                        else -> colorScheme.onSurface
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = label,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = if (unit.isNotBlank()) "$value$unit" else value,
                            style = GsTheme.emphasized(MiuixTheme.textStyles.headline2, FontWeight.SemiBold)
                                .copy(fontFeatureSettings = "tnum"),
                            color = valColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(columns - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun RenderProgressBar(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val value = (DynamicValueEvaluator.resolveDouble(node.props["value"], ctx.surface.dataModel, scopePrefix) ?: 0.0)
        .toFloat()
        .coerceIn(0f, 1f)
    val label = DynamicValueEvaluator.resolveString(node.props["label"], ctx.surface.dataModel, scopePrefix)
    val trailing = DynamicValueEvaluator.resolveString(node.props["trailing"], ctx.surface.dataModel, scopePrefix)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (label.isNotBlank() || trailing.isNotBlank()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = trailing,
                    style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        LinearProgressIndicator(progress = value, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun RenderBadge(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val label = DynamicValueEvaluator.resolveString(node.props["label"], ctx.surface.dataModel, scopePrefix)
    if (label.isBlank()) return
    val elRaw = (node.props["element"] as? JsonPrimitive)?.contentOrNull
    val parsedEl = parseElementType(elRaw)
    if (parsedEl != null) {
        GsElementChip(element = parsedEl, modifier = modifier)
        return
    }
    val tone = (node.props["tone"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    val colorScheme = MiuixTheme.colorScheme
    val (bg, fg) = when (tone) {
        "primary" -> colorScheme.primaryContainer to colorScheme.onPrimaryContainer
        "error" -> colorScheme.errorContainer to colorScheme.onErrorContainer
        else -> colorScheme.surfaceContainerHigh to colorScheme.onSurface
    }
    Text(
        text = label,
        style = MiuixTheme.textStyles.footnote2,
        color = fg,
        modifier = modifier
            .squircleBackground(bg, GsTheme.shapes.chip)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RenderChipGroup(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val items = DynamicValueEvaluator.resolveElement(node.props["items"], ctx.surface.dataModel, scopePrefix) as? JsonArray
        ?: return
    val colorScheme = MiuixTheme.colorScheme
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { el ->
            val label = DynamicValueEvaluator.resolveString(el, ctx.surface.dataModel, scopePrefix)
            if (label.isNotBlank()) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.chip)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun RenderCallout(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val title = DynamicValueEvaluator.resolveString(node.props["title"], ctx.surface.dataModel, scopePrefix)
    val text = DynamicValueEvaluator.resolveString(node.props["text"], ctx.surface.dataModel, scopePrefix)
    val tone = (node.props["tone"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    val colorScheme = MiuixTheme.colorScheme
    val (bg, fg) = when (tone) {
        "error" -> colorScheme.errorContainer to colorScheme.onErrorContainer
        "warning" -> colorScheme.tertiaryContainer to colorScheme.onTertiaryContainer
        else -> colorScheme.surfaceContainer to colorScheme.onSurface
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleBackground(bg, GsTheme.shapes.cardInner)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                style = GsTheme.emphasized(MiuixTheme.textStyles.body2, FontWeight.SemiBold),
                color = fg,
            )
        }
        if (text.isNotBlank()) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote1,
                color = fg,
            )
        }
    }
}

@Composable
private fun RenderDataTable(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val headers = (node.props["headers"] as? JsonArray)
        ?.map { DynamicValueEvaluator.resolveString(it, ctx.surface.dataModel, scopePrefix) }
        .orEmpty()
    val rows = (DynamicValueEvaluator.resolveElement(node.props["rows"], ctx.surface.dataModel, scopePrefix) as? JsonArray)
        ?.mapNotNull { rowEl ->
            (rowEl as? JsonArray)?.map { cell ->
                DynamicValueEvaluator.resolveString(cell, ctx.surface.dataModel, scopePrefix)
            }
        }
        .orEmpty()
    if (headers.isEmpty() && rows.isEmpty()) return
    val colorScheme = MiuixTheme.colorScheme
    val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .squircleClip(GsTheme.shapes.cardInner)
            .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .squircleBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.45f), GsTheme.shapes.cardInner),
    ) {
        val innerMaxWidthDp = (maxWidth.value - 16f).coerceAtLeast(160f)
        val colGapDp = 10f
        val totalGaps = colGapDp * (colCount - 1)
        val idealWidths = remember(headers, rows, colCount) {
            List(colCount) { c ->
                val hLen = estimateGenUiCellWidthDp(headers.getOrNull(c).orEmpty())
                val rLen = rows.maxOfOrNull { estimateGenUiCellWidthDp(it.getOrNull(c).orEmpty()) } ?: 0f
                maxOf(hLen, rLen).coerceIn(56f, 168f)
            }
        }
        val totalIdeal = idealWidths.sum() + totalGaps
        val colWidths = remember(idealWidths, innerMaxWidthDp, colCount) {
            val available = (innerMaxWidthDp - totalGaps).coerceAtLeast(56f * colCount)
            when {
                totalIdeal <= innerMaxWidthDp -> {
                    val scale = available / idealWidths.sum().coerceAtLeast(1f)
                    idealWidths.map { (it * scale).dp }
                }
                colCount <= 3 && totalIdeal <= innerMaxWidthDp * 1.32f -> {
                    val scale = available / idealWidths.sum().coerceAtLeast(1f)
                    idealWidths.map { (it * scale).coerceAtLeast(56f).dp }
                }
                else -> idealWidths.map { it.dp }
            }
        }
        val needsScroll = colWidths.sumOf { it.value.toDouble() }.toFloat() + totalGaps > innerMaxWidthDp + 1f

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .let { if (needsScroll) it.horizontalScroll(rememberScrollState()) else it }
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (headers.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(colGapDp.dp)) {
                    for (c in 0 until colCount) {
                        Text(
                            text = headers.getOrNull(c).orEmpty(),
                            style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold),
                            color = colorScheme.onSurface,
                            modifier = Modifier.width(colWidths[c]),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                HorizontalDivider()
            }
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(colGapDp.dp)) {
                    for (c in 0 until colCount) {
                        Text(
                            text = row.getOrNull(c).orEmpty(),
                            style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                            color = colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.width(colWidths[c]),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RenderImage(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val url = DynamicValueEvaluator.resolveString(node.props["url"], ctx.surface.dataModel, scopePrefix)
    if (url.isBlank()) return
    val heightDp = (node.props["height"] as? JsonPrimitive)?.intOrNull?.coerceIn(48, 280) ?: 120
    val caption = DynamicValueEvaluator.resolveString(node.props["caption"], ctx.surface.dataModel, scopePrefix)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AsyncImage(
            model = url,
            contentDescription = caption.ifBlank { null },
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .squircleClip(GsTheme.shapes.cardInner),
        )
        if (caption.isNotBlank()) {
            Text(
                text = caption,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

// ======================== Interactive Two-Way Bound Controls ========================

@Composable
private fun RenderButton(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val label = DynamicValueEvaluator.resolveString(node.props["label"], ctx.surface.dataModel, scopePrefix)
        .ifBlank { "执行" }
    val variant = (node.props["variant"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    val actionObj = node.props["action"] as? JsonObject
    val eventObj = actionObj?.get("event") as? JsonObject
    val eventName = (eventObj?.get("name") as? JsonPrimitive)?.contentOrNull.orEmpty()
    val fnObj = actionObj?.get("functionCall") as? JsonObject
    val fnCallName = (fnObj?.get("call") as? JsonPrimitive)?.contentOrNull.orEmpty()

    val resolvedContext = buildJsonObject {
        (eventObj?.get("context") as? JsonObject)?.forEach { (k, v) ->
            val resolved = DynamicValueEvaluator.resolveElement(v, ctx.surface.dataModel, scopePrefix)
            if (resolved != null) put(k, resolved)
        }
    }
    val resolvedFnArgs = buildJsonObject {
        (fnObj?.get("args") as? JsonObject)?.forEach { (k, v) ->
            val resolved = DynamicValueEvaluator.resolveElement(v, ctx.surface.dataModel, scopePrefix)
            if (resolved != null) put(k, resolved)
        }
    }
    val completedKey = "$eventName:${(resolvedContext["title"] as? JsonPrimitive)?.contentOrNull.orEmpty()}"
    val isCompleted = eventName.isNotBlank() && completedKey in ctx.completedActionKeys

    TextButton(
        text = if (isCompleted) "已完成" else label,
        enabled = !isCompleted && (eventName.isNotBlank() || fnCallName.isNotBlank()),
        onClick = {
            when {
                eventName.isNotBlank() -> ctx.onGestureAction(node.id, eventName, resolvedContext)
                fnCallName.isNotBlank() -> ctx.onLocalFunctionCall(fnCallName, resolvedFnArgs)
            }
        },
        minHeight = 38.dp,
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        colors = if (variant == "primary") {
            ButtonDefaults.textButtonColorsPrimary()
        } else {
            ButtonDefaults.textButtonColors()
        },
        modifier = modifier,
    )
}

@Composable
private fun RenderSlider(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val pathRaw = (node.props["valuePath"] as? JsonPrimitive)?.contentOrNull ?: return
    val resolvedPath = JsonPointer.resolvePath(pathRaw, scopePrefix)
    val label = DynamicValueEvaluator.resolveString(node.props["label"], ctx.surface.dataModel, scopePrefix)
    val rawMin = (node.props["min"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }?.toFloat() ?: 0f
    val rawMax = (node.props["max"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() }?.toFloat()
        ?: maxOf(100f, rawMin + 1f)
    val minVal = rawMin
    val maxVal = rawMax.coerceAtLeast(minVal + 1f)
    val step = (node.props["step"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it.isFinite() && it >= 0.0 }?.toFloat() ?: 0f
    val unit = (node.props["unit"] as? JsonPrimitive)?.contentOrNull.orEmpty()

    val currentVal = ((JsonPointer.get(ctx.surface.dataModel, resolvedPath) as? JsonPrimitive)?.doubleOrNull
        ?.takeIf { it.isFinite() }?.toFloat()
        ?: minVal).coerceIn(minVal, maxVal)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${if (step >= 1f || step == 0f && currentVal % 1f == 0f) currentVal.roundToInt().toString() else "%.1f".format(currentVal)}$unit",
                style = MiuixTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                color = MiuixTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
        Slider(
            value = currentVal,
            onValueChange = { raw ->
                val snapped = if (step > 0f) {
                    (minVal + ((raw - minVal) / step).roundToInt() * step).coerceIn(minVal, maxVal)
                } else {
                    raw.coerceIn(minVal, maxVal)
                }
                ctx.onUserInput(resolvedPath, JsonPrimitive(snapped.toDouble()))
            },
            valueRange = minVal..maxVal,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun RenderSwitch(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val pathRaw = (node.props["valuePath"] as? JsonPrimitive)?.contentOrNull ?: return
    val resolvedPath = JsonPointer.resolvePath(pathRaw, scopePrefix)
    val label = DynamicValueEvaluator.resolveString(node.props["label"], ctx.surface.dataModel, scopePrefix)
    val summary = DynamicValueEvaluator.resolveString(node.props["summary"], ctx.surface.dataModel, scopePrefix)
    val checked = (JsonPointer.get(ctx.surface.dataModel, resolvedPath) as? JsonPrimitive)?.booleanOrNull ?: false

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurface)
            if (summary.isNotBlank()) {
                Text(
                    text = summary,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = { ctx.onUserInput(resolvedPath, JsonPrimitive(it)) },
        )
    }
}

@Composable
private fun RenderCheckBox(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    // Uses Miuix Switch-backed toggle row for consistent HyperOS tactile styling
    RenderSwitch(node, scopePrefix, ctx, modifier)
}

@Composable
private fun RenderTextField(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val pathRaw = (node.props["valuePath"] as? JsonPrimitive)?.contentOrNull ?: return
    val resolvedPath = JsonPointer.resolvePath(pathRaw, scopePrefix)
    val label = DynamicValueEvaluator.resolveString(node.props["label"], ctx.surface.dataModel, scopePrefix)
    val numeric = (node.props["numeric"] as? JsonPrimitive)?.booleanOrNull ?: false
    val currentStr = (JsonPointer.get(ctx.surface.dataModel, resolvedPath) as? JsonPrimitive)?.contentOrNull.orEmpty()

    TextField(
        value = currentStr,
        onValueChange = { next ->
            if (numeric) {
                val parsed = next.toDoubleOrNull()
                if (parsed != null && parsed.isFinite()) {
                    ctx.onUserInput(resolvedPath, JsonPrimitive(parsed))
                } else if (next.isEmpty()) {
                    ctx.onUserInput(resolvedPath, JsonPrimitive(0.0))
                }
            } else {
                ctx.onUserInput(resolvedPath, JsonPrimitive(next))
            }
        },
        label = label,
        useLabelAsPlaceholder = true,
        singleLine = true,
        modifier = modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RenderChoicePicker(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val pathRaw = (node.props["valuePath"] as? JsonPrimitive)?.contentOrNull ?: return
    val resolvedPath = JsonPointer.resolvePath(pathRaw, scopePrefix)
    val label = DynamicValueEvaluator.resolveString(node.props["label"], ctx.surface.dataModel, scopePrefix)
    val options = (node.props["options"] as? JsonArray)?.mapNotNull { el ->
        val obj = el as? JsonObject ?: return@mapNotNull null
        val v = (obj["value"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val l = (obj["label"] as? JsonPrimitive)?.contentOrNull.orEmpty().ifBlank { v }
        if (v.isBlank()) null else v to l
    }.orEmpty()
    if (options.isEmpty()) return

    val selected = (JsonPointer.get(ctx.surface.dataModel, resolvedPath) as? JsonPrimitive)?.contentOrNull.orEmpty()
    val colorScheme = MiuixTheme.colorScheme

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotBlank()) {
            Text(text = label, style = MiuixTheme.textStyles.footnote1, color = colorScheme.onSurfaceVariantSummary)
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (value, optLabel) ->
                val active = value == selected
                Text(
                    text = optLabel,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (active) colorScheme.onPrimary else colorScheme.onSurface,
                    modifier = Modifier
                        .squircleClip(GsTheme.shapes.chip)
                        .squircleBackground(
                            if (active) colorScheme.primary else colorScheme.surfaceContainerHigh,
                            GsTheme.shapes.chip,
                        )
                        .clickable { ctx.onUserInput(resolvedPath, JsonPrimitive(value)) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun RenderStepper(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val pathRaw = (node.props["valuePath"] as? JsonPrimitive)?.contentOrNull ?: return
    val resolvedPath = JsonPointer.resolvePath(pathRaw, scopePrefix)
    val label = DynamicValueEvaluator.resolveString(node.props["label"], ctx.surface.dataModel, scopePrefix)
    val minVal = (node.props["min"] as? JsonPrimitive)?.intOrNull ?: 0
    val rawMax = (node.props["max"] as? JsonPrimitive)?.intOrNull ?: maxOf(20, minVal)
    val maxVal = rawMax.coerceAtLeast(minVal)
    val step = (node.props["step"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(1) ?: 1
    val unit = (node.props["unit"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    val current = ((JsonPointer.get(ctx.surface.dataModel, resolvedPath) as? JsonPrimitive)?.doubleOrNull
        ?.takeIf { it.isFinite() }?.roundToInt()
        ?: minVal).coerceIn(minVal, maxVal)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                text = "−",
                enabled = current > minVal,
                onClick = { ctx.onUserInput(resolvedPath, JsonPrimitive((current - step).coerceAtLeast(minVal))) },
                minHeight = 32.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                colors = ButtonDefaults.textButtonColors(),
            )
            Text(
                text = "$current$unit",
                style = GsTheme.emphasized(MiuixTheme.textStyles.body2, FontWeight.SemiBold)
                    .copy(fontFeatureSettings = "tnum"),
                color = MiuixTheme.colorScheme.onSurface,
            )
            TextButton(
                text = "+",
                enabled = current < maxVal,
                onClick = { ctx.onUserInput(resolvedPath, JsonPrimitive((current + step).coerceAtMost(maxVal))) },
                minHeight = 32.dp,
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                colors = ButtonDefaults.textButtonColors(),
            )
        }
    }
}

// ======================== Verified Genshin Domain Presenters ========================

@Composable
private fun RenderGsCharacterBadge(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val rawName = DynamicValueEvaluator.resolveString(node.props["characterName"], ctx.surface.dataModel, scopePrefix)
    val rawId = DynamicValueEvaluator.resolveString(node.props["characterId"], ctx.surface.dataModel, scopePrefix)
    val matched = ctx.wikiIndex.matchCharacter(rawId.ifBlank { rawName })
    val displayName = matched?.name ?: rawName.ifBlank { rawId }
    val subtitle = DynamicValueEvaluator.resolveString(node.props["subtitle"], ctx.surface.dataModel, scopePrefix)
    val level = DynamicValueEvaluator.resolveDouble(node.props["level"], ctx.surface.dataModel, scopePrefix)?.roundToInt()
    val constellation = DynamicValueEvaluator.resolveDouble(node.props["constellation"], ctx.surface.dataModel, scopePrefix)?.roundToInt()
    val colorScheme = MiuixTheme.colorScheme

    Row(
        modifier = modifier
            .fillMaxWidth()
            .squircleClip(GsTheme.shapes.cardInner)
            .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .let { base ->
                if (matched != null) {
                    base.clickable {
                        ctx.onGestureAction(
                            node.id,
                            "nav.character",
                            buildJsonObject {
                                put("characterId", matched.id)
                                put("characterName", matched.name)
                            },
                        )
                    }
                } else {
                    base
                }
            }
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (matched != null && matched.icon.isNotBlank()) {
            GsAvatar(
                name = displayName,
                rarity = matched.rarity,
                element = matched.element,
                size = GsAvatarSize.Small,
                image = {
                    GsNetworkImage(
                        icon = matched.icon,
                        contentDescription = displayName,
                        modifier = Modifier.size(40.dp),
                    )
                },
            )
        } else {
            GsAvatar(
                name = displayName,
                rarity = matched?.rarity ?: Rarity.FOUR,
                element = matched?.element,
                size = GsAvatarSize.Small,
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = displayName,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.body2, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                )
                if (matched == null) {
                    Text(
                        text = "未核验",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.error,
                    )
                }
            }
            val metaParts = buildList {
                if (level != null) add("Lv.$level")
                if (constellation != null) add("C$constellation")
                if (subtitle.isNotBlank()) add(subtitle)
            }
            if (metaParts.isNotEmpty()) {
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        matched?.element?.let { el -> GsElementChip(element = el) }
    }
}

@Composable
private fun RenderGsCharacterCard(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val weaponName = DynamicValueEvaluator.resolveString(node.props["weaponName"], ctx.surface.dataModel, scopePrefix)
    val artifactSet = DynamicValueEvaluator.resolveString(node.props["artifactSet"], ctx.surface.dataModel, scopePrefix)
    val metrics = DynamicValueEvaluator.resolveElement(node.props["metrics"], ctx.surface.dataModel, scopePrefix) as? JsonArray

    GenUiNestedCard(modifier = modifier) {
        RenderGsCharacterBadge(node, scopePrefix, ctx, Modifier)
        if (weaponName.isNotBlank() || artifactSet.isNotBlank()) {
            Text(
                text = listOfNotNull(
                    weaponName.takeIf { it.isNotBlank() }?.let { "武器：$it" },
                    artifactSet.takeIf { it.isNotBlank() }?.let { "圣遗物：$it" },
                ).joinToString("  ·  "),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (metrics != null && metrics.isNotEmpty()) {
            val metricNode = GenUiComponentNode(
                id = "${node.id}_metrics",
                component = "MetricGrid",
                props = buildJsonObject {
                    put("columns", 3)
                    put("items", metrics)
                },
            )
            RenderMetricGrid(metricNode, scopePrefix, ctx, Modifier)
        }
    }
}

@Composable
private fun RenderGsWeaponBadge(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val rawName = DynamicValueEvaluator.resolveString(node.props["weaponName"], ctx.surface.dataModel, scopePrefix)
    val rawId = DynamicValueEvaluator.resolveString(node.props["weaponId"], ctx.surface.dataModel, scopePrefix)
    val matched = ctx.wikiIndex.matchWeapon(rawId.ifBlank { rawName })
    val displayName = matched?.name ?: rawName.ifBlank { rawId }
    val level = DynamicValueEvaluator.resolveDouble(node.props["level"], ctx.surface.dataModel, scopePrefix)?.roundToInt()
    val ref = DynamicValueEvaluator.resolveDouble(node.props["refinement"], ctx.surface.dataModel, scopePrefix)?.roundToInt()
    val colorScheme = MiuixTheme.colorScheme

    Row(
        modifier = modifier
            .fillMaxWidth()
            .squircleClip(GsTheme.shapes.cardInner)
            .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .let { base ->
                if (matched != null) {
                    base.clickable {
                        ctx.onGestureAction(
                            node.id,
                            "nav.weapon",
                            buildJsonObject {
                                put("weaponId", matched.id)
                                put("weaponName", matched.name)
                            },
                        )
                    }
                } else {
                    base
                }
            }
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (matched != null && matched.icon.isNotBlank()) {
            GsNetworkImage(
                icon = matched.icon,
                contentDescription = displayName,
                modifier = Modifier.size(38.dp).squircleClip(GsTheme.shapes.avatarSmall),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = displayName,
                style = GsTheme.emphasized(MiuixTheme.textStyles.body2, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
            val meta = listOfNotNull(level?.let { "Lv.$it" }, ref?.let { "精炼 $it" }).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        if (matched == null) {
            Text(text = "未核验", style = MiuixTheme.textStyles.footnote2, color = colorScheme.error)
        }
    }
}

@Composable
private fun RenderGsArtifactStrip(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val items = DynamicValueEvaluator.resolveElement(node.props["items"], ctx.surface.dataModel, scopePrefix) as? JsonArray
        ?: return
    val totalCv = DynamicValueEvaluator.resolveDouble(node.props["totalCv"], ctx.surface.dataModel, scopePrefix)
    val colorScheme = MiuixTheme.colorScheme

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (totalCv != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "圣遗物词条体检",
                    style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                )
                Text(
                    text = "总双暴分 %.1f CV".format(totalCv),
                    style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold)
                        .copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.primary,
                )
            }
        }
        items.forEach { el ->
            val obj = el as? JsonObject ?: return@forEach
            val slot = DynamicValueEvaluator.resolveString(obj["slot"], ctx.surface.dataModel, scopePrefix)
            val setName = DynamicValueEvaluator.resolveString(obj["setName"], ctx.surface.dataModel, scopePrefix)
            val mainStat = DynamicValueEvaluator.resolveString(obj["mainStat"], ctx.surface.dataModel, scopePrefix)
            val cv = DynamicValueEvaluator.resolveDouble(obj["cv"], ctx.surface.dataModel, scopePrefix)
            val subs = (obj["subStats"] as? JsonArray)
                ?.map { DynamicValueEvaluator.resolveString(it, ctx.surface.dataModel, scopePrefix) }
                ?.filter { it.isNotBlank() }
                .orEmpty()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = listOf(slot, setName).filter { it.isNotBlank() }.joinToString(" · "),
                        style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.Medium),
                        color = colorScheme.onSurface,
                    )
                    if (cv != null) {
                        Text(
                            text = "%.1f CV".format(cv),
                            style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                            color = colorScheme.primary,
                        )
                    }
                }
                if (mainStat.isNotBlank()) {
                    Text(
                        text = "主词条：$mainStat",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (subs.isNotEmpty()) {
                    Text(
                        text = subs.joinToString("  ·  "),
                        style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RenderGsTeamRoster(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val title = DynamicValueEvaluator.resolveString(node.props["title"], ctx.surface.dataModel, scopePrefix)
    val subtitle = DynamicValueEvaluator.resolveString(node.props["subtitle"], ctx.surface.dataModel, scopePrefix)
    val rotation = DynamicValueEvaluator.resolveString(node.props["rotation"], ctx.surface.dataModel, scopePrefix)
    val substitutes = DynamicValueEvaluator.resolveString(node.props["substitutes"], ctx.surface.dataModel, scopePrefix)
    val membersArr = DynamicValueEvaluator.resolveElement(node.props["members"], ctx.surface.dataModel, scopePrefix) as? JsonArray
        ?: return
    val tagsArr = DynamicValueEvaluator.resolveElement(node.props["tags"], ctx.surface.dataModel, scopePrefix) as? JsonArray
    val colorScheme = MiuixTheme.colorScheme

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.headline2, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
        if (tagsArr != null && tagsArr.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                tagsArr.forEach { t ->
                    val label = DynamicValueEvaluator.resolveString(t, ctx.surface.dataModel, scopePrefix)
                    if (label.isNotBlank()) {
                        Text(
                            text = label,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .squircleBackground(colorScheme.primaryContainer, GsTheme.shapes.chip)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            membersArr.take(4).forEach { mEl ->
                val obj = mEl as? JsonObject
                val name = when (mEl) {
                    is JsonPrimitive -> mEl.contentOrNull.orEmpty()
                    is JsonObject -> DynamicValueEvaluator.resolveString(obj?.get("name"), ctx.surface.dataModel, scopePrefix)
                    else -> ""
                }
                val role = DynamicValueEvaluator.resolveString(obj?.get("role"), ctx.surface.dataModel, scopePrefix)
                val weapon = DynamicValueEvaluator.resolveString(obj?.get("weapon"), ctx.surface.dataModel, scopePrefix)
                val matched = ctx.wikiIndex.matchCharacter(name)

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .squircleClip(GsTheme.shapes.cardInner)
                        .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
                        .let { base ->
                            if (matched != null) {
                                base.clickable {
                                    ctx.onGestureAction(
                                        node.id,
                                        "nav.character",
                                        buildJsonObject {
                                            put("characterId", matched.id)
                                            put("characterName", matched.name)
                                        },
                                    )
                                }
                            } else {
                                base
                            }
                        }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (matched != null && matched.icon.isNotBlank()) {
                        GsAvatar(
                            name = matched.name,
                            rarity = matched.rarity,
                            element = matched.element,
                            size = GsAvatarSize.Small,
                            image = {
                                GsNetworkImage(
                                    icon = matched.icon,
                                    contentDescription = matched.name,
                                    modifier = Modifier.size(40.dp),
                                )
                            },
                        )
                    } else {
                        GsAvatar(
                            name = name,
                            rarity = Rarity.FOUR,
                            element = null,
                            size = GsAvatarSize.Small,
                        )
                    }
                    Text(
                        text = matched?.name ?: name,
                        style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.Medium),
                        color = if (matched != null) colorScheme.onSurface else colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (role.isNotBlank()) {
                        Text(
                            text = role,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (weapon.isNotBlank()) {
                        Text(
                            text = weapon,
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (rotation.isNotBlank()) {
            Text(
                text = "输出手法：$rotation",
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurface,
            )
        }
        if (substitutes.isNotBlank()) {
            Text(
                text = "下位替代：$substitutes",
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun RenderGsMaterialList(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val title = DynamicValueEvaluator.resolveString(node.props["title"], ctx.surface.dataModel, scopePrefix)
    val items = DynamicValueEvaluator.resolveElement(node.props["items"], ctx.surface.dataModel, scopePrefix) as? JsonArray
        ?: return
    val colorScheme = MiuixTheme.colorScheme

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title.isNotBlank()) {
            Text(
                text = title,
                style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold),
                color = colorScheme.onSurface,
            )
        }
        items.forEach { el ->
            val obj = el as? JsonObject ?: return@forEach
            val name = DynamicValueEvaluator.resolveString(obj["name"], ctx.surface.dataModel, scopePrefix)
            val count = DynamicValueEvaluator.resolveDouble(obj["count"], ctx.surface.dataModel, scopePrefix)?.roundToInt() ?: 0
            val todayAvailable = (obj["todayAvailable"] as? JsonPrimitive)?.booleanOrNull ?: false
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = name,
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurface,
                    )
                    if (todayAvailable) {
                        Text(
                            text = "今日可刷",
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .squircleBackground(colorScheme.primaryContainer, GsTheme.shapes.chip)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = "×$count",
                    style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold)
                        .copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun RenderCanvasPlaceholder(node: GenUiComponentNode, modifier: Modifier) {
    val colorScheme = MiuixTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "原生 Canvas 视图 (${node.id})",
            style = GsTheme.emphasized(MiuixTheme.textStyles.footnote1, FontWeight.SemiBold),
            color = colorScheme.onSurface,
        )
        Text(
            text = "L3 矢量绘制引擎将在 Phase G3 激活",
            style = MiuixTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun RenderArtifactCoverCard(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val artifactId = DynamicValueEvaluator.resolveString(node.props["artifactId"], ctx.surface.dataModel, scopePrefix)
    val title = DynamicValueEvaluator.resolveString(node.props["title"], ctx.surface.dataModel, scopePrefix)
        .ifBlank { "交互式视图" }
    val summary = DynamicValueEvaluator.resolveString(node.props["summary"], ctx.surface.dataModel, scopePrefix)
    GenUiNestedCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.body2, FontWeight.SemiBold),
                    color = MiuixTheme.colorScheme.onSurface,
                )
                if (summary.isNotBlank()) {
                    Text(
                        text = summary,
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            TextButton(
                text = "打开",
                enabled = artifactId.isNotBlank(),
                onClick = {
                    ctx.onGestureAction(
                        node.id,
                        "artifact.open",
                        buildJsonObject { put("artifactId", artifactId) },
                    )
                },
                minHeight = 34.dp,
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
private fun RenderFallbackUnknownComponent(node: GenUiComponentNode, modifier: Modifier) {
    val colorScheme = MiuixTheme.colorScheme
    Text(
        text = "未支持组件：${node.component} (#${node.id})",
        style = MiuixTheme.textStyles.footnote2,
        color = colorScheme.onSurfaceVariantSummary,
        modifier = modifier
            .fillMaxWidth()
            .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .padding(8.dp),
    )
}

private fun estimateGenUiCellWidthDp(text: String): Float {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return 56f
    var w = 12f
    for (ch in trimmed) {
        w += if (ch.code > 127) 12.5f else 7.2f
    }
    return w
}

private fun parseElementType(raw: String?): ElementType? = when (raw?.trim()?.lowercase()) {
    "pyro", "火" -> ElementType.PYRO
    "hydro", "水" -> ElementType.HYDRO
    "anemo", "风" -> ElementType.ANEMO
    "electro", "雷" -> ElementType.ELECTRO
    "dendro", "草" -> ElementType.DENDRO
    "cryo", "冰" -> ElementType.CRYO
    "geo", "岩" -> ElementType.GEO
    else -> null
}
