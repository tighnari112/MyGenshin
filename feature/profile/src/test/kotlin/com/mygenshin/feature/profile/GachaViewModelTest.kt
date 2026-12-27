package com.mygenshin.feature.profile

import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.GachaHistoryFilter
import com.mygenshin.core.model.GachaRecord
import com.mygenshin.core.model.GachaRepository
import com.mygenshin.core.model.MiyousheAccount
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
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GachaViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val uids = MutableStateFlow(listOf("1", "2"))
    private val records = MutableStateFlow(listOf(
        GachaRecord("1", "1", "301", "301", name = "弓", itemType = "武器", rankType = 3, time = "2026-03-01"),
        GachaRecord("2", "1", "301", "301", name = "琴", itemType = "角色", rankType = 5, time = "2026-04-01"),
    ))
    private val repository = object : GachaRepository, AccountRepository {
        override fun observeTrackedUids() = uids
        override fun observeRecords(uid: String) = if (uid == "1") records else flowOf(listOf(records.value.first().copy(uid = uid)))
        override fun observeAccounts() = flowOf(emptyList<MiyousheAccount>())
        override fun observeActiveAccount() = flowOf(null)
        override suspend fun importUigfJson(rawJson: String) = error("Unexpected import")
        override suspend fun exportUigfV4Json(uid: String) = error("Unexpected export")
        override suspend fun clearUidRecords(uid: String) = error("Unexpected clear")
        override suspend fun submitPassport(request: PassportRequest) = error("Unexpected passport")
        override suspend fun generateGachaUrl(accountId: String, gameUid: String) = error("Unexpected link")
        override suspend fun startQrLogin() = error("Unexpected QR")
        override suspend fun pollQrLogin(session: QrLoginSession) = error("Unexpected poll")
        override suspend fun completeQrLogin(
            accountId: String, gameToken: String, stoken: String, mid: String, rawCookie: String,
        ) = error("Unexpected login")
        override suspend fun loginWithCookie(rawCookie: String) = error("Unexpected cookie")
        override suspend fun selectAccount(accountId: String) = Unit
        override suspend fun selectGameRole(accountId: String, gameUid: String) = Unit
        override suspend fun removeAccount(accountId: String) = Unit
    }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun historyReactsToSearchAndRecordUpdatesAndResetsOnUidChange() = runTest {
        val vm = GachaViewModel(repository, repository, dispatcher)
        backgroundScope.launch { vm.uiState.collect() }
        runCurrent()
        assertEquals(2, vm.uiState.value.months.size)
        vm.onAction(GachaAction.OpenDetail(GachaDetailSheet.HISTORY))
        vm.onAction(GachaAction.FilterHistory(GachaHistoryFilter(rank = 5, keyword = " 琴 ")))
        runCurrent()
        assertEquals(GachaDetailSheet.HISTORY, vm.uiState.value.detailSheet)
        assertEquals(2, vm.uiState.value.history.single().pityUsed)
        assertTrue(vm.uiState.value.history.single().isStandardLoss)
        assertEquals(2, vm.uiState.value.summary?.totalPulls)
        records.value = records.value.take(1)
        runCurrent()
        assertTrue(vm.uiState.value.history.isEmpty())
        assertEquals("蓄力待发", vm.uiState.value.rating?.title)
        vm.onAction(GachaAction.SelectUid("2"))
        runCurrent()
        assertNull(vm.uiState.value.detailSheet)
        assertEquals(GachaHistoryFilter(), vm.uiState.value.historyFilter)
        assertEquals("2", vm.uiState.value.history.single().record.uid)
        vm.viewModelScope.cancel()
    }

    @Test
    fun reportDefaultsToPrivateAndClosesWhenAccountDisappears() = runTest {
        val vm = GachaViewModel(repository, repository, dispatcher)
        backgroundScope.launch { vm.uiState.collect() }
        runCurrent()
        assertTrue(vm.uiState.value.reportOptions.hideUid)
        vm.onAction(GachaAction.OpenDetail(GachaDetailSheet.REPORT))
        val options = GachaReportOptions(detailed = true, dark = false, hideUid = false)
        vm.onAction(GachaAction.ConfigureReport(options))
        runCurrent()
        assertEquals(GachaDetailSheet.REPORT, vm.uiState.value.detailSheet)
        assertEquals(options, vm.uiState.value.reportOptions)
        vm.onAction(GachaAction.DismissDetail)
        runCurrent()
        assertNull(vm.uiState.value.detailSheet)
        vm.onAction(GachaAction.OpenDetail(GachaDetailSheet.REPORT))
        uids.value = emptyList()
        runCurrent()
        assertNull(vm.uiState.value.detailSheet)
        assertNull(vm.uiState.value.summary)
        assertTrue(vm.uiState.value.history.isEmpty())
        vm.viewModelScope.cancel()
    }
}
