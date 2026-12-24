package com.mygenshin.feature.box

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.PlayerDataRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BoxViewModel(
    private val accountRepository: AccountRepository,
    private val playerDataRepository: PlayerDataRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BoxUiState())
    val uiState: StateFlow<BoxUiState> = _uiState.asStateFlow()

    private var charactersJob: Job? = null
    private var refreshJob: Job? = null
    private var currentGameUid: String? = null
    private var lastObservedUid: String? = null
    private var autoRefreshAttemptedUid: String? = null

    init {
        viewModelScope.launch {
            accountRepository.observeActiveAccount().collect { account ->
                if (account == null) {
                    charactersJob?.cancel()
                    charactersJob = null
                    refreshJob?.cancel()
                    refreshJob = null
                    currentGameUid = null
                    lastObservedUid = null
                    autoRefreshAttemptedUid = null
                    _uiState.update {
                        BoxUiState(
                            isLoggedIn = false,
                            filter = it.filter,
                        )
                    }
                } else {
                    val uid = account.activeGameUid
                    val uidChanged = lastObservedUid != null && lastObservedUid != uid
                    lastObservedUid = uid
                    currentGameUid = uid
                    refreshJob?.cancel()
                    refreshJob = null
                    _uiState.update { state ->
                        state.copy(
                            isLoggedIn = true,
                            account = account,
                            characters = if (uidChanged) emptyList() else state.characters,
                            showFilterSheet = if (uidChanged) false else state.showFilterSheet,
                            isRefreshing = if (uidChanged) false else state.isRefreshing,
                            errorMessage = if (uidChanged) null else state.errorMessage,
                            verificationRequired = if (uidChanged) false else state.verificationRequired,
                        )
                    }
                    charactersJob?.cancel()
                    charactersJob = viewModelScope.launch {
                        playerDataRepository.observeOwnedCharacters(uid).collect { owned ->
                            _uiState.update { it.copy(characters = owned) }
                            if (
                                owned.isEmpty() &&
                                currentGameUid == uid &&
                                autoRefreshAttemptedUid != uid
                            ) {
                                autoRefreshAttemptedUid = uid
                                refreshCharacters(force = false, uid = uid)
                            }
                        }
                    }
                }
            }
        }
    }

    fun onAction(action: BoxAction) {
        when (action) {
            BoxAction.Refresh,
            BoxAction.RetrySync,
            -> refreshCharacters(force = true)

            BoxAction.OpenFilterSheet -> _uiState.update { it.copy(showFilterSheet = true) }
            BoxAction.DismissFilterSheet -> _uiState.update { it.copy(showFilterSheet = false) }

            BoxAction.ResetFilters -> _uiState.update { state ->
                state.copy(filter = BoxFilterState(sortMode = state.filter.sortMode))
            }

            is BoxAction.ToggleElement -> _uiState.update { state ->
                val selected = state.filter.selectedElements
                state.copy(
                    filter = state.filter.copy(
                        selectedElements = if (action.element in selected) {
                            selected - action.element
                        } else {
                            selected + action.element
                        },
                    ),
                )
            }

            is BoxAction.ToggleRarity -> _uiState.update { state ->
                val selected = state.filter.selectedRarities
                state.copy(
                    filter = state.filter.copy(
                        selectedRarities = if (action.rarity in selected) {
                            selected - action.rarity
                        } else {
                            selected + action.rarity
                        },
                    ),
                )
            }

            is BoxAction.SetSortMode -> _uiState.update { state ->
                state.copy(filter = state.filter.copy(sortMode = action.mode))
            }

            BoxAction.Login,
            is BoxAction.OpenCharacter,
            -> Unit
        }
    }

    private fun refreshCharacters(force: Boolean, uid: String? = currentGameUid) {
        if (uid == null) return
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRefreshing = true,
                    errorMessage = null,
                    verificationRequired = false,
                )
            }
            val result = playerDataRepository.refreshOwnedCharacters(force = force)
            if (currentGameUid != uid) return@launch
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            isRefreshing = false,
                            errorMessage = null,
                            verificationRequired = false,
                        )
                    }
                },
                onFailure = { error ->
                    val kind = (error as? MiyousheApiException)?.kind
                    val verification = kind == MiyousheApiException.Kind.VERIFICATION_REQUIRED
                    val fallback = when (kind) {
                        MiyousheApiException.Kind.COOKIE_EXPIRED -> "登录凭证已过期，请重新登录米游社"
                        MiyousheApiException.Kind.RATE_LIMITED -> "请求过于频繁，请稍候再试"
                        else -> "同步角色数据失败，请稍后重试"
                    }
                    val message = if (verification) {
                        "米游社要求完成安全验证，请前往米游社 App 或网页完成验证后重试"
                    } else {
                        error.message?.takeIf { it.isNotBlank() } ?: fallback
                    }
                    _uiState.update {
                        it.copy(
                            isRefreshing = false,
                            verificationRequired = verification,
                            errorMessage = message,
                        )
                    }
                },
            )
        }
    }

    companion object {
        fun factory(
            accountRepository: AccountRepository,
            playerDataRepository: PlayerDataRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(BoxViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return BoxViewModel(accountRepository, playerDataRepository) as T
            }
        }
    }
}
