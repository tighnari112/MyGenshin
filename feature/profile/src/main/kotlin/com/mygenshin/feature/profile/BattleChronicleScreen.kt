package com.mygenshin.feature.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.AbyssFloorSummary
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.BattleChronicle
import com.mygenshin.core.model.GenshinGameRole
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.SpiralAbyssRecord
import com.mygenshin.core.model.WorldExplorationSummary
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsGeetestVerifySheet
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsSectionHeader
import com.mygenshin.core.ui.GsSegmentedTabs
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

@Composable
fun BattleChronicleRoute(
    accountRepository: AccountRepository,
    playerDataRepository: PlayerDataRepository,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
) {
    val viewModel: BattleChronicleViewModel = viewModel(
        factory = BattleChronicleViewModel.factory(accountRepository, playerDataRepository),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showVerifySheet by remember { mutableStateOf(false) }

    BattleChronicleScreen(
        state = state,
        onAction = { action ->
            when (action) {
                BattleChronicleAction.Back -> onBack()
                BattleChronicleAction.Login -> onOpenLogin()
                else -> viewModel.onAction(action)
            }
        },
        onStartVerification = { showVerifySheet = true },
    )

    GsGeetestVerifySheet(
        show = showVerifySheet,
        onDismiss = { showVerifySheet = false },
        onCreateChallenge = { playerDataRepository.createVerification() },
        onSubmitValidation = { validation, useBbs ->
            playerDataRepository.verifyVerification(validation, useBbs)
        },
        onVerified = { viewModel.onAction(BattleChronicleAction.Refresh) },
    )
}

@Composable
fun BattleChronicleScreen(
    state: BattleChronicleUiState,
    onAction: (BattleChronicleAction) -> Unit,
    onStartVerification: () -> Unit = {},
) {
    val spacing = GsTheme.spacing
    val activeAccount = state.activeAccount
    Scaffold(containerColor = MiuixTheme.colorScheme.surface) { innerPadding ->
        GsPage(
            title = "战绩中心",
            actions = {
                if (activeAccount != null) {
                    GsActionIcon(
                        symbol = GsIcons.Refresh,
                        contentDescription = "刷新战绩",
                        onClick = { onAction(BattleChronicleAction.Refresh) },
                    )
                }
            },
            contentPadding = innerPadding,
        ) {
            if (activeAccount == null) {
                item(key = "chronicle_empty") {
                    GsCard {
                        GsEmptyState(
                            title = "尚未登录米游社",
                            description = "登录后查看深境螺旋、幻想真境剧诗与大世界探索度",
                            icon = GsIcons.Bookmark,
                            actionText = "去登录",
                            onAction = { onAction(BattleChronicleAction.Login) },
                        )
                    }
                }
            } else {
                if (state.verificationRequired) {
                    item(key = "chronicle_verification") {
                        ChronicleNoticeCard(
                            title = "米游社安全验证",
                            message = "米游社要求完成一次极验安全验证后才能刷新战绩。点击下方按钮在应用内手动完成验证，通过后将自动重试。",
                            actionText = "完成安全验证",
                            onAction = onStartVerification,
                        )
                    }
                }
                if (state.errorMessage != null) {
                    item(key = "chronicle_error") {
                        GsCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "战绩数据同步失败",
                                        style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = state.errorMessage,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.error,
                                    )
                                }
                                TextButton(
                                    text = "重试",
                                    onClick = { onAction(BattleChronicleAction.Refresh) },
                                    minHeight = 36.dp,
                                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                )
                            }
                        }
                    }
                }
                val chronicle = state.chronicle
                when {
                    chronicle == null && state.isRefreshing -> {
                        item(key = "chronicle_loading") {
                            GsCard {
                                Text(
                                    text = "正在获取战绩数据…",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                    chronicle == null -> {
                        item(key = "chronicle_no_data") {
                            GsCard {
                                GsEmptyState(
                                    title = "暂无战绩数据",
                                    description = "点击刷新获取深境螺旋、幻想真境剧诗与大世界探索度",
                                    icon = GsIcons.Refresh,
                                    actionText = "刷新战绩",
                                    onAction = { onAction(BattleChronicleAction.Refresh) },
                                )
                            }
                        }
                    }
                    else -> {
                        item(key = "overview_header") {
                            GsSectionHeader(title = "旅行者概览")
                        }
                        item(key = "overview_card") {
                            ChronicleOverviewCard(chronicle = chronicle)
                        }
                        item(key = "role_combat_header") {
                            GsSectionHeader(title = "幻想真境剧诗")
                        }
                        item(key = "role_combat_card") {
                            GsCard {
                                Text(
                                    text = "幻想真境剧诗",
                                    style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(spacing.xs))
                                Text(
                                    text = chronicle.roleCombatSummary.ifBlank {
                                        "尚未挑战或暂未获取到幻想真境剧诗数据"
                                    },
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                        item(key = "abyss_header") {
                            GsSectionHeader(title = "深境螺旋")
                        }
                        item(key = "abyss_card") {
                            SpiralAbyssCard(
                                chronicle = chronicle,
                                selectedTab = state.selectedAbyssTab,
                                onAction = onAction,
                            )
                        }
                        item(key = "exploration_header") {
                            GsSectionHeader(title = "大世界探索度")
                        }
                        if (chronicle.worldExplorations.isEmpty()) {
                            item(key = "exploration_empty") {
                                GsCard {
                                    Text(
                                        text = "暂无大世界探索度数据",
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        } else {
                            items(
                                items = chronicle.worldExplorations,
                                key = { "exploration_${it.id}_${it.name}" },
                            ) { region ->
                                WorldExplorationCard(region = region)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChronicleNoticeCard(
    title: String,
    message: String,
    actionText: String,
    onAction: () -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = MiuixTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pageHorizontal)
            .padding(bottom = spacing.cardGap)
            .squircleBackground(colorScheme.errorContainer, GsTheme.shapes.card)
            .padding(spacing.cardInner),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                color = colorScheme.onErrorContainer,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = message,
                style = MiuixTheme.textStyles.footnote1,
                color = colorScheme.onErrorContainer,
            )
        }
        TextButton(
            text = actionText,
            onClick = onAction,
            minHeight = 36.dp,
            insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            colors = ButtonDefaults.textButtonColorsPrimary(),
        )
    }
}

@Composable
private fun ChronicleOverviewCard(chronicle: BattleChronicle) {
    val spacing = GsTheme.spacing
    val abyssProgress = chronicle.spiralAbyssLabel.ifBlank {
        chronicle.currentAbyss?.let { "${it.maxFloor} · ${it.totalStar}★" } ?: "—"
    }
    GsCard {
        Row(modifier = Modifier.fillMaxWidth()) {
            OverviewMetric(
                label = "活跃天数",
                value = chronicle.activeDayNumber.toString(),
                modifier = Modifier.weight(1f),
            )
            OverviewMetric(
                label = "成就达成",
                value = chronicle.achievementNumber.toString(),
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(spacing.md))
        Row(modifier = Modifier.fillMaxWidth()) {
            OverviewMetric(
                label = "拥有角色",
                value = chronicle.avatarNumber.toString(),
                modifier = Modifier.weight(1f),
            )
            OverviewMetric(
                label = "深境螺旋",
                value = abyssProgress,
                modifier = Modifier.weight(1f),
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
    val spacing = GsTheme.spacing
    Column(modifier = modifier) {
        Text(
            text = value,
            style = GsTheme.typography.numberTitle,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(spacing.xxs))
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
    }
}

@Composable
private fun SpiralAbyssCard(
    chronicle: BattleChronicle,
    selectedTab: Int,
    onAction: (BattleChronicleAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = MiuixTheme.colorScheme
    GsCard {
        GsSegmentedTabs(
            tabs = listOf("本期深渊", "上期深渊"),
            selectedIndex = selectedTab.coerceIn(0, 1),
            onSelect = { index ->
                onAction(BattleChronicleAction.SelectAbyssTab(index))
            },
        )
        Spacer(Modifier.height(spacing.md))
        val record = if (selectedTab == 0) chronicle.currentAbyss else chronicle.previousAbyss
        if (record == null) {
            Text(
                text = if (selectedTab == 0) "本期暂无深境螺旋挑战记录" else "上期暂无深境螺旋挑战记录",
                style = MiuixTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${record.totalStar}",
                        style = GsTheme.typography.numberDisplay,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = "总星数",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        text = record.maxFloor.ifBlank { "—" },
                        style = GsTheme.typography.numberTitle,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = "最高层数",
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            Spacer(Modifier.height(spacing.sm))
            Text(
                text = "战斗场次 ${record.totalBattleTimes} · 胜场 ${record.totalWinTimes}",
                style = GsTheme.typography.numberCaption,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(spacing.md))
            (9..12).forEach { floorIndex ->
                val floor = record.floors.firstOrNull { it.index == floorIndex }
                AbyssFloorRow(floorIndex = floorIndex, floor = floor)
            }
        }
    }
}

@Composable
private fun AbyssFloorRow(
    floorIndex: Int,
    floor: AbyssFloorSummary?,
) {
    val spacing = GsTheme.spacing
    val colorScheme = MiuixTheme.colorScheme
    val unlocked = floor?.isUnlock == true
    val maxStar = floor?.maxStar?.takeIf { it > 0 } ?: 9
    val star = floor?.star ?: 0
    val progress = if (unlocked && maxStar > 0) {
        (star.toFloat() / maxStar.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "第 $floorIndex 层",
                style = MiuixTheme.textStyles.body1,
                color = colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = when {
                    floor == null -> "未挑战"
                    !unlocked -> "未解锁"
                    else -> "$star / $maxStar ★"
                },
                style = GsTheme.typography.numberCaption,
                color = colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(Modifier.height(spacing.xs))
        LinearProgressIndicator(
            progress = progress,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun WorldExplorationCard(region: WorldExplorationSummary) {
    val spacing = GsTheme.spacing
    val colorScheme = MiuixTheme.colorScheme
    val progress = (region.explorationPercentage / 1000f).coerceIn(0f, 1f)
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = region.name,
                    style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(spacing.xxs))
                Text(
                    text = "声望 / 供奉等级 ${region.level}",
                    style = GsTheme.typography.numberCaption,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.padding(horizontal = 4.dp))
            Text(
                text = formatExplorationPercentage(region.explorationPercentage),
                style = GsTheme.typography.numberBody,
                color = colorScheme.onSurface,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(spacing.sm))
        LinearProgressIndicator(
            progress = progress,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun formatExplorationPercentage(raw: Int): String =
    String.format(Locale.US, "%.1f%%", raw / 10.0)

private val previewAccount = MiyousheAccount(
    id = "10001",
    nickname = "旅行者",
    activeGameUid = "100000001",
    activeServer = "cn_gf01",
    activeServerName = "天空岛",
    activeRoleNickname = "旅行者",
    activeRoleLevel = 60,
    roles = listOf(
        GenshinGameRole(
            gameUid = "100000001",
            server = "cn_gf01",
            serverName = "天空岛",
            nickname = "旅行者",
            level = 60,
            isChosen = true,
        ),
    ),
    isSelected = true,
)

private val previewAbyss = SpiralAbyssRecord(
    scheduleId = 1,
    scheduleType = 1,
    startTime = 1_766_000_000L,
    endTime = 1_767_000_000L,
    totalBattleTimes = 12,
    totalWinTimes = 12,
    maxFloor = "第12层 9/9",
    totalStar = 36,
    floors = (9..12).map { index ->
        AbyssFloorSummary(
            index = index,
            star = 9,
            maxStar = 9,
            isUnlock = true,
        )
    },
)

private val previewChronicle = BattleChronicle(
    gameUid = "100000001",
    activeDayNumber = 365,
    achievementNumber = 842,
    avatarNumber = 68,
    wayPointNumber = 120,
    domainNumber = 45,
    spiralAbyssLabel = "第12层 36★",
    roleCombatSummary = "第 10 幕 · 圣牌挑战 8/8",
    worldExplorations = listOf(
        WorldExplorationSummary(
            id = 1,
            name = "蒙德",
            explorationPercentage = 1000,
            level = 8,
            icon = "",
        ),
        WorldExplorationSummary(
            id = 2,
            name = "璃月",
            explorationPercentage = 876,
            level = 10,
            icon = "",
        ),
        WorldExplorationSummary(
            id = 3,
            name = "枫丹",
            explorationPercentage = 423,
            level = 6,
            icon = "",
        ),
    ),
    currentAbyss = previewAbyss,
    previousAbyss = previewAbyss.copy(
        scheduleType = 2,
        totalStar = 33,
        floors = (9..12).map { index ->
            AbyssFloorSummary(
                index = index,
                star = if (index == 12) 6 else 9,
                maxStar = 9,
                isUnlock = true,
            )
        },
    ),
)

@Preview(name = "Battle Chronicle Light", showBackground = true)
@Composable
private fun BattleChronicleLightPreview() {
    GsPreviewSurface(dark = false) {
        BattleChronicleScreen(
            state = BattleChronicleUiState(
                activeAccount = previewAccount,
                chronicle = previewChronicle,
            ),
            onAction = {},
        )
    }
}

@Preview(name = "Battle Chronicle Dark", showBackground = true)
@Composable
private fun BattleChronicleDarkPreview() {
    GsPreviewSurface(dark = true) {
        BattleChronicleScreen(
            state = BattleChronicleUiState(
                activeAccount = previewAccount,
                chronicle = previewChronicle,
                selectedAbyssTab = 1,
            ),
            onAction = {},
        )
    }
}

@Preview(name = "Battle Chronicle Verification", showBackground = true)
@Composable
private fun BattleChronicleVerificationPreview() {
    GsPreviewSurface(dark = false) {
        BattleChronicleScreen(
            state = BattleChronicleUiState(
                activeAccount = previewAccount,
                chronicle = previewChronicle,
                verificationRequired = true,
            ),
            onAction = {},
        )
    }
}

@Preview(name = "Battle Chronicle Empty", showBackground = true)
@Composable
private fun BattleChronicleEmptyPreview() {
    GsPreviewSurface(dark = false) {
        BattleChronicleScreen(
            state = BattleChronicleUiState(),
            onAction = {},
        )
    }
}
