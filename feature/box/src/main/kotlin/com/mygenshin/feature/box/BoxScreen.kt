package com.mygenshin.feature.box

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface

@Composable
fun BoxRoute(
    contentPadding: PaddingValues,
) {
    val viewModel: BoxViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    BoxScreen(
        state = state,
        onAction = viewModel::onAction,
        contentPadding = contentPadding,
    )
}

@Composable
fun BoxScreen(
    state: BoxUiState,
    onAction: (BoxAction) -> Unit,
    contentPadding: PaddingValues,
) {
    GsPage(
        title = "角色",
        actions = {
            GsActionIcon(
                symbol = GsIcons.Search,
                contentDescription = "搜索",
                onClick = { onAction(BoxAction.Search) },
            )
            GsActionIcon(
                symbol = GsIcons.Filter,
                contentDescription = "筛选",
                onClick = { onAction(BoxAction.Filter) },
            )
        },
        contentPadding = contentPadding,
    ) {
        item {
            GsCard {
                GsEmptyState(
                    title = "角色盒子为空",
                    description = "登录后自动同步你的角色",
                    icon = GsIcons.TabBox,
                )
            }
        }
    }
}

@Preview(name = "Box Light", showBackground = true)
@Composable
private fun BoxLightPreview() {
    GsPreviewSurface(dark = false) {
        BoxScreen(
            state = BoxUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Box Dark", showBackground = true)
@Composable
private fun BoxDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        BoxScreen(
            state = BoxUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}
