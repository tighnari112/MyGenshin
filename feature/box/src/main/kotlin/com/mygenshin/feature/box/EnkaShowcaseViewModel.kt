package com.mygenshin.feature.box

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.EnkaProfile
import com.mygenshin.core.model.EnkaRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class EnkaShowcaseViewModel(
    private val enkaRepository: EnkaRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(EnkaShowcaseUiState())
    val uiState: StateFlow<EnkaShowcaseUiState> = _uiState.asStateFlow()

    private var fetchJob: Job? = null
    private var requestToken: Int = 0

    init {
        viewModelScope.launch {
            enkaRepository.observeSavedProfiles().collect { profiles ->
                _uiState.update { state ->
                    val current = state.selectedProfile
                    val refreshed = current?.let { selected ->
                        profiles.firstOrNull { it.uid == selected.uid } ?: selected
                    }
                    state.copy(
                        savedProfiles = profiles,
                        selectedProfile = refreshed,
                        selectedCharacterId = normalizedSelection(refreshed, state.selectedCharacterId),
                    )
                }
            }
        }
    }

    fun onAction(action: EnkaShowcaseAction) {
        when (action) {
            is EnkaShowcaseAction.UpdateQueryUid -> _uiState.update { state ->
                state.copy(
                    queryUid = action.value.filter { it.isDigit() }.take(10),
                    errorMessage = null,
                )
            }

            EnkaShowcaseAction.SubmitQuery -> {
                query(uid = _uiState.value.queryUid, forceRefresh = false)
            }

            is EnkaShowcaseAction.SelectSavedProfile -> {
                val profile = _uiState.value.savedProfiles.firstOrNull { it.uid == action.uid }
                    ?: return
                _uiState.update { state ->
                    state.copy(
                        queryUid = profile.uid,
                        selectedProfile = profile,
                        selectedCharacterId = normalizedSelection(profile, null),
                        errorMessage = null,
                        showExportSheet = false,
                    )
                }
            }

            is EnkaShowcaseAction.DeleteSavedProfile -> {
                val deletingCurrent = _uiState.value.selectedProfile?.uid == action.uid ||
                    _uiState.value.queryUid == action.uid
                if (deletingCurrent) {
                    requestToken++
                    fetchJob?.cancel()
                }
                viewModelScope.launch {
                    enkaRepository.deleteProfile(action.uid)
                    _uiState.update { state ->
                        val remaining = state.savedProfiles.filterNot { it.uid == action.uid }
                        if (state.selectedProfile?.uid == action.uid) {
                            state.copy(
                                isLoading = if (deletingCurrent) false else state.isLoading,
                                savedProfiles = remaining,
                                selectedProfile = null,
                                selectedCharacterId = null,
                                showExportSheet = false,
                            )
                        } else {
                            state.copy(
                                isLoading = if (deletingCurrent) false else state.isLoading,
                                savedProfiles = remaining,
                            )
                        }
                    }
                }
            }

            EnkaShowcaseAction.RefreshProfile -> {
                val state = _uiState.value
                val uid = state.selectedProfile?.uid ?: state.queryUid
                query(uid = uid, forceRefresh = true)
            }

            is EnkaShowcaseAction.SelectCharacter -> {
                val profile = _uiState.value.selectedProfile ?: return
                if (profile.characters.none { it.avatarId == action.avatarId }) return
                _uiState.update { state ->
                    state.copy(
                        selectedCharacterId = action.avatarId,
                        showExportSheet = false,
                    )
                }
            }

            EnkaShowcaseAction.OpenExportSheet -> {
                val state = _uiState.value
                if (state.selectedProfile != null && state.selectedCharacter != null) {
                    _uiState.update { it.copy(showExportSheet = true) }
                }
            }

            EnkaShowcaseAction.DismissExportSheet -> {
                _uiState.update { it.copy(showExportSheet = false) }
            }
        }
    }

    private fun normalizedSelection(profile: EnkaProfile?, currentId: Int?): Int? {
        if (profile == null) return null
        return profile.characters.firstOrNull { it.avatarId == currentId }?.avatarId
            ?: profile.characters.firstOrNull()?.avatarId
    }

    private fun query(uid: String, forceRefresh: Boolean) {
        val cleanUid = uid.trim()
        if (!isValidEnkaUid(cleanUid)) {
            _uiState.update { it.copy(errorMessage = "请输入有效的 9–10 位原神 UID") }
            return
        }
        val token = ++requestToken
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = enkaRepository.fetchShowcase(cleanUid, forceRefresh = forceRefresh)
            if (token != requestToken) return@launch
            result.fold(
                onSuccess = { profile ->
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            errorMessage = null,
                            queryUid = profile.uid,
                            selectedProfile = profile,
                            selectedCharacterId = normalizedSelection(profile, state.selectedCharacterId),
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update { state ->
                        state.copy(
                            isLoading = false,
                            errorMessage = error.message?.takeIf { it.isNotBlank() } ?: "查询失败，请稍后重试",
                        )
                    }
                },
            )
        }
    }

    companion object {
        fun factory(enkaRepository: EnkaRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(EnkaShowcaseViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return EnkaShowcaseViewModel(enkaRepository) as T
                }
            }
    }
}
