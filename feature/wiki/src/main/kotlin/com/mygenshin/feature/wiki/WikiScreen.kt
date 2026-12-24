package com.mygenshin.feature.wiki

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import top.yukonga.miuix.kmp.basic.TabRow

private val WikiTabs = listOf("角色", "武器", "圣遗物", "材料")

@Composable
fun WikiRoute(
    contentPadding: PaddingValues,
) {
    val viewModel: WikiViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    WikiScreen(
        state = state,
        onAction = viewModel::onAction,
        contentPadding = contentPadding,
    )
}

@Composable
fun WikiScreen(
    state: WikiUiState,
    onAction: (WikiAction) -> Unit,
    contentPadding: PaddingValues,
) {
    GsPage(
        title = "图鉴",
        actions = {
            GsActionIcon(
                symbol = GsIcons.Search,
                contentDescription = "搜索",
                onClick = { onAction(WikiAction.Search) },
            )
        },
        contentPadding = contentPadding,
    ) {
        item(key = "tabs") {
            Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                TabRow(
                    tabs = WikiTabs,
                    selectedTabIndex = state.selectedTabIndex,
                    onTabSelected = { index -> onAction(WikiAction.SelectTab(index)) },
                )
            }
        }
        item(key = "empty") {
            GsEmptyState(
                title = "图鉴数据准备中",
                icon = GsIcons.TabWiki,
            )
        }
    }
}

@Preview(name = "Wiki Light", showBackground = true)
@Composable
private fun WikiLightPreview() {
    GsPreviewSurface(dark = false) {
        WikiScreen(
            state = WikiUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Wiki Dark", showBackground = true)
@Composable
private fun WikiDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        WikiScreen(
            state = WikiUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}
