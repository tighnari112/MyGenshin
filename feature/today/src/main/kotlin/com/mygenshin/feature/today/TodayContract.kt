package com.mygenshin.feature.today

import androidx.compose.runtime.Immutable

@Immutable
data class TodayUiState(
    val placeholder: Boolean = true,
)

sealed interface TodayAction {
    data object Refresh : TodayAction
    data object Login : TodayAction
}
