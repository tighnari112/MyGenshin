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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.theme.GsFontDownloadState
import com.mygenshin.core.designsystem.theme.GsFontManager
import com.mygenshin.core.designsystem.theme.GsFontPreset
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.designsystem.theme.gsClampFontWeight
import com.mygenshin.core.designsystem.theme.gsFontWeightLabel
import com.mygenshin.core.model.AppDiagnosticsRegistry
import com.mygenshin.core.model.AutoSignInPrefs
import com.mygenshin.core.model.GameReminderPrefs
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSectionHeader
import com.mygenshin.core.ui.gsDialogSurface
import com.mygenshin.core.ui.rememberGsCopyText
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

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
    onOpenEnka: () -> Unit = {},
    autoSignInPrefs: AutoSignInPrefs = AutoSignInPrefs(),
    onToggleAutoSignIn: (Boolean) -> Unit = {},
    reminderPrefs: GameReminderPrefs = GameReminderPrefs(),
    onUpdateReminderPrefs: (GameReminderPrefs) -> Unit = {},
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
        onOpenEnka = onOpenEnka,
        autoSignInPrefs = autoSignInPrefs,
        onToggleAutoSignIn = onToggleAutoSignIn,
        reminderPrefs = reminderPrefs,
        onUpdateReminderPrefs = onUpdateReminderPrefs,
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
    onOpenEnka: () -> Unit = {},
    autoSignInPrefs: AutoSignInPrefs = AutoSignInPrefs(),
    onToggleAutoSignIn: (Boolean) -> Unit = {},
    reminderPrefs: GameReminderPrefs = GameReminderPrefs(),
    onUpdateReminderPrefs: (GameReminderPrefs) -> Unit = {},
) {
    var showAboutDialog by remember { mutableStateOf(false) }
    var showDiagnosticsDialog by remember { mutableStateOf(false) }
    var diagnosticsRefreshTick by remember { mutableStateOf(0) }
    val copyDiagnosticsText = rememberGsCopyText("MyGenshinDiagnostics")
    val scope = rememberCoroutineScope()
    val isPreview = LocalInspectionMode.current
    val notificationPermissionLauncher = if (!isPreview) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            onUpdateReminderPrefs(reminderPrefs.copy(enabled = true))
        }
    } else {
        null
    }
    GsPage(
        title = "我的",
        contentPadding = contentPadding,
    ) {
        item(key = "account_header") {
            GsSectionHeader(title = "账号")
        }
        item(key = "account_card") {
            GsCard(insideMargin = PaddingValues(0.dp)) {
                if (activeAccount == null) {
                    ArrowPreference(
                        title = "米游社账号",
                        summary = "点击登录国服米游社",
                        onClick = onOpenLogin,
                    )
                } else {
                    ArrowPreference(
                        title = "${activeAccount.activeRoleNickname} · Lv.${activeAccount.activeRoleLevel}",
                        summary = "UID ${activeAccount.activeGameUid} · ${activeAccount.activeServerName}",
                        onClick = onOpenAccountManage,
                    )
                    ArrowPreference(
                        title = "战绩中心",
                        summary = "深境螺旋 · 幻想真境剧诗 · 世界探索",
                        onClick = onOpenBattleChronicle,
                    )
                    SwitchPreference(
                        title = "米游社每日自动签到",
                        summary = autoSignInSummary(autoSignInPrefs),
                        checked = autoSignInPrefs.enabled,
                        onCheckedChange = onToggleAutoSignIn,
                    )
                    SwitchPreference(
                        title = "树脂与日常本地提醒",
                        summary = if (reminderPrefs.enabled) {
                            "阈值 ${reminderPrefs.clampedResinThreshold}/200 · 含质变仪、洞天宝钱与派遣"
                        } else {
                            "纯本地定时推算，无需后台常驻服务"
                        },
                        checked = reminderPrefs.enabled,
                        onCheckedChange = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && notificationPermissionLauncher != null) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onUpdateReminderPrefs(reminderPrefs.copy(enabled = enable))
                            }
                        },
                    )
                    if (reminderPrefs.enabled) {
                        val selectedIdx = ResinThresholdOptions.indexOf(reminderPrefs.clampedResinThreshold)
                            .let { if (it >= 0) it else 1 }
                        OverlayDropdownPreference(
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
        item(key = "data_header") {
            GsSectionHeader(title = "养成与数据")
        }
        item(key = "data_card") {
            GsCard(insideMargin = PaddingValues(0.dp)) {
                ArrowPreference(
                    title = "养成计划",
                    summary = if (activePlanCount > 0) "进行中 $activePlanCount 项" else "暂无计划",
                    onClick = onOpenBuildPlans,
                )
                ArrowPreference(
                    title = "AI 服务商配置",
                    summary = activeAiSummary,
                    onClick = onOpenAiSettings,
                )
                ArrowPreference(
                    title = "离线图鉴数据",
                    summary = wikiSyncSummary(
                        lastWikiSyncMillis = lastWikiSyncMillis,
                        isSyncing = isWikiSyncing,
                    ),
                    onClick = onSyncWiki,
                )
                ArrowPreference(
                    title = "抽卡统计分析",
                    summary = "导入 / 导出 UIGF v4 记录",
                    onClick = onOpenGacha,
                )
                ArrowPreference(
                    title = "Enka UID 展柜查询",
                    summary = "免登录查公开角色面板与圣遗物双暴分",
                    onClick = onOpenEnka,
                )
            }
        }
        item(key = "appearance_header") {
            GsSectionHeader(title = "外观")
        }
        item(key = "appearance_card") {
            val isPreview = LocalInspectionMode.current
            val context = if (isPreview) null else LocalContext.current
            val downloadState by GsFontManager.downloadState.collectAsState()
            val fontRevision by GsFontManager.loadedRevision.collectAsState()
            val currentPreset = state.themeConfig.fontPreset
            val currentWeight = gsClampFontWeight(state.themeConfig.fontWeight)
            val fontSummary = when (val ds = downloadState) {
                is GsFontDownloadState.Downloading if ds.preset == currentPreset -> ds.detail
                is GsFontDownloadState.Error if ds.preset == currentPreset -> "下载失败：${ds.message}"
                else -> {
                    val ready = fontRevision >= 0 && (
                        currentPreset == GsFontPreset.SystemDefault ||
                            (context != null && GsFontManager.isPresetDownloaded(context, currentPreset))
                        )
                    if (ready) currentPreset.summary else "首次切换自动下载并离线缓存"
                }
            }
            GsCard(insideMargin = PaddingValues(0.dp)) {
                OverlayDropdownPreference(
                    items = ThemeModeOptions,
                    selectedIndex = state.themeConfig.mode.ordinal,
                    title = "主题模式",
                    onSelectedIndexChange = { index ->
                        onAction(ProfileAction.SetThemeMode(GsThemeMode.entries[index]))
                    },
                )
                OverlayDropdownPreference(
                    items = FontPresetOptions,
                    selectedIndex = currentPreset.ordinal,
                    title = "字体",
                    summary = fontSummary,
                    onSelectedIndexChange = { index ->
                        onAction(ProfileAction.SetFontPreset(GsFontPreset.entries[index]))
                    },
                )
                val activeDownload = downloadState as? GsFontDownloadState.Downloading
                val downloadError = downloadState as? GsFontDownloadState.Error
                if (activeDownload != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        LinearProgressIndicator(
                            progress = activeDownload.progress.coerceIn(0f, 1f),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = activeDownload.detail,
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                } else if (downloadError != null && downloadError.preset == currentPreset && context != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "字体下载失败：${downloadError.message}",
                            modifier = Modifier.weight(1f),
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.error,
                        )
                        TextButton(
                            text = "重试下载",
                            onClick = {
                                scope.launch {
                                    GsFontManager.ensurePresetDownloaded(context, currentPreset)
                                }
                            },
                            minHeight = 34.dp,
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            colors = ButtonDefaults.textButtonColorsPrimary(),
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
                        Text(
                            text = "自定义字重",
                            style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = gsFontWeightLabel(currentWeight),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Slider(
                        value = currentWeight.toFloat(),
                        onValueChange = { raw ->
                            val snapped = gsClampFontWeight(raw.toInt())
                            if (snapped != currentWeight) {
                                onAction(ProfileAction.SetFontWeight(snapped))
                            }
                        },
                        valueRange = 300f..700f,
                        steps = 7,
                        showKeyPoints = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                SwitchPreference(
                    checked = state.themeConfig.reduceEffects,
                    onCheckedChange = { onAction(ProfileAction.SetReduceEffects(it)) },
                    title = "降低视觉特效",
                    summary = "关闭实时模糊与动画",
                )
            }
        }
        item(key = "dev_header") {
            GsSectionHeader(title = "开发者")
        }
        item(key = "dev_card") {
            GsCard(insideMargin = PaddingValues(0.dp)) {
                ArrowPreference(
                    title = "设计系统预览",
                    summary = "Catalog",
                    onClick = { onAction(ProfileAction.OpenCatalog) },
                )
                ArrowPreference(
                    title = "运行诊断台",
                    summary = "AI 性能遥测 · 上下文预算 · 脱敏异常",
                    onClick = {
                        diagnosticsRefreshTick++
                        showDiagnosticsDialog = true
                    },
                )
            }
        }
        item(key = "about_header") {
            GsSectionHeader(title = "关于")
        }
        item(key = "about_card") {
            GsCard(insideMargin = PaddingValues(0.dp)) {
                ArrowPreference(
                    title = "关于",
                    summary = "MyGenshin 0.1.0-alpha01",
                    onClick = { showAboutDialog = true },
                )
            }
        }
    }

    OverlayDialog(
        show = showDiagnosticsDialog,
        title = "运行诊断台",
        summary = "仅记录本次启动后的脱敏遥测指标（不含任何凭证或对话正文）",
        onDismissRequest = { showDiagnosticsDialog = false },
        surface = gsDialogSurface(),
    ) {
        val reportText = remember(diagnosticsRefreshTick) {
            AppDiagnosticsRegistry.snapshot().formatReport()
        }
        var copiedReport by remember(diagnosticsRefreshTick) { mutableStateOf(false) }
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = reportText,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = "清空",
                    onClick = {
                        AppDiagnosticsRegistry.clear()
                        diagnosticsRefreshTick++
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(),
                )
                TextButton(
                    text = if (copiedReport) "已复制" else "复制报告",
                    onClick = {
                        copyDiagnosticsText(reportText)
                        copiedReport = true
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }

    OverlayDialog(
        show = showAboutDialog,
        title = "关于 MyGenshin",
        summary = "版本 0.1.0-alpha01\n\n纯客户端原生 Android 原神助手（Miuix 设计系统）。图鉴采用 Project Amber + Snap.Metadata 双源融合，战绩、便笺与签到直连国服米游社官方接口，展柜支持 Enka.Network；所有登录凭证与 AI API Key 仅通过 Android Keystore AES-256-GCM 加密保存在本机。",
        onDismissRequest = { showAboutDialog = false },
        surface = gsDialogSurface(),
    ) {
        TextButton(
            text = "知道了",
            onClick = { showAboutDialog = false },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.textButtonColorsPrimary(),
        )
    }
}

private val wikiSyncFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.getDefault())

private fun autoSignInSummary(prefs: AutoSignInPrefs): String = when {
    !prefs.enabled -> "关闭 · 开启后后台与启动时自动签到"
    prefs.lastResultSummary.isNotBlank() && prefs.lastRunDate.isNotBlank() ->
        "已开启 · ${prefs.lastRunDate} ${prefs.lastResultSummary}"
    prefs.lastResultSummary.isNotBlank() -> "已开启 · ${prefs.lastResultSummary}"
    else -> "已开启 · 每日自动为已绑定账号签到"
}

private fun wikiSyncSummary(lastWikiSyncMillis: Long, isSyncing: Boolean): String = when {
    isSyncing -> "正在同步 Yatta + Snap.Metadata…"
    lastWikiSyncMillis > 0L -> {
        val formatted = runCatching {
            Instant.ofEpochMilli(lastWikiSyncMillis)
                .atZone(ZoneId.systemDefault())
                .format(wikiSyncFormatter)
        }.getOrNull()
        if (formatted != null) "Yatta + Snap.Metadata · $formatted" else "Yatta + Snap.Metadata · 已同步"
    }
    else -> "点击同步 Yatta + Snap.Metadata 双源图鉴"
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
