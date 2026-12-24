package com.mygenshin.feature.wiki

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanCalculator
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.WikiRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class WeaponDetailViewModel(
    private val weaponId: Int,
    private val wikiRepository: WikiRepository,
    private val buildPlanRepository: BuildPlanRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WeaponDetailUiState(weaponId = weaponId))
    val uiState: StateFlow<WeaponDetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    init {
        load(force = false)
    }

    fun onAction(action: WeaponDetailAction) {
        when (action) {
            WeaponDetailAction.Back -> Unit

            WeaponDetailAction.Retry,
            WeaponDetailAction.Refresh,
            -> load(force = true)

            is WeaponDetailAction.SelectLevel -> _uiState.update { state ->
                val maxLevel = weaponMaxLevel(state.detail)
                val level = action.level.coerceIn(1, maxLevel)
                val boundaries = weaponAscensionBoundaryLevels(state.detail)
                state.copy(
                    selectedLevel = level,
                    ascended = if (level in boundaries) state.ascended else false,
                )
            }

            is WeaponDetailAction.SetAscended -> _uiState.update { state ->
                val boundaries = weaponAscensionBoundaryLevels(state.detail)
                if (state.selectedLevel in boundaries) {
                    state.copy(ascended = action.ascended)
                } else {
                    state.copy(ascended = false)
                }
            }

            is WeaponDetailAction.SelectRefinement -> _uiState.update { state ->
                state.copy(selectedRefinement = action.level.coerceIn(1, 5))
            }

            WeaponDetailAction.OpenPlanSheet -> _uiState.update { state ->
                state.copy(showPlanSheet = true, planError = null)
            }

            WeaponDetailAction.DismissPlanSheet -> _uiState.update { state ->
                state.copy(showPlanSheet = false, planError = null)
            }

            is WeaponDetailAction.SetPlanLevel -> _uiState.update { state ->
                val maxLevel = weaponMaxLevel(state.detail)
                val level = action.level.coerceIn(1, maxLevel)
                if (action.target) {
                    state.copy(planToLevel = maxOf(level, state.planFromLevel))
                } else {
                    state.copy(planFromLevel = minOf(level, state.planToLevel))
                }
            }

            WeaponDetailAction.SavePlan -> savePlan()
        }
    }

    private fun load(force: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    isLoading = state.detail == null,
                    error = null,
                )
            }
            wikiRepository.getWeaponDetail(weaponId, forceRefresh = force).fold(
                onSuccess = { detail ->
                    val materialIds = buildSet {
                        addAll(detail.ascensionMaterialIds)
                        detail.promotes.forEach { tier -> addAll(tier.costItems.keys) }
                    }
                    val materials = runCatching { wikiRepository.getMaterialsByIds(materialIds) }
                        .getOrDefault(emptyMap())
                    val curves = runCatching { wikiRepository.getStatCurves("weapon") }.getOrNull()
                    val maxLevel = weaponMaxLevel(detail)
                    _uiState.update { state ->
                        val clampedTo = state.planToLevel.coerceIn(1, maxLevel)
                        val clampedFrom = state.planFromLevel.coerceIn(1, clampedTo)
                        val clampedLevel = state.selectedLevel.coerceIn(1, maxLevel)
                        state.copy(
                            detail = detail,
                            materials = materials,
                            curveTable = curves,
                            isLoading = false,
                            error = null,
                            selectedLevel = clampedLevel,
                            ascended = state.ascended && clampedLevel in weaponAscensionBoundaryLevels(detail),
                            selectedRefinement = state.selectedRefinement.coerceIn(1, 5),
                            planToLevel = clampedTo,
                            planFromLevel = clampedFrom,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            error = error.message ?: "武器详情加载失败",
                        )
                    }
                },
            )
        }
    }

    private fun savePlan() {
        val state = _uiState.value
        val detail = state.detail ?: return
        if (state.planSaving) return
        viewModelScope.launch {
            _uiState.update { it.copy(planSaving = true, planError = null) }
            val requirements = BuildPlanCalculator.calculateWeaponRequirements(
                detail = detail,
                fromLevel = state.planFromLevel,
                toLevel = state.planToLevel,
                materials = state.materials,
            )
            val plan = BuildPlan(
                targetType = BuildPlanTargetType.WEAPON,
                targetId = detail.summary.id.toString(),
                targetName = detail.summary.name,
                targetIcon = detail.summary.icon,
                rarity = detail.summary.rarity,
                element = null,
                currentLevel = state.planFromLevel,
                targetLevel = state.planToLevel,
                currentNormalLevel = 1,
                targetNormalLevel = 1,
                currentSkillLevel = 1,
                targetSkillLevel = 1,
                currentBurstLevel = 1,
                targetBurstLevel = 1,
                requirements = requirements,
            )
            runCatching { buildPlanRepository.upsertPlan(plan) }
                .onSuccess {
                    _uiState.update {
                        it.copy(
                            planSaving = false,
                            showPlanSheet = false,
                            planError = null,
                            saveFeedback = "已保存到养成计划",
                        )
                    }
                }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(
                            planSaving = false,
                            planError = error.message ?: "保存失败，请重试",
                        )
                    }
                }
        }
    }

    companion object {
        fun factory(
            weaponId: Int,
            wikiRepository: WikiRepository,
            buildPlanRepository: BuildPlanRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(WeaponDetailViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return WeaponDetailViewModel(
                    weaponId = weaponId,
                    wikiRepository = wikiRepository,
                    buildPlanRepository = buildPlanRepository,
                ) as T
            }
        }
    }
}
