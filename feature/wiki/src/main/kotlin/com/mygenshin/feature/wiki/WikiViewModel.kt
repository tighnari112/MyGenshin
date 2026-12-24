package com.mygenshin.feature.wiki

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class WikiViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(WikiUiState())
    val uiState: StateFlow<WikiUiState> = _uiState.asStateFlow()

    fun onAction(action: WikiAction) {
        when (action) {
            is WikiAction.SelectTab ->
                _uiState.update { it.copy(selectedTabIndex = action.index) }
            WikiAction.Search -> Unit
        }
    }
}
