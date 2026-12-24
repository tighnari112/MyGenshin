package com.mygenshin.feature.box

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.OwnedCharacter
import com.mygenshin.core.model.Rarity

enum class BoxSortMode(val label: String) {
    LEVEL_FIRST("等级优先"),
    RARITY_FIRST("稀有度优先"),
    CONSTELLATION_FIRST("命座优先"),
    FETTER_FIRST("好感优先"),
}

@Immutable
data class BoxFilterState(
    val selectedElements: Set<ElementType> = emptySet(),
    val selectedRarities: Set<Rarity> = emptySet(),
    val sortMode: BoxSortMode = BoxSortMode.LEVEL_FIRST,
) {
    val activeCount: Int
        get() = selectedElements.size + selectedRarities.size
}

@Immutable
data class BoxSummary(
    val total: Int = 0,
    val fiveStar: Int = 0,
    val maxLevel: Int = 0,
    val maxFetter: Int = 0,
)

@Immutable
data class BoxUiState(
    val isLoggedIn: Boolean = false,
    val account: MiyousheAccount? = null,
    val characters: List<OwnedCharacter> = emptyList(),
    val filter: BoxFilterState = BoxFilterState(),
    val showFilterSheet: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val verificationRequired: Boolean = false,
)

sealed interface BoxAction {
    data object Refresh : BoxAction
    data object RetrySync : BoxAction
    data object OpenFilterSheet : BoxAction
    data object DismissFilterSheet : BoxAction
    data object ResetFilters : BoxAction
    data class ToggleElement(val element: ElementType) : BoxAction
    data class ToggleRarity(val rarity: Rarity) : BoxAction
    data class SetSortMode(val mode: BoxSortMode) : BoxAction
    data object Login : BoxAction
    data class OpenCharacter(val characterId: String) : BoxAction
}

fun filterAndSortOwnedCharacters(
    items: List<OwnedCharacter>,
    filter: BoxFilterState,
): List<OwnedCharacter> {
    val filtered = items.filter { character ->
        (filter.selectedElements.isEmpty() || character.element in filter.selectedElements) &&
            (filter.selectedRarities.isEmpty() || character.rarity in filter.selectedRarities)
    }
    return when (filter.sortMode) {
        BoxSortMode.LEVEL_FIRST -> filtered.sortedWith(
            compareByDescending<OwnedCharacter> { it.level }
                .thenByDescending { it.rarity.stars }
                .thenByDescending { it.activedConstellationNum }
                .thenByDescending { it.fetter }
                .thenBy { it.name },
        )
        BoxSortMode.RARITY_FIRST -> filtered.sortedWith(
            compareByDescending<OwnedCharacter> { it.rarity.stars }
                .thenByDescending { it.level }
                .thenByDescending { it.activedConstellationNum }
                .thenByDescending { it.fetter }
                .thenBy { it.name },
        )
        BoxSortMode.CONSTELLATION_FIRST -> filtered.sortedWith(
            compareByDescending<OwnedCharacter> { it.activedConstellationNum }
                .thenByDescending { it.rarity.stars }
                .thenByDescending { it.level }
                .thenByDescending { it.fetter }
                .thenBy { it.name },
        )
        BoxSortMode.FETTER_FIRST -> filtered.sortedWith(
            compareByDescending<OwnedCharacter> { it.fetter }
                .thenByDescending { it.rarity.stars }
                .thenByDescending { it.level }
                .thenByDescending { it.activedConstellationNum }
                .thenBy { it.name },
        )
    }
}

fun summarizeOwnedCharacters(items: List<OwnedCharacter>): BoxSummary = BoxSummary(
    total = items.size,
    fiveStar = items.count { it.rarity == Rarity.FIVE },
    maxLevel = items.count { it.level >= 90 },
    maxFetter = items.count { it.fetter >= 10 },
)
