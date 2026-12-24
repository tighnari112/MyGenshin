package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.model.ElementType

@Immutable
data class CatalogUiState(
    val resinCurrent: Int = 148,
    val selectedElements: Set<ElementType> = setOf(ElementType.PYRO),
    val showSheet: Boolean = false,
    val showDialog: Boolean = false,
)

sealed interface CatalogAction {
    data class SetThemeMode(val mode: GsThemeMode) : CatalogAction
    data class SetMonet(val on: Boolean) : CatalogAction
    data class SetAccent(val element: ElementType?) : CatalogAction
    data class SetReduceEffects(val on: Boolean) : CatalogAction
    data class AdjustResin(val delta: Int) : CatalogAction
    data class ToggleElement(val e: ElementType) : CatalogAction
    data object OpenSheet : CatalogAction
    data object DismissSheet : CatalogAction
    data object OpenDialog : CatalogAction
    data object DismissDialog : CatalogAction
    data object Back : CatalogAction
}
