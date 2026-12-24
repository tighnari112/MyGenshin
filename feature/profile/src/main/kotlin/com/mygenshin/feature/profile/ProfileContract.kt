package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode

@Immutable
data class ProfileUiState(
    val themeConfig: GsThemeConfig = GsThemeConfig(),
)

sealed interface ProfileAction {
    data class SetThemeMode(val mode: GsThemeMode) : ProfileAction
    data class SetReduceEffects(val on: Boolean) : ProfileAction
    data object OpenCatalog : ProfileAction
    data object Account : ProfileAction
    data object About : ProfileAction
    data object Settings : ProfileAction
}
