package com.mygenshin.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.PassportChallenge
import com.mygenshin.core.model.PassportOperation
import com.mygenshin.core.model.PassportProof
import com.mygenshin.core.model.PassportRequest
import com.mygenshin.core.model.QrLoginPollResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AccountLoginViewModel(
    private val accountRepository: AccountRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountLoginUiState())
    val uiState: StateFlow<AccountLoginUiState> = _uiState.asStateFlow()

    private var qrJob: Job? = null
    private var pollInFlight = false
    private var pendingOperation: PassportOperation? = null

    init {
        startQrLogin()
    }

    fun onAction(action: AccountLoginAction) {
        val state = _uiState.value
        if (state.loginSucceeded || (state.busy && action !is AccountLoginAction.CompleteVerification)) return
        when (action) {
            is AccountLoginAction.EnterAccount -> _uiState.update { it.copy(account = action.value, errorMessage = null) }
            is AccountLoginAction.EnterSecret -> _uiState.update { it.copy(secret = action.value, errorMessage = null) }
            is AccountLoginAction.SubmitPassport -> submitPassport(action.operation)
            is AccountLoginAction.CompleteVerification -> {
                if (state.challenge !== action.challenge) return
                val operation = pendingOperation ?: return
                pendingOperation = null
                _uiState.update { it.copy(challenge = null) }
                if (action.validation.isNullOrBlank()) {
                    _uiState.update { it.copy(errorMessage = "安全验证未完成，请重试", secret = "") }
                } else {
                    submitPassport(operation, PassportProof(action.challenge.sessionId, action.validation))
                }
            }
            is AccountLoginAction.SelectMode -> selectMode(action.mode)
            AccountLoginAction.RefreshQr -> startQrLogin()
            AccountLoginAction.PollQr -> pollQrOnce()
            is AccountLoginAction.UpdateManualCookie -> _uiState.update {
                it.copy(manualCookie = action.value, errorMessage = null)
            }
            is AccountLoginAction.SubmitCookie -> submitCookie(action.rawCookie, action.source)
            AccountLoginAction.ClearMessage -> _uiState.update { it.copy(errorMessage = null) }
        }
    }

    private fun submitPassport(operation: PassportOperation, proof: PassportProof? = null) {
        val state = _uiState.value
        val account = state.account.trim()
        val secret = state.secret
        val valid = when (operation) {
            PassportOperation.PASSWORD_LOGIN -> state.mode == LoginMode.PASSWORD && account.isNotEmpty() && secret.isNotEmpty()
            PassportOperation.SEND_SMS -> state.mode == LoginMode.SMS && state.smsSeconds == 0
            PassportOperation.SMS_LOGIN -> state.mode == LoginMode.SMS && secret.matches(Regex("[0-9]{6}"))
        }
        if (!valid || (state.mode == LoginMode.SMS && !account.matches(Regex("1[0-9]{10}")))) {
            _uiState.update { it.copy(errorMessage = "请检查账号、密码或 11 位手机号和 6 位验证码") }
            return
        }
        _uiState.update { it.copy(submittingPassport = true, errorMessage = null) }
        viewModelScope.launch {
            val input = PassportRequest(operation, account, if (operation == PassportOperation.SEND_SMS) "" else secret, proof)
            accountRepository.submitPassport(input).onSuccess { account ->
                if (account != null) {
                    _uiState.update { it.copy(submittingPassport = false, loginSucceeded = true, secret = "", account = "") }
                } else {
                    _uiState.update { it.copy(submittingPassport = false, smsSeconds = 60, secret = "") }
                    repeat(60) {
                        delay(1_000)
                        _uiState.update { it.copy(smsSeconds = it.smsSeconds - 1) }
                    }
                }
            }.onFailure { error ->
                if (error is PassportChallenge && proof == null) {
                    pendingOperation = operation
                    _uiState.update { it.copy(submittingPassport = false, challenge = error) }
                } else {
                    _uiState.update {
                        it.copy(submittingPassport = false, secret = "", errorMessage = error.toLoginErrorMessage())
                    }
                }
            }
        }
    }

    private fun selectMode(mode: LoginMode) {
        if (_uiState.value.mode == mode && mode != LoginMode.QR) return
        _uiState.update { it.copy(mode = mode, account = "", secret = "", manualCookie = "", errorMessage = null) }
        if (mode == LoginMode.QR) {
            val state = _uiState.value
            if (state.qrSession == null || state.qrStatus == QrUiStatus.Expired || state.qrStatus == QrUiStatus.Failed) {
                startQrLogin()
            }
        } else {
            qrJob?.cancel()
        }
    }

    private fun startQrLogin() {
        qrJob?.cancel()
        qrJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    qrStatus = QrUiStatus.Loading,
                    qrSession = null,
                    errorMessage = null,
                )
            }
            val sessionResult = accountRepository.startQrLogin()
            ensureActive()
            sessionResult.onSuccess { session ->
                _uiState.update { it.copy(qrSession = session, qrStatus = QrUiStatus.Waiting) }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        qrStatus = QrUiStatus.Failed,
                        errorMessage = error.toLoginErrorMessage(),
                    )
                }
            }
        }
    }

    private fun pollQrOnce() {
        val state = _uiState.value
        val session = state.qrSession ?: return
        if (state.mode != LoginMode.QR || pollInFlight) return
        if (state.qrStatus != QrUiStatus.Waiting && state.qrStatus != QrUiStatus.Scanned) return
        pollInFlight = true
        viewModelScope.launch {
            try {
                val result = accountRepository.pollQrLogin(session)
                if (_uiState.value.mode != LoginMode.QR || _uiState.value.qrSession != session) return@launch
                when (result) {
                    QrLoginPollResult.WaitingForScan -> _uiState.update {
                        it.copy(qrStatus = QrUiStatus.Waiting)
                    }
                    QrLoginPollResult.ScannedWaitingConfirm -> _uiState.update {
                        it.copy(qrStatus = QrUiStatus.Scanned)
                    }
                    QrLoginPollResult.Expired -> _uiState.update {
                        it.copy(qrStatus = QrUiStatus.Expired)
                    }
                    is QrLoginPollResult.Failed -> _uiState.update {
                        it.copy(qrStatus = QrUiStatus.Failed, errorMessage = result.message)
                    }
                    is QrLoginPollResult.Confirmed -> {
                        _uiState.update {
                            it.copy(qrStatus = QrUiStatus.Confirming, errorMessage = null)
                        }
                        val completeResult = accountRepository.completeQrLogin(
                            accountId = result.accountId,
                            gameToken = result.gameToken,
                            stoken = result.stoken,
                            mid = result.mid,
                            rawCookie = result.rawCookie,
                        )
                        completeResult.onSuccess {
                            _uiState.update { it.copy(loginSucceeded = true, errorMessage = null) }
                        }.onFailure { error ->
                            _uiState.update {
                                it.copy(
                                    qrStatus = QrUiStatus.Failed,
                                    errorMessage = error.toLoginErrorMessage(),
                                )
                            }
                        }
                    }
                }
            } finally {
                pollInFlight = false
            }
        }
    }

    private fun submitCookie(rawCookie: String, source: LoginSource) {
        val cookie = rawCookie.trim()
        if (cookie.isBlank()) {
            _uiState.update { it.copy(errorMessage = "请先填写或提取 Cookie") }
            return
        }
        val current = _uiState.value
        if (current.isSubmittingManual || current.isSubmittingWeb) return
        _uiState.update {
            if (source == LoginSource.WEB) {
                it.copy(isSubmittingWeb = true, errorMessage = null)
            } else {
                it.copy(isSubmittingManual = true, errorMessage = null)
            }
        }
        viewModelScope.launch {
            val result = accountRepository.loginWithCookie(cookie)
            result.onSuccess {
                _uiState.update {
                    it.copy(
                        isSubmittingWeb = false,
                        isSubmittingManual = false,
                        loginSucceeded = true,
                        errorMessage = null,
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSubmittingWeb = false,
                        isSubmittingManual = false,
                        errorMessage = error.toLoginErrorMessage(),
                    )
                }
            }
        }
    }

    companion object {
        fun factory(accountRepository: AccountRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AccountLoginViewModel(accountRepository) as T
            }
    }
}

internal fun Throwable.toLoginErrorMessage(): String = when (this) {
    is MiyousheApiException -> when (kind) {
        MiyousheApiException.Kind.VERIFICATION_REQUIRED ->
            "米游社要求完成安全验证，请在米游社 App 或网页中手动完成验证后重试"
        MiyousheApiException.Kind.COOKIE_EXPIRED -> message
        MiyousheApiException.Kind.NO_GENSHIN_ROLE -> message
        MiyousheApiException.Kind.RATE_LIMITED -> "请求过于频繁，请稍后再试"
        MiyousheApiException.Kind.NOT_LOGGED_IN -> "尚未登录米游社账号"
        MiyousheApiException.Kind.NETWORK_OR_API_ERROR -> message
    }
    else -> "登录失败，请检查网络或稍后重试"
}
