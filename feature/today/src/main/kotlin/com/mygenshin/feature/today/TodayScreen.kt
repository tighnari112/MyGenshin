package com.mygenshin.feature.today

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
import com.mygenshin.core.ui.GsSectionHeader
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun TodayRoute(
    contentPadding: PaddingValues,
) {
    val viewModel: TodayViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TodayScreen(
        state = state,
        onAction = viewModel::onAction,
        contentPadding = contentPadding,
    )
}

@Composable
fun TodayScreen(
    state: TodayUiState,
    onAction: (TodayAction) -> Unit,
    contentPadding: PaddingValues,
) {
    GsPage(
        title = "今日",
        actions = {
            GsActionIcon(
                symbol = GsIcons.Refresh,
                contentDescription = "刷新",
                onClick = { onAction(TodayAction.Refresh) },
            )
        },
        contentPadding = contentPadding,
    ) {
        item(key = "resin_header") {
            GsSectionHeader(title = "实时便笺")
        }
        item(key = "resin_card") {
            GsCard {
                GsEmptyState(
                    title = "尚未绑定米游社账号",
                    description = "登录后查看树脂、委托与派遣",
                    icon = GsIcons.ResinTimer,
                    actionText = "去登录",
                    onAction = { onAction(TodayAction.Login) },
                )
            }
        }
        item(key = "materials_header") {
            GsSectionHeader(title = "今日可刷材料")
        }
        item(key = "materials_card") {
            GsCard {
                Text(
                    text = "Phase 1 接入",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        item(key = "events_header") {
            GsSectionHeader(title = "活动日历")
        }
        item(key = "events_card") {
            GsCard {
                Text(
                    text = "Phase 1 接入",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Preview(name = "Today Light", showBackground = true)
@Composable
private fun TodayLightPreview() {
    GsPreviewSurface(dark = false) {
        TodayScreen(
            state = TodayUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Today Dark", showBackground = true)
@Composable
private fun TodayDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        TodayScreen(
            state = TodayUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}
