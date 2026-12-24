package com.mygenshin.feature.box

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BoxViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(BoxUiState())
    val uiState: StateFlow<BoxUiState> = _uiState.asStateFlow()

    fun onAction(action: BoxAction) {
        when (action) {
            BoxAction.Search, BoxAction.Filter -> Unit
        }
    }
}
