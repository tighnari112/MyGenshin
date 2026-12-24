package com.mygenshin.feature.today

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.DayOfWeekKey

@Immutable
data class TodayUiState(
    val today: DayOfWeekKey = todayDayOfWeek(),
    val selectedDay: DayOfWeekKey = todayDayOfWeek(),
    val hasDomainData: Boolean = false,
    val hasPlans: Boolean = false,
    val match: TodayMatchResult = TodayMatchResult(
        openDomains = emptyList(),
        matchedMaterials = emptyList(),
    ),
    val isSyncing: Boolean = false,
    val syncMessage: String? = null,
    val errorMessage: String? = null,
)

sealed interface TodayAction {
    data object Refresh : TodayAction
    data object SyncWiki : TodayAction
    data object Login : TodayAction
    data class SelectDay(val day: DayOfWeekKey) : TodayAction
    data class OpenCharacter(val characterId: String) : TodayAction
    data class OpenWeapon(val weaponId: Int) : TodayAction
    data object OpenWiki : TodayAction
    data object OpenBuildPlans : TodayAction
}
