package com.mygenshin.feature.wiki

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.WikiRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private data class WikiCatalogSnapshot(
    val characters: List<com.mygenshin.core.model.WikiCharacter>,
    val weapons: List<com.mygenshin.core.model.WikiWeapon>,
    val artifacts: List<com.mygenshin.core.model.WikiArtifact>,
    val materials: List<com.mygenshin.core.model.WikiMaterial>,
    val dailyDomains: List<com.mygenshin.core.model.DailyDomain>,
)

class WikiViewModel(
    private val wikiRepository: WikiRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(WikiUiState())
    val uiState: StateFlow<WikiUiState> = _uiState.asStateFlow()

    private var artifactDetailJob: Job? = null
    private var mechanicSearchJob: Job? = null

    init {
        viewModelScope.launch {
            combine(
                wikiRepository.observeCharacters(),
                wikiRepository.observeWeapons(),
                wikiRepository.observeArtifacts(),
                wikiRepository.observeMaterials(),
                wikiRepository.observeAllDailyDomains(),
            ) { characters, weapons, artifacts, materials, domains ->
                WikiCatalogSnapshot(
                    characters = characters,
                    weapons = weapons,
                    artifacts = artifacts,
                    materials = materials,
                    dailyDomains = domains,
                )
            }.collect { snapshot ->
                _uiState.update { state ->
                    state.copy(
                        characters = snapshot.characters,
                        weapons = snapshot.weapons,
                        artifacts = snapshot.artifacts,
                        materials = snapshot.materials,
                        allDailyDomains = snapshot.dailyDomains,
                    )
                }
            }
        }

        viewModelScope.launch {
            wikiRepository.syncStatus.collect { status ->
                _uiState.update { it.copy(syncStatus = status) }
            }
        }

        viewModelScope.launch {
            wikiRepository.syncMetadataIfEmpty()
        }
    }

    fun onAction(action: WikiAction) {
        when (action) {
            is WikiAction.SelectTab -> _uiState.update { state ->
                if (state.selectedTab == action.tab) {
                    state
                } else {
                    state.copy(
                        selectedTab = action.tab,
                        compareMode = false,
                        selectedCharacterIds = emptyList(),
                        selectedWeaponIds = emptyList(),
                        showCompareSheet = false,
                        selectedArtifact = null,
                        artifactDetail = null,
                        artifactDetailLoading = false,
                        artifactDetailError = null,
                        selectedMaterial = null,
                    )
                }
            }

            is WikiAction.UpdateQuery -> {
                _uiState.update { it.copy(query = action.query) }
                scheduleMechanicSearch(action.query)
            }

            is WikiAction.ToggleElementFilter -> _uiState.update { state ->
                state.copy(
                    filter = state.filter.copy(
                        selectedElements = state.filter.selectedElements.toggle(action.element),
                    ),
                )
            }

            is WikiAction.ToggleWeaponTypeFilter -> _uiState.update { state ->
                state.copy(
                    filter = state.filter.copy(
                        selectedWeaponTypes = state.filter.selectedWeaponTypes.toggle(action.weaponType),
                    ),
                )
            }

            is WikiAction.ToggleRarityFilter -> _uiState.update { state ->
                state.copy(
                    filter = state.filter.copy(
                        selectedRarities = state.filter.selectedRarities.toggle(action.rarity),
                    ),
                )
            }

            is WikiAction.ToggleRegionFilter -> _uiState.update { state ->
                state.copy(
                    filter = state.filter.copy(
                        selectedRegions = state.filter.selectedRegions.toggle(action.region),
                    ),
                )
            }

            is WikiAction.ToggleMaterialCategory -> _uiState.update { state ->
                state.copy(
                    filter = state.filter.copy(
                        selectedMaterialCategories = state.filter.selectedMaterialCategories.toggle(action.category),
                    ),
                )
            }

            WikiAction.ClearMaterialCategories -> _uiState.update { state ->
                state.copy(filter = state.filter.copy(selectedMaterialCategories = emptySet()))
            }

            is WikiAction.SetSortMode -> _uiState.update { state ->
                state.copy(filter = state.filter.copy(sortMode = action.mode))
            }

            WikiAction.OpenFilterSheet -> _uiState.update { it.copy(showFilterSheet = true) }
            WikiAction.DismissFilterSheet -> _uiState.update { it.copy(showFilterSheet = false) }
            WikiAction.ResetFilters -> _uiState.update { state ->
                state.copy(filter = WikiFilterState(sortMode = state.filter.sortMode))
            }

            WikiAction.ClearQueryAndFilters -> {
                mechanicSearchJob?.cancel()
                _uiState.update { state ->
                    state.copy(
                        query = "",
                        mechanicMatches = emptyList(),
                        filter = WikiFilterState(sortMode = state.filter.sortMode),
                    )
                }
            }

            WikiAction.Refresh, WikiAction.RetrySync -> {
                viewModelScope.launch {
                    wikiRepository.forceSyncMetadata()
                }
            }

            else -> handleRemainingActions(action)
        }
    }

    private fun scheduleMechanicSearch(query: String) {
        mechanicSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(mechanicMatches = emptyList()) }
            return
        }
        mechanicSearchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(140L)
            val matches = runCatching {
                wikiRepository.searchCachedMechanics(trimmed, limit = 40)
            }.getOrDefault(emptyList())
            _uiState.update { state ->
                if (state.query.trim() == trimmed) state.copy(mechanicMatches = matches) else state
            }
        }
    }

    private fun handleRemainingActions(action: WikiAction) {
        when (action) {

            is WikiAction.EnterCompareWithCharacter -> _uiState.update { state ->
                if (state.compareMode) {
                    state.copy(
                        selectedCharacterIds = toggleCompareSelection(state.selectedCharacterIds, action.id),
                    )
                } else {
                    state.copy(
                        compareMode = true,
                        selectedCharacterIds = listOf(action.id),
                        selectedWeaponIds = emptyList(),
                    )
                }
            }

            is WikiAction.EnterCompareWithWeapon -> _uiState.update { state ->
                if (state.compareMode) {
                    state.copy(
                        selectedWeaponIds = toggleWeaponCompareSelection(state.selectedWeaponIds, action.id),
                    )
                } else {
                    state.copy(
                        compareMode = true,
                        selectedCharacterIds = emptyList(),
                        selectedWeaponIds = listOf(action.id),
                    )
                }
            }

            is WikiAction.ToggleCharacterSelection -> _uiState.update { state ->
                state.copy(
                    selectedCharacterIds = toggleCompareSelection(state.selectedCharacterIds, action.id),
                )
            }

            is WikiAction.ToggleWeaponSelection -> _uiState.update { state ->
                state.copy(
                    selectedWeaponIds = toggleWeaponCompareSelection(state.selectedWeaponIds, action.id),
                )
            }

            WikiAction.ExitCompareMode -> _uiState.update { state ->
                state.copy(
                    compareMode = false,
                    selectedCharacterIds = emptyList(),
                    selectedWeaponIds = emptyList(),
                    showCompareSheet = false,
                )
            }

            WikiAction.OpenCompareSheet -> _uiState.update { state ->
                val hasSelection = state.selectedCharacterIds.isNotEmpty() || state.selectedWeaponIds.isNotEmpty()
                state.copy(showCompareSheet = state.compareMode && hasSelection)
            }

            WikiAction.DismissCompareSheet -> _uiState.update { it.copy(showCompareSheet = false) }

            is WikiAction.OpenArtifact -> openArtifact(action.id)

            WikiAction.DismissArtifactSheet -> {
                artifactDetailJob?.cancel()
                artifactDetailJob = null
                _uiState.update {
                    it.copy(
                        selectedArtifact = null,
                        artifactDetail = null,
                        artifactDetailLoading = false,
                        artifactDetailError = null,
                    )
                }
            }

            is WikiAction.RetryArtifactDetail -> openArtifact(action.id)

            is WikiAction.OpenMaterial -> _uiState.update { state ->
                val material = state.materials.firstOrNull { it.id == action.id }
                state.copy(selectedMaterial = material)
            }

            WikiAction.DismissMaterialSheet -> _uiState.update { it.copy(selectedMaterial = null) }

            is WikiAction.OpenCharacter, is WikiAction.OpenWeapon -> Unit
            else -> Unit
        }
    }

    private fun openArtifact(id: Int) {
        val state = _uiState.value
        val artifact = state.artifacts.firstOrNull { it.id == id } ?: return
        artifactDetailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedArtifact = artifact,
                artifactDetail = null,
                artifactDetailLoading = true,
                artifactDetailError = null,
            )
        }
        artifactDetailJob = viewModelScope.launch {
            wikiRepository.getArtifactDetail(id).fold(
                onSuccess = { detail ->
                    _uiState.update { current ->
                        if (current.selectedArtifact?.id == id) {
                            current.copy(
                                artifactDetail = detail,
                                artifactDetailLoading = false,
                                artifactDetailError = null,
                            )
                        } else {
                            current
                        }
                    }
                },
                onFailure = { error ->
                    _uiState.update { current ->
                        if (current.selectedArtifact?.id == id) {
                            current.copy(
                                artifactDetailLoading = false,
                                artifactDetailError = error.message ?: "圣遗物详情加载失败",
                            )
                        } else {
                            current
                        }
                    }
                },
            )
        }
    }

    companion object {
        fun factory(wikiRepository: WikiRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(WikiViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return WikiViewModel(wikiRepository) as T
                }
            }
    }
}

private fun <T> Set<T>.toggle(value: T): Set<T> =
    if (value in this) this - value else this + value
