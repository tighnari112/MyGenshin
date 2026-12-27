package com.mygenshin.feature.profile

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.layout.Scaffold
import com.itos.coui.scroll.couiVerticalScroll
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.FiveStarPullSummary
import com.mygenshin.core.model.GachaAccountSummary
import com.mygenshin.core.model.GachaPoolStats
import com.mygenshin.core.model.GachaPoolType
import com.mygenshin.core.model.GachaRecord
import com.mygenshin.core.model.GachaRepository
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsChipTabs
import com.mygenshin.core.ui.GsDialog
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsLinearProgressIndicator
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSectionHeader
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsTextField
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GachaRoute(
    accountRepository: AccountRepository,
    onOpenLogin: () -> Unit,
    gachaRepository: GachaRepository,
    onBack: () -> Unit,
    onOpenWishPlanner: (selectedUid: String?) -> Unit = {},
) {
    val viewModel: GachaViewModel = viewModel(
        factory = GachaViewModel.factory(gachaRepository, accountRepository),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingExportUid by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(viewModel, context) {
        viewModel.linksToCopy.collect { link ->
            val result = runCatching {
                val clip = ClipData.newPlainText("原神抽卡链接", link)
                clip.description.extras = PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
                checkNotNull(context.getSystemService(ClipboardManager::class.java)).setPrimaryClip(clip)
            }
            viewModel.onAction(GachaAction.ShowMessage(
                if (result.isSuccess) "抽卡链接已复制，请勿分享给他人" else "无法写入剪贴板，请重试",
            ))
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val readResult = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = context.contentResolver.openInputStream(uri)
                        ?: error("无法打开所选文件")
                    stream.use { input ->
                        readBoundedUtf8Text(input, maxBytes = MAX_UIGF_IMPORT_BYTES)
                    }
                }
            }
            readResult.fold(
                onSuccess = { raw ->
                    if (raw.isBlank()) {
                        viewModel.onAction(GachaAction.ShowMessage("读取文件失败或文件内容为空"))
                    } else {
                        viewModel.onAction(GachaAction.ImportRawJson(raw))
                    }
                },
                onFailure = { err ->
                    viewModel.onAction(
                        GachaAction.ShowMessage("读取失败：${err.message ?: "请检查文件格式与大小"}"),
                    )
                },
            )
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val uid = pendingExportUid
        pendingExportUid = null
        if (uri == null || uid == null) return@rememberLauncherForActivityResult
        scope.launch {
            val resultMessage = withContext(Dispatchers.IO) {
                runCatching {
                    val json = gachaRepository.exportUigfV4Json(uid).getOrThrow()
                    val output = context.contentResolver.openOutputStream(uri)
                        ?: error("无法打开输出流")
                    output.bufferedWriter().use { it.write(json) }
                    "已导出 UIGF v4 JSON（UID $uid）"
                }.getOrElse { error ->
                    "导出失败：${error.message ?: "未知错误"}"
                }
            }
            viewModel.onAction(GachaAction.ShowMessage(resultMessage))
        }
    }

    GachaScreen(
        state = state,
        onAction = { action ->
            when (action) {
                GachaAction.OpenLogin -> {
                    viewModel.onAction(action)
                    onOpenLogin()
                }
                GachaAction.Back -> onBack()
                GachaAction.RequestImportFile -> importLauncher.launch(
                    arrayOf("application/json", "text/plain", "*/*"),
                )

                GachaAction.RequestExport -> {
                    val uid = state.selectedUid
                    if (uid != null) {
                        pendingExportUid = uid
                        exportLauncher.launch(defaultUigfFileName(uid))
                    }
                }

                else -> viewModel.onAction(action)
            }
        },
        onOpenWishPlanner = onOpenWishPlanner,
    )
}

private const val MAX_UIGF_IMPORT_BYTES = 16 * 1024 * 1024

private fun readBoundedUtf8Text(input: java.io.InputStream, maxBytes: Int): String {
    val buffer = ByteArray(16 * 1024)
    val out = java.io.ByteArrayOutputStream()
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) {
            error("文件超过上限（最大 ${maxBytes / (1024 * 1024)} MB）")
        }
        out.write(buffer, 0, read)
    }
    return out.toString(Charsets.UTF_8.name())
}

@Composable
fun GachaScreen(
    state: GachaUiState,
    onAction: (GachaAction) -> Unit,
    onOpenWishPlanner: (selectedUid: String?) -> Unit = {},
) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    val summary = state.summary
    var showManageSheet by remember { mutableStateOf(false) }

    Scaffold(containerColor = colorScheme.surface) { innerPadding ->
        GsPage(
            title = "抽卡分析",
            actions = {
                GsActionIcon(
                    symbol = GsIcons.Add,
                    contentDescription = "导入抽卡记录",
                    onClick = { onAction(GachaAction.OpenImportSheet) },
                )
                if (state.hasRecords) {
                    GsActionIcon(
                        symbol = GsIcons.Settings,
                        contentDescription = "记录管理",
                        onClick = { showManageSheet = true },
                    )
                }
            },
            contentPadding = innerPadding,
        ) {
            if (state.message != null) {
                item(key = "feedback_card") {
                    MessageCard(
                        message = state.message,
                        onDismiss = { onAction(GachaAction.DismissMessage) },
                    )
                }
            }

            item(key = "account_sync") {
                GachaSyncCard(state, onAction)
            }

            item(key = "wish_planner_banner") {
                GsCard(onClick = { onOpenWishPlanner(state.selectedUid) }) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            GsText(
                                text = "抽卡概率规划",
                                style = GsTheme.emphasized(GsTheme.textStyles.subtitle, FontWeight.SemiBold),
                                color = colorScheme.onSurface,
                            )
                            GsText(
                                text = "自动同步当前垫抽与大保底 · 查看概率曲线",
                                style = GsTheme.textStyles.footnote2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        GsText(
                            text = "打开 ›",
                            style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
                            color = colorScheme.primary,
                        )
                    }
                }
            }

            if (state.uids.size > 1) {
                item(key = "uid_selector_header") {
                    GsSectionHeader(title = "账号 UID")
                }
                item(key = "uid_selector") {
                    GsChipTabs(
                        labels = state.uids.map { "UID $it" },
                        selectedIndex = state.uids.indexOf(state.selectedUid),
                        onSelect = { onAction(GachaAction.SelectUid(state.uids[it])) },
                    )
                }
            }

            if (summary == null || !state.hasRecords) {
                item(key = "empty_state") {
                    GsCard {
                        GsEmptyState(
                            title = "暂无抽卡记录",
                            description = "支持导入 UIGF v4 / v3 / v2 标准 JSON 文件（兼容胡桃工具箱、Starward 等）",
                            icon = GsIcons.Bookmark,
                            actionText = "导入抽卡记录",
                            onAction = { onAction(GachaAction.OpenImportSheet) },
                        )
                    }
                }
            } else {
                item(key = "overview_header") {
                    GsSectionHeader(title = "总览")
                }
                item(key = "overview_card") {
                    GsCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GsText(
                                text = "UID ${summary.uid}",
                                modifier = Modifier.weight(1f),
                                style = GsTheme.textStyles.footnote2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                            state.rating?.let { rating ->
                                val gold = GsTheme.colors.geo
                                GsText(
                                    text = rating.title + if (summary.totalFiveStars > 0) " · ${rating.score} 分" else "",
                                    modifier = Modifier.gsBackground(gold.container, GsTheme.shapes.chip)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = GsTheme.textStyles.footnote1,
                                    color = gold.onContainer,
                                )
                            }
                        }
                        Spacer(Modifier.height(spacing.md))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            OverviewMetric(
                                label = "总抽数",
                                value = summary.totalPulls.toString(),
                                modifier = Modifier.weight(1f),
                            )
                            OverviewMetric(
                                label = "5★ 总数",
                                value = summary.totalFiveStars.toString(),
                                modifier = Modifier.weight(1f),
                            )
                            OverviewMetric(
                                label = "消耗原石",
                                value = formatPrimogems(primogemsSpent(summary.totalPulls)),
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(spacing.md))
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            GsTextButton(
                                text = "查看明细流水",
                                onClick = { onAction(GachaAction.OpenDetail(GachaDetailSheet.HISTORY)) },
                                modifier = Modifier.weight(1f),
                            )
                            GsTextButton(
                                text = "生成战报图",
                                onClick = { onAction(GachaAction.OpenDetail(GachaDetailSheet.REPORT)) },
                                primary = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
                if (state.months.isNotEmpty()) {
                    item(key = "monthly_trend") { GachaMonthlyTrendCard(state.months) }
                }
                items(
                    items = summary.pools,
                    key = { stats -> "pool_${stats.pool.name}" },
                ) { stats ->
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                        PoolStatsCard(stats = stats)
                        if (stats.fiveStarHistory.size >= 2) {
                            GachaPityCanvasCard(stats = stats)
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(Modifier.height(spacing.xl))
            }
        }

        GsBottomSheet(
            show = showManageSheet,
            title = "记录管理",
            onDismissRequest = { showManageSheet = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                GsTextButton(
                    text = "导出 UIGF v4 JSON",
                    onClick = {
                        showManageSheet = false
                        onAction(GachaAction.RequestExport)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                GsTextButton(
                    text = "清空当前 UID 记录",
                    onClick = {
                        showManageSheet = false
                        state.selectedUid?.let { uid ->
                            onAction(GachaAction.RequestClear(uid))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(spacing.xs))
            }
        }

        GachaHistorySheet(state, onAction)
        GachaReportSheet(state, onAction)
        ImportSheet(
            state = state,
            onAction = onAction,
        )

        val pendingClearUid = state.pendingClearUid
        GsDialog(
            show = pendingClearUid != null,
            title = "清空抽卡记录",
            summary = pendingClearUid
                ?.let { "确认清空 UID $it 的全部抽卡记录？此操作不可撤销。" }
                .orEmpty(),
            onDismissRequest = { onAction(GachaAction.DismissClear) },
            confirmText = "清空",
            confirmDanger = true,
            onConfirm = {
                if (pendingClearUid != null) {
                    onAction(GachaAction.ConfirmClear(pendingClearUid))
                }
            },
            dismissText = "取消",
        )
    }
}

@Composable
private fun MessageCard(
    message: String,
    onDismiss: () -> Unit,
) {
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(GsTheme.spacing.sm),
        ) {
            GsText(
                text = message,
                modifier = Modifier.weight(1f),
                style = GsTheme.textStyles.body2,
                color = GsTheme.colorScheme.onSurface,
            )
            GsTextButton(
                text = "知道了",
                onClick = onDismiss,
                primary = true,
            )
        }
    }
}

@Composable
private fun OverviewMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        GsText(
            text = value,
            style = GsTheme.typography.numberTitle,
            color = GsTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Spacer(Modifier.height(GsTheme.spacing.xxs))
        GsText(
            text = label,
            style = GsTheme.textStyles.footnote2,
            color = GsTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PoolStatsCard(stats: GachaPoolStats) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    val progress = pityProgress(stats.currentFiveStarPity, stats.pool.hardPity)
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            GsText(
                text = stats.pool.displayName,
                modifier = Modifier.weight(1f),
                style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                color = colorScheme.onSurface,
                maxLines = 1,
            )
            GsText(
                text = "共 ${stats.totalPulls} 抽 · ${stats.fiveStarCount} 金",
                style = GsTheme.typography.numberCaption,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = formatPityProgress(stats.currentFiveStarPity, stats.pool.hardPity),
                modifier = Modifier.weight(1f),
                style = GsTheme.typography.numberBody,
                color = colorScheme.onSurface,
                maxLines = 1,
            )
            GsText(
                text = "${(progress * 100f).toInt()}%",
                style = GsTheme.typography.numberCaption,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(spacing.xs))
        GsLinearProgressIndicator(
            progress = progress,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            PoolStatLine(
                label = "平均出金",
                value = "${formatAverageFiveStarPity(stats.averageFiveStarPity)} 抽",
            )
            if (stats.pool == GachaPoolType.CHARACTER_EVENT && stats.fiftyFiftyWinRate != null) {
                PoolStatLine(
                    label = "小保底不歪率",
                    value = formatWinRate(stats.fiftyFiftyWinRate),
                )
            }
        }
        if (stats.fiveStarHistory.isNotEmpty()) {
            var expandedHistory by remember(stats.pool) { mutableStateOf(false) }
            val visibleHistory = if (expandedHistory || stats.fiveStarHistory.size <= 8) {
                stats.fiveStarHistory
            } else {
                stats.fiveStarHistory.take(8)
            }
            Spacer(Modifier.height(spacing.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsText(
                    text = "5★ 出货历史 (${stats.fiveStarHistory.size})",
                    style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                    color = colorScheme.onSurfaceVariantSummary,
                )
                if (stats.fiveStarHistory.size > 8) {
                    GsTextButton(
                        text = if (expandedHistory) "收起" else "展开全部",
                        onClick = { expandedHistory = !expandedHistory },
                        transparent = true,
                    )
                }
            }
            Spacer(Modifier.height(spacing.xs))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                visibleHistory.forEach { pull ->
                    FiveStarHistoryChip(pull = pull)
                }
            }
        }
    }
}

@Composable
private fun PoolStatLine(
    label: String,
    value: String,
) {
    Column {
        GsText(
            text = label,
            style = GsTheme.textStyles.footnote2,
            color = GsTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
        GsText(
            text = value,
            style = GsTheme.typography.numberBody,
            color = GsTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun FiveStarHistoryChip(pull: FiveStarPullSummary) {
    val colorScheme = GsTheme.colorScheme
    Row(
        modifier = Modifier
            .gsBackground(
                color = colorScheme.surfaceContainerHigh,
                cornerRadius = GsTheme.shapes.chip,
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        GsText(
            text = "${pull.record.name} · ${pull.pityUsed}",
            style = GsTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceContainer,
            maxLines = 1,
        )
        if (pull.isStandardLoss) {
            Box(
                modifier = Modifier
                    .gsBackground(
                        color = colorScheme.errorContainer,
                        cornerRadius = GsTheme.shapes.tag,
                    )
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                GsText(
                    text = "歪",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onErrorContainer,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun ImportSheet(
    state: GachaUiState,
    onAction: (GachaAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    GsBottomSheet(
        scrollableContent = false,
        show = state.showImportSheet,
        title = "导入抽卡记录",
        onDismissRequest = { onAction(GachaAction.DismissImportSheet) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .couiVerticalScroll(rememberScrollState()),
        ) {
            GsText(
                text = "支持两种方式：选择 UIGF v4/v3/v2 JSON 文件，或直接粘贴国服抽卡链接（含 authkey=）一键拉取 / 粘贴 UIGF JSON 文本。",
                style = GsTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(spacing.md))
            GsTextButton(
                text = "选择本地 JSON 文件",
                onClick = { onAction(GachaAction.RequestImportFile) },
                enabled = !state.isImporting,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(spacing.md))
            GsTextField(
                value = state.importText,
                sensitive = true,
                onValueChange = { onAction(GachaAction.UpdateImportText(it)) },
                modifier = Modifier.fillMaxWidth(),
                label = "粘贴国服抽卡链接 (https://...authkey=...) 或 UIGF JSON",
                useLabelAsPlaceholder = true,
                singleLine = false,
                minLines = 4,
                maxLines = 8,
            )
            if (state.importError != null) {
                Spacer(Modifier.height(spacing.sm))
                GsText(
                    text = state.importError,
                    style = GsTheme.textStyles.body2,
                    color = colorScheme.error,
                )
            }
            if (state.isImporting) {
                Spacer(Modifier.height(spacing.sm))
                GsText(
                    text = state.importProgress ?: "正在导入并解析抽卡记录…",
                    style = GsTheme.textStyles.footnote1,
                    color = colorScheme.primary,
                )
            }
            Spacer(Modifier.height(spacing.md))
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsTextButton(
                    text = "取消",
                    onClick = { onAction(GachaAction.DismissImportSheet) },
                    modifier = Modifier.weight(1f),
                )
                GsTextButton(
                    text = if (state.isImporting) "导入中…" else "导入粘贴文本",
                    onClick = { onAction(GachaAction.ImportPastedText) },
                    modifier = Modifier.weight(1f),
                    primary = true,
                )
            }
            Spacer(Modifier.height(spacing.md))
        }
    }
}

private fun previewFiveStar(
    uid: String,
    id: String,
    gachaType: String,
    name: String,
    pity: Int,
    isStandardLoss: Boolean = false,
): FiveStarPullSummary = FiveStarPullSummary(
    record = GachaRecord(
        id = id,
        uid = uid,
        gachaType = gachaType,
        uigfGachaType = gachaType,
        name = name,
        itemType = if (gachaType == "302") "武器" else "角色",
        rankType = 5,
        time = "2026-12-01 12:00:00",
    ),
    pityUsed = pity,
    isStandardLoss = isStandardLoss,
)

private val previewGachaSummary = GachaAccountSummary(
    uid = "100000001",
    totalPulls = 218,
    totalFiveStars = 4,
    pools = listOf(
        GachaPoolStats(
            pool = GachaPoolType.CHARACTER_EVENT,
            totalPulls = 130,
            currentFiveStarPity = 42,
            currentFourStarPity = 3,
            fiveStarCount = 3,
            fourStarCount = 18,
            averageFiveStarPity = 58.7,
            fiftyFiftyWinRate = 2.0 / 3.0,
            fiveStarHistory = listOf(
                previewFiveStar("100000001", "1", "301", "芙宁娜", 74),
                previewFiveStar("100000001", "2", "301", "迪卢克", 79, isStandardLoss = true),
                previewFiveStar("100000001", "3", "301", "芙宁娜", 23),
            ),
        ),
        GachaPoolStats(
            pool = GachaPoolType.WEAPON_EVENT,
            totalPulls = 88,
            currentFiveStarPity = 12,
            currentFourStarPity = 5,
            fiveStarCount = 1,
            fourStarCount = 9,
            averageFiveStarPity = 76.0,
            fiftyFiftyWinRate = null,
            fiveStarHistory = listOf(
                previewFiveStar("100000001", "4", "302", "静水流涌之辉", 76),
            ),
        ),
    ),
)

@Preview(name = "Gacha Empty Light", showBackground = true)
@Composable
private fun GachaEmptyLightPreview() {
    GsPreviewSurface(dark = false) {
        GachaScreen(
            state = GachaUiState(),
            onAction = {},
        )
    }
}

@Preview(name = "Gacha Stats Light", showBackground = true)
@Composable
private fun GachaStatsLightPreview() {
    GsPreviewSurface(dark = false) {
        GachaScreen(
            state = GachaUiState(
                uids = listOf("100000001", "100000002"),
                selectedUid = "100000001",
                summary = previewGachaSummary,
                message = "成功导入 218 条抽卡记录",
            ),
            onAction = {},
        )
    }
}

@Preview(name = "Gacha Stats Dark", showBackground = true)
@Composable
private fun GachaStatsDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        GachaScreen(
            state = GachaUiState(
                uids = listOf("100000001", "100000002"),
                selectedUid = "100000001",
                summary = previewGachaSummary,
            ),
            onAction = {},
        )
    }
}

@Preview(name = "Gacha Import Sheet Dark", showBackground = true)
@Composable
private fun GachaImportSheetDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        GachaScreen(
            state = GachaUiState(
                uids = listOf("100000001"),
                selectedUid = "100000001",
                summary = previewGachaSummary,
                showImportSheet = true,
                importText = "{\"info\":{\"version\":\"v4.0\"}}",
                importError = "导入失败：JSON 格式无效",
            ),
            onAction = {},
        )
    }
}

@Composable
private fun GachaSyncCard(state: GachaUiState, onAction: (GachaAction) -> Unit) {
    val target = state.syncRole
    val spacing = GsTheme.spacing
    GsCard {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            GsText(
                text = "米游社抽卡同步",
                style = GsTheme.emphasized(GsTheme.textStyles.subtitle, FontWeight.SemiBold),
            )
            if (target != null) {
                if (state.roles.size > 1) {
                    GsChipTabs(
                        labels = state.roles.map { it.role.gameUid },
                        selectedIndex = state.roles.indexOf(target),
                        onSelect = { onAction(GachaAction.SelectRole(state.roles[it])) },
                    )
                }
                GsText(
                    text = "${target.role.nickname} · ${target.role.serverName} · UID ${target.role.gameUid}",
                    style = GsTheme.textStyles.body2,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    GsTextButton(
                        text = "一键同步",
                        onClick = { onAction(GachaAction.Sync) },
                        primary = true,
                        enabled = !state.isImporting,
                        modifier = Modifier.weight(1f),
                    )
                    GsTextButton(
                        text = "复制抽卡链接",
                        onClick = { onAction(GachaAction.CopyLink) },
                        enabled = !state.isImporting,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            GsText(
                text = state.importProgress ?: if (target == null) {
                    "扫码、短信或密码登录国服账号，即可选择角色并同步祈愿记录。"
                } else {
                    "抽卡链接含临时授权，请勿分享。授权失效时请重新登录。"
                },
                style = GsTheme.textStyles.footnote1,
                color = GsTheme.colorScheme.onSurfaceVariantSummary,
            )
            GsTextButton(
                text = if (target == null) "账号登录获取抽卡链接" else "重新登录或添加账号",
                onClick = { onAction(GachaAction.OpenLogin) },
                primary = target == null,
                transparent = target != null,
                enabled = !state.isImporting,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
