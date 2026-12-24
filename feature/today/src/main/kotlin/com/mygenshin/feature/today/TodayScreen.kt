package com.mygenshin.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanRepository
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.DailyDomain
import com.mygenshin.core.model.DailyNote
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.ExpeditionInfo
import com.mygenshin.core.model.GenshinGameRole
import com.mygenshin.core.model.MaterialRequirement
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.PlayerDataRepository
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.ResinEstimator
import com.mygenshin.core.model.WikiMaterial
import com.mygenshin.core.model.WikiRepository
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsAvatar
import com.mygenshin.core.ui.GsAvatarSize
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsEmptyState
import com.mygenshin.core.ui.GsGeetestVerifySheet
import com.mygenshin.core.ui.GsNetworkImage
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsResinRing
import com.mygenshin.core.ui.GsSectionHeader
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.NumberFormat
import java.util.Locale

@Composable
fun TodayRoute(
    wikiRepository: WikiRepository,
    buildPlanRepository: BuildPlanRepository,
    accountRepository: AccountRepository,
    playerDataRepository: PlayerDataRepository,
    contentPadding: PaddingValues,
    onOpenLogin: () -> Unit,
    onOpenAccountManage: () -> Unit,
    onOpenWiki: () -> Unit,
    onOpenBuildPlans: () -> Unit,
    onOpenCharacter: (String) -> Unit,
    onOpenWeapon: (Int) -> Unit,
) {
    val viewModel: TodayViewModel = viewModel(
        factory = TodayViewModel.factory(
            wikiRepository = wikiRepository,
            buildPlanRepository = buildPlanRepository,
            accountRepository = accountRepository,
            playerDataRepository = playerDataRepository,
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showVerifySheet by remember { mutableStateOf(false) }

    TodayScreen(
        state = state,
        onAction = { action ->
            when (action) {
                is TodayAction.OpenCharacter -> onOpenCharacter(action.characterId)
                is TodayAction.OpenWeapon -> onOpenWeapon(action.weaponId)
                TodayAction.OpenWiki -> onOpenWiki()
                TodayAction.OpenBuildPlans -> onOpenBuildPlans()
                TodayAction.Login -> onOpenLogin()
                TodayAction.OpenAccountManage -> onOpenAccountManage()
                else -> viewModel.onAction(action)
            }
        },
        contentPadding = contentPadding,
        onStartVerification = { showVerifySheet = true },
    )

    GsGeetestVerifySheet(
        show = showVerifySheet,
        onDismiss = { showVerifySheet = false },
        onCreateChallenge = { playerDataRepository.createVerification() },
        onSubmitValidation = { validation, useBbs ->
            playerDataRepository.verifyVerification(validation, useBbs)
        },
        onVerified = { viewModel.onAction(TodayAction.RefreshNote) },
    )
}

@Composable
fun TodayScreen(
    state: TodayUiState,
    onAction: (TodayAction) -> Unit,
    contentPadding: PaddingValues,
    onStartVerification: () -> Unit = {},
) {
    val activeAccount = state.activeAccount
    GsPage(
        title = "今日",
        subtitle = activeAccount?.let { "${it.activeRoleNickname} · UID ${it.activeGameUid}" }.orEmpty(),
        actions = {
            GsActionIcon(
                symbol = GsIcons.Refresh,
                contentDescription = "刷新",
                onClick = { onAction(TodayAction.Refresh) },
            )
        },
        contentPadding = contentPadding,
    ) {
        item(key = "resin_header") {
            GsSectionHeader(
                title = "实时便笺",
                actionText = if (activeAccount != null) "账号管理" else null,
                onAction = if (activeAccount != null) {
                    { onAction(TodayAction.OpenAccountManage) }
                } else {
                    null
                },
            )
        }
        if (activeAccount == null) {
            item(key = "resin_card") {
                GsCard {
                    GsEmptyState(
                        title = "尚未绑定米游社账号",
                        description = "登录后查看树脂、委托与派遣",
                        icon = GsIcons.ResinTimer,
                        actionText = "去登录",
                        onAction = { onAction(TodayAction.Login) },
                    )
                }
            }
        } else {
            if (state.noteVerificationRequired) {
                item(key = "resin_verification") {
                    LiveNoteVerificationCard(
                        isRefreshing = state.isRefreshingNote,
                        onStartVerification = onStartVerification,
                        onRetry = { onAction(TodayAction.RefreshNote) },
                    )
                }
            }
            if (state.noteErrorMessage != null) {
                item(key = "resin_error") {
                    GsCard {
                        Text(
                            text = "实时便笺同步失败",
                            style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(GsTheme.spacing.xs))
                        Text(
                            text = state.noteErrorMessage,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.error,
                        )
                        Spacer(Modifier.height(GsTheme.spacing.xs))
                        TextButton(
                            text = "重试",
                            onClick = { onAction(TodayAction.RefreshNote) },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }
            val note = state.dailyNote
            if (note == null) {
                item(key = "resin_loading") {
                    GsCard {
                        Text(
                            text = if (state.isRefreshingNote) {
                                "正在同步实时便笺…"
                            } else {
                                "暂无实时便笺缓存，点击刷新获取最新数据"
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(GsTheme.spacing.xs))
                        TextButton(
                            text = "刷新便笺",
                            onClick = { onAction(TodayAction.RefreshNote) },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            } else {
                item(key = "resin_main") {
                    LiveNoteResinCard(
                        note = note,
                        isRefreshing = state.isRefreshingNote,
                    )
                }
                item(key = "resin_stats") {
                    LiveNoteStatGrid(note = note)
                }
                item(key = "resin_expeditions") {
                    LiveNoteExpeditionCard(note = note)
                }
            }
        }
        item(key = "materials_header") {
            GsSectionHeader(title = "今日可刷材料")
        }
        item(key = "materials_card") {
            TodayMaterialsCard(
                state = state,
                onAction = onAction,
            )
        }
        item(key = "events_header") {
            GsSectionHeader(title = "活动日历")
        }
        item(key = "events_card") {
            GsCard {
                Text(
                    text = "Phase 1 接入",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun LiveNoteVerificationCard(
    isRefreshing: Boolean,
    onStartVerification: () -> Unit,
    onRetry: () -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = MiuixTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pageHorizontal)
            .padding(bottom = spacing.cardGap)
            .squircleBackground(colorScheme.errorContainer, GsTheme.shapes.card)
            .padding(spacing.cardInner),
    ) {
        Text(
            text = "需要完成安全验证",
            style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
            color = colorScheme.onErrorContainer,
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = "米游社要求完成一次极验安全验证后才能刷新实时便笺。点击下方按钮在应用内手动完成验证，通过后将自动刷新。",
            style = MiuixTheme.textStyles.body2,
            color = colorScheme.onErrorContainer,
        )
        Spacer(Modifier.height(spacing.sm))
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                text = "完成安全验证",
                onClick = onStartVerification,
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
            TextButton(
                text = if (isRefreshing) "刷新中…" else "直接重试",
                onClick = onRetry,
                colors = ButtonDefaults.textButtonColors(),
            )
        }
    }
}

@Composable
private fun LiveNoteResinCard(
    note: DailyNote,
    isRefreshing: Boolean,
) {
    val spacing = GsTheme.spacing
    var nowMillis by remember(note) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(note) {
        while (true) {
            delay(1_000L)
            nowMillis = System.currentTimeMillis()
        }
    }
    val live = remember(note, nowMillis) { ResinEstimator.estimate(note, nowMillis) }
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsResinRing(
                current = live.currentResin,
                max = live.maxResin,
                size = 104.dp,
            )
            Spacer(Modifier.width(spacing.lg))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "原粹树脂",
                    style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(spacing.xs))
                if (live.isResinFull) {
                    Text(
                        text = "已回满",
                        style = GsTheme.typography.numberTitle,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                } else {
                    Text(
                        text = ResinEstimator.formatDurationClock(live.remainingResinSeconds),
                        style = GsTheme.typography.numberTitle,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(spacing.xxs))
                Text(
                    text = live.resinRecoverySummary,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(spacing.xxs))
                Text(
                    text = if (isRefreshing) "正在同步…" else live.syncedAgoText,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun LiveNoteStatGrid(note: DailyNote) {
    val spacing = GsTheme.spacing
    var nowMillis by remember(note) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(note) {
        while (true) {
            delay(1_000L)
            nowMillis = System.currentTimeMillis()
        }
    }
    val live = remember(note, nowMillis) { ResinEstimator.estimate(note, nowMillis) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pageHorizontal)
            .padding(bottom = spacing.cardGap),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            LiveNoteStatCard(
                modifier = Modifier.weight(1f),
                title = "每日委托",
                value = "${note.finishedTaskNum}/${note.totalTaskNum}",
                caption = if (note.isExtraTaskRewardReceived) "额外奖励已领取" else "额外奖励未领取",
            )
            LiveNoteStatCard(
                modifier = Modifier.weight(1f),
                title = "洞天宝钱",
                value = "${live.currentHomeCoin}/${live.maxHomeCoin}",
                caption = if (live.currentHomeCoin >= live.maxHomeCoin) "宝钱已满" else "宝钱累计中",
            )
        }
        Spacer(Modifier.height(spacing.sm))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            LiveNoteStatCard(
                modifier = Modifier.weight(1f),
                title = "值得铭记的强敌",
                value = "剩余 ${note.remainResinDiscountNum}/${note.resinDiscountNumLimit}",
                caption = "周本树脂减半次数",
            )
            LiveNoteStatCard(
                modifier = Modifier.weight(1f),
                title = "参量质变仪",
                value = when {
                    !note.transformerObtained -> "未获取"
                    note.transformerReached -> "已就绪"
                    else -> "冷却中"
                },
                caption = when {
                    !note.transformerObtained -> "尚未获得参量质变仪"
                    note.transformerReached -> "可以转化材料了"
                    note.transformerRecoveryText.isNotBlank() -> note.transformerRecoveryText
                    else -> "等待冷却完成"
                },
            )
        }
    }
}

@Composable
private fun LiveNoteStatCard(
    title: String,
    value: String,
    caption: String,
    modifier: Modifier = Modifier,
) {
    val spacing = GsTheme.spacing
    Column(
        modifier = modifier
            .squircleBackground(MiuixTheme.colorScheme.surfaceContainer, GsTheme.shapes.card)
            .padding(spacing.md),
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(spacing.xs))
        Text(
            text = value,
            style = GsTheme.typography.numberTitle,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(spacing.xxs))
        Text(
            text = caption,
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LiveNoteExpeditionCard(note: DailyNote) {
    val spacing = GsTheme.spacing
    var nowMillis by remember(note) { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(note) {
        while (true) {
            delay(1_000L)
            nowMillis = System.currentTimeMillis()
        }
    }
    val elapsedSeconds = ((nowMillis - note.fetchedAtMillis) / 1_000L).coerceAtLeast(0L)
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "探索派遣",
                style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${note.currentExpeditionNum}/${note.maxExpeditionNum}",
                style = GsTheme.typography.numberBody,
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(spacing.sm))
        if (note.expeditions.isEmpty()) {
            Text(
                text = "暂无探索派遣",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        } else {
            note.expeditions.forEach { expedition ->
                LiveNoteExpeditionRow(
                    expedition = expedition,
                    elapsedSeconds = elapsedSeconds,
                )
            }
        }
    }
}

@Composable
private fun LiveNoteExpeditionRow(
    expedition: ExpeditionInfo,
    elapsedSeconds: Long,
) {
    val spacing = GsTheme.spacing
    val remainingSeconds = (expedition.remainedTimeSeconds - elapsedSeconds).coerceAtLeast(0L)
    val isFinished = expedition.status.equals("Finished", ignoreCase = true) || remainingSeconds == 0L
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GsAvatar(
            name = "派",
            rarity = Rarity.THREE,
            size = GsAvatarSize.Small,
            image = {
                GsNetworkImage(
                    icon = expedition.avatarSideIcon,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    fallback = {
                        Text(
                            text = "派",
                            style = MiuixTheme.textStyles.footnote2,
                            color = GsTheme.colors.onRarity,
                            maxLines = 1,
                        )
                    },
                )
            },
        )
        Spacer(Modifier.width(spacing.md))
        Text(
            text = if (isFinished) "已完成" else "剩余 ${ResinEstimator.formatDurationClock(remainingSeconds)}",
            style = GsTheme.typography.numberBody,
            color = if (isFinished) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TodayMaterialsCard(
    state: TodayUiState,
    onAction: (TodayAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    GsCard {
        Text(
            text = "选择星期",
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(spacing.xs))
        DaySwitcherRow(
            selectedDay = state.selectedDay,
            today = state.today,
            onSelectDay = { onAction(TodayAction.SelectDay(it)) },
        )
        Spacer(Modifier.height(spacing.md))

        if (state.isSyncing) {
            Text(
                text = state.syncMessage ?: "正在同步中文图鉴…",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(spacing.sm))
        }

        if (!state.hasDomainData) {
            if (!state.isSyncing) {
                Text(
                    text = "尚未同步图鉴与秘境数据",
                    style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(spacing.xs))
                Text(
                    text = "同步一次中文图鉴数据后，即可按星期查看今日开放的秘境与养成计划待刷材料。",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (state.errorMessage != null) {
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = state.errorMessage,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(spacing.sm))
                TextButton(
                    text = "同步图鉴数据",
                    onClick = { onAction(TodayAction.SyncWiki) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        } else {
        val match = state.match
        if (match.matchedMaterials.isNotEmpty()) {
            Text(
                text = "养成计划待刷材料",
                style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(spacing.xs))
            match.matchedMaterials.forEachIndexed { index, material ->
                if (index > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.xs)
                            .height(1.dp)
                            .background(MiuixTheme.colorScheme.dividerLine),
                    )
                }
                MatchedMaterialRow(
                    material = material,
                    onClick = {
                        val targets = material.targets
                        val action = if (targets.size == 1) {
                            val target = targets.first()
                            when (target.targetType) {
                                com.mygenshin.core.model.BuildPlanTargetType.CHARACTER ->
                                    TodayAction.OpenCharacter(target.targetId)
                                com.mygenshin.core.model.BuildPlanTargetType.WEAPON ->
                                    target.targetId.toIntOrNull()?.let { TodayAction.OpenWeapon(it) }
                                        ?: TodayAction.OpenBuildPlans
                            }
                        } else {
                            TodayAction.OpenBuildPlans
                        }
                        onAction(action)
                    },
                )
            }
        } else {
            Text(
                text = if (state.hasPlans) {
                    "${state.selectedDay.displayName}暂无计划所需材料"
                } else {
                    "还没有养成计划"
                },
                style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = if (state.hasPlans) {
                    "当前所选星期开放的秘境未包含养成计划所需材料，可切换其他星期或查看下方秘境一览。"
                } else {
                    "去图鉴为想培养的角色或武器添加养成计划，这里会自动匹配当日可刷材料。"
                },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }

        if (match.openDomains.isNotEmpty()) {
            if (match.matchedMaterials.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.md)
                        .height(1.dp)
                        .background(MiuixTheme.colorScheme.dividerLine),
                )
            } else {
                Spacer(Modifier.height(spacing.md))
            }
            Text(
                text = "当日开放秘境",
                style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = "${state.selectedDay.displayName} · 共 ${match.openDomains.size} 个秘境",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(spacing.sm))
            TodayDomainCategory.entries.forEach { category ->
                val domains = match.openDomains.filter { it.category == category }
                if (domains.isNotEmpty()) {
                    Text(
                        text = category.displayName,
                        style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(spacing.xs))
                    domains.forEach { openDomain ->
                        OpenDomainRow(openDomain = openDomain)
                    }
                    Spacer(Modifier.height(spacing.sm))
                }
            }
        }

        if (state.errorMessage != null && match.matchedMaterials.isEmpty()) {
            Text(
                text = state.errorMessage,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.error,
            )
            Spacer(Modifier.height(spacing.xs))
        }

        TextButton(
            text = if (state.hasPlans) "管理养成计划" else "去图鉴添加",
            onClick = {
                if (state.hasPlans) {
                    onAction(TodayAction.OpenBuildPlans)
                } else {
                    onAction(TodayAction.OpenWiki)
                }
            },
            colors = ButtonDefaults.textButtonColorsPrimary(),
        )
        }
    }
}

@Composable
private fun DaySwitcherRow(
    selectedDay: DayOfWeekKey,
    today: DayOfWeekKey,
    onSelectDay: (DayOfWeekKey) -> Unit,
) {
    val spacing = GsTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        DayOfWeekKey.entries.forEach { day ->
            val selected = day == selectedDay
            Column(
                modifier = Modifier
                    .squircleBackground(
                        color = if (selected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.surfaceContainerHigh
                        },
                        cornerRadius = GsTheme.shapes.chip,
                    )
                    .clickable { onSelectDay(day) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = day.displayName,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (selected) {
                        MiuixTheme.colorScheme.onPrimary
                    } else {
                        MiuixTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                )
                if (day == today) {
                    Text(
                        text = "今日",
                        style = MiuixTheme.textStyles.footnote2,
                        color = if (selected) {
                            MiuixTheme.colorScheme.onPrimary
                        } else {
                            MiuixTheme.colorScheme.primary
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun MatchedMaterialRow(
    material: TodayMatchedMaterial,
    onClick: () -> Unit,
) {
    val spacing = GsTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MaterialSwatch(
            icon = material.icon,
            rarity = material.rarity,
            name = material.name,
            size = 44.dp,
        )
        Spacer(Modifier.width(spacing.md))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = material.name,
                style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (material.targets.isNotEmpty()) {
                Text(
                    text = "用于 " + material.targets.joinToString("、") { it.targetName },
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (material.domains.isNotEmpty()) {
                Text(
                    text = material.domains.joinToString(" / ") { "${it.name} · ${it.cityName}" },
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(spacing.sm))
        Text(
            text = "× ${formatMaterialCount(material.totalCount)}",
            style = GsTheme.typography.numberBody,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun OpenDomainRow(openDomain: TodayOpenDomain) {
    val spacing = GsTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = openDomain.domain.name,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = openDomain.domain.cityName,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(spacing.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            openDomain.materials.take(4).forEach { material ->
                MaterialSwatch(
                    icon = material.icon,
                    rarity = material.rarity,
                    name = material.name,
                    size = 24.dp,
                )
            }
            if (openDomain.materials.size > 4) {
                Text(
                    text = "+${openDomain.materials.size - 4}",
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        }
    }
}

@Composable
private fun MaterialSwatch(
    icon: String,
    rarity: Rarity,
    name: String,
    size: Dp,
) {
    val large = size >= 40.dp
    val radius = if (large) GsTheme.shapes.cardInner else GsTheme.shapes.tag
    Box(
        modifier = Modifier
            .size(size)
            .squircleClip(cornerRadius = radius)
            .background(GsTheme.colors.rarity(rarity).brush())
            .padding(if (large) 4.dp else 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsNetworkImage(
            icon = icon,
            contentDescription = name,
            modifier = Modifier.fillMaxSize(),
            fallback = {
                Text(
                    text = name.take(1),
                    style = if (large) MiuixTheme.textStyles.footnote1 else MiuixTheme.textStyles.footnote2,
                    color = GsTheme.colors.onRarity,
                    maxLines = 1,
                )
            },
        )
    }
}

private fun formatMaterialCount(count: Int): String =
    NumberFormat.getIntegerInstance(Locale.US).format(count)

private val previewMaterials = listOf(
    WikiMaterial(
        id = 104326,
        name = "「天光」的教导",
        type = "characterTalentMaterial",
        typeDisplayName = "天赋培养素材",
        rarity = Rarity.FOUR,
        icon = "UI_ItemIcon_104326",
        route = "Teachings of Light",
    ),
    WikiMaterial(
        id = 114501,
        name = "狮牙斗士的枷锁",
        type = "weaponAscensionMaterial",
        typeDisplayName = "武器突破素材",
        rarity = Rarity.FOUR,
        icon = "UI_ItemIcon_114501",
        route = "Lion's Fetters",
    ),
)

private val previewPlans = listOf(
    BuildPlan(
        id = 1L,
        targetType = BuildPlanTargetType.CHARACTER,
        targetId = "10000052",
        targetName = "雷电将军",
        targetIcon = "UI_AvatarIcon_Shougun",
        rarity = Rarity.FIVE,
        element = ElementType.ELECTRO,
        currentLevel = 80,
        targetLevel = 90,
        requirements = listOf(
            MaterialRequirement(
                materialId = 104326,
                name = "「天光」的教导",
                icon = "UI_ItemIcon_104326",
                rarity = Rarity.FOUR,
                count = 3,
                category = "天赋培养素材",
            ),
            MaterialRequirement(
                materialId = 114501,
                name = "狮牙斗士的枷锁",
                icon = "UI_ItemIcon_114501",
                rarity = Rarity.FOUR,
                count = 2,
                category = "武器突破素材",
            ),
        ),
    ),
)

private val previewState = TodayUiState(
    today = DayOfWeekKey.WEDNESDAY,
    selectedDay = DayOfWeekKey.WEDNESDAY,
    hasDomainData = true,
    hasPlans = true,
    match = TodayDomainMatcher.match(
        day = DayOfWeekKey.WEDNESDAY,
        domains = listOf(
            DailyDomain(
                id = 1,
                dayOfWeek = DayOfWeekKey.WEDNESDAY,
                name = "忘却之峡",
                cityId = 1,
                cityName = "蒙德",
                rewardMaterialIds = listOf(104326),
            ),
            DailyDomain(
                id = 2,
                dayOfWeek = DayOfWeekKey.WEDNESDAY,
                name = "塞西莉亚苗圃",
                cityId = 1,
                cityName = "蒙德",
                rewardMaterialIds = listOf(114501),
            ),
        ),
        plans = previewPlans,
        materials = previewMaterials,
    ),
)

private fun previewDailyNote(nowMillis: Long) = DailyNote(
    gameUid = "100000001",
    currentResin = 148,
    maxResin = 200,
    resinRecoveryTimeSeconds = 6L * 3600L + 14L * 60L,
    finishedTaskNum = 4,
    totalTaskNum = 4,
    isExtraTaskRewardReceived = false,
    remainResinDiscountNum = 2,
    resinDiscountNumLimit = 3,
    currentExpeditionNum = 2,
    maxExpeditionNum = 5,
    expeditions = listOf(
        ExpeditionInfo(
            avatarSideIcon = "UI_AvatarIcon_Side_Shougun",
            status = "Ongoing",
            remainedTimeSeconds = 2L * 3600L + 18L * 60L,
        ),
        ExpeditionInfo(
            avatarSideIcon = "UI_AvatarIcon_Side_Xingqiu",
            status = "Ongoing",
            remainedTimeSeconds = 1L * 3600L + 5L * 60L,
        ),
    ),
    currentHomeCoin = 1680,
    maxHomeCoin = 2400,
    homeCoinRecoveryTimeSeconds = 2L * 3600L,
    transformerObtained = true,
    transformerReached = false,
    transformerRecoveryText = "约 3 小时 12 分钟后恢复",
    fetchedAtMillis = nowMillis - 45_000L,
)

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

@Preview(name = "Today Live Note Light", showBackground = true)
@Composable
private fun TodayLiveNotePreview() {
    val now = remember { System.currentTimeMillis() }
    GsPreviewSurface(dark = false) {
        TodayScreen(
            state = previewState.copy(
                activeAccount = previewAccount,
                dailyNote = previewDailyNote(now),
            ),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Today Light", showBackground = true)
@Composable
private fun TodayLightPreview() {
    GsPreviewSurface(dark = false) {
        TodayScreen(
            state = previewState,
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Today Dark", showBackground = true)
@Composable
private fun TodayDarkPreview() {
    GsTheme(GsThemeConfig(mode = GsThemeMode.Dark)) {
        TodayScreen(
            state = previewState,
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Preview(name = "Today Empty Wiki Light", showBackground = true)
@Composable
private fun TodayEmptyWikiPreview() {
    GsPreviewSurface(dark = false) {
        TodayScreen(
            state = TodayUiState(hasDomainData = false),
            onAction = {},
            contentPadding = PaddingValues(0.dp),
        )
    }
}
