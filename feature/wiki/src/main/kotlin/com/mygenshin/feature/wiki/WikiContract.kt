package com.mygenshin.feature.wiki

import androidx.compose.runtime.Immutable

@Immutable
data class WikiUiState(
    val selectedTabIndex: Int = 0,
)

sealed interface WikiAction {
    data class SelectTab(val index: Int) : WikiAction
    data object Search : WikiAction
}
