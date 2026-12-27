package com.mygenshin.feature.profile

import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.GachaRecord
import com.mygenshin.core.model.GachaRepository
import com.mygenshin.core.model.GenshinGameRole
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.PassportChallenge
import com.mygenshin.core.model.PassportOperation
import com.mygenshin.core.model.PassportRequest
import com.mygenshin.core.model.QrLoginSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PassportFlowTest {
    private val roles = listOf(
        GenshinGameRole("10001", "cn_gf01", "天空岛", "旅行者", 55),
        GenshinGameRole("50001", "cn_qd01", "世界树", "旅行者", 60),
    )
    private val account = MiyousheAccount(
        id = "42", activeGameUid = "10001", activeServer = "cn_gf01", activeServerName = "天空岛",
        activeRoleNickname = "旅行者", activeRoleLevel = 55, roles = roles, isSelected = true,
    )
    private val accounts = MutableStateFlow(emptyList<MiyousheAccount>())
    private val submissions = mutableListOf<PassportRequest>()
    private val challenge = PassportChallenge("session", "gt", "slide")
    private val authorized = mutableListOf<String>()
    private val imported = mutableListOf<String?>()
    private var expired = false
    private val repository = object : AccountRepository, GachaRepository {
        override fun observeAccounts() = accounts
        override fun observeActiveAccount() = flowOf(account)
        override suspend fun startQrLogin() = Result.success(QrLoginSession("ticket", "url", "device"))
        override suspend fun pollQrLogin(session: QrLoginSession) = error("Unexpected poll")
        override suspend fun completeQrLogin(
            accountId: String, gameToken: String, stoken: String, mid: String, rawCookie: String,
        ) = error("Unexpected QR login")
        override suspend fun loginWithCookie(rawCookie: String) = error("Unexpected Cookie")
        override suspend fun selectAccount(accountId: String) = Unit
        override suspend fun selectGameRole(accountId: String, gameUid: String) = Unit
        override suspend fun removeAccount(accountId: String) = Unit
        override suspend fun submitPassport(request: PassportRequest): Result<MiyousheAccount?> {
            submissions += request
            if (request.proof == null) return Result.failure(challenge)
            return Result.success(if (request.operation == PassportOperation.SEND_SMS) null else account)
        }

        override suspend fun generateGachaUrl(accountId: String, gameUid: String): Result<String> {
            authorized += "$accountId/$gameUid"
            if (expired) return Result.failure(MiyousheApiException(
                MiyousheApiException.Kind.COOKIE_EXPIRED, message = "请重新登录",
            ))
            return Result.success("sensitive-url")
        }

        override fun observeTrackedUids() = flowOf(roles.map { it.gameUid })
        override fun observeRecords(uid: String) = flowOf(emptyList<GachaRecord>())
        override suspend fun importUigfJson(rawJson: String) = error("Unexpected JSON")
        override suspend fun importFromAuthKeyUrl(
            rawInput: String, expectedUid: String?, onProgress: (String) -> Unit,
        ): Result<Int> {
            assertEquals("sensitive-url", rawInput)
            imported += expectedUid
            onProgress("fetching")
            return Result.success(3)
        }
        override suspend fun exportUigfV4Json(uid: String) = error("Unexpected export")
        override suspend fun clearUidRecords(uid: String) = Unit
    }

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun passwordWaitsForMatchingChallengeAndRejectsDuplicateCallbacks() = runTest {
        val vm = AccountLoginViewModel(repository)
        vm.onAction(AccountLoginAction.SelectMode(LoginMode.PASSWORD))
        vm.onAction(AccountLoginAction.EnterAccount("user"))
        vm.onAction(AccountLoginAction.EnterSecret("secret"))
        val login = AccountLoginAction.SubmitPassport(PassportOperation.PASSWORD_LOGIN)
        vm.onAction(login)
        vm.onAction(login)
        runCurrent()
        assertEquals(challenge, vm.uiState.value.challenge)
        assertFalse(vm.uiState.value.toString().contains("secret"))
        vm.onAction(AccountLoginAction.CompleteVerification(PassportChallenge("old", "gt", "slide"), "proof"))
        assertEquals(1, submissions.size)
        repeat(2) { vm.onAction(AccountLoginAction.CompleteVerification(challenge, "proof")) }
        runCurrent()
        assertEquals(2, submissions.size)
        assertEquals("session", submissions.last().proof?.sessionId)
        assertEquals("secret", submissions.last().secret)
        assertEquals("", vm.uiState.value.secret)
        assertTrue(vm.uiState.value.loginSucceeded)
        vm.viewModelScope.cancel()
    }

    @Test
    fun smsCancellationDoesNotRetryAndSuccessfulSendStartsCooldown() = runTest {
        val vm = AccountLoginViewModel(repository)
        vm.onAction(AccountLoginAction.SelectMode(LoginMode.SMS))
        val send = AccountLoginAction.SubmitPassport(PassportOperation.SEND_SMS)
        vm.onAction(send)
        assertTrue(submissions.isEmpty())
        vm.onAction(AccountLoginAction.EnterAccount("13000000000"))
        vm.onAction(send)
        runCurrent()
        vm.onAction(AccountLoginAction.CompleteVerification(challenge, null))
        runCurrent()
        assertNull(vm.uiState.value.challenge)
        assertEquals(1, submissions.size)
        vm.onAction(send)
        runCurrent()
        vm.onAction(AccountLoginAction.CompleteVerification(challenge, "proof"))
        runCurrent()
        assertEquals(60, vm.uiState.value.smsSeconds)
        assertFalse(vm.uiState.value.loginSucceeded)
        vm.onAction(send)
        runCurrent()
        assertEquals(3, submissions.size)
        advanceTimeBy(60_001)
        assertEquals(0, vm.uiState.value.smsSeconds)
        vm.viewModelScope.cancel()
    }

    @Test
    fun loginSelectionCopySyncAndExpiryKeepTemporaryUrlOutOfState() = runTest {
        val vm = GachaViewModel(repository, repository)
        val links = mutableListOf<String>()
        backgroundScope.launch { vm.uiState.collect() }
        backgroundScope.launch { vm.linksToCopy.collect { links += it } }
        runCurrent()
        vm.onAction(GachaAction.Sync)
        assertTrue(authorized.isEmpty())
        accounts.value = listOf(account)
        runCurrent()
        assertEquals("10001", vm.uiState.value.syncRole?.role?.gameUid)
        vm.onAction(GachaAction.SelectRole(vm.uiState.value.roles.last()))
        runCurrent()
        vm.onAction(GachaAction.CopyLink)
        runCurrent()
        assertEquals(listOf("sensitive-url"), links)
        assertTrue(imported.isEmpty())
        assertTrue(vm.linksToCopy.replayCache.isEmpty())
        repeat(2) { vm.onAction(GachaAction.Sync) }
        runCurrent()
        assertEquals(listOf("42/50001", "42/50001"), authorized)
        assertEquals(listOf("50001"), imported)
        assertEquals("50001", vm.uiState.value.selectedUid)
        assertFalse(vm.uiState.value.toString().contains("sensitive-url"))
        expired = true
        vm.onAction(GachaAction.Sync)
        runCurrent()
        assertEquals("请重新登录", vm.uiState.value.message)
        assertFalse(vm.uiState.value.isImporting)
        assertEquals(1, imported.size)
        vm.viewModelScope.cancel()
    }
}
