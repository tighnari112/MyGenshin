package com.mygenshin.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.effect.gsBackdropSource
import com.mygenshin.core.designsystem.effect.gsProgressiveTopBarBlur
import com.mygenshin.core.designsystem.effect.rememberGsBackdrop
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
fun GsPage(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String = "",
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    val spacing = GsTheme.spacing
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val topBackdrop = rememberGsBackdrop()
    val density = LocalDensity.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // TopAppBar unconditionally applies systemBars.top internally; trim ~25% (up to 12.dp) to tighten excess gap
    val trimTopInset = (statusBarTop * 0.28f).coerceIn(0.dp, 12.dp)
    var expandedTopBarHeightPx by remember { mutableIntStateOf(0) }
    val topContentPadding = if (expandedTopBarHeightPx > 0) {
        with(density) { expandedTopBarHeightPx.toDp() }
    } else {
        (statusBarTop - trimTopInset).coerceAtLeast(0.dp) + 96.dp
    }

    Box(modifier = Modifier.fillMaxSize().then(modifier)) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .gsBackdropSource(topBackdrop)
                .background(MiuixTheme.colorScheme.surface)
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 0.dp,
                top = topContentPadding + spacing.xs,
                end = 0.dp,
                bottom = contentPadding.calculateBottomPadding() + spacing.xl,
            ),
            content = content,
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .gsProgressiveTopBarBlur(topBackdrop)
                .onSizeChanged { size ->
                    if (size.height > expandedTopBarHeightPx) {
                        expandedTopBarHeightPx = size.height
                    }
                }
                .consumeWindowInsets(PaddingValues(top = trimTopInset)),
        ) {
            TopAppBar(
                title = title,
                largeTitle = title,
                subtitle = subtitle,
                color = Color.Transparent,
                navigationIcon = navigationIcon,
                actions = actions,
                scrollBehavior = scrollBehavior,
                defaultWindowInsetsPadding = true,
            )
        }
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
                    text = "大标题可折叠，顶栏渐进式模糊。",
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
