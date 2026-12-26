package com.mygenshin.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.BuildPlanResinScheduler
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.WikiRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BuildPlanViewModel(
    private val buildPlanRepository: BuildPlanRepository,
    wikiRepository: WikiRepository? = null,
    ownedInventoryFlow: Flow<Map<Int, Int>> = flowOf(emptyMap()),
    private val onUpdateOwnedCount: suspend (materialId: Int, count: Int) -> Unit = { _, _ -> },
    private val onClearInventory: suspend () -> Unit = {},
) : ViewModel() {

    private val pendingDelete = MutableStateFlow<BuildPlan?>(null)
    private val selectedDay = MutableStateFlow(currentGenshinDayOfWeek())

    private val materialsFlow = wikiRepository?.observeMaterials() ?: flowOf(emptyList())
    private val dailyDomainsFlow = wikiRepository?.observeAllDailyDomains() ?: flowOf(emptyList())

    val uiState: StateFlow<BuildPlanUiState> = combine(
        buildPlanRepository.observePlans(),
        materialsFlow,
        dailyDomainsFlow,
        ownedInventoryFlow,
        combine(pendingDelete, selectedDay) { pending, day -> pending to day },
    ) { plans, materials, domains, inventory, (pending, day) ->
        val schedule = if (plans.isEmpty()) {
            null
        } else {
            val materialsById = materials.associateBy { it.id }
            BuildPlanResinScheduler.computeSchedule(
                plans = plans,
                dailyDomains = domains,
                materialsById = materialsById,
                ownedInventory = inventory,
            )
        }
        BuildPlanUiState(
            plans = plans,
            pendingDelete = pending?.takeIf { target -> plans.any { it.id == target.id } },
            ownedInventory = inventory,
            schedule = schedule,
            selectedDay = day,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BuildPlanUiState(),
    )

    fun onAction(action: BuildPlanAction) {
        when (action) {
            is BuildPlanAction.RequestDelete -> pendingDelete.value = action.plan
            BuildPlanAction.DismissDelete -> pendingDelete.value = null
            is BuildPlanAction.ConfirmDelete -> {
                val planId = action.planId
                pendingDelete.value = null
                viewModelScope.launch {
                    buildPlanRepository.deletePlan(planId)
                }
            }
            is BuildPlanAction.SelectDay -> selectedDay.value = action.day
            is BuildPlanAction.UpdateOwnedCount -> {
                viewModelScope.launch {
                    onUpdateOwnedCount(action.materialId, action.count.coerceAtLeast(0))
                }
            }
            BuildPlanAction.ClearInventory -> {
                viewModelScope.launch {
                    onClearInventory()
                }
            }
            is BuildPlanAction.OpenCharacter,
            is BuildPlanAction.OpenWeapon,
            BuildPlanAction.Back,
            -> Unit
        }
    }

    companion object {
        fun factory(
            buildPlanRepository: BuildPlanRepository,
            wikiRepository: WikiRepository? = null,
            ownedInventoryFlow: Flow<Map<Int, Int>> = flowOf(emptyMap()),
            onUpdateOwnedCount: suspend (materialId: Int, count: Int) -> Unit = { _, _ -> },
            onClearInventory: suspend () -> Unit = {},
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    BuildPlanViewModel(
                        buildPlanRepository = buildPlanRepository,
                        wikiRepository = wikiRepository,
                        ownedInventoryFlow = ownedInventoryFlow,
                        onUpdateOwnedCount = onUpdateOwnedCount,
                        onClearInventory = onClearInventory,
                    ) as T
            }
    }
}
