package com.mygenshin.feature.today

import androidx.compose.runtime.Immutable
import com.mygenshin.core.model.DailyNote
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.GameEvent
import com.mygenshin.core.model.GeetestChallenge
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.SignInStatus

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
    val activeAccount: MiyousheAccount? = null,
    val dailyNote: DailyNote? = null,
    val isRefreshingNote: Boolean = false,
    val noteVerificationRequired: Boolean = false,
    val noteErrorMessage: String? = null,
    val signInStatus: SignInStatus? = null,
    val isSigningIn: Boolean = false,
    val signInMessage: String? = null,
    val signInChallenge: GeetestChallenge? = null,
    val events: List<GameEvent> = emptyList(),
    val isLoadingEvents: Boolean = false,
    val eventsErrorMessage: String? = null,
)

sealed interface TodayAction {
    data object Refresh : TodayAction
    data object RefreshNote : TodayAction
    data object RefreshSignIn : TodayAction
    data object SignIn : TodayAction
    data object DismissSignInChallenge : TodayAction
    data object RefreshEvents : TodayAction
    data object SyncWiki : TodayAction
    data object Login : TodayAction
    data object OpenAccountManage : TodayAction
    data class SelectDay(val day: DayOfWeekKey) : TodayAction
    data class OpenCharacter(val characterId: String) : TodayAction
    data class OpenWeapon(val weaponId: Int) : TodayAction
    data object OpenWiki : TodayAction
    data object OpenBuildPlans : TodayAction
}
