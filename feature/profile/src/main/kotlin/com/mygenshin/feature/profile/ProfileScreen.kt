package com.mygenshin.feature.profile

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.LoadingDialog
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.layout.Group
import com.itos.coui.menu.rememberCouiWindowBackdrop
import com.mygenshin.core.designsystem.theme.GsFontDownloadState
import com.mygenshin.core.designsystem.theme.GsFontManager
import com.mygenshin.core.designsystem.theme.GsFontPreset
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.designsystem.theme.gsClampFontWeight
import com.mygenshin.core.designsystem.theme.gsFontWeightLabel
import com.mygenshin.core.model.AppBackupEnvelope
import com.mygenshin.core.model.AppBackupSummary
import com.mygenshin.core.model.AppDiagnosticsRegistry
import com.mygenshin.core.model.AutoSignInPrefs
import com.mygenshin.core.model.GameReminderPrefs
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.ui.GsArrowPreference
import com.mygenshin.core.ui.GsDialog
import com.mygenshin.core.ui.GsDropdownPreference
import com.mygenshin.core.ui.GsGroupEdge
import com.mygenshin.core.ui.GsLinearProgressIndicator
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSlider
import com.mygenshin.core.ui.GsSwitchPreference
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.rememberGsCopyText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ThemeModeOptions = listOf("跟随系统", "浅色", "深色")
private val FontPresetOptions = GsFontPreset.entries.map { it.displayName }
private val ResinThresholdOptions = listOf(160, 180, 195)
private val ResinThresholdLabels = listOf("160 / 200（预留 5 小时）", "180 / 200（预留 2.6 小时）", "195 / 200（即将满溢）")

@Composable
fun ProfileRoute(
    contentPadding: PaddingValues,
    themeConfig: GsThemeConfig,
    onThemeConfigChange: (GsThemeConfig) -> Unit,
    onOpenCatalog: () -> Unit,
    activePlanCount: Int = 0,
    lastWikiSyncMillis: Long = 0L,
    isWikiSyncing: Boolean = false,
    onOpenBuildPlans: () -> Unit = {},
    onSyncWiki: () -> Unit = {},
    activeAccount: MiyousheAccount? = null,
    onOpenAccountManage: () -> Unit = {},
    onOpenLogin: () -> Unit = {},
    onOpenBattleChronicle: () -> Unit = {},
    activeAiSummary: String = "未配置",
    onOpenAiSettings: () -> Unit = {},
    onOpenGacha: () -> Unit = {},
    onOpenTravelerDiary: () -> Unit = {},
    onOpenEnka: () -> Unit = {},
    autoSignInPrefs: AutoSignInPrefs = AutoSignInPrefs(),
    onToggleAutoSignIn: (Boolean) -> Unit = {},
    reminderPrefs: GameReminderPrefs = GameReminderPrefs(),
    onUpdateReminderPrefs: (GameReminderPrefs) -> Unit = {},
    onExportBackupJson: suspend () -> Result<Pair<String, AppBackupSummary>> = {
        Result.failure(UnsupportedOperationException("当前模式不支持导出备份"))
    },
    onParseBackupJson: (String) -> Result<Pair<AppBackupEnvelope, AppBackupSummary>> = {
        Result.failure(UnsupportedOperationException("当前模式不支持恢复备份"))
    },
    onRestoreBackup: suspend (AppBackupEnvelope) -> Result<AppBackupSummary> = {
        Result.failure(UnsupportedOperationException("当前模式不支持恢复备份"))
    },
) {
    val viewModel: ProfileViewModel = viewModel()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ProfileScreen(
        state = state.copy(themeConfig = themeConfig),
        onAction = { action ->
            when (action) {
                is ProfileAction.SetThemeMode ->
                    onThemeConfigChange(themeConfig.copy(mode = action.mode))
                is ProfileAction.SetReduceEffects ->
                    onThemeConfigChange(themeConfig.copy(reduceEffects = action.on))
                is ProfileAction.SetFontPreset ->
                    onThemeConfigChange(themeConfig.copy(fontPreset = action.preset))
                is ProfileAction.SetFontWeight ->
                    onThemeConfigChange(themeConfig.copy(fontWeight = gsClampFontWeight(action.weight)))
                ProfileAction.OpenCatalog -> onOpenCatalog()
                ProfileAction.Account -> {
                    if (activeAccount == null) onOpenLogin() else onOpenAccountManage()
                }
                else -> viewModel.onAction(action)
            }
        },
        contentPadding = contentPadding,
        activePlanCount = activePlanCount,
        lastWikiSyncMillis = lastWikiSyncMillis,
        isWikiSyncing = isWikiSyncing,
        onOpenBuildPlans = onOpenBuildPlans,
        onSyncWiki = onSyncWiki,
        activeAccount = activeAccount,
        onOpenAccountManage = onOpenAccountManage,
        onOpenLogin = onOpenLogin,
        onOpenBattleChronicle = onOpenBattleChronicle,
        activeAiSummary = activeAiSummary,
        onOpenAiSettings = onOpenAiSettings,
        onOpenGacha = onOpenGacha,
        onOpenTravelerDiary = onOpenTravelerDiary,
        onOpenEnka = onOpenEnka,
        autoSignInPrefs = autoSignInPrefs,
        onToggleAutoSignIn = onToggleAutoSignIn,
        reminderPrefs = reminderPrefs,
        onUpdateReminderPrefs = onUpdateReminderPrefs,
        onExportBackupJson = onExportBackupJson,
        onParseBackupJson = onParseBackupJson,
        onRestoreBackup = onRestoreBackup,
    )
}

@Composable
fun ProfileScreen(
    state: ProfileUiState,
    onAction: (ProfileAction) -> Unit,
    contentPadding: PaddingValues,
    activePlanCount: Int = 0,
    lastWikiSyncMillis: Long = 0L,
    isWikiSyncing: Boolean = false,
    onOpenBuildPlans: () -> Unit = {},
    onSyncWiki: () -> Unit = {},
    activeAccount: MiyousheAccount? = null,
    onOpenAccountManage: () -> Unit = {},
    onOpenLogin: () -> Unit = {},
    onOpenBattleChronicle: () -> Unit = {},
    activeAiSummary: String = "未配置",
    onOpenAiSettings: () -> Unit = {},
    onOpenGacha: () -> Unit = {},
    onOpenTravelerDiary: () -> Unit = {},
    onOpenEnka: () -> Unit = {},
    autoSignInPrefs: AutoSignInPrefs = AutoSignInPrefs(),
    onToggleAutoSignIn: (Boolean) -> Unit = {},
    reminderPrefs: GameReminderPrefs = GameReminderPrefs(),
    onUpdateReminderPrefs: (GameReminderPrefs) -> Unit = {},
    onExportBackupJson: suspend () -> Result<Pair<String, AppBackupSummary>> = {
        Result.failure(UnsupportedOperationException("当前模式不支持导出备份"))
    },
    onParseBackupJson: (String) -> Result<Pair<AppBackupEnvelope, AppBackupSummary>> = {
        Result.failure(UnsupportedOperationException("当前模式不支持恢复备份"))
    },
    onRestoreBackup: suspend (AppBackupEnvelope) -> Result<AppBackupSummary> = {
        Result.failure(UnsupportedOperationException("当前模式不支持恢复备份"))
    },
) {
    var showAboutDialog by remember { mutableStateOf(false) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var diagnosticsRefreshTick by remember { mutableStateOf(0) }
    var notificationDenied by remember(activeAccount) { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var restoreStatus by remember { mutableStateOf<String?>(null) }
    var isExporting by remember { mutableStateOf(false) }
    var isRestoring by remember { mutableStateOf(false) }
    var pendingRestore by remember { mutableStateOf<Pair<AppBackupEnvelope, AppBackupSummary>?>(null) }
    val copyDiagnosticsText = rememberGsCopyText("MyGenshinDiagnostics")
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val isPreview = LocalInspectionMode.current
    val appContext = if (isPreview) null else LocalContext.current
    val notificationPermissionLauncher = if (!isPreview) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notificationDenied = !granted
            onUpdateReminderPrefs(reminderPrefs.copy(enabled = granted))
        }
    } else {
        null
    }
    val backupExportLauncher = if (!isPreview) {
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            val ctx = appContext ?: return@rememberLauncherForActivityResult
            if (uri == null) return@rememberLauncherForActivityResult
            isExporting = true
            scope.launch {
                val msg = onExportBackupJson().fold(
                    onSuccess = { (json, summary) ->
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val out = ctx.contentResolver.openOutputStream(uri)
                                    ?: error("无法写入目标文件")
                                out.bufferedWriter(Charsets.UTF_8).use { it.write(json) }
                                "备份已导出（${formatBackupSummaryLine(summary)}）"
                            }.getOrElse { err ->
                                "导出失败：${err.message ?: "写入异常"}"
                            }
                        }
                    },
                    onFailure = { err -> "导出失败：${err.message ?: "未知错误"}" },
                )
                exportStatus = msg
                isExporting = false
            }
        }
    } else {
        null
    }
    val backupImportLauncher = if (!isPreview) {
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            val ctx = appContext ?: return@rememberLauncherForActivityResult
            if (uri == null) return@rememberLauncherForActivityResult
            isRestoring = true
            restoreStatus = null
            scope.launch {
                val readResult = withContext(Dispatchers.IO) {
                    runCatching {
                        val stream = ctx.contentResolver.openInputStream(uri)
                            ?: error("无法打开所选备份文件")
                        stream.use { input -> readBoundedBackupText(input, maxBytes = 16 * 1024 * 1024) }
                    }
                }
                readResult.fold(
                    onSuccess = { raw ->
                        onParseBackupJson(raw).fold(
                            onSuccess = { parsed ->
                                pendingRestore = parsed
                            },
                            onFailure = { err ->
                                restoreStatus = "备份校验未通过：${err.message ?: "格式无效"}"
                            },
                        )
                    },
                    onFailure = { err ->
                        restoreStatus = "读取备份失败：${err.message ?: "文件异常"}"
                    },
                )
                isRestoring = false
            }
        }
    } else {
        null
    }
    GsPage(
        title = "我的",
        contentPadding = contentPadding,
    ) {
        item(key = "account_card") {
            Group(title = "账号与提醒") {
                if (activeAccount == null) {
                    GsArrowPreference(
                        title = "米游社账号",
                        summary = "点击登录国服米游社",
                        onClick = onOpenLogin,
                    )
                } else {
                    GsArrowPreference(
                        edge = GsGroupEdge.First,
                        title = "${activeAccount.activeRoleNickname} · Lv.${activeAccount.activeRoleLevel}",
                        summary = "UID ${activeAccount.activeGameUid} · ${activeAccount.activeServerName}",
                        onClick = onOpenAccountManage,
                    )
                    CouiDivider()
                    GsArrowPreference(
                        title = "旅行者札记",
                        summary = "原石与摩拉月度来源分析 · 收支明细与月报导出",
                        onClick = onOpenTravelerDiary,
                    )
                    CouiDivider()
                    GsSwitchPreference(
                        title = "米游社每日自动签到",
                        summary = autoSignInSummary(autoSignInPrefs),
                        checked = autoSignInPrefs.enabled,
                        onCheckedChange = onToggleAutoSignIn,
                    )
                    CouiDivider()
                    GsSwitchPreference(
                        edge = if (reminderPrefs.enabled) GsGroupEdge.None else GsGroupEdge.Last,
                        title = "树脂与日常本地提醒",
                        summary = reminderSummary(reminderPrefs, notificationDenied),
                        checked = reminderPrefs.enabled,
                        onCheckedChange = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && notificationPermissionLauncher != null) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                notificationDenied = false
                                onUpdateReminderPrefs(reminderPrefs.copy(enabled = enable))
                            }
                        },
                    )
                    if (reminderPrefs.enabled) {
                        CouiDivider()
                        val selectedIdx = ResinThresholdOptions.indexOf(reminderPrefs.clampedResinThreshold)
                            .let { if (it >= 0) it else 1 }
                        GsDropdownPreference(
                            edge = GsGroupEdge.Last,
                            title = "树脂提醒阈值",
                            items = ResinThresholdLabels,
                            selectedIndex = selectedIdx,
                            onSelectedIndexChange = { idx ->
                                val nextThreshold = ResinThresholdOptions.getOrElse(idx) { 180 }
                                onUpdateReminderPrefs(reminderPrefs.copy(resinThreshold = nextThreshold))
                            },
                        )
                    }
                }
            }
        }
        item(key = "data_card") {
            Group(title = "离线数据") {
                GsArrowPreference(
                    edge = GsGroupEdge.First,
                    title = "离线图鉴数据",
                    summary = wikiSyncSummary(
                        lastWikiSyncMillis = lastWikiSyncMillis,
                        isSyncing = isWikiSyncing,
                    ),
                    onClick = onSyncWiki,
                )
                CouiDivider()
                GsArrowPreference(
                    title = "导出本地备份 (JSON)",
                    summary = if (isExporting) "正在导出备份…" else exportStatus
                        ?: "含抽卡、养成计划、配队、工具箱与对话（不含密码与 Cookie）",
                    onClick = {
                        if (!isExporting && !isRestoring) {
                            val stamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm", Locale.US)
                                .withZone(ZoneId.systemDefault())
                                .format(Instant.now())
                            backupExportLauncher?.launch("mygenshin_backup_$stamp.json")
                        }
                    },
                )
                CouiDivider()
                GsArrowPreference(
                    edge = GsGroupEdge.Last,
                    title = "从本地备份恢复",
                    summary = if (isRestoring) "正在处理恢复文件…" else restoreStatus
                        ?: "合并导入备份文件，不覆盖敏感凭证",
                    onClick = {
                        if (!isExporting && !isRestoring) {
                            backupImportLauncher?.launch(arrayOf("application/json", "text/plain", "*/*"))
                        }
                    },
                )
            }
        }
        item(key = "appearance_card") {
            val isPreview = LocalInspectionMode.current
            val context = if (isPreview) null else LocalContext.current
            val downloadState by GsFontManager.downloadState.collectAsState()
            val currentPreset = state.themeConfig.fontPreset
            val currentWeight = gsClampFontWeight(state.themeConfig.fontWeight)
            val activeDownload = (downloadState as? GsFontDownloadState.Downloading)?.takeIf { it.preset == currentPreset }
            val downloadError = (downloadState as? GsFontDownloadState.Error)?.takeIf { it.preset == currentPreset }
            Group(title = "外观") {
                GsDropdownPreference(
                    edge = GsGroupEdge.First,
                    items = ThemeModeOptions,
                    selectedIndex = state.themeConfig.mode.ordinal,
                    title = "主题模式",
                    onSelectedIndexChange = { index ->
                        onAction(ProfileAction.SetThemeMode(GsThemeMode.entries[index]))
                    },
                )
                CouiDivider()
                GsDropdownPreference(
                    items = FontPresetOptions,
                    selectedIndex = currentPreset.ordinal,
                    title = "字体",
                    summary = null,
                    onSelectedIndexChange = { index ->
                        onAction(ProfileAction.SetFontPreset(GsFontPreset.entries[index]))
                    },
                )
                if (activeDownload != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        GsLinearProgressIndicator(
                            progress = activeDownload.progress.coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(4.dp))
                        GsText(
                            text = activeDownload.detail,
                            style = GsTheme.textStyles.footnote2,
                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                } else if (downloadError != null && context != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GsText(
                            text = "字体下载失败：${downloadError.message}",
                            modifier = Modifier.weight(1f),
                            style = GsTheme.textStyles.footnote2,
                            color = GsTheme.colorScheme.error,
                        )
                        GsTextButton(
                            text = "重试下载",
                            onClick = {
                                scope.launch {
                                    GsFontManager.ensurePresetDownloaded(context, currentPreset)
                                }
                            },
                            minHeight = 34.dp,
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            primary = true,
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GsText(
                            text = "自定义字重",
                            style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                            color = GsTheme.colorScheme.onSurface,
                        )
                        GsText(
                            text = gsFontWeightLabel(currentWeight),
                            style = GsTheme.textStyles.footnote1,
                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    GsSlider(
                        value = currentWeight.toFloat(),
                        onValueChange = { raw ->
                            val snapped = gsClampFontWeight(raw.toInt())
                            if (snapped != currentWeight) {
                                onAction(ProfileAction.SetFontWeight(snapped))
                            }
                        },
                        valueRange = 300f..700f,
                        steps = 7,
                        showTickMarks = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                CouiDivider()
                GsSwitchPreference(
                    edge = GsGroupEdge.Last,
                    checked = state.themeConfig.reduceEffects,
                    onCheckedChange = { onAction(ProfileAction.SetReduceEffects(it)) },
                    title = "降低视觉特效",
                    summary = "关闭实时模糊与动画",
                )
            }
        }
        item(key = "dev_card") {
            Group(title = "关于与开发者工具", footer = "MyGenshin 1.0.0 · GitHub @tighnari112") {
                GsArrowPreference(
                    edge = GsGroupEdge.First,
                    title = "关于 MyGenshin",
                    onClick = { showAboutDialog = true },
                )
                CouiDivider()
                GsArrowPreference(
                    title = "开发者 GitHub",
                    summary = "github.com/tighnari112",
                    onClick = {
                        try {
                            uriHandler.openUri(GITHUB_PROFILE_URL)
                        } catch (_: Throwable) {
                            // Ignore if no browser is available
                        }
                    },
                )
                CouiDivider()
                GsArrowPreference(
                    title = "设计系统预览",
                    onClick = { onAction(ProfileAction.OpenCatalog) },
                )
                CouiDivider()
                GsArrowPreference(
                    edge = GsGroupEdge.Last,
                    title = "运行诊断台",
                    summary = "AI 性能遥测 · 上下文预算 · 脱敏异常",
                    onClick = {
                        diagnosticsRefreshTick++
                        showDiagnosticsDialog = true
                    },
                )
            }
        }
    }

    val windowBackdrop = rememberCouiWindowBackdrop()
    LoadingDialog(
        visible = isExporting || isRestoring,
        message = if (isExporting) "正在导出备份…" else "正在处理恢复文件…",
        backdrop = windowBackdrop,
        material = if (GsTheme.effects.blurEnabled && windowBackdrop != null && CouiDialogDefaults.isMaterialSupported()) {
            CouiDialogDefaults.material(GsTheme.isDark)
        } else null,
    )
    GsDialog(
        show = showDiagnosticsDialog,
        title = "运行诊断台",
        summary = "仅记录本次启动后的脱敏遥测指标（不含任何凭证或对话正文）",
        onDismissRequest = { showDiagnosticsDialog = false },
        dismissText = "关闭",
    ) {
        val reportText = remember(diagnosticsRefreshTick) {
            AppDiagnosticsRegistry.snapshot().formatReport()
        }
        var copiedReport by remember(diagnosticsRefreshTick) { mutableStateOf(false) }
        Column(modifier = Modifier.fillMaxWidth()) {
            GsText(
                text = reportText,
                style = GsTheme.textStyles.footnote1,
                color = GsTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GsTextButton(
                    text = "清空",
                    onClick = {
                        AppDiagnosticsRegistry.clear()
                        diagnosticsRefreshTick++
                    },
                    modifier = Modifier.weight(1f),
                )
                GsTextButton(
                    text = if (copiedReport) "已复制" else "复制报告",
                    onClick = {
                        copyDiagnosticsText(reportText)
                        copiedReport = true
                    },
                    modifier = Modifier.weight(1f),
                    primary = true,
                )
            }
        }
    }

    val restoreTarget = pendingRestore
    GsDialog(
        show = restoreTarget != null,
        title = "确认恢复本地备份",
        summary = restoreTarget?.second?.let { s ->
            "即将合并导入：\n${formatBackupSummaryLine(s)}\n\n现有登录凭证与 AI API Key 不会被修改。"
        }.orEmpty(),
        onDismissRequest = { pendingRestore = null },
        confirmText = "确认恢复",
        onConfirm = {
            val env = restoreTarget?.first
            pendingRestore = null
            if (env != null) {
                isRestoring = true
                scope.launch {
                    restoreStatus = onRestoreBackup(env).fold(
                        onSuccess = { s -> "已恢复（${formatBackupSummaryLine(s)}）" },
                        onFailure = { err -> "恢复失败：${err.message ?: "写入异常"}" },
                    )
                    isRestoring = false
                }
            }
        },
        dismissText = "取消",
    )

    GsDialog(
        show = showAboutDialog,
        title = "关于 MyGenshin",
        summary = "版本 1.0.0\n\n原生 Android 原神助手。图鉴数据来自 Yatta 与 Snap.Metadata，战绩、便笺与签到直连国服米游社，展柜使用 Enka.Network。\n\n登录凭证与 AI API Key 加密保存在本机。\n开发者 GitHub：github.com/tighnari112",
        onDismissRequest = { showAboutDialog = false },
        confirmText = "访问 GitHub",
        onConfirm = {
            showAboutDialog = false
            try {
                uriHandler.openUri(GITHUB_PROFILE_URL)
            } catch (_: Throwable) {
                // Ignore if no browser is available
            }
        },
        dismissText = "知道了",
    )
}

private const val GITHUB_PROFILE_URL = "https://github.com/tighnari112"

private val wikiSyncFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.getDefault())

private fun autoSignInSummary(prefs: AutoSignInPrefs): String = when {
    !prefs.enabled -> "关闭 · 开启后后台与启动时自动签到"
    prefs.lastResultSummary.isNotBlank() && prefs.lastRunDate.isNotBlank() ->
        "已开启 · ${prefs.lastRunDate} ${prefs.lastResultSummary}"
    prefs.lastResultSummary.isNotBlank() -> "已开启 · ${prefs.lastResultSummary}"
    else -> "已开启 · 每日自动为已绑定账号签到"
}

internal fun reminderSummary(prefs: GameReminderPrefs, notificationDenied: Boolean): String = when {
    notificationDenied -> "未获得通知权限"
    prefs.enabled -> "阈值 ${prefs.clampedResinThreshold}/200 · 含质变仪、洞天宝钱与派遣"
    else -> "纯本地定时推算，无需后台常驻服务"
}

internal fun wikiSyncSummary(lastWikiSyncMillis: Long, isSyncing: Boolean): String = when {
    isSyncing -> "正在同步图鉴…"
    lastWikiSyncMillis > 0L -> {
        val formatted = runCatching {
            Instant.ofEpochMilli(lastWikiSyncMillis)
                .atZone(ZoneId.systemDefault())
                .format(wikiSyncFormatter)
        }.getOrNull()
        if (formatted != null) "最近同步 $formatted" else "已同步"
    }
    else -> "点击同步图鉴"
}

private fun formatBackupSummaryLine(summary: AppBackupSummary): String = buildList {
    if (summary.gachaRecordCount > 0) add("抽卡 ${summary.gachaRecordCount} 条")
    if (summary.buildPlanCount > 0) add("养成计划 ${summary.buildPlanCount} 个")
    if (summary.savedTeamCount > 0) add("配队 ${summary.savedTeamCount} 组")
    if (summary.pinnedGenUiToolCount > 0) add("工具箱 ${summary.pinnedGenUiToolCount} 个")
    if (summary.chatSessionCount > 0) add("会话 ${summary.chatSessionCount} 个")
    if (summary.materialInventoryCount > 0) add("库存 ${summary.materialInventoryCount} 项")
}.ifEmpty { listOf("空备份") }.joinToString(" · ")

private fun readBoundedBackupText(input: java.io.InputStream, maxBytes: Int): String {
    val buffer = ByteArray(16 * 1024)
    val out = java.io.ByteArrayOutputStream()
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) {
            error("备份文件超过 ${maxBytes / (1024 * 1024)} MB 上限")
        }
        out.write(buffer, 0, read)
    }
    return out.toString(Charsets.UTF_8.name())
}

@Preview(name = "Profile Light", showBackground = true)
@Composable
private fun ProfileLightPreview() {
    GsPreviewSurface(dark = false) {
        ProfileScreen(
            state = ProfileUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Profile Dark", showBackground = true)
@Composable
private fun ProfileDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        ProfileScreen(
            state = ProfileUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Profile With Data Light", showBackground = true)
@Composable
private fun ProfileWithDataPreview() {
    GsPreviewSurface(dark = false) {
        ProfileScreen(
            state = ProfileUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
            activePlanCount = 2,
            lastWikiSyncMillis = 1_766_000_000_000L,
        )
    }
}

@Preview(name = "Profile Logged In Light", showBackground = true)
@Composable
private fun ProfileLoggedInPreview() {
    GsPreviewSurface(dark = false) {
        ProfileScreen(
            state = ProfileUiState(),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
            activeAccount = MiyousheAccount(
                id = "10001",
                nickname = "旅行者",
                activeGameUid = "100000001",
                activeServer = "cn_gf01",
                activeServerName = "天空岛",
                activeRoleNickname = "旅行者",
                activeRoleLevel = 60,
                isSelected = true,
            ),
        )
    }
}
