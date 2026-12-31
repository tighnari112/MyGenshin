package com.mygenshin.feature.profile

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.layout.Scaffold
import com.itos.coui.scroll.couiVerticalScroll
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.GenshinGameRole
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.TravelerDiaryDetailType
import com.mygenshin.core.model.TravelerDiaryRecord
import com.mygenshin.core.model.TravelerDiarySource
import com.mygenshin.core.model.TravelerDiarySummary
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsChipTabs
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsInfiniteProgressIndicator
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSectionHeader
import com.mygenshin.core.ui.GsSegmentedTabs
import com.mygenshin.core.ui.GsSwitchPreference
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.TravelerDiaryCardExporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun TravelerDiaryRoute(
    accountRepository: AccountRepository,
    playerDataRepository: PlayerDataRepository,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val viewModel: TravelerDiaryViewModel = viewModel(
        factory = TravelerDiaryViewModel.factory(accountRepository, playerDataRepository),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    TravelerDiaryScreen(
        state = state,
        onAction = { action ->
            when (action) {
                TravelerDiaryAction.Back -> onBack()
                TravelerDiaryAction.Login -> onOpenLogin()
                else -> viewModel.onAction(action)
            }
        },
    )
}

@Composable
fun TravelerDiaryScreen(
    state: TravelerDiaryUiState,
    onAction: (TravelerDiaryAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    val summary = state.summary

    Scaffold(containerColor = colorScheme.surface) { innerPadding ->
        GsPage(
            title = "旅行者札记",
            actions = {
                if (summary != null) {
                    GsActionIcon(
                        symbol = GsIcons.Share,
                        contentDescription = "生成札记月报图",
                        onClick = { onAction(TravelerDiaryAction.OpenReportSheet) },
                    )
                }
                if (state.activeAccount != null) {
                    GsActionIcon(
                        symbol = GsIcons.Refresh,
                        contentDescription = "刷新札记",
                        onClick = { onAction(TravelerDiaryAction.Refresh) },
                    )
                }
            },
            contentPadding = innerPadding,
        ) {
            if (state.activeAccount == null) {
                item(key = "diary_not_logged_in") {
                    GsCard {
                        GsEmptyState(
                            title = "未登录米游社账号",
                            description = "登录后可查看最近 3 个月的原石与摩拉来源占比及收支明细。",
                            icon = GsIcons.TabProfile,
                            actionText = "前往登录",
                            onAction = { onAction(TravelerDiaryAction.Login) },
                        )
                    }
                }
                return@GsPage
            }

            if (summary != null && summary.optionalMonths.size > 1) {
                item(key = "diary_months") {
                    val months = summary.optionalMonths
                    val selectedIdx = months.indexOf(state.selectedMonth).let { if (it >= 0) it else months.lastIndex }
                    GsChipTabs(
                        labels = months.map { "${it} 月" },
                        selectedIndex = selectedIdx,
                        onSelect = { idx ->
                            months.getOrNull(idx)?.let { onAction(TravelerDiaryAction.SelectMonth(it)) }
                        },
                    )
                }
            }

            if (state.errorMessage != null) {
                item(key = "diary_error") {
                    GsCard {
                        GsText(
                            text = state.errorMessage,
                            style = GsTheme.textStyles.body2,
                            color = colorScheme.error,
                        )
                        Spacer(Modifier.height(spacing.sm))
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                            if (state.needsRelogin) {
                                GsTextButton(
                                    text = "重新登录米游社",
                                    onClick = { onAction(TravelerDiaryAction.Login) },
                                    primary = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            GsTextButton(
                                text = "重试",
                                onClick = { onAction(TravelerDiaryAction.Refresh) },
                                primary = !state.needsRelogin,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (state.isLoadingSummary && summary == null) {
                item(key = "diary_loading") {
                    GsCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GsInfiniteProgressIndicator()
                            GsText(
                                text = "正在获取旅行者札记…",
                                style = GsTheme.textStyles.body2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }

            if (summary != null) {
                item(key = "diary_hero") {
                    TravelerDiaryHeroCard(summary)
                }

                item(key = "diary_donut") {
                    TravelerDiaryDonutChartCard(summary)
                }

                item(key = "diary_daily_compare") {
                    TravelerDiaryDailyCompareCard(summary)
                }

                item(key = "diary_month_compare") {
                    TravelerDiaryMonthCompareCard(summary)
                }

                item(key = "diary_detail_header") {
                    GsSectionHeader(title = "${summary.dataMonth} 月收支明细")
                }

                item(key = "diary_detail_tabs") {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = spacing.pageHorizontal)
                            .padding(bottom = spacing.sm),
                    ) {
                        GsSegmentedTabs(
                            tabs = TravelerDiaryDetailType.entries.map { it.label },
                            selectedIndex = state.detailType.ordinal,
                            onSelect = { idx ->
                                TravelerDiaryDetailType.entries.getOrNull(idx)?.let {
                                    onAction(TravelerDiaryAction.SelectDetailType(it))
                                }
                            },
                        )
                    }
                }

                if (state.detailError != null) {
                    item(key = "diary_detail_error") {
                        GsCard {
                            GsText(
                                text = state.detailError,
                                style = GsTheme.textStyles.body2,
                                color = colorScheme.error,
                            )
                        }
                    }
                }

                if (state.detailRecords.isEmpty() && state.isLoadingDetail) {
                    item(key = "diary_detail_loading") {
                        GsCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                GsInfiniteProgressIndicator()
                            }
                        }
                    }
                } else if (state.detailRecords.isEmpty()) {
                    item(key = "diary_detail_empty") {
                        GsCard {
                            GsText(
                                text = "暂无${state.detailType.label}记录",
                                style = GsTheme.textStyles.body2,
                                color = colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = state.detailRecords,
                        key = { idx, item -> "ledger_${state.detailType.apiType}_${idx}_${item.time}_${item.actionId}" },
                    ) { idx, record ->
                        DiaryRecordRowCard(
                            record = record,
                            type = state.detailType,
                            showTopDivider = idx > 0,
                        )
                    }
                    if (state.hasMoreDetail) {
                        item(key = "diary_load_more") {
                            GsCard {
                                GsTextButton(
                                    text = if (state.isLoadingDetail) "加载中…" else "加载更多明细",
                                    onClick = { onAction(TravelerDiaryAction.LoadMoreDetail) },
                                    enabled = !state.isLoadingDetail,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }

            item(key = "diary_bottom_spacer") {
                Spacer(Modifier.height(spacing.xl))
            }
        }

        TravelerDiaryReportSheet(
            show = state.showReportSheet && summary != null,
            summary = summary,
            onDismiss = { onAction(TravelerDiaryAction.DismissReportSheet) },
        )
    }
}

@Composable
private fun DiaryRecordRowCard(
    record: TravelerDiaryRecord,
    type: TravelerDiaryDetailType,
    showTopDivider: Boolean,
) {
    val colorScheme = GsTheme.colorScheme
    val colors = GsTheme.colors
    val spacing = GsTheme.spacing
    val positive = record.amount >= 0
    val amountAccent = when {
        !positive -> colorScheme.error
        type == TravelerDiaryDetailType.PRIMOGEMS -> colors.geo.primary
        else -> colors.anemo.primary
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pageHorizontal),
    ) {
        if (showTopDivider) {
            CouiDivider()
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 11.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                GsText(
                    text = record.actionName,
                    style = GsTheme.emphasized(GsTheme.textStyles.body2, FontWeight.Medium),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GsText(
                    text = record.time.ifBlank { "时间未知" },
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .gsBackground(amountAccent.copy(alpha = 0.12f), GsTheme.shapes.tag)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                GsText(
                    text = (if (positive) "+" else "") + formatDiaryInt(record.amount),
                    style = GsTheme.typography.numberBody,
                    color = amountAccent,
                )
            }
        }
    }
}

@Composable
private fun TravelerDiaryReportSheet(
    show: Boolean,
    summary: TravelerDiarySummary?,
    onDismiss: () -> Unit,
) {
    val appDark = GsTheme.isDark
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var darkStyle by remember(appDark) { mutableStateOf(appDark) }
    var hideUid by remember { mutableStateOf(true) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(show, summary, darkStyle, hideUid) {
        if (!show || summary == null) {
            preview = null
            return@LaunchedEffect
        }
        feedback = null
        try {
            preview = TravelerDiaryCardExporter.render(
                summary = summary,
                darkTheme = darkStyle,
                hideUid = hideUid,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            feedback = "月报图生成失败，请重试"
        }
    }

    GsBottomSheet(
        show = show,
        title = "导出札记月报图",
        onDismissRequest = onDismiss,
        scrollableContent = false,
    ) {
        val bitmap = preview
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 600.dp),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .couiVerticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                GsSegmentedTabs(
                    tabs = listOf("星空典藏暗色", "凝光珍珠浅色"),
                    selectedIndex = if (darkStyle) 0 else 1,
                    onSelect = { darkStyle = it == 0 },
                )
                GsSwitchPreference(
                    checked = hideUid,
                    onCheckedChange = { hideUid = it },
                    title = "隐藏 UID 与昵称",
                    summary = "分享图片时隐藏账号隐私信息",
                )
                if (bitmap != null) {
                    Image(
                        bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                        contentDescription = "旅行者札记月报预览",
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(bitmap.width.toFloat() / bitmap.height)
                            .gsClip(GsTheme.shapes.cardInner),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        GsInfiniteProgressIndicator()
                    }
                }
            }
            if (feedback != null) {
                val msg = feedback.orEmpty()
                GsText(
                    text = msg,
                    style = GsTheme.textStyles.footnote1,
                    color = if (msg.contains("失败")) colorScheme.error else colorScheme.primary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                GsTextButton(
                    text = if (busy) "处理中…" else "保存到相册",
                    enabled = bitmap != null && !busy && summary != null,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val bmp = bitmap ?: return@GsTextButton
                        val month = summary?.dataMonth ?: 0
                        busy = true
                        scope.launch {
                            val res = TravelerDiaryCardExporter.saveToGallery(context, bmp, month)
                            feedback = res.fold(
                                onSuccess = { "已保存至相册 Pictures/MyGenshin" },
                                onFailure = { "保存失败：${it.message ?: "请检查存储空间"}" },
                            )
                            busy = false
                        }
                    },
                )
                GsTextButton(
                    text = "分享图片",
                    enabled = bitmap != null && !busy && summary != null,
                    primary = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val bmp = bitmap ?: return@GsTextButton
                        val month = summary?.dataMonth ?: 0
                        busy = true
                        scope.launch {
                            val res = TravelerDiaryCardExporter.createShareIntent(context, bmp, month)
                            feedback = res.fold(
                                onSuccess = { intent ->
                                    runCatching {
                                        context.startActivity(Intent.createChooser(intent, "分享旅行者札记月报"))
                                        "已调起系统分享"
                                    }.getOrElse { err ->
                                        "分享失败：${err.message ?: "无法打开分享面板"}"
                                    }
                                },
                                onFailure = { err ->
                                    "分享失败：${err.message ?: "生成分享文件失败"}"
                                },
                            )
                            busy = false
                        }
                    },
                )
            }
        }
    }
}

private val previewDiarySummary = TravelerDiarySummary(
    uid = "100000001",
    region = "cn_gf01",
    nickname = "旅行者",
    date = "2026-12-27",
    month = 12,
    dataMonth = 12,
    dataLastMonth = 11,
    optionalMonths = listOf(10, 11, 12),
    todayPrimogems = 120,
    todayMora = 85000,
    yesterdayPrimogems = 60,
    yesterdayMora = 112000,
    monthPrimogems = 8420,
    monthMora = 6250000,
    lastMonthPrimogems = 7150,
    lastMonthMora = 5800000,
    primogemsRate = 17,
    moraRate = 7,
    sources = listOf(
        TravelerDiarySource(3, "活动奖励", 2840, 34),
        TravelerDiarySource(1, "每日活跃", 1800, 21),
        TravelerDiarySource(4, "冒险奖励", 1460, 17),
        TravelerDiarySource(5, "任务奖励", 920, 11),
        TravelerDiarySource(2, "深境螺旋", 800, 10),
        TravelerDiarySource(6, "邮件奖励", 600, 7),
    ),
)

private val previewDiaryAccount = MiyousheAccount(
    id = "1",
    activeGameUid = "100000001",
    activeServer = "cn_gf01",
    activeServerName = "天空岛",
    activeRoleNickname = "旅行者",
    activeRoleLevel = 60,
    roles = listOf(GenshinGameRole("100000001", "cn_gf01", "天空岛", "旅行者", 60, true)),
)

@Preview(name = "Traveler Diary Light", showBackground = true)
@Composable
private fun TravelerDiaryLightPreview() {
    GsPreviewSurface(dark = false) {
        TravelerDiaryScreen(
            state = TravelerDiaryUiState(
                activeAccount = previewDiaryAccount,
                selectedMonth = 12,
                summary = previewDiarySummary,
                detailRecords = listOf(
                    TravelerDiaryRecord(26, "委托奖励", "2026-12-27 10:12:04", 20),
                    TravelerDiaryRecord(27, "每日委托额外奖励", "2026-12-27 10:15:30", 40),
                ),
            ),
            onAction = {},
        )
    }
}

@Preview(name = "Traveler Diary Dark", showBackground = true)
@Composable
private fun TravelerDiaryDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        TravelerDiaryScreen(
            state = TravelerDiaryUiState(
                activeAccount = previewDiaryAccount,
                selectedMonth = 12,
                summary = previewDiarySummary,
            ),
            onAction = {},
        )
    }
}
