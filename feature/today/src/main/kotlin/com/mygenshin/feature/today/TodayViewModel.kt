package com.mygenshin.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.model.WikiSyncStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TodayViewModel(
    private val wikiRepository: WikiRepository,
    private val buildPlanRepository: BuildPlanRepository,
) : ViewModel() {

    private val selectedDay = MutableStateFlow(todayDayOfWeek())

    val uiState: StateFlow<TodayUiState> = combine(
        selectedDay,
        wikiRepository.observeAllDailyDomains(),
        wikiRepository.observeMaterials(),
        buildPlanRepository.observePlans(),
        wikiRepository.syncStatus,
    ) { day, domains, materials, plans, status ->
        TodayUiState(
            today = todayDayOfWeek(),
            selectedDay = day,
            hasDomainData = domains.isNotEmpty(),
            hasPlans = plans.isNotEmpty(),
            match = TodayDomainMatcher.match(
                day = day,
                domains = domains,
                plans = plans,
                materials = materials,
            ),
            isSyncing = status is WikiSyncStatus.Syncing,
            syncMessage = (status as? WikiSyncStatus.Syncing)?.message,
            errorMessage = (status as? WikiSyncStatus.Error)?.message,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TodayUiState(),
    )

    fun onAction(action: TodayAction) {
        when (action) {
            is TodayAction.SelectDay -> selectedDay.value = action.day
            TodayAction.Refresh, TodayAction.SyncWiki -> refreshWiki()
            TodayAction.Login,
            is TodayAction.OpenCharacter,
            is TodayAction.OpenWeapon,
            TodayAction.OpenWiki,
            TodayAction.OpenBuildPlans,
            -> Unit
        }
    }

    private fun refreshWiki() {
        if (wikiRepository.syncStatus.value is WikiSyncStatus.Syncing) return
        viewModelScope.launch {
            wikiRepository.forceSyncMetadata()
        }
    }

    companion object {
        fun factory(
            wikiRepository: WikiRepository,
            buildPlanRepository: BuildPlanRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                TodayViewModel(wikiRepository, buildPlanRepository) as T
        }
    }
}
