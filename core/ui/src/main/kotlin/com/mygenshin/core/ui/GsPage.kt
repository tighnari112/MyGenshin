package com.mygenshin.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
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
    Column(modifier = Modifier.fillMaxSize().then(modifier)) {
        TopAppBar(
            title = title,
            largeTitle = title,
            subtitle = subtitle,
            expandable = true,
            color = MiuixTheme.colorScheme.surface,
            navigationIcon = navigationIcon,
            actions = actions,
            scrollBehavior = scrollBehavior,
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxHeight()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 0.dp,
                top = spacing.sm,
                end = 0.dp,
                bottom = contentPadding.calculateBottomPadding() + spacing.xl,
            ),
            content = content,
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
                    text = "大标题可折叠，列表可滚动。",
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
