package com.mygenshin.core.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.ProvideCouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.layout.Scaffold
import com.itos.coui.layout.rememberCouiImeInsets
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.search.CouiSearchBarState
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.CollapsingTopAppBar
import com.itos.coui.topappbar.CouiCollapsingAppBarDefaults
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.LargeTopAppBar
import com.itos.coui.topappbar.TopAppBarButton
import com.itos.coui.topappbar.TopAppBarButtonGroup
import com.mygenshin.core.designsystem.effect.GsBackdrop
import com.mygenshin.core.designsystem.effect.gsBackdropSource
import com.mygenshin.core.designsystem.effect.rememberGsBackdrop
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme

/** TopAppBar's useCouiBlur selects a backend. Supply a solid source to disable live sampling. */
@Composable
fun GsToolbarBackdrop(backdrop: CouiBackdrop? = null, content: @Composable () -> Unit) {
    if (!GsTheme.effects.blurEnabled) {
        val flat = rememberCouiBackdrop()
        Box {
            Box(Modifier.matchParentSize().couiBackdrop(flat).background(GsTheme.colorScheme.background))
            ProvideCouiBackdrop(flat, content)
        }
    } else if (backdrop != null) {
        ProvideCouiBackdrop(backdrop, content)
    } else {
        content()
    }
}

@Composable
fun GsToolbarTitle(title: String) {
    GsText(text = title, style = LocalCouiTextStyle.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
fun GsPage(
    title: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    searchState: CouiSearchBarState? = null,
    searchBar: (@Composable (Float) -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    listState: LazyListState = rememberLazyListState(),
    floatingOverlay: (@Composable BoxScope.(GsBackdrop) -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val behavior = CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(listState)
    val density = LocalDensity.current
    val background = GsTheme.colorScheme.background
    val ime = if (LocalInspectionMode.current) WindowInsets(0, 0, 0, 0) else rememberCouiImeInsets()
    Scaffold(
        modifier = modifier.fillMaxSize().background(background)
            .windowInsetsPadding(ime).nestedScroll(behavior.nestedScrollConnection),
        containerColor = background,
        topBar = {
            GsToolbarBackdrop {
                if (searchState != null && searchBar != null) {
                    // 17.0.2 has no title actions slot. Keep actions out of the search
                    // measurement and fade them with the space remaining above the field.
                    Box {
                        CollapsingTopAppBar(
                            title = title,
                            state = behavior.state,
                            searchState = searchState,
                            backgroundColor = background,
                        ) { searchBar(behavior.state.collapsedFraction) }

                        val remaining = CouiCollapsingAppBarDefaults.titleHeight * (1f - behavior.state.collapsedFraction)
                        val opacity = ((remaining - CouiTopAppBarDefaults.height) /
                            CouiTopAppBarDefaults.height).coerceIn(0f, 1f) * searchState.contentAlpha
                        if (opacity > 0f) {
                            Row(
                                modifier = Modifier.align(Alignment.TopEnd)
                                    .windowInsetsPadding(CouiTopAppBarDefaults.windowInsets)
                                    .padding(end = 16.dp)
                                    .height(CouiTopAppBarDefaults.height)
                                    .graphicsLayer { alpha = opacity },
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                content = actions,
                            )
                        }
                    }
                } else {
                    LargeTopAppBar(
                        title = { GsToolbarTitle(title) },
                        scrollBehavior = behavior,
                        actions = { TopAppBarButtonGroup(content = actions) },
                    )
                }
            }
        },
    ) { insets ->
        val padding = remember(behavior.state, insets, density) { behavior.state.contentPadding(insets, density) }
        val overlaySource = if (floatingOverlay != null) rememberGsBackdrop() else null
        val bottom = if (ime.getBottom(density) > 0) 0.dp else {
            maxOf(contentPadding.calculateBottomPadding(), padding.calculateBottomPadding())
        }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                overscrollEffect = rememberCouiOverscrollEffect(),
                modifier = Modifier.fillMaxSize()
                    .then(if (overlaySource != null) Modifier.gsBackdropSource(overlaySource) else Modifier)
                    .background(background).consumeWindowInsets(insets),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding() + GsTheme.spacing.xs,
                    bottom = bottom + GsTheme.spacing.xl,
                ),
                content = content,
            )
            if (overlaySource != null) floatingOverlay?.invoke(this, overlaySource)
        }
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
    GsIconButton(onClick = onClick) {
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
