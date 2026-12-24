package com.mygenshin.feature.assistant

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
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface

@Composable
fun AssistantRoute(
    contentPadding: PaddingValues,
) {
    val viewModel: AssistantViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    AssistantScreen(
        state = state,
        onAction = viewModel::onAction,
        contentPadding = contentPadding,
    )
}

@Composable
fun AssistantScreen(
    state: AssistantUiState,
    onAction: (AssistantAction) -> Unit,
    contentPadding: PaddingValues,
) {
    GsPage(
        title = "助手",
        contentPadding = contentPadding,
    ) {
        item {
            GsEmptyState(
                title = "配队推荐与养成规划即将上线",
                icon = GsIcons.TabAssistant,
            )
        }
    }
}

@Preview(name = "Assistant Light", showBackground = true)
@Composable
private fun AssistantLightPreview() {
    GsPreviewSurface(dark = false) {
        AssistantScreen(
            state = AssistantUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Assistant Dark", showBackground = true)
@Composable
private fun AssistantDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        AssistantScreen(
            state = AssistantUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}
