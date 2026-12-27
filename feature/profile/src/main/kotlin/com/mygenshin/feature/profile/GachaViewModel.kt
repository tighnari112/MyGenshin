package com.mygenshin.feature.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.GachaRepository
import com.mygenshin.core.model.MiyousheApiException
import com.mygenshin.core.model.UigfGachaParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private data class GachaLocalState(
    val role: GachaRole? = null,
    val selectedUid: String? = null,
    val showImportSheet: Boolean = false,
    val importText: String = "",
    val isImporting: Boolean = false,
    val importProgress: String? = null,
    val importError: String? = null,
    val message: String? = null,
    val pendingClearUid: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class GachaViewModel(
    private val gachaRepository: GachaRepository,
    private val accountRepository: AccountRepository,
) : ViewModel() {

    private val localState = MutableStateFlow(GachaLocalState())
    // Only deliver to the live Route on an explicit copy request. Never replay or save an authkey.
    private val copyEvents = MutableSharedFlow<String>()
    val linksToCopy = copyEvents.asSharedFlow()
    private val trackedUids = gachaRepository.observeTrackedUids()

    private val selectedUidFlow = combine(trackedUids, localState) { uids, local ->
        local.selectedUid?.takeIf { it in uids } ?: uids.firstOrNull()
    }.distinctUntilChanged()

    private val summaryFlow = selectedUidFlow.flatMapLatest { uid ->
        if (uid == null) {
            flowOf(null)
        } else {
            gachaRepository.observeRecords(uid).map { records ->
                UigfGachaParser.analyze(uid, records)
            }
        }
    }

    val uiState: StateFlow<GachaUiState> = combine(
        trackedUids,
        selectedUidFlow,
        summaryFlow,
        localState,
        accountRepository.observeAccounts(),
    ) { uids, uid, summary, local, accounts ->
        val roles = accounts.flatMap { account -> account.roles.map { GachaRole(account.id, it) } }
        val active = accounts.firstOrNull { it.isSelected }
        val target = roles.firstOrNull { it == local.role }
            ?: roles.firstOrNull { it.accountId == active?.id && it.role.gameUid == active.activeGameUid }
            ?: roles.firstOrNull()
        GachaUiState(
            roles = roles,
            syncRole = target,
            uids = uids,
            selectedUid = uid,
            summary = summary?.takeIf { it.uid == uid },
            showImportSheet = local.showImportSheet,
            importText = local.importText,
            isImporting = local.isImporting,
            importProgress = local.importProgress,
            importError = local.importError,
            message = local.message,
            pendingClearUid = local.pendingClearUid,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GachaUiState(),
    )

    fun onAction(action: GachaAction) {
        when (action) {
            GachaAction.CopyLink -> authorize(copy = true)
            GachaAction.Sync -> authorize(copy = false)
            is GachaAction.SelectRole -> localState.update { if (it.isImporting) it else it.copy(role = action.target) }
            GachaAction.OpenLogin -> localState.update { it.copy(role = null, message = null) }
            GachaAction.Back,
            GachaAction.RequestImportFile,
            GachaAction.RequestExport,
            -> Unit

            GachaAction.OpenImportSheet -> localState.update {
                it.copy(showImportSheet = true, importError = null)
            }

            GachaAction.DismissImportSheet -> localState.update {
                it.copy(showImportSheet = false, importError = null)
            }

            is GachaAction.UpdateImportText -> localState.update {
                it.copy(importText = action.text, importError = null)
            }

            GachaAction.ImportPastedText -> startPastedImport(
                rawInput = localState.value.importText,
                blankMessage = "请粘贴抽卡链接（含 authkey=）或 UIGF JSON 文本",
            )

            is GachaAction.ImportRawJson -> startImport(
                rawJson = action.rawJson,
                blankMessage = "文件内容为空，无法导入",
            )

            is GachaAction.SelectUid -> localState.update {
                it.copy(selectedUid = action.uid)
            }

            is GachaAction.RequestClear -> localState.update {
                it.copy(pendingClearUid = action.uid)
            }

            GachaAction.DismissClear -> localState.update {
                it.copy(pendingClearUid = null)
            }

            is GachaAction.ConfirmClear -> clearRecords(action.uid)

            is GachaAction.ShowMessage -> localState.update {
                it.copy(message = action.message)
            }

            GachaAction.DismissMessage -> localState.update {
                it.copy(message = null)
            }
        }
    }

    private fun authorize(copy: Boolean) {
        val target = localState.value.role?.takeIf { it in uiState.value.roles } ?: uiState.value.syncRole ?: return
        if (localState.value.isImporting) return
        val uid = target.role.gameUid
        localState.update { it.copy(isImporting = true, message = null, importProgress = "正在获取 UID $uid 的抽卡授权…") }
        viewModelScope.launch {
            try {
                val url = accountRepository.generateGachaUrl(target.accountId, uid).getOrThrow()
                if (copy) {
                    copyEvents.emit(url)
                } else {
                    val count = gachaRepository.importFromAuthKeyUrl(url, expectedUid = uid) { progress ->
                        localState.update { it.copy(importProgress = progress) }
                    }.getOrThrow()
                    localState.update { it.copy(selectedUid = uid, message = "已同步 UID $uid 的 $count 条抽卡记录") }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = (e as? MiyousheApiException)?.message ?: "获取抽卡记录失败，请检查网络或重新登录后重试"
                localState.update { it.copy(message = message) }
            } finally {
                localState.update { it.copy(isImporting = false, importProgress = null) }
            }
        }
    }

    private fun startPastedImport(rawInput: String, blankMessage: String) {
        if (localState.value.isImporting) return
        if (rawInput.isBlank()) {
            localState.update { it.copy(importError = blankMessage) }
            return
        }
        val isAuthKeyUrl = rawInput.contains("https://", ignoreCase = true) &&
            rawInput.contains("authkey=", ignoreCase = true)
        if (!isAuthKeyUrl) {
            startImport(rawJson = rawInput, blankMessage = blankMessage)
            return
        }
        localState.update {
            it.copy(
                isImporting = true,
                importProgress = "正在校验抽卡链接并连接米哈游接口…",
                importError = null,
            )
        }
        viewModelScope.launch {
            runCatching {
                gachaRepository.importFromAuthKeyUrl(rawInput) { progress ->
                    localState.update { it.copy(importProgress = progress) }
                }.getOrThrow()
            }.onSuccess { importedCount ->
                localState.update {
                    it.copy(
                        isImporting = false,
                        importProgress = null,
                        showImportSheet = false,
                        importText = "",
                        importError = null,
                        message = "已从抽卡链接成功拉取并入库 $importedCount 条记录",
                    )
                }
            }.onFailure { error ->
                localState.update {
                    it.copy(
                        isImporting = false,
                        importProgress = null,
                        importError = error.message ?: "链接拉取失败，请检查链接是否过期",
                    )
                }
            }
        }
    }

    private fun startImport(rawJson: String, blankMessage: String) {
        if (localState.value.isImporting) return
        if (rawJson.isBlank()) {
            localState.update { it.copy(importError = blankMessage) }
            return
        }
        localState.update {
            it.copy(
                isImporting = true,
                importProgress = "正在解析并原子写入 UIGF 记录…",
                importError = null,
            )
        }
        viewModelScope.launch {
            runCatching {
                gachaRepository.importUigfJson(rawJson).getOrThrow()
            }.onSuccess { importedCount ->
                if (importedCount > 0) {
                    localState.update {
                        it.copy(
                            isImporting = false,
                            importProgress = null,
                            showImportSheet = false,
                            importText = "",
                            importError = null,
                            message = "成功导入 $importedCount 条抽卡记录",
                        )
                    }
                } else {
                    localState.update {
                        it.copy(
                            isImporting = false,
                            importProgress = null,
                            importError = "未解析到有效抽卡记录，请检查 JSON 格式",
                        )
                    }
                }
            }.onFailure { error ->
                localState.update {
                    it.copy(
                        isImporting = false,
                        importProgress = null,
                        importError = "导入失败：${error.message ?: "JSON 格式无效"}",
                    )
                }
            }
        }
    }

    private fun clearRecords(uid: String) {
        localState.update { it.copy(pendingClearUid = null) }
        viewModelScope.launch {
            runCatching {
                gachaRepository.clearUidRecords(uid)
            }.onSuccess {
                localState.update { it.copy(message = "已清空 UID $uid 的抽卡记录") }
            }.onFailure { error ->
                localState.update {
                    it.copy(message = "清空失败：${error.message ?: "未知错误"}")
                }
            }
        }
    }

    companion object {
        fun factory(gachaRepository: GachaRepository, accountRepository: AccountRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    GachaViewModel(gachaRepository, accountRepository) as T
            }
    }
}
