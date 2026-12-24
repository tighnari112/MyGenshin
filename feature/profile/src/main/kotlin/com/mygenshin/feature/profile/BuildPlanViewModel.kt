package com.mygenshin.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class BuildPlanViewModel(
    private val buildPlanRepository: BuildPlanRepository,
) : ViewModel() {

    private val pendingDelete = MutableStateFlow<BuildPlan?>(null)

    val uiState: StateFlow<BuildPlanUiState> = combine(
        buildPlanRepository.observePlans(),
        pendingDelete,
    ) { plans, pending ->
        BuildPlanUiState(
            plans = plans,
            pendingDelete = pending?.takeIf { target -> plans.any { it.id == target.id } },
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
            is BuildPlanAction.OpenCharacter,
            is BuildPlanAction.OpenWeapon,
            BuildPlanAction.Back,
            -> Unit
        }
    }

    companion object {
        fun factory(buildPlanRepository: BuildPlanRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    BuildPlanViewModel(buildPlanRepository) as T
            }
    }
}
