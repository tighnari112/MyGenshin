package com.mygenshin.core.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.search.CouiSearchBarDefaults
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.TopAppBarButton
import com.itos.coui.topappbar.TopAppBarSurface
import com.mygenshin.core.designsystem.effect.GsBackdrop
import com.mygenshin.core.designsystem.effect.gsBackdropSource
import com.mygenshin.core.designsystem.effect.gsProgressiveTopBarBlur
import com.mygenshin.core.designsystem.effect.gsSpotlight
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.effect.rememberGsBackdrop
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme

private val ExpandedTitleLine = 46.sp
private val CollapsedTitleLine = 30.sp
private val SubtitleLine = 22.sp

@Composable
fun gsTopBarCollapsedHeight(): Dp = with(LocalDensity.current) {
    maxOf(54.dp, CollapsedTitleLine.toDp() + 16.dp)
}

@Composable
fun gsTopBarExpandedHeight(hasSubtitle: Boolean): Dp = with(LocalDensity.current) {
    gsTopBarCollapsedHeight() + ExpandedTitleLine.toDp() + 8.dp +
        if (hasSubtitle) SubtitleLine.toDp() else 0.dp
}

/**
 * Computes a continuous `0f..1f` collapse fraction from a [LazyListState] by accumulating exact
 * measured heights of scrolled-past items in a plain non-snapshot map (no snapshot writes inside
 * `derivedStateOf`), preventing any jump when short header items leave the viewport.
 */
@Composable
fun rememberGsTopBarCollapseFraction(listState: LazyListState): Float {
    val density = LocalDensity.current
    val collapseRangePx = with(density) { (ExpandedTitleLine.toDp() + 10.dp).toPx() }
    val itemHeights = remember(listState) { HashMap<Int, Int>() }
    val fraction by remember(listState, collapseRangePx) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.forEach { info ->
                itemHeights[info.index] = info.size
            }
            val firstIdx = listState.firstVisibleItemIndex
            if (firstIdx >= 6) {
                1f
            } else {
                var scrolledPx = listState.firstVisibleItemScrollOffset.toFloat()
                for (i in 0 until firstIdx) {
                    scrolledPx += (itemHeights[i] ?: collapseRangePx.toInt()).toFloat()
                }
                (scrolledPx / collapseRangePx).coerceIn(0f, 1f)
            }
        }
    }
    return fraction
}

/**
 * Continuous left-aligned collapsing top bar backed by COUI-Kit's `TopAppBarSurface`
 * progressive blur on API 33+ and clean gradient fallback on API 31–32 / `reduceEffects`.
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
    searchBar: (@Composable (GsBackdrop, Float) -> Unit)? = null,
) {
    val colorScheme = GsTheme.colorScheme
    val density = LocalDensity.current
    val fraction = if (alwaysCollapsed) 1f else collapseFraction.coerceIn(0f, 1f)
    val hasSubtitle = !alwaysCollapsed && subtitle.isNotBlank()
    val expandedHeight = gsTopBarExpandedHeight(hasSubtitle)
    val collapsedHeight = gsTopBarCollapsedHeight()
    val currentHeight = lerp(expandedHeight, collapsedHeight, fraction)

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
    val insetFraction = (fraction * 10f).coerceIn(0f, 1f)
    val titleStartPadding = lerp(expandedStart, collapsedStart, insetFraction)
    val titleEndPadding = lerp(20.dp, maxOf(20.dp, actionsWidthDp + 16.dp), insetFraction)
    val collapsedTitleTop = (collapsedHeight - with(density) { CollapsedTitleLine.toDp() }) / 2
    val titleTopPadding = lerp(collapsedHeight, collapsedTitleTop, fraction)
    val titleFontSize = lerp(38.sp, 24.sp, fraction)
    val titleLineHeight = lerp(ExpandedTitleLine, CollapsedTitleLine, fraction)
    val subtitleAlpha = (1f - fraction * 1.9f).coerceIn(0f, 1f)

    val barContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(CouiTopAppBarDefaults.windowInsets),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(currentHeight),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(collapsedHeight),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 8.dp)
                            .onSizeChanged { navIconWidthPx = it.width },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        navigationIcon()
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 10.dp)
                            .onSizeChanged { actionsWidthPx = it.width },
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                }

                GsText(
                    text = title,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .padding(
                            start = titleStartPadding,
                            top = titleTopPadding,
                            end = titleEndPadding,
                        ),
                    style = GsTheme.emphasized(
                        style = GsTheme.textStyles.title1.copy(
                            fontSize = titleFontSize,
                            lineHeight = titleLineHeight,
                        ),
                        weight = FontWeight.SemiBold,
                    ),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (hasSubtitle && subtitleAlpha > 0.01f) {
                    GsText(
                        text = subtitle,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(
                                start = expandedStart,
                                top = titleTopPadding + with(density) { titleLineHeight.toDp() },
                                end = 20.dp,
                            )
                            .alpha(subtitleAlpha),
                        style = GsTheme.textStyles.footnote1.copy(lineHeight = SubtitleLine),
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (searchBar != null) {
                searchBar(topBackdrop, fraction)
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    val couiBackdrop = topBackdrop.coui
    if (GsTheme.effects.blurEnabled && couiBackdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        TopAppBarSurface(
            modifier = modifier.fillMaxWidth(),
            backdrop = couiBackdrop,
            dark = GsTheme.isDark,
            gradientColor = colorScheme.background,
        ) {
            barContent()
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .gsProgressiveTopBarBlur(topBackdrop),
        ) {
            barContent()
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
    searchBar: (@Composable (GsBackdrop, Float) -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    floatingOverlay: (@Composable BoxScope.(GsBackdrop) -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val spacing = GsTheme.spacing
    val topBackdrop = rememberGsBackdrop()
    val overscrollEffect = rememberCouiOverscrollEffect()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val collapseFraction = rememberGsTopBarCollapseFraction(listState)
    val searchBarExtraHeight = if (searchBar != null) CouiSearchBarDefaults.height + 4.dp else 0.dp
    val topContentPadding = statusBarTop + gsTopBarExpandedHeight(subtitle.isNotBlank()) + searchBarExtraHeight

    Box(modifier = Modifier.fillMaxSize().then(modifier)) {
        LazyColumn(
            state = listState,
            overscrollEffect = overscrollEffect,
            modifier = Modifier
                .fillMaxSize()
                .gsBackdropSource(topBackdrop)
                .background(GsTheme.colorScheme.background),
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
            searchBar = searchBar,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        floatingOverlay?.invoke(this, topBackdrop)
    }
}

/**
 * Top bar action icon button: renders native ColorOS 17 floating glass `TopAppBarButton`
 * on API 34+ when inside `TopAppBarSurface`, and degrades gracefully to a tactile circular
 * COUI feedback button on API 31–33 or when `reduceEffects` is enabled.
 */
@Composable
fun GsActionIcon(
    symbol: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    if (Build.VERSION.SDK_INT >= 34 && GsTheme.effects.blurEnabled) {
        val renderer = remember { runCatching { CouiFloatingRenderer.standalone() }.getOrNull() }
        if (renderer != null) {
            TopAppBarButton(
                onClick = onClick,
                renderer = renderer,
            ) {
                CouiIcon(
                    modifier = Modifier.size(20.dp),
                    imageVector = symbol,
                    contentDescription = contentDescription,
                )
            }
            return
        }
    }
    val source = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(44.dp)
            .gsSpringPress(enabled = true, inScrollable = false)
            .clip(CircleShape)
            .gsSpotlight(enabled = true, inScrollable = false, preset = SpotlightPreset.OpaqueSmall2)
            .couiButtonFeedback(GsTheme.isDark, source)
            .clickable(
                interactionSource = source,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CouiIcon(
            modifier = Modifier.size(22.dp),
            imageVector = symbol,
            contentDescription = contentDescription,
            tint = GsTheme.colorScheme.onSurface,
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
                GsText(
                    text = "卡片内容",
                    style = GsTheme.textStyles.main,
                    color = GsTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(GsTheme.spacing.sm))
                GsText(
                    text = "大标题平滑连续左对齐收起，顶栏渐进式模糊。",
                    style = GsTheme.textStyles.body2,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        item {
            GsSectionHeader(title = "分组标题", actionText = "更多", onAction = {})
        }
        item {
            GsCard {
                GsText(text = "第二张卡片", style = GsTheme.textStyles.main)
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
