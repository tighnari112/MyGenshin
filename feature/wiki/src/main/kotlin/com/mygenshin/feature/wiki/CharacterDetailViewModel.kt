package com.mygenshin.feature.wiki

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanCalculator
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.OwnedCharacter
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.TravelerIdResolver
import com.mygenshin.core.model.WikiRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CharacterDetailViewModel(
    private val characterId: String,
    private val wikiRepository: WikiRepository,
    private val buildPlanRepository: BuildPlanRepository,
    initialTab: Int = 0,
    private val accountRepository: AccountRepository? = null,
    private val playerDataRepository: PlayerDataRepository? = null,
) : ViewModel() {

    private val requestedOwnedInitialTab = initialTab == 4

    private val _uiState = MutableStateFlow(
        CharacterDetailUiState(
            characterId = characterId,
            selectedTab = if (requestedOwnedInitialTab) 0 else initialTab.coerceIn(0, 3),
        ),
    )
    val uiState: StateFlow<CharacterDetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var ownedCharacterJob: Job? = null
    private var ownedDetailJob: Job? = null
    private var receivedOwnedEmission: Boolean = false
    private var observedGameUid: String? = null
    private var autoDetailRequestedForId: Int? = null
    private var resolvedWikiId: String = TravelerIdResolver.resolveWikiCharacterId(characterId)

    init {
        load(force = false)
        observeOwnership()
    }

    fun onAction(action: CharacterDetailAction) {
        when (action) {
            CharacterDetailAction.Back -> Unit

            CharacterDetailAction.Retry -> load(force = true)

            CharacterDetailAction.Refresh -> {
                load(force = true)
                if (_uiState.value.selectedTab == 4 && _uiState.value.ownedCharacter != null) {
                    refreshOwnedDetail()
                }
            }

            CharacterDetailAction.RefreshOwnedDetail -> refreshOwnedDetail()

            is CharacterDetailAction.SelectTab -> {
                val maxTab = if (_uiState.value.ownedCharacter != null) 4 else 3
                val tab = action.index.coerceIn(0, maxTab)
                _uiState.update { state -> state.copy(selectedTab = tab) }
                if (tab == 4) {
                    _uiState.value.ownedCharacter?.let { owned ->
                        maybeAutoLoadOwnedDetail(owned)
                    }
                }
            }

            is CharacterDetailAction.SelectLevel -> _uiState.update { state ->
                val level = action.level.coerceIn(1, 90)
                state.copy(
                    selectedLevel = level,
                    ascended = if (level in CharacterAscensionBoundaryLevels) state.ascended else false,
                )
            }

            is CharacterDetailAction.SetAscended -> _uiState.update { state ->
                if (state.selectedLevel in CharacterAscensionBoundaryLevels) {
                    state.copy(ascended = action.ascended)
                } else {
                    state.copy(ascended = false)
                }
            }

            is CharacterDetailAction.ToggleTalentExpanded -> _uiState.update { state ->
                val expanded = state.expandedTalentKeys
                state.copy(
                    expandedTalentKeys = if (action.key in expanded) {
                        expanded - action.key
                    } else {
                        expanded + action.key
                    },
                )
            }

            is CharacterDetailAction.SetTalentLevel -> _uiState.update { state ->
                state.copy(
                    talentLevels = state.talentLevels + (action.key to action.level.coerceIn(1, 10)),
                )
            }

            is CharacterDetailAction.AdjustTalentLevel -> _uiState.update { state ->
                val current = state.talentLevels[action.key] ?: 1
                val next = (current + action.delta).coerceIn(1, 10)
                state.copy(talentLevels = state.talentLevels + (action.key to next))
            }

            CharacterDetailAction.OpenPlanSheet -> _uiState.update { state ->
                state.copy(showPlanSheet = true, planError = null)
            }

            CharacterDetailAction.OpenPlanSheetFromOwned -> openPlanSheetFromOwned()

            CharacterDetailAction.DismissPlanSheet -> _uiState.update { state ->
                state.copy(showPlanSheet = false, planError = null)
            }

            is CharacterDetailAction.SetPlanLevel -> _uiState.update { state ->
                val level = action.level.coerceIn(1, 90)
                if (action.target) {
                    state.copy(planToLevel = maxOf(level, state.planFromLevel))
                } else {
                    state.copy(planFromLevel = minOf(level, state.planToLevel))
                }
            }

            is CharacterDetailAction.AdjustPlanTalent -> _uiState.update { state ->
                fun adjust(value: Int): Int = (value + action.delta).coerceIn(1, 10)
                when (action.slot) {
                    PlanTalentSlot.NORMAL -> if (action.target) {
                        state.copy(planToNormal = maxOf(adjust(state.planToNormal), state.planFromNormal))
                    } else {
                        state.copy(planFromNormal = minOf(adjust(state.planFromNormal), state.planToNormal))
                    }

                    PlanTalentSlot.SKILL -> if (action.target) {
                        state.copy(planToSkill = maxOf(adjust(state.planToSkill), state.planFromSkill))
                    } else {
                        state.copy(planFromSkill = minOf(adjust(state.planFromSkill), state.planToSkill))
                    }

                    PlanTalentSlot.BURST -> if (action.target) {
                        state.copy(planToBurst = maxOf(adjust(state.planToBurst), state.planFromBurst))
                    } else {
                        state.copy(planFromBurst = minOf(adjust(state.planFromBurst), state.planToBurst))
                    }
                }
            }

            CharacterDetailAction.SavePlan -> savePlan()
        }
    }

    private fun observeOwnership() {
        val accountRepo = accountRepository ?: return
        val playerRepo = playerDataRepository ?: return
        val ownedCharacterId = TravelerIdResolver.numericCharacterId(characterId) ?: return
        viewModelScope.launch {
            accountRepo.observeActiveAccount().collect { account ->
                val uid = account?.activeGameUid
                if (observedGameUid != uid) {
                    observedGameUid = uid
                    receivedOwnedEmission = false
                    autoDetailRequestedForId = null
                }
                ownedCharacterJob?.cancel()
                ownedCharacterJob = null
                ownedDetailJob?.cancel()
                ownedDetailJob = null
                _uiState.update {
                    it.copy(
                        ownedDetailLoading = false,
                        ownedDetailError = null,
                    )
                }
                if (uid == null) {
                    applyOwnedCharacter(null)
                } else {
                    ownedCharacterJob = viewModelScope.launch {
                        playerRepo.observeOwnedCharacter(uid, ownedCharacterId).collect { owned ->
                            if (observedGameUid == uid) {
                                applyOwnedCharacter(owned)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun applyOwnedCharacter(owned: OwnedCharacter?) {
        val state = _uiState.value
        val isFirstEmission = !receivedOwnedEmission
        receivedOwnedEmission = true
        val targetTab = when {
            owned == null -> if (state.selectedTab == 4) 0 else state.selectedTab.coerceIn(0, 3)
            requestedOwnedInitialTab && isFirstEmission -> 4
            else -> state.selectedTab.coerceIn(0, 4)
        }
        _uiState.update { current ->
            current.copy(
                ownedCharacter = owned,
                selectedTab = targetTab,
            )
        }
        if (owned != null && TravelerIdResolver.isBareTravelerId(characterId)) {
            val preferredWikiId = TravelerIdResolver.resolveWikiCharacterId(characterId, owned.element)
            if (preferredWikiId != resolvedWikiId) {
                resolvedWikiId = preferredWikiId
                load(force = false)
            }
        }
        if (owned != null && targetTab == 4) {
            maybeAutoLoadOwnedDetail(owned)
        }
    }

    private fun maybeAutoLoadOwnedDetail(owned: OwnedCharacter) {
        if (owned.hasFullDetail) return
        if (ownedDetailJob?.isActive == true) return
        if (autoDetailRequestedForId == owned.id) return
        autoDetailRequestedForId = owned.id
        refreshOwnedDetail()
    }

    private fun refreshOwnedDetail() {
        val playerRepo = playerDataRepository ?: return
        val owned = _uiState.value.ownedCharacter ?: return
        if (ownedDetailJob?.isActive == true) return
        val uid = observedGameUid
        ownedDetailJob = viewModelScope.launch {
            _uiState.update { it.copy(ownedDetailLoading = true, ownedDetailError = null) }
            val result = playerRepo.refreshOwnedCharacterDetail(owned.id)
            if (uid != null && observedGameUid != uid) return@launch
            result.fold(
                onSuccess = { detail ->
                    _uiState.update { state ->
                        state.copy(
                            ownedCharacter = detail,
                            ownedDetailLoading = false,
                            ownedDetailError = null,
                        )
                    }
                },
                onFailure = { error ->
                    val kind = (error as? MiyousheApiException)?.kind
                    val message = when (kind) {
                        MiyousheApiException.Kind.VERIFICATION_REQUIRED ->
                            "米游社要求完成安全验证，请完成验证后重试"
                        else -> error.message ?: "角色练度同步失败，请稍后重试"
                    }
                    _uiState.update {
                        it.copy(
                            ownedDetailLoading = false,
                            ownedDetailError = message,
                        )
                    }
                },
            )
        }
    }

    private fun openPlanSheetFromOwned() {
        val state = _uiState.value
        val owned = state.ownedCharacter
        if (owned == null) {
            _uiState.update { it.copy(showPlanSheet = true, planError = null) }
            return
        }
        val level = owned.level.coerceIn(1, 90)
        val talents = ownedTalentLevels(owned)
        _uiState.update { current ->
            val fromNormal = (talents.normal ?: current.planFromNormal).coerceIn(1, 10)
            val fromSkill = (talents.skill ?: current.planFromSkill).coerceIn(1, 10)
            val fromBurst = (talents.burst ?: current.planFromBurst).coerceIn(1, 10)
            current.copy(
                showPlanSheet = true,
                planError = null,
                planFromLevel = level,
                planToLevel = maxOf(current.planToLevel, level).coerceIn(1, 90),
                planFromNormal = fromNormal,
                planToNormal = maxOf(current.planToNormal, fromNormal).coerceIn(1, 10),
                planFromSkill = fromSkill,
                planToSkill = maxOf(current.planToSkill, fromSkill).coerceIn(1, 10),
                planFromBurst = fromBurst,
                planToBurst = maxOf(current.planToBurst, fromBurst).coerceIn(1, 10),
            )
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
            wikiRepository.getCharacterDetail(resolvedWikiId, forceRefresh = force).fold(
                onSuccess = { detail ->
                    val materialIds = buildSet {
                        addAll(detail.ascensionMaterialIds)
                        detail.promotes.forEach { tier -> addAll(tier.costItems.keys) }
                        detail.talents.forEach { talent ->
                            talent.levels.forEach { levelData -> addAll(levelData.costItems.keys) }
                        }
                    }
                    val materials = runCatching { wikiRepository.getMaterialsByIds(materialIds) }
                        .getOrDefault(emptyMap())
                    val curves = runCatching { wikiRepository.getStatCurves("avatar") }.getOrNull()
                    _uiState.update { state ->
                        state.copy(
                            detail = detail,
                            materials = materials,
                            curveTable = curves,
                            isLoading = false,
                            error = null,
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            error = error.message ?: "角色详情加载失败",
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
            val requirements = BuildPlanCalculator.calculateCharacterRequirements(
                detail = detail,
                fromLevel = state.planFromLevel,
                toLevel = state.planToLevel,
                fromNormal = state.planFromNormal,
                toNormal = state.planToNormal,
                fromSkill = state.planFromSkill,
                toSkill = state.planToSkill,
                fromBurst = state.planFromBurst,
                toBurst = state.planToBurst,
                materials = state.materials,
            )
            val plan = BuildPlan(
                targetType = BuildPlanTargetType.CHARACTER,
                targetId = detail.summary.id,
                targetName = detail.summary.name,
                targetIcon = detail.summary.icon,
                rarity = detail.summary.rarity,
                element = detail.summary.element,
                currentLevel = state.planFromLevel,
                targetLevel = state.planToLevel,
                currentNormalLevel = state.planFromNormal,
                targetNormalLevel = state.planToNormal,
                currentSkillLevel = state.planFromSkill,
                targetSkillLevel = state.planToSkill,
                currentBurstLevel = state.planFromBurst,
                targetBurstLevel = state.planToBurst,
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
            characterId: String,
            wikiRepository: WikiRepository,
            buildPlanRepository: BuildPlanRepository,
            initialTab: Int = 0,
            accountRepository: AccountRepository? = null,
            playerDataRepository: PlayerDataRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(CharacterDetailViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return CharacterDetailViewModel(
                    characterId = characterId,
                    wikiRepository = wikiRepository,
                    buildPlanRepository = buildPlanRepository,
                    initialTab = initialTab,
                    accountRepository = accountRepository,
                    playerDataRepository = playerDataRepository,
                ) as T
            }
        }
    }
}
