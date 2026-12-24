package com.mygenshin.feature.profile

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.MiyousheAccount
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class AccountManageUiState(
    val accounts: List<MiyousheAccount> = emptyList(),
    val activeAccountId: String? = null,
    val expandedAccountId: String? = null,
    val pendingRemove: MiyousheAccount? = null,
)

sealed interface AccountManageAction {
    data class SelectAccount(val accountId: String) : AccountManageAction
    data class SelectGameRole(val accountId: String, val gameUid: String) : AccountManageAction
    data class ToggleExpand(val accountId: String) : AccountManageAction
    data class RequestRemove(val account: MiyousheAccount) : AccountManageAction
    data object DismissRemove : AccountManageAction
    data class ConfirmRemove(val accountId: String) : AccountManageAction
    data object Back : AccountManageAction
    data object AddAccount : AccountManageAction
}

class AccountManageViewModel(
    private val accountRepository: AccountRepository,
) : ViewModel() {

    private val expandedAccountId = MutableStateFlow<String?>(null)
    private val pendingRemove = MutableStateFlow<MiyousheAccount?>(null)

    val uiState: StateFlow<AccountManageUiState> = combine(
        accountRepository.observeAccounts(),
        accountRepository.observeActiveAccount(),
        expandedAccountId,
        pendingRemove,
    ) { accounts, active, expandedId, pending ->
        AccountManageUiState(
            accounts = accounts,
            activeAccountId = active?.id,
            expandedAccountId = expandedId,
            pendingRemove = pending,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AccountManageUiState(),
    )

    fun onAction(action: AccountManageAction) {
        when (action) {
            is AccountManageAction.SelectAccount -> viewModelScope.launch {
                accountRepository.selectAccount(action.accountId)
            }
            is AccountManageAction.SelectGameRole -> viewModelScope.launch {
                accountRepository.selectGameRole(action.accountId, action.gameUid)
            }
            is AccountManageAction.ToggleExpand -> expandedAccountId.update {
                if (it == action.accountId) null else action.accountId
            }
            is AccountManageAction.RequestRemove -> pendingRemove.value = action.account
            AccountManageAction.DismissRemove -> pendingRemove.value = null
            is AccountManageAction.ConfirmRemove -> {
                pendingRemove.value = null
                viewModelScope.launch {
                    accountRepository.removeAccount(action.accountId)
                    if (expandedAccountId.value == action.accountId) {
                        expandedAccountId.value = null
                    }
                }
            }
            AccountManageAction.Back,
            AccountManageAction.AddAccount,
            -> Unit
        }
    }

    companion object {
        fun factory(accountRepository: AccountRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AccountManageViewModel(accountRepository) as T
            }
    }
}
