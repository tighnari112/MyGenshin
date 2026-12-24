package com.mygenshin.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.mygenshin.core.designsystem.effect.GsBackdrop
import com.mygenshin.core.designsystem.effect.gsBackdropSource
import com.mygenshin.core.designsystem.effect.gsProgressiveTopBarBlur
import com.mygenshin.core.designsystem.effect.rememberGsBackdrop
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

private val GsTopBarCollapsedHeight = 52.dp
private val GsTopBarExpandedNoSubtitleHeight = 96.dp
private val GsTopBarExpandedWithSubtitleHeight = 114.dp
private val GsTopBarCollapseScrollRange = 46.dp

/**
 * Computes a continuous `0f..1f` collapse fraction from a [LazyListState] so the top bar title
 * morphs pixel-by-pixel without cross-fade jumps or layout feedback loops.
 */
@Composable
fun rememberGsTopBarCollapseFraction(listState: LazyListState): Float {
    val density = LocalDensity.current
    val collapseRangePx = remember(density) { with(density) { GsTopBarCollapseScrollRange.toPx() } }
    val fraction by remember(listState, collapseRangePx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / collapseRangePx).coerceIn(0f, 1f)
            }
        }
    }
    return fraction
}

fun gsTopBarExpandedHeight(hasSubtitle: Boolean): Dp =
    if (hasSubtitle) GsTopBarExpandedWithSubtitleHeight else GsTopBarExpandedNoSubtitleHeight

fun gsTopBarCollapsedHeight(): Dp = GsTopBarCollapsedHeight

/**
 * Continuous left-aligned collapsing top bar backed by progressive blur.
 *
 * - Single `Text` title smoothly interpolates font size (`34.sp -> 22.sp`) and position as scroll
 *   progresses: zero cross-fade discontinuity, zero center-vs-left teleport.
 * - Collapsed title is ALWAYS anchored at top-left (at `20.dp` on root tabs, or cleanly beside
 *   the navigation icon on secondary screens).
 * - Set [alwaysCollapsed] to `true` for non-collapsing screens (like chat) so the title rests
 *   cleanly in the top-left collapsed position with zero excess vertical space.
 */
@Composable
fun GsCollapsingTopBar(
    title: String,
    collapseFraction: Float,
    topBackdrop: GsBackdrop,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    alwaysCollapsed: Boolean = false,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colorScheme = MiuixTheme.colorScheme
    val density = LocalDensity.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val fraction = if (alwaysCollapsed) 1f else collapseFraction.coerceIn(0f, 1f)
    val hasSubtitle = !alwaysCollapsed && subtitle.isNotBlank()
    val expandedHeight = gsTopBarExpandedHeight(hasSubtitle)
    val currentHeight = if (alwaysCollapsed) {
        GsTopBarCollapsedHeight
    } else {
        lerp(expandedHeight, GsTopBarCollapsedHeight, fraction)
    }

    var navIconWidthPx by remember { mutableIntStateOf(0) }
    var actionsWidthPx by remember { mutableIntStateOf(0) }
    val navIconWidthDp = with(density) { navIconWidthPx.toDp() }
    val actionsWidthDp = with(density) { actionsWidthPx.toDp() }

    val expandedStart = 20.dp
    val collapsedStart = if (navIconWidthPx > 0) {
        maxOf(52.dp, navIconWidthDp + 8.dp)
    } else {
        20.dp
    }
    val titleStartPadding = lerp(expandedStart, collapsedStart, fraction)
    val titleEndPadding = lerp(20.dp, maxOf(20.dp, actionsWidthDp + 16.dp), fraction)

    val expandedTitleTop = 44.dp
    val collapsedTitleTop = 12.dp
    val titleTopPadding = lerp(expandedTitleTop, collapsedTitleTop, fraction)
    val titleFontSize = lerp(34.sp, 22.sp, fraction)
    val titleLineHeight = lerp(42.sp, 28.sp, fraction)
    val subtitleAlpha = (1f - fraction * 1.9f).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .gsProgressiveTopBarBlur(topBackdrop)
            .padding(top = statusBarTop)
            .height(currentHeight),
    ) {
        // Fixed top action row (52.dp) holding optional back icon on left and actions on right
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(GsTopBarCollapsedHeight),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 4.dp)
                    .onSizeChanged { navIconWidthPx = it.width },
                contentAlignment = Alignment.CenterStart,
            ) {
                navigationIcon()
            }
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp)
                    .onSizeChanged { actionsWidthPx = it.width },
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }

        // Single continuous left-aligned title morphing smoothly in-place
        Text(
            text = title,
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(
                    start = titleStartPadding,
                    top = titleTopPadding,
                    end = titleEndPadding,
                ),
            style = MiuixTheme.textStyles.title1.copy(
                fontSize = titleFontSize,
                lineHeight = titleLineHeight,
                fontWeight = FontWeight.SemiBold,
            ),
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        if (hasSubtitle && subtitleAlpha > 0.01f) {
            Text(
                text = subtitle,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(
                        start = expandedStart,
                        top = lerp(88.dp, 64.dp, fraction),
                        end = 20.dp,
                    )
                    .alpha(subtitleAlpha),
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun GsPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val spacing = GsTheme.spacing
    val topBackdrop = rememberGsBackdrop()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val collapseFraction = rememberGsTopBarCollapseFraction(listState)
    val topContentPadding = statusBarTop + gsTopBarExpandedHeight(subtitle.isNotBlank())

    Box(modifier = Modifier.fillMaxSize().then(modifier)) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .gsBackdropSource(topBackdrop)
                .background(MiuixTheme.colorScheme.surface)
                .overScrollVertical(),
            contentPadding = PaddingValues(
                start = 0.dp,
                top = topContentPadding + spacing.xs,
                end = 0.dp,
                bottom = contentPadding.calculateBottomPadding() + spacing.xl,
            ),
            content = content,
        )
        GsCollapsingTopBar(
            title = title,
            subtitle = subtitle,
            collapseFraction = collapseFraction,
            topBackdrop = topBackdrop,
            navigationIcon = navigationIcon,
            actions = actions,
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

@Composable
fun GsActionIcon(
    symbol: VariableSymbol,
    contentDescription: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        Icon(
            painter = rememberSymbolPainter(symbol, weight = SymbolWeights.Regular),
            contentDescription = contentDescription,
        )
    }
}

@Composable
private fun GsPagePreviewContent() {
    GsPage(
        title = "今日",
        subtitle = "预览",
        actions = {
            GsActionIcon(GsIcons.Refresh, "刷新") {}
        },
    ) {
        item {
            GsCard {
                Text(
                    text = "卡片内容",
                    style = MiuixTheme.textStyles.main,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(GsTheme.spacing.sm))
                Text(
                    text = "大标题平滑连续左对齐收起，顶栏渐进式模糊。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        item {
            GsSectionHeader(title = "分组标题", actionText = "更多", onAction = {})
        }
        item {
            GsCard {
                Text(text = "第二张卡片", style = MiuixTheme.textStyles.main)
            }
        }
    }
}

@Preview(name = "GsPage Light", showBackground = true)
@Composable
private fun GsPageLightPreview() {
    GsPreviewSurface(dark = false) { GsPagePreviewContent() }
}

@Preview(name = "GsPage Dark", showBackground = true)
@Composable
private fun GsPageDarkPreview() {
    GsPreviewSurface(dark = true) { GsPagePreviewContent() }
}
