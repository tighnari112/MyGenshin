package com.mygenshin.feature.profile

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class CatalogViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(CatalogUiState())
    val uiState: StateFlow<CatalogUiState> = _uiState.asStateFlow()

    fun onAction(action: CatalogAction) {
        when (action) {
            is CatalogAction.AdjustResin -> _uiState.update { state ->
                state.copy(resinCurrent = (state.resinCurrent + action.delta).coerceIn(0, 200))
            }
            is CatalogAction.ToggleElement -> _uiState.update { state ->
                val selected = state.selectedElements
                state.copy(
                    selectedElements = if (action.e in selected) {
                        selected - action.e
                    } else {
                        selected + action.e
                    },
                )
            }
            CatalogAction.OpenSheet -> _uiState.update { it.copy(showSheet = true) }
            CatalogAction.DismissSheet -> _uiState.update { it.copy(showSheet = false) }
            CatalogAction.OpenDialog -> _uiState.update { it.copy(showDialog = true) }
            CatalogAction.DismissDialog -> _uiState.update { it.copy(showDialog = false) }
            is CatalogAction.SetThemeMode,
            is CatalogAction.SetMonet,
            is CatalogAction.SetAccent,
            is CatalogAction.SetReduceEffects,
            CatalogAction.Back,
            -> Unit
        }
    }
}
