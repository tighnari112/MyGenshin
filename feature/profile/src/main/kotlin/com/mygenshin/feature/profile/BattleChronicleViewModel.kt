package com.mygenshin.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.BattleChronicle
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.PlayerDataRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private data class ChronicleFetchState(
    val isRefreshing: Boolean = false,
    val verificationRequired: Boolean = false,
    val errorMessage: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class BattleChronicleViewModel(
    private val accountRepository: AccountRepository,
    private val playerDataRepository: PlayerDataRepository,
) : ViewModel() {

    private val activeAccountFlow = accountRepository.observeActiveAccount()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null,
        )

    private val chronicleFlow: Flow<BattleChronicle?> = activeAccountFlow.flatMapLatest { account ->
        if (account == null) {
            flowOf(null)
        } else {
            playerDataRepository.observeBattleChronicle(account.activeGameUid)
        }
    }

    private val fetchState = MutableStateFlow(ChronicleFetchState())
    private val selectedAbyssTab = MutableStateFlow(0)
    private val autoRefreshedUids = mutableSetOf<String>()

    val uiState: StateFlow<BattleChronicleUiState> = combine(
        activeAccountFlow,
        chronicleFlow,
        fetchState,
        selectedAbyssTab,
    ) { account, chronicle, fetch, tab ->
        BattleChronicleUiState(
            activeAccount = account,
            chronicle = chronicle,
            isRefreshing = fetch.isRefreshing,
            verificationRequired = fetch.verificationRequired,
            errorMessage = fetch.errorMessage,
            selectedAbyssTab = tab,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BattleChronicleUiState(),
    )

    init {
        viewModelScope.launch {
            var lastUid: String? = null
            activeAccountFlow.collect { account ->
                val uid = account?.activeGameUid
                if (uid != lastUid) {
                    lastUid = uid
                    fetchState.value = ChronicleFetchState()
                }
                if (account != null && uid != null && autoRefreshedUids.add(uid)) {
                    refresh(force = false)
                }
            }
        }
    }

    fun onAction(action: BattleChronicleAction) {
        when (action) {
            BattleChronicleAction.Refresh -> refresh(force = true)
            is BattleChronicleAction.SelectAbyssTab -> selectedAbyssTab.value = action.index.coerceIn(0, 1)
            BattleChronicleAction.Login,
            BattleChronicleAction.Back,
            -> Unit
        }
    }

    private fun refresh(force: Boolean) {
        val requestUid = activeAccountFlow.value?.activeGameUid ?: return
        if (fetchState.value.isRefreshing) return
        viewModelScope.launch {
            fetchState.update { it.copy(isRefreshing = true, errorMessage = null) }
            val result = playerDataRepository.refreshBattleChronicle(force)
            if (activeAccountFlow.value?.activeGameUid != requestUid) return@launch
            result.onSuccess {
                fetchState.update {
                    it.copy(
                        isRefreshing = false,
                        verificationRequired = false,
                        errorMessage = null,
                    )
                }
            }.onFailure { error ->
                val verificationRequired = (error as? MiyousheApiException)?.kind ==
                    MiyousheApiException.Kind.VERIFICATION_REQUIRED
                fetchState.update {
                    it.copy(
                        isRefreshing = false,
                        verificationRequired = verificationRequired,
                        errorMessage = if (verificationRequired) null else error.toChronicleMessage(),
                    )
                }
            }
        }
    }

    companion object {
        fun factory(
            accountRepository: AccountRepository,
            playerDataRepository: PlayerDataRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                BattleChronicleViewModel(accountRepository, playerDataRepository) as T
        }
    }
}

private fun Throwable.toChronicleMessage(): String = when (this) {
    is MiyousheApiException -> when (kind) {
        MiyousheApiException.Kind.NOT_LOGGED_IN -> "尚未登录米游社账号"
        MiyousheApiException.Kind.COOKIE_EXPIRED -> "米游社登录凭证已过期，请重新登录"
        MiyousheApiException.Kind.VERIFICATION_REQUIRED -> "米游社要求完成安全验证"
        MiyousheApiException.Kind.RATE_LIMITED -> "请求过于频繁，请稍后再试"
        MiyousheApiException.Kind.NO_GENSHIN_ROLE -> "未查到国服原神角色"
        MiyousheApiException.Kind.NETWORK_OR_API_ERROR -> message
    }
    else -> message ?: "获取战绩数据失败，请稍后重试"
}
