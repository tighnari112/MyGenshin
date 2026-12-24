package com.mygenshin.feature.box

import androidx.compose.runtime.Immutable

@Immutable
data class BoxUiState(
    val placeholder: Boolean = true,
)

sealed interface BoxAction {
    data object Search : BoxAction
    data object Filter : BoxAction
}
