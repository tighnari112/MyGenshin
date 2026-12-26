package com.mygenshin.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.DailyNote
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.GameEvent
import com.mygenshin.core.model.GeetestChallenge
import com.mygenshin.core.model.GeetestValidation
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.SignInStatus
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.model.WikiSyncStatus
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

private data class WikiTodaySnapshot(
    val day: DayOfWeekKey,
    val hasDomainData: Boolean,
    val hasPlans: Boolean,
    val match: TodayMatchResult,
    val isSyncing: Boolean,
    val syncMessage: String?,
    val errorMessage: String?,
)

private data class NoteUiState(
    val isRefreshing: Boolean = false,
    val verificationRequired: Boolean = false,
    val errorMessage: String? = null,
)

private data class EventsUiState(
    val items: List<GameEvent> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

private data class SignInUiState(
    val status: SignInStatus? = null,
    val isSigningIn: Boolean = false,
    val message: String? = null,
    val challenge: GeetestChallenge? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val wikiRepository: WikiRepository,
    private val buildPlanRepository: BuildPlanRepository,
    private val accountRepository: AccountRepository,
    private val playerDataRepository: PlayerDataRepository,
    ownedInventoryFlow: Flow<Map<Int, Int>> = flowOf(emptyMap()),
) : ViewModel() {

    private val selectedDay = MutableStateFlow(todayDayOfWeek())

    private val activeAccountFlow = accountRepository.observeActiveAccount()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null,
        )

    private val dailyNoteFlow: Flow<DailyNote?> = activeAccountFlow.flatMapLatest { account ->
        if (account == null) {
            flowOf(null)
        } else {
            playerDataRepository.observeDailyNote(account.activeGameUid)
        }
    }

    private val noteUiState = MutableStateFlow(NoteUiState())
    private val signInUiState = MutableStateFlow(SignInUiState())
    private val eventsUiState = MutableStateFlow(EventsUiState())
    private val autoRefreshAttempted = mutableSetOf<String>()
    private val autoSignStatusAttempted = mutableSetOf<String>()

    private val domainMatchFlow = combine(
        selectedDay,
        wikiRepository.observeAllDailyDomains(),
        wikiRepository.observeMaterials(),
        buildPlanRepository.observePlans(),
        ownedInventoryFlow,
    ) { day, domains, materials, plans, ownedInventory ->
        WikiTodaySnapshot(
            day = day,
            hasDomainData = domains.isNotEmpty(),
            hasPlans = plans.isNotEmpty(),
            match = TodayDomainMatcher.match(
                day = day,
                domains = domains,
                plans = plans,
                materials = materials,
                ownedInventory = ownedInventory,
            ),
            isSyncing = false,
            syncMessage = null,
            errorMessage = null,
        )
    }

    private val wikiSnapshotFlow: Flow<WikiTodaySnapshot> = combine(
        domainMatchFlow,
        wikiRepository.syncStatus,
    ) { matched, status ->
        matched.copy(
            isSyncing = status is WikiSyncStatus.Syncing,
            syncMessage = (status as? WikiSyncStatus.Syncing)?.message,
            errorMessage = (status as? WikiSyncStatus.Error)?.message,
        )
    }

    val uiState: StateFlow<TodayUiState> = combine(
        combine(wikiSnapshotFlow, activeAccountFlow, dailyNoteFlow, noteUiState, eventsUiState) { wiki, account, note, noteUi, eventsUi ->
            TodayUiState(
                today = todayDayOfWeek(),
                selectedDay = wiki.day,
                hasDomainData = wiki.hasDomainData,
                hasPlans = wiki.hasPlans,
                match = wiki.match,
                isSyncing = wiki.isSyncing,
                syncMessage = wiki.syncMessage,
                errorMessage = wiki.errorMessage,
                activeAccount = account,
                dailyNote = note,
                isRefreshingNote = noteUi.isRefreshing,
                noteVerificationRequired = noteUi.verificationRequired,
                noteErrorMessage = noteUi.errorMessage,
                events = eventsUi.items,
                isLoadingEvents = eventsUi.isLoading,
                eventsErrorMessage = eventsUi.errorMessage,
            )
        },
        signInUiState,
    ) { base, signUi ->
        base.copy(
            signInStatus = signUi.status,
            isSigningIn = signUi.isSigningIn,
            signInMessage = signUi.message,
            signInChallenge = signUi.challenge,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TodayUiState(),
    )

    init {
        refreshEvents(force = false)
        viewModelScope.launch {
            var lastUid: String? = null
            combine(activeAccountFlow, dailyNoteFlow) { account, note -> account to note }
                .collect { (account, note) ->
                    val uid = account?.activeGameUid
                    if (uid != lastUid) {
                        lastUid = uid
                        noteUiState.value = NoteUiState()
                        signInUiState.value = SignInUiState()
                    }
                    if (account != null && uid != null && note == null && autoRefreshAttempted.add(uid)) {
                        refreshDailyNote(force = false)
                    }
                    if (account != null && uid != null && autoSignStatusAttempted.add(uid)) {
                        refreshSignInStatus(force = false)
                    }
                }
        }
    }

    fun onAction(action: TodayAction) {
        when (action) {
            is TodayAction.SelectDay -> selectedDay.value = action.day
            TodayAction.Refresh -> {
                refreshWiki()
                refreshDailyNote(force = true)
                refreshSignInStatus(force = true)
                refreshEvents(force = true)
            }
            TodayAction.RefreshNote -> refreshDailyNote(force = true)
            TodayAction.RefreshSignIn -> refreshSignInStatus(force = true)
            TodayAction.SignIn -> performSignIn()
            TodayAction.DismissSignInChallenge -> signInUiState.update { it.copy(challenge = null) }
            TodayAction.RefreshEvents -> refreshEvents(force = true)
            TodayAction.SyncWiki -> refreshWiki()
            TodayAction.Login,
            TodayAction.OpenAccountManage,
            is TodayAction.OpenCharacter,
            is TodayAction.OpenWeapon,
            TodayAction.OpenWiki,
            TodayAction.OpenBuildPlans,
            -> Unit
        }
    }

    suspend fun submitSignInVerification(validation: GeetestValidation): Result<String> {
        val requestUid = activeAccountFlow.value?.activeGameUid
            ?: return Result.failure(IllegalStateException("尚未登录米游社账号"))
        signInUiState.update { it.copy(isSigningIn = true, message = null) }
        val res = playerDataRepository.performSignIn(geetestValidation = validation)
        if (activeAccountFlow.value?.activeGameUid != requestUid) {
            return res.map { it.message }
        }
        return res.fold(
            onSuccess = { outcome ->
                if (outcome.success) {
                    signInUiState.update {
                        it.copy(
                            status = outcome.status ?: it.status?.copy(isSignedToday = true),
                            isSigningIn = false,
                            message = outcome.message,
                            challenge = null,
                        )
                    }
                    Result.success(outcome.message)
                } else {
                    signInUiState.update {
                        it.copy(
                            isSigningIn = false,
                            message = outcome.message,
                            challenge = outcome.challenge,
                        )
                    }
                    Result.failure(IllegalStateException(outcome.message))
                }
            },
            onFailure = { err ->
                val msg = err.toUserMessage()
                signInUiState.update { it.copy(isSigningIn = false, message = msg) }
                Result.failure(err)
            },
        )
    }

    private fun refreshSignInStatus(force: Boolean) {
        val requestUid = activeAccountFlow.value?.activeGameUid ?: return
        viewModelScope.launch {
            playerDataRepository.getSignInStatus(force)
                .onSuccess { status ->
                    if (activeAccountFlow.value?.activeGameUid != requestUid) return@onSuccess
                    signInUiState.update {
                        it.copy(
                            status = status,
                            message = if (status.isSignedToday) null else it.message,
                        )
                    }
                }
        }
    }

    private fun performSignIn() {
        val requestUid = activeAccountFlow.value?.activeGameUid ?: return
        if (signInUiState.value.isSigningIn) return
        viewModelScope.launch {
            signInUiState.update { it.copy(isSigningIn = true, message = null) }
            playerDataRepository.performSignIn()
                .onSuccess { outcome ->
                    if (activeAccountFlow.value?.activeGameUid != requestUid) return@onSuccess
                    signInUiState.update {
                        it.copy(
                            status = outcome.status ?: it.status?.copy(
                                isSignedToday = outcome.success || it.status.isSignedToday,
                                needsVerification = outcome.needsVerification,
                            ),
                            isSigningIn = false,
                            message = outcome.message,
                            challenge = outcome.challenge,
                        )
                    }
                }
                .onFailure { err ->
                    if (activeAccountFlow.value?.activeGameUid != requestUid) return@onFailure
                    signInUiState.update {
                        it.copy(
                            isSigningIn = false,
                            message = err.toUserMessage(),
                        )
                    }
                }
        }
    }

    private fun refreshWiki() {
        if (wikiRepository.syncStatus.value is WikiSyncStatus.Syncing) return
        viewModelScope.launch {
            wikiRepository.forceSyncMetadata()
        }
    }

    private fun refreshEvents(force: Boolean) {
        if (eventsUiState.value.isLoading) return
        viewModelScope.launch {
            eventsUiState.update { it.copy(isLoading = true, errorMessage = null) }
            wikiRepository.fetchGameEvents(forceRefresh = force)
                .onSuccess { list ->
                    eventsUiState.update {
                        it.copy(items = list, isLoading = false, errorMessage = null)
                    }
                }
                .onFailure { err ->
                    eventsUiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "获取活动日历失败",
                        )
                    }
                }
        }
    }

    private fun refreshDailyNote(force: Boolean) {
        val requestUid = activeAccountFlow.value?.activeGameUid ?: return
        if (noteUiState.value.isRefreshing) return
        viewModelScope.launch {
            noteUiState.update { it.copy(isRefreshing = true, errorMessage = null) }
            val result = playerDataRepository.refreshDailyNote(force)
            if (activeAccountFlow.value?.activeGameUid != requestUid) return@launch
            result.onSuccess {
                noteUiState.update {
                    it.copy(
                        isRefreshing = false,
                        verificationRequired = false,
                        errorMessage = null,
                    )
                }
            }.onFailure { error ->
                val verificationRequired = (error as? MiyousheApiException)?.kind ==
                    MiyousheApiException.Kind.VERIFICATION_REQUIRED
                noteUiState.update {
                    it.copy(
                        isRefreshing = false,
                        verificationRequired = verificationRequired,
                        errorMessage = if (verificationRequired) null else error.toUserMessage(),
                    )
                }
            }
        }
    }

    companion object {
        fun factory(
            wikiRepository: WikiRepository,
            buildPlanRepository: BuildPlanRepository,
            accountRepository: AccountRepository,
            playerDataRepository: PlayerDataRepository,
            ownedInventoryFlow: Flow<Map<Int, Int>> = flowOf(emptyMap()),
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                TodayViewModel(
                    wikiRepository = wikiRepository,
                    buildPlanRepository = buildPlanRepository,
                    accountRepository = accountRepository,
                    playerDataRepository = playerDataRepository,
                    ownedInventoryFlow = ownedInventoryFlow,
                ) as T
        }
    }
}

private fun Throwable.toUserMessage(): String = when (this) {
    is MiyousheApiException -> when (kind) {
        MiyousheApiException.Kind.NOT_LOGGED_IN -> "尚未登录米游社账号"
        MiyousheApiException.Kind.COOKIE_EXPIRED -> "米游社登录凭证已过期，请重新登录"
        MiyousheApiException.Kind.VERIFICATION_REQUIRED -> "米游社要求完成安全验证"
        MiyousheApiException.Kind.RATE_LIMITED -> "请求过于频繁，请稍后再试"
        MiyousheApiException.Kind.NO_GENSHIN_ROLE -> "未查到国服原神角色"
        MiyousheApiException.Kind.NETWORK_OR_API_ERROR -> message
    }
    else -> message ?: "同步实时便笺失败，请稍后重试"
}
