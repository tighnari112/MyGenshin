package com.mygenshin.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.TravelerDiaryDetailType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class TravelerDiaryViewModel(
    private val accountRepository: AccountRepository,
    private val playerDataRepository: PlayerDataRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TravelerDiaryUiState())
    val uiState: StateFlow<TravelerDiaryUiState> = _uiState.asStateFlow()

    private var summaryJob: Job? = null
    private var detailJob: Job? = null

    init {
        viewModelScope.launch {
            accountRepository.observeActiveAccount()
                .distinctUntilChangedBy { it?.let { acc -> "${acc.id}:${acc.activeGameUid}" } }
                .collect { account ->
                    summaryJob?.cancel()
                    detailJob?.cancel()
                    _uiState.update {
                        it.copy(
                            activeAccount = account,
                            selectedMonth = 0,
                            summary = null,
                            isLoadingSummary = false,
                            detailRecords = emptyList(),
                            detailPage = 0,
                            hasMoreDetail = false,
                            isLoadingDetail = false,
                            detailError = null,
                            errorMessage = null,
                            needsRelogin = false,
                            showReportSheet = false,
                        )
                    }
                    if (account != null) {
                        loadMonth(month = 0, force = false)
                    }
                }
        }
    }

    fun onAction(action: TravelerDiaryAction) {
        when (action) {
            TravelerDiaryAction.Back,
            TravelerDiaryAction.Login,
            -> Unit

            TravelerDiaryAction.Refresh -> {
                val month = _uiState.value.selectedMonth
                loadMonth(month = month, force = true)
            }

            is TravelerDiaryAction.SelectMonth -> {
                val state = _uiState.value
                if (action.month != state.selectedMonth ||
                    state.errorMessage != null ||
                    state.summary?.dataMonth != action.month
                ) {
                    loadMonth(month = action.month, force = false)
                }
            }

            is TravelerDiaryAction.SelectDetailType -> {
                if (action.type != _uiState.value.detailType) {
                    _uiState.update {
                        it.copy(
                            detailType = action.type,
                            detailRecords = emptyList(),
                            detailPage = 0,
                            hasMoreDetail = false,
                            detailError = null,
                        )
                    }
                    val activeMonth = _uiState.value.summary?.dataMonth ?: _uiState.value.selectedMonth
                    if (activeMonth in 1..12) {
                        loadDetailPage(month = activeMonth, type = action.type, page = 1, append = false)
                    }
                }
            }

            TravelerDiaryAction.LoadMoreDetail -> {
                val state = _uiState.value
                val activeMonth = state.summary?.dataMonth ?: state.selectedMonth
                if (!state.isLoadingDetail && state.hasMoreDetail && activeMonth in 1..12) {
                    loadDetailPage(
                        month = activeMonth,
                        type = state.detailType,
                        page = state.detailPage + 1,
                        append = true,
                    )
                }
            }

            TravelerDiaryAction.OpenReportSheet -> _uiState.update { it.copy(showReportSheet = true) }
            TravelerDiaryAction.DismissReportSheet -> _uiState.update { it.copy(showReportSheet = false) }
        }
    }

    private fun loadMonth(month: Int, force: Boolean) {
        summaryJob?.cancel()
        detailJob?.cancel()
        _uiState.update {
            it.copy(
                selectedMonth = month,
                isLoadingSummary = true,
                errorMessage = null,
                needsRelogin = false,
                detailRecords = emptyList(),
                detailPage = 0,
                hasMoreDetail = false,
                detailError = null,
            )
        }
        summaryJob = viewModelScope.launch {
            try {
                val summary = playerDataRepository.getTravelerDiarySummary(month = month, force = force).getOrThrow()
                val resolvedMonth = summary.dataMonth.takeIf { it in 1..12 } ?: month
                _uiState.update {
                    it.copy(
                        selectedMonth = resolvedMonth,
                        summary = summary,
                        isLoadingSummary = false,
                        errorMessage = null,
                        needsRelogin = false,
                    )
                }
                if (resolvedMonth in 1..12) {
                    loadDetailPage(
                        month = resolvedMonth,
                        type = _uiState.value.detailType,
                        page = 1,
                        append = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val apiErr = e as? MiyousheApiException
                val needLogin = apiErr?.kind == MiyousheApiException.Kind.COOKIE_EXPIRED ||
                    apiErr?.kind == MiyousheApiException.Kind.NOT_LOGGED_IN
                _uiState.update {
                    it.copy(
                        isLoadingSummary = false,
                        errorMessage = apiErr?.message ?: e.message ?: "获取旅行者札记失败，请稍后重试",
                        needsRelogin = needLogin,
                    )
                }
            }
        }
    }

    private fun loadDetailPage(
        month: Int,
        type: TravelerDiaryDetailType,
        page: Int,
        append: Boolean,
    ) {
        detailJob?.cancel()
        _uiState.update { it.copy(isLoadingDetail = true, detailError = null) }
        detailJob = viewModelScope.launch {
            try {
                val result = playerDataRepository.getTravelerDiaryDetail(
                    month = month,
                    type = type,
                    page = page,
                ).getOrThrow()
                _uiState.update { current ->
                    val merged = if (append) current.detailRecords + result.records else result.records
                    current.copy(
                        detailRecords = merged,
                        detailPage = result.page,
                        hasMoreDetail = result.hasMore,
                        isLoadingDetail = false,
                        detailError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingDetail = false,
                        detailError = (e as? MiyousheApiException)?.message ?: e.message ?: "明细加载失败",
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
                TravelerDiaryViewModel(accountRepository, playerDataRepository) as T
        }
    }
}
