package com.mygenshin.core.genui.renderer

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Item
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.mygenshin.core.designsystem.effect.gsClickable
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsBorder
import com.mygenshin.core.designsystem.theme.gsClip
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
import com.mygenshin.core.ui.GsCheckboxPreference
import com.mygenshin.core.ui.GsChip
import com.mygenshin.core.ui.GsControlSurface
import com.mygenshin.core.ui.GsElementChip
import com.mygenshin.core.ui.GsLinearProgressIndicator
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsSegmentedTabs
import com.mygenshin.core.ui.GsSlider
import com.mygenshin.core.ui.GsSwitchPreference
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsTextField
import kotlin.math.roundToInt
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

internal data class GenUiRenderContext(
    val surface: GenUiLiveSurfaceState,
    val wikiIndex: GenUiWikiIndex,
    val budget: GenUiBudgetConfig,
    val completedActionKeys: Set<String>,
    val onUserInput: (path: String, value: JsonElement) -> Unit,
    val onGestureAction: (sourceComponentId: String, actionName: String, context: JsonObject) -> Unit,
    val onLocalFunctionCall: (fnName: String, payload: JsonObject) -> Unit = { _, _ -> },
    val rootHeaderAction: (@Composable () -> Unit)? = null,
)

private val HEAVY_FULL_WIDTH_COMPONENTS = setOf(
    "GsCharacterCard",
    "Card",
    "DataTable",
    "GsArtifactStrip",
    "GsTeamRoster",
    "CanvasView",
)

private fun containsHeavyComponent(
    nodeId: String,
    componentsById: Map<String, GenUiComponentNode>,
    includeMetricGrid: Boolean,
    depth: Int = 0,
): Boolean {
    if (depth > 3) return false
    val node = componentsById[nodeId] ?: return false
    if (node.component in HEAVY_FULL_WIDTH_COMPONENTS) return true
    if (includeMetricGrid && node.component == "MetricGrid") return true
    if (node.component != "Column" && node.component != "Row" && node.component != "List") return false
    val childIds = buildList {
        (node.props["child"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let(::add)
        (node.props["children"] as? JsonArray)?.forEach { el ->
            (el as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let(::add)
        }
    }
    return childIds.any { containsHeavyComponent(it, componentsById, includeMetricGrid, depth + 1) }
}

@Composable
internal fun GenUiRenderNode(
    nodeId: String,
    scopePrefix: String,
    depth: Int,
    ctx: GenUiRenderContext,
    modifier: Modifier = Modifier,
) {
    if (depth > ctx.budget.maxTreeDepth) return
    val node = ctx.surface.componentsById[nodeId] ?: return
    if (depth == 1 && ctx.rootHeaderAction != null &&
        node.component != "Column" && node.component != "Card" && node.component != "GsTeamRoster"
    ) {
        val action = ctx.rootHeaderAction
        Box(modifier = modifier.fillMaxWidth()) {
            GenUiRenderNode(
                nodeId = nodeId,
                scopePrefix = scopePrefix,
                depth = depth,
                ctx = ctx.copy(rootHeaderAction = null),
                modifier = Modifier.fillMaxWidth(),
            )
            Box(modifier = Modifier.align(Alignment.TopEnd)) { action() }
        }
        return
    }

    when (node.component) {
        // ---------------- Layout Primitives ----------------
        "Column" -> RenderColumn(node, scopePrefix, depth, ctx, modifier)
        "Row" -> RenderRow(node, scopePrefix, depth, ctx, modifier)
        "Grid" -> RenderGrid(node, scopePrefix, depth, ctx, modifier)
        "Card" -> RenderCard(node, scopePrefix, depth, ctx, modifier)
        "Tabs" -> RenderTabs(node, scopePrefix, depth, ctx, modifier)
        "Collapsible" -> RenderCollapsible(node, scopePrefix, depth, ctx, modifier)
        "List" -> RenderList(node, scopePrefix, depth, ctx, modifier)
        "Divider" -> Divider(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp))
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
        "Switch" -> RenderToggle(node, scopePrefix, ctx, modifier, checkbox = false)
        "CheckBox" -> RenderToggle(node, scopePrefix, ctx, modifier, checkbox = true)
        "TextField" -> RenderTextField(node, scopePrefix, ctx, modifier)
        "ChoicePicker" -> RenderChoicePicker(node, scopePrefix, ctx, modifier)
        "Stepper" -> RenderStepper(node, scopePrefix, ctx, modifier)
        // ---------------- Verified Genshin Domain Presenters ----------------
        "GsCharacterBadge" -> RenderGsCharacterBadge(node, scopePrefix, ctx, modifier)
        "GsCharacterCard" -> RenderGsCharacterCard(node, scopePrefix, ctx, modifier)
        "GsWeaponBadge" -> RenderGsWeaponBadge(node, scopePrefix, ctx, modifier)
        "GsArtifactStrip" -> RenderGsArtifactStrip(node, scopePrefix, ctx, modifier)
        "GsTeamRoster" -> RenderGsTeamRoster(node, scopePrefix, depth, ctx, modifier)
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
    maxItems: Int = 64,
): List<Pair<String, String>> {
    val result = mutableListOf<Pair<String, String>>()
    (node.props["child"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let { cid ->
        result += cid to scopePrefix
    }
    when (val childrenEl = node.props["children"]) {
        is JsonArray -> {
            childrenEl.take(maxItems).forEach { el ->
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
                val count = (arr?.size ?: 0).coerceAtMost(maxItems)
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
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val gap = (node.props["gap"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 24) ?: 8
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix, ctx.budget.maxExpandedNodes)
    val rootAction = if (depth == 1) ctx.rootHeaderAction else null
    val childCtx = if (rootAction != null) ctx.copy(rootHeaderAction = null) else ctx
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap.dp),
    ) {
        children.forEachIndexed { idx, (cid, childScope) ->
            if (idx == 0 && rootAction != null) {
                val firstNode = ctx.surface.componentsById[cid]
                if (firstNode?.component == "Heading") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            GenUiRenderNode(cid, childScope, depth + 1, childCtx)
                        }
                        rootAction()
                    }
                } else {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        GenUiRenderNode(cid, childScope, depth + 1, childCtx)
                        Box(modifier = Modifier.align(Alignment.TopEnd)) { rootAction() }
                    }
                }
            } else {
                GenUiRenderNode(cid, childScope, depth + 1, childCtx)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RenderRow(
    node: GenUiComponentNode,
    scopePrefix: String,
    depth: Int,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val gap = (node.props["gap"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 24) ?: 8
    val wrap = (node.props["wrap"] as? JsonPrimitive)?.booleanOrNull ?: false
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix, ctx.budget.maxExpandedNodes)
    if (wrap) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(gap.dp),
            verticalArrangement = Arrangement.spacedBy(gap.dp),
        ) {
            children.forEach { (cid, childScope) ->
                GenUiRenderNode(cid, childScope, depth + 1, ctx)
            }
        }
    } else {
        val hasHeavyCard = children.size >= 2 && children.any { (cid, _) ->
            containsHeavyComponent(cid, ctx.surface.componentsById, includeMetricGrid = false)
        }
        BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
            if (hasHeavyCard && maxWidth < 460.dp) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(gap.dp),
                ) {
                    children.forEach { (cid, childScope) ->
                        GenUiRenderNode(cid, childScope, depth + 1, ctx, Modifier.fillMaxWidth())
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    children.forEach { (cid, childScope) ->
                        Box(modifier = Modifier.weight(1f)) {
                            GenUiRenderNode(cid, childScope, depth + 1, ctx, Modifier.fillMaxWidth())
                        }
                    }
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
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val requestedColumns = (node.props["columns"] as? JsonPrimitive)?.intOrNull?.coerceIn(1, 4) ?: 2
    val gap = (node.props["gap"] as? JsonPrimitive)?.intOrNull?.coerceIn(4, 20) ?: 8
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix, ctx.budget.maxExpandedNodes)
    val hasHeavyChild = children.any { (cid, _) ->
        containsHeavyComponent(cid, ctx.surface.componentsById, includeMetricGrid = true)
    }
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val columns = when {
            hasHeavyChild && maxWidth < 460.dp -> 1
            else -> minOf(requestedColumns, (maxWidth / 156.dp).toInt().coerceAtLeast(1))
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap.dp),
        ) {
            children.chunked(columns).forEach { rowItems ->
                if (columns == 1) {
                    val (cid, childScope) = rowItems.first()
                    GenUiRenderNode(cid, childScope, depth + 1, ctx, Modifier.fillMaxWidth())
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(gap.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        rowItems.forEach { (cid, childScope) ->
                            Box(modifier = Modifier.weight(1f)) {
                                GenUiRenderNode(cid, childScope, depth + 1, ctx)
                            }
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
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
    val colorScheme = GsTheme.colorScheme
    val shape = GsTheme.shapes.cardInner
    Column(
        modifier = modifier
            .fillMaxWidth()
            .gsClip(shape)
            .gsBackground(colorScheme.surfaceContainer, shape)
            .gsBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.35f), shape)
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
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val title = DynamicValueEvaluator.resolveString(node.props["title"], ctx.surface.dataModel, scopePrefix)
    val subtitle = DynamicValueEvaluator.resolveString(node.props["subtitle"], ctx.surface.dataModel, scopePrefix)
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix, ctx.budget.maxExpandedNodes)
    val rootAction = if (depth == 1) ctx.rootHeaderAction else null
    val childCtx = if (rootAction != null) ctx.copy(rootHeaderAction = null) else ctx
    GenUiNestedCard(modifier = modifier) {
        if (title.isNotBlank() || rootAction != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (title.isNotBlank()) {
                        GsText(
                            text = title,
                            style = GsTheme.emphasized(GsTheme.textStyles.headline2, FontWeight.SemiBold),
                            color = GsTheme.colorScheme.onSurface,
                        )
                    }
                    if (subtitle.isNotBlank()) {
                        GsText(
                            text = subtitle,
                            style = GsTheme.textStyles.footnote1,
                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                rootAction?.invoke()
            }
        }
        children.forEach { (cid, childScope) ->
            GenUiRenderNode(cid, childScope, depth + 1, childCtx)
        }
    }
}

@Composable
private fun RenderTabs(
    node: GenUiComponentNode,
    scopePrefix: String,
    depth: Int,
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
    var localIndex by rememberSaveable(ctx.surface.surfaceId, node.id, tabDefs.size) { mutableIntStateOf(0) }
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
        GsSegmentedTabs(
            glass = true,
            tabs = tabDefs.map { it.first },
            selectedIndex = boundIndex,
            onSelect = { next ->
                localIndex = next
                if (!selectedPath.isNullOrBlank()) {
                    ctx.onUserInput(JsonPointer.resolvePath(selectedPath, scopePrefix), JsonPrimitive(next))
                }
            },
        )
        GenUiRenderNode(tabDefs[boundIndex].second, scopePrefix, depth + 1, ctx)
    }
}

@Composable
private fun RenderCollapsible(
    node: GenUiComponentNode,
    scopePrefix: String,
    depth: Int,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val title = DynamicValueEvaluator.resolveString(node.props["title"], ctx.surface.dataModel, scopePrefix)
        .ifBlank { "展开详情" }
    val defaultExpanded = (node.props["expanded"] as? JsonPrimitive)?.booleanOrNull ?: false
    var expanded by remember(node.id) { mutableStateOf(defaultExpanded) }
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix, ctx.budget.maxExpandedNodes)
    val colorScheme = GsTheme.colorScheme

    Column(
        modifier = modifier
            .fillMaxWidth()
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .gsBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.45f), GsTheme.shapes.cardInner)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Item(
            contentPadding = PaddingValues(horizontal = 4.dp),
            onClick = { expanded = !expanded },
            title = { GsText(title, style = GsTheme.textStyles.body2) },
            trailing = { GsText(if (expanded) "收起" else "展开", color = colorScheme.primary) },
        )
        if (expanded) {
            children.forEach { (cid, childScope) ->
                GenUiRenderNode(cid, childScope, depth + 1, ctx)
            }
        }
    }
}

@Composable
private fun RenderList(
    node: GenUiComponentNode,
    scopePrefix: String,
    depth: Int,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val gap = (node.props["gap"] as? JsonPrimitive)?.intOrNull?.coerceIn(0, 24) ?: 8
    val dividers = (node.props["dividers"] as? JsonPrimitive)?.booleanOrNull ?: false
    val children = resolveChildrenList(node, ctx.surface.dataModel, scopePrefix, ctx.budget.maxExpandedNodes)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap.dp),
    ) {
        children.forEachIndexed { idx, (cid, childScope) ->
            GenUiRenderNode(cid, childScope, depth + 1, ctx)
            if (dividers && idx < children.lastIndex) {
                Divider()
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
        1 -> GsTheme.emphasized(GsTheme.textStyles.headline1, FontWeight.SemiBold)
        3 -> GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium)
        else -> GsTheme.emphasized(GsTheme.textStyles.headline2, FontWeight.SemiBold)
    }
    GsText(
        text = text,
        style = style,
        color = GsTheme.colorScheme.onSurface,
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
    val colorScheme = GsTheme.colorScheme
    val color = when (tone) {
        "muted" -> colorScheme.onSurfaceVariantSummary
        "primary" -> colorScheme.primary
        "error" -> colorScheme.error
        else -> colorScheme.onSurface
    }
    val baseStyle = GsTheme.textStyles.body2
    val style = if (tabular) baseStyle.copy(fontFeatureSettings = "tnum") else baseStyle
    GsText(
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
    val requestedColumns = (node.props["columns"] as? JsonPrimitive)?.intOrNull?.coerceIn(2, 4) ?: 2
    val resolvedItems = DynamicValueEvaluator.resolveElement(node.props["items"], ctx.surface.dataModel, scopePrefix) as? JsonArray
        ?: return
    val colorScheme = GsTheme.colorScheme
    val entries = resolvedItems.map { el ->
        val obj = el as? JsonObject
        val label = DynamicValueEvaluator.resolveString(obj?.get("label"), ctx.surface.dataModel, scopePrefix)
        val value = DynamicValueEvaluator.resolveString(obj?.get("value"), ctx.surface.dataModel, scopePrefix)
        val unit = DynamicValueEvaluator.resolveString(obj?.get("unit"), ctx.surface.dataModel, scopePrefix)
        val tone = (obj?.get("tone") as? JsonPrimitive)?.contentOrNull.orEmpty()
        MetricTileData(label, if (unit.isNotBlank()) "$value$unit" else value, tone)
    }
    if (entries.isEmpty()) return

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val compactPhone = maxWidth < 420.dp
        val veryNarrow = maxWidth < 210.dp
        val hasLongText = entries.any { it.label.length > 5 || it.valueText.length > 7 }
        val columns = when {
            entries.size == 1 || veryNarrow -> 1
            compactPhone && (requestedColumns >= 4 || (requestedColumns == 3 && hasLongText)) -> 2
            else -> requestedColumns.coerceAtMost(entries.size)
        }
        val maxValueLen = entries.maxOfOrNull { it.valueText.length } ?: 0
        val valueBaseStyle = when {
            columns >= 3 || maxValueLen >= 8 -> GsTheme.textStyles.subtitle
            else -> GsTheme.textStyles.headline2
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            entries.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rowItems.forEach { item ->
                        val valColor = when (item.tone) {
                            "primary" -> colorScheme.primary
                            "error" -> colorScheme.error
                            else -> colorScheme.onSurface
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .gsBackground(colorScheme.surfaceContainerHigh.copy(alpha = 0.65f), GsTheme.shapes.cardInner)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            GsText(
                                text = item.label,
                                style = GsTheme.textStyles.footnote2,
                                color = colorScheme.onSurfaceVariantSummary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            GsText(
                                text = item.valueText,
                                style = GsTheme.emphasized(valueBaseStyle, FontWeight.SemiBold)
                                    .copy(fontFeatureSettings = "tnum"),
                                color = valColor,
                                maxLines = 2,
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
}

private data class MetricTileData(
    val label: String,
    val valueText: String,
    val tone: String,
)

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
                GsText(
                    text = label,
                    style = GsTheme.textStyles.footnote1,
                    color = GsTheme.colorScheme.onSurface,
                )
                GsText(
                    text = trailing,
                    style = GsTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        GsLinearProgressIndicator(progress = value, modifier = Modifier.fillMaxWidth())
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
    val colorScheme = GsTheme.colorScheme
    val (bg, fg) = when (tone) {
        "primary" -> colorScheme.primaryContainer to colorScheme.onPrimaryContainer
        "error" -> colorScheme.errorContainer to colorScheme.onErrorContainer
        else -> colorScheme.surfaceContainerHigh to colorScheme.onSurface
    }
    GsText(
        text = label,
        style = GsTheme.textStyles.footnote2,
        color = fg,
        modifier = modifier
            .gsBackground(bg, GsTheme.shapes.chip)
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
    val colorScheme = GsTheme.colorScheme
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items.forEach { el ->
            val label = DynamicValueEvaluator.resolveString(el, ctx.surface.dataModel, scopePrefix)
            if (label.isNotBlank()) {
                GsText(
                    text = label,
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.chip)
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
    val colorScheme = GsTheme.colorScheme
    val (bg, fg) = when (tone) {
        "error" -> colorScheme.errorContainer to colorScheme.onErrorContainer
        "warning" -> colorScheme.tertiaryContainer to colorScheme.onTertiaryContainer
        else -> colorScheme.surfaceContainer to colorScheme.onSurface
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .gsBackground(bg, GsTheme.shapes.cardInner)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (title.isNotBlank()) {
            GsText(
                text = title,
                style = GsTheme.emphasized(GsTheme.textStyles.body2, FontWeight.SemiBold),
                color = fg,
            )
        }
        if (text.isNotBlank()) {
            GsText(
                text = text,
                style = GsTheme.textStyles.footnote1,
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
    val colorScheme = GsTheme.colorScheme
    val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .gsBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.45f), GsTheme.shapes.cardInner),
    ) {
        val innerMaxWidthDp = (maxWidth.value - 16f).coerceAtLeast(160f)
        val colGapDp = if (colCount <= 3) 6f else 8f
        val totalGaps = colGapDp * (colCount - 1)
        val idealWidths = remember(headers, rows, colCount) {
            List(colCount) { c ->
                val hLen = estimateGenUiCellWidthDp(headers.getOrNull(c).orEmpty())
                val rLen = rows.maxOfOrNull { estimateGenUiCellWidthDp(it.getOrNull(c).orEmpty()) } ?: 0f
                maxOf(hLen, rLen).coerceIn(56f, if (colCount <= 3) 168f else 144f)
            }
        }
        val totalIdeal = idealWidths.sum() + totalGaps
        val colWidths = remember(idealWidths, innerMaxWidthDp, colCount) {
            val available = (innerMaxWidthDp - totalGaps).coerceAtLeast(52f * colCount)
            when {
                totalIdeal <= innerMaxWidthDp -> {
                    val scale = available / idealWidths.sum().coerceAtLeast(1f)
                    idealWidths.map { (it * scale).dp }
                }
                colCount <= 3 && totalIdeal <= innerMaxWidthDp * 1.18f -> {
                    val scale = available / idealWidths.sum().coerceAtLeast(1f)
                    idealWidths.map { (it * scale).coerceAtLeast(56f).dp }
                }
                else -> idealWidths.map { it.dp }
            }
        }
        val needsScroll =
            (colWidths.sumOf { it.value.toDouble() }.toFloat() + totalGaps > innerMaxWidthDp + 1f)

        Column(modifier = Modifier.fillMaxWidth()) {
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
                            GsText(
                                text = headers.getOrNull(c).orEmpty(),
                                style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
                                color = colorScheme.onSurface,
                                modifier = Modifier.width(colWidths[c]),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Divider()
                }
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(colGapDp.dp)) {
                        for (c in 0 until colCount) {
                            GsText(
                                text = row.getOrNull(c).orEmpty(),
                                style = GsTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                                color = colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.width(colWidths[c]),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            if (needsScroll) {
                GsText(
                    text = "← 左右滑动查看全部 $colCount 列 →",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
                )
            }
        }
    }
}

private val TRUSTED_GENUI_IMAGE_HOSTS = setOf(
    "mihoyo.com",
    "miyoushe.com",
    "hoyoverse.com",
    "hoyolab.com",
    "enka.network",
    "yatta.top",
    "ambr.top",
    "snapgenshin.com",
    "biligame.com",
    "hdslb.com",
    "hakush.in",
    "honeyhunterworld.com",
)

internal fun isTrustedGenUiImageUrl(raw: String): Boolean {
    val uri = runCatching { android.net.Uri.parse(raw.trim()) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    val host = uri.host?.lowercase()?.trimEnd('.')?.takeIf { it.isNotBlank() } ?: return false
    return TRUSTED_GENUI_IMAGE_HOSTS.any { allowed -> host == allowed || host.endsWith(".$allowed") }
}

@Composable
private fun RenderImage(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
) {
    val url = DynamicValueEvaluator.resolveString(node.props["url"], ctx.surface.dataModel, scopePrefix)
    if (url.isBlank() || !isTrustedGenUiImageUrl(url)) return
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
                .gsClip(GsTheme.shapes.cardInner),
        )
        if (caption.isNotBlank()) {
            GsText(
                text = caption,
                style = GsTheme.textStyles.footnote2,
                color = GsTheme.colorScheme.onSurfaceVariantSummary,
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
    val candidateKeys = buildList {
        val title = (resolvedContext["title"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        if (title.isNotBlank()) add("$eventName:$title")
        val targetName = (resolvedContext["characterName"] as? JsonPrimitive)?.contentOrNull
            ?: (resolvedContext["weaponName"] as? JsonPrimitive)?.contentOrNull
            ?: (resolvedContext["name"] as? JsonPrimitive)?.contentOrNull
            ?: ""
        if (targetName.isNotBlank()) add("$eventName:$targetName")
        val members = (resolvedContext["members"] as? JsonArray)
            ?.mapNotNull { el ->
                when (el) {
                    is JsonPrimitive -> el.contentOrNull
                    is JsonObject -> (el["name"] as? JsonPrimitive)?.contentOrNull
                    else -> null
                }?.trim()?.takeIf { it.isNotEmpty() }
            }
            .orEmpty()
        if (title.isNotBlank() && members.isNotEmpty()) {
            add("$eventName:${title.trim().lowercase()}|${members.joinToString(",") { it.lowercase() }}")
        }
    }
    val isCompleted = eventName.isNotBlank() && candidateKeys.any { it in ctx.completedActionKeys }

    GsControlSurface(modifier) { backdrop ->
        GsTextButton(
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
            primary = variant == "primary",
            backdrop = backdrop,
        )
    }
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
            GsText(
                text = label,
                modifier = Modifier.weight(1f),
                style = GsTheme.textStyles.footnote1,
                color = GsTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            GsText(
                text = "${if (step >= 1f || step == 0f && currentVal % 1f == 0f) currentVal.roundToInt().toString() else "%.1f".format(currentVal)}$unit",
                style = GsTheme.textStyles.footnote1.copy(fontFeatureSettings = "tnum"),
                color = GsTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
        GsSlider(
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
private fun RenderToggle(
    node: GenUiComponentNode,
    scopePrefix: String,
    ctx: GenUiRenderContext,
    modifier: Modifier,
    checkbox: Boolean,
) {
    val pathRaw = (node.props["valuePath"] as? JsonPrimitive)?.contentOrNull ?: return
    val resolvedPath = JsonPointer.resolvePath(pathRaw, scopePrefix)
    val label = DynamicValueEvaluator.resolveString(node.props["label"], ctx.surface.dataModel, scopePrefix)
    val summary = DynamicValueEvaluator.resolveString(node.props["summary"], ctx.surface.dataModel, scopePrefix)
    val checked = (JsonPointer.get(ctx.surface.dataModel, resolvedPath) as? JsonPrimitive)?.booleanOrNull ?: false

    val update: (Boolean) -> Unit = { ctx.onUserInput(resolvedPath, JsonPrimitive(it)) }
    if (checkbox) {
        GsCheckboxPreference(label, checked, update, modifier, summary)
    } else {
        GsSwitchPreference(label, checked, update, modifier, summary)
    }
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

    GsTextField(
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
    val colorScheme = GsTheme.colorScheme

    if (options.size > 6) {
        var open by remember(node.id) { mutableStateOf(false) }
        val backdrop = rememberCouiWindowBackdrop()
        val title = label.ifBlank { "选择选项" }
        Item(
            modifier = modifier,
            onClick = { open = true },
            title = { GsText(title) },
            summary = { GsText(options.firstOrNull { it.first == selected }?.second ?: "请选择") },
        )
        SingleChoiceDialog(
            visible = open,
            title = title,
            items = options.distinctBy { it.first }.map { CouiSingleChoiceItem(it.first, it.second) },
            selectedValue = selected,
            onItemSelected = {
                open = false
                ctx.onUserInput(resolvedPath, JsonPrimitive(it))
            },
            onDismissRequest = { open = false },
            backdrop = backdrop,
            material = if (GsTheme.effects.blurEnabled && backdrop != null && CouiDialogDefaults.isMaterialSupported()) {
                CouiDialogDefaults.material(GsTheme.isDark)
            } else null,
        )
        return
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label.isNotBlank()) {
            GsText(text = label, style = GsTheme.textStyles.footnote1, color = colorScheme.onSurfaceVariantSummary)
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (value, optLabel) ->
                GsChip(
                    label = optLabel,
                    selected = value == selected,
                    onClick = { ctx.onUserInput(resolvedPath, JsonPrimitive(value)) },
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
        GsText(
            text = label,
            modifier = Modifier.weight(1f),
            style = GsTheme.textStyles.body2,
            color = GsTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsControlSurface { backdrop ->
                GsTextButton(
                    text = "−",
                    enabled = current > minVal,
                    onClick = { ctx.onUserInput(resolvedPath, JsonPrimitive((current - step).coerceAtLeast(minVal))) },
                    backdrop = backdrop,
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                )
            }
            GsText(
                text = "$current$unit",
                style = GsTheme.emphasized(GsTheme.textStyles.body2, FontWeight.SemiBold)
                    .copy(fontFeatureSettings = "tnum"),
                color = GsTheme.colorScheme.onSurface,
            )
            GsControlSurface { backdrop ->
                GsTextButton(
                    text = "+",
                    enabled = current < maxVal,
                    onClick = { ctx.onUserInput(resolvedPath, JsonPrimitive((current + step).coerceAtMost(maxVal))) },
                    backdrop = backdrop,
                    minHeight = 32.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                )
            }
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
    val colorScheme = GsTheme.colorScheme

    Row(
        modifier = modifier
            .fillMaxWidth()
            .gsSpringPress(enabled = matched != null, inScrollable = true)
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .let { base ->
                if (matched != null) {
                    base.gsClickable {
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
                GsText(
                    text = displayName,
                    style = GsTheme.emphasized(GsTheme.textStyles.body2, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (matched == null) {
                    GsText(
                        text = "未核验",
                        style = GsTheme.textStyles.footnote2,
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
                GsText(
                    text = metaParts.joinToString(" · "),
                    style = GsTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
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
            GsText(
                text = listOfNotNull(
                    weaponName.takeIf { it.isNotBlank() }?.let { "武器：$it" },
                    artifactSet.takeIf { it.isNotBlank() }?.let { "圣遗物：$it" },
                ).joinToString("  ·  "),
                style = GsTheme.textStyles.footnote1,
                color = GsTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (metrics != null && metrics.isNotEmpty()) {
            val metricNode = GenUiComponentNode(
                id = "${node.id}_metrics",
                component = "MetricGrid",
                props = buildJsonObject {
                    put("columns", 2)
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
    val colorScheme = GsTheme.colorScheme

    Row(
        modifier = modifier
            .fillMaxWidth()
            .gsSpringPress(enabled = matched != null, inScrollable = true)
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .let { base ->
                if (matched != null) {
                    base.gsClickable {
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
                modifier = Modifier.size(38.dp).gsClip(GsTheme.shapes.avatarSmall),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            GsText(
                text = displayName,
                style = GsTheme.emphasized(GsTheme.textStyles.body2, FontWeight.Medium),
                color = colorScheme.onSurface,
            )
            val meta = listOfNotNull(level?.let { "Lv.$it" }, ref?.let { "精炼 $it" }).joinToString(" · ")
            if (meta.isNotBlank()) {
                GsText(
                    text = meta,
                    style = GsTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        if (matched == null) {
            GsText(text = "未核验", style = GsTheme.textStyles.footnote2, color = colorScheme.error)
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
    val colorScheme = GsTheme.colorScheme

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (totalCv != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                GsText(
                    text = "圣遗物词条体检",
                    style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                )
                GsText(
                    text = "总双暴分 %.1f CV".format(totalCv),
                    style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold)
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
                    .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    GsText(
                        text = listOf(slot, setName).filter { it.isNotBlank() }.joinToString(" · "),
                        style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                        color = colorScheme.onSurface,
                    )
                    if (cv != null) {
                        GsText(
                            text = "%.1f CV".format(cv),
                            style = GsTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                            color = colorScheme.primary,
                        )
                    }
                }
                if (mainStat.isNotBlank()) {
                    GsText(
                        text = "主词条：$mainStat",
                        style = GsTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (subs.isNotEmpty()) {
                    GsText(
                        text = subs.joinToString("  ·  "),
                        style = GsTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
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
    depth: Int,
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
    val colorScheme = GsTheme.colorScheme

    val rootAction = if (depth == 1) ctx.rootHeaderAction else null

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title.isNotBlank() || rootAction != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (title.isNotBlank()) {
                        GsText(
                            text = title,
                            style = GsTheme.emphasized(GsTheme.textStyles.headline2, FontWeight.SemiBold),
                            color = colorScheme.onSurface,
                        )
                    }
                    if (subtitle.isNotBlank()) {
                        GsText(
                            text = subtitle,
                            style = GsTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                rootAction?.invoke()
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
                        GsText(
                            text = label,
                            style = GsTheme.textStyles.footnote2,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .gsBackground(colorScheme.primaryContainer, GsTheme.shapes.chip)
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
                        .gsSpringPress(enabled = matched != null, inScrollable = true)
                        .gsClip(GsTheme.shapes.cardInner)
                        .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
                        .let { base ->
                            if (matched != null) {
                                base.gsClickable {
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
                    GsText(
                        text = matched?.name ?: name,
                        style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                        color = if (matched != null) colorScheme.onSurface else colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (role.isNotBlank()) {
                        GsText(
                            text = role,
                            style = GsTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (weapon.isNotBlank()) {
                        GsText(
                            text = weapon,
                            style = GsTheme.textStyles.footnote2,
                            color = colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        if (rotation.isNotBlank()) {
            GsText(
                text = "输出手法：$rotation",
                style = GsTheme.textStyles.footnote1,
                color = colorScheme.onSurface,
            )
        }
        if (substitutes.isNotBlank()) {
            GsText(
                text = "下位替代：$substitutes",
                style = GsTheme.textStyles.footnote1,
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
    val colorScheme = GsTheme.colorScheme

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title.isNotBlank()) {
            GsText(
                text = title,
                style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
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
                    .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GsText(
                        text = name,
                        style = GsTheme.textStyles.footnote1,
                        color = colorScheme.onSurface,
                    )
                    if (todayAvailable) {
                        GsText(
                            text = "今日可刷",
                            style = GsTheme.textStyles.footnote2,
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .gsBackground(colorScheme.primaryContainer, GsTheme.shapes.chip)
                                .padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
                GsText(
                    text = "×$count",
                    style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold)
                        .copy(fontFeatureSettings = "tnum"),
                    color = colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun RenderCanvasPlaceholder(node: GenUiComponentNode, modifier: Modifier) {
    val colorScheme = GsTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        GsText(
            text = "原生 Canvas 视图 (${node.id})",
            style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
            color = colorScheme.onSurface,
        )
        GsText(
            text = "L3 矢量绘制引擎将在 Phase G3 激活",
            style = GsTheme.textStyles.footnote2,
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
                GsText(
                    text = title,
                    style = GsTheme.emphasized(GsTheme.textStyles.body2, FontWeight.SemiBold),
                    color = GsTheme.colorScheme.onSurface,
                )
                if (summary.isNotBlank()) {
                    GsText(
                        text = summary,
                        style = GsTheme.textStyles.footnote2,
                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            GsTextButton(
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
                primary = true,
            )
        }
    }
}

@Composable
private fun RenderFallbackUnknownComponent(node: GenUiComponentNode, modifier: Modifier) {
    val colorScheme = GsTheme.colorScheme
    GsText(
        text = "未支持组件：${node.component} (#${node.id})",
        style = GsTheme.textStyles.footnote2,
        color = colorScheme.onSurfaceVariantSummary,
        modifier = modifier
            .fillMaxWidth()
            .gsBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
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
