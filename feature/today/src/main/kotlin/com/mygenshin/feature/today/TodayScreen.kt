package com.mygenshin.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.itos.coui.effect.SpotlightPreset
import com.mygenshin.core.designsystem.effect.gsBackdropSource
import com.mygenshin.core.designsystem.effect.gsFrostedSurface
import com.mygenshin.core.designsystem.effect.gsSpotlight
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.effect.rememberGsBackdrop
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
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
import com.mygenshin.core.model.GameEvent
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyItems
import java.text.NumberFormat
import java.util.Locale

@Composable
fun TodayRoute(
    wikiRepository: WikiRepository,
    buildPlanRepository: BuildPlanRepository,
    accountRepository: AccountRepository,
    playerDataRepository: PlayerDataRepository,
    ownedInventoryFlow: Flow<Map<Int, Int>> = flowOf(emptyMap()),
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
            ownedInventoryFlow = ownedInventoryFlow,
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

    val pendingSignChallenge = state.signInChallenge
    GsGeetestVerifySheet(
        show = pendingSignChallenge != null,
        onDismiss = { viewModel.onAction(TodayAction.DismissSignInChallenge) },
        onCreateChallenge = {
            if (pendingSignChallenge != null) {
                Result.success(pendingSignChallenge)
            } else {
                Result.failure(IllegalStateException("签到安全验证参数已过期，请重新点击签到"))
            }
        },
        onSubmitValidation = { validation, _ ->
            viewModel.submitSignInVerification(validation)
        },
        onVerified = { viewModel.onAction(TodayAction.RefreshSignIn) },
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
        actions = {
            GsActionIcon(
                symbol = GsIcons.Bookmark,
                contentDescription = "养成计划",
                onClick = { onAction(TodayAction.OpenBuildPlans) },
            )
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                GsText(
                                    text = "实时便笺同步失败",
                                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                                    color = GsTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(2.dp))
                                GsText(
                                    text = state.noteErrorMessage,
                                    style = GsTheme.textStyles.footnote1,
                                    color = GsTheme.colorScheme.error,
                                )
                            }
                            GsTextButton(
                                text = "重试",
                                onClick = { onAction(TodayAction.RefreshNote) },
                                minHeight = 36.dp,
                                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                primary = true,
                            )
                        }
                    }
                }
            }
            val note = state.dailyNote
            if (note == null) {
                item(key = "resin_loading") {
                    GsCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GsText(
                                text = if (state.isRefreshingNote) {
                                    "正在同步实时便笺…"
                                } else {
                                    "暂无实时便笺缓存"
                                },
                                modifier = Modifier.weight(1f),
                                style = GsTheme.textStyles.body2,
                                color = GsTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            GsTextButton(
                                text = "刷新",
                                onClick = { onAction(TodayAction.RefreshNote) },
                                minHeight = 36.dp,
                                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                primary = true,
                            )
                        }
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
            item(key = "daily_signin") {
                DailySignInCard(
                    status = state.signInStatus,
                    isSigningIn = state.isSigningIn,
                    message = state.signInMessage,
                    onSignIn = { onAction(TodayAction.SignIn) },
                )
            }
        }
        item(key = "materials_header") {
            GsSectionHeader(
                title = "今日可刷材料",
                actionText = if (state.hasPlans) "管理计划" else "去图鉴",
                onAction = {
                    if (state.hasPlans) {
                        onAction(TodayAction.OpenBuildPlans)
                    } else {
                        onAction(TodayAction.OpenWiki)
                    }
                },
            )
        }
        item(key = "materials_card") {
            TodayPlanMaterialsCard(
                state = state,
                onAction = onAction,
            )
        }
        if (state.hasDomainData && state.match.openDomains.isNotEmpty()) {
            item(key = "domains_spacer") {
                Spacer(Modifier.height(GsTheme.spacing.sm))
            }
            item(key = "domains_header") {
                GsSectionHeader(
                    title = "当日开放秘境 · ${state.selectedDay.displayName}",
                )
            }
            item(key = "domains_card") {
                TodayOpenDomainsCard(
                    openDomains = state.match.openDomains,
                )
            }
        }
        item(key = "events_spacer") {
            Spacer(Modifier.height(GsTheme.spacing.sm))
        }
        item(key = "events_header") {
            GsSectionHeader(
                title = "活动日历",
                actionText = if (state.isLoadingEvents) "刷新中…" else "刷新",
                onAction = { onAction(TodayAction.RefreshEvents) },
            )
        }
        item(key = "events_card") {
            TodayEventCalendarCard(
                events = state.events,
                isLoading = state.isLoadingEvents,
                errorMessage = state.eventsErrorMessage,
                onRefresh = { onAction(TodayAction.RefreshEvents) },
            )
        }
    }
}

@Composable
private fun DailySignInCard(
    status: com.mygenshin.core.model.SignInStatus?,
    isSigningIn: Boolean,
    message: String?,
    onSignIn: () -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val isSigned = status?.isSignedToday == true
    val award = status?.todayAward
    val titleText = when {
        isSigned -> "米游社已签到 · 本月 ${status.totalSignDays} 天"
        status != null -> "米游社每日签到"
        else -> "米游社每日签到"
    }
    val subText = when {
        !message.isNullOrBlank() -> message
        isSigned && award != null -> "今日已领：${award.name} ×${award.count}"
        award != null -> "今日奖励：${award.name} ×${award.count}"
        status != null -> status.message
        else -> "点击签到领取今日福利"
    }
    val buttonText = when {
        isSigningIn -> "签到中…"
        isSigned -> "已签到"
        status?.needsVerification == true -> "去验证"
        else -> "签到"
    }

    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (award != null && award.icon.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .gsClip(GsTheme.shapes.avatarSmall)
                        .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.avatarSmall),
                    contentAlignment = Alignment.Center,
                ) {
                    GsNetworkImage(
                        icon = award.icon,
                        contentDescription = award.name,
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                GsText(
                    text = titleText,
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                GsText(
                    text = subText,
                    style = GsTheme.textStyles.footnote1,
                    color = if (status?.needsVerification == true || message?.contains("失败") == true) {
                        colorScheme.error
                    } else {
                        colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GsTextButton(
                text = buttonText,
                onClick = onSignIn,
                enabled = !isSigningIn && !isSigned,
                minHeight = 36.dp,
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                primary = !isSigned,
            )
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
    val colorScheme = GsTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.pageHorizontal)
            .padding(bottom = spacing.cardGap)
            .gsBackground(colorScheme.errorContainer, GsTheme.shapes.card)
            .padding(spacing.cardInner),
    ) {
        GsText(
            text = "需要完成安全验证",
            style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
            color = colorScheme.onErrorContainer,
        )
        Spacer(Modifier.height(spacing.xs))
        GsText(
            text = "需完成极验安全验证以继续刷新便笺",
            style = GsTheme.textStyles.body2,
            color = colorScheme.onErrorContainer,
        )
        Spacer(Modifier.height(spacing.md))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsTextButton(
                text = "完成安全验证",
                onClick = onStartVerification,
                primary = true,
            )
            GsTextButton(
                text = if (isRefreshing) "刷新中…" else "直接重试",
                onClick = onRetry,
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
            delay(15_000L)
            nowMillis = System.currentTimeMillis()
        }
    }
    val live = remember(note, nowMillis) { ResinEstimator.estimate(note, nowMillis) }
    val fullClockText = remember(live.isResinFull, live.estimatedFullAtMillis, nowMillis) {
        if (live.isResinFull) {
            "树脂已满，记得及时消耗"
        } else {
            ResinEstimator.formatEstimatedFullTime(live.estimatedFullAtMillis, nowMillis)
        }
    }
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsResinRing(
                current = live.currentResin,
                max = live.maxResin,
                size = 96.dp,
            )
            Spacer(Modifier.width(spacing.lg))
            Column(modifier = Modifier.weight(1f)) {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    GsText(
                        text = "原粹树脂",
                        style = GsTheme.emphasized(GsTheme.textStyles.title3, FontWeight.SemiBold),
                        color = GsTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Box(
                        modifier = Modifier
                            .gsBackground(
                                color = GsTheme.colorScheme.surfaceContainerHigh,
                                cornerRadius = GsTheme.shapes.tag,
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        GsText(
                            text = if (live.isResinFull) {
                                "已回满"
                            } else {
                                ResinEstimator.formatDurationHourMinute(live.remainingResinSeconds)
                            },
                            style = GsTheme.typography.numberCaption,
                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                Spacer(Modifier.height(spacing.xs))
                GsText(
                    text = fullClockText,
                    style = GsTheme.textStyles.body2,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(spacing.xxs))
                GsText(
                    text = if (isRefreshing) "正在同步…" else live.syncedAgoText,
                    style = GsTheme.textStyles.footnote2,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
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
            delay(15_000L)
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
            .gsBackground(GsTheme.colorScheme.surfaceContainer, GsTheme.shapes.card)
            .padding(spacing.md),
    ) {
        GsText(
            text = title,
            style = GsTheme.textStyles.footnote2,
            color = GsTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(spacing.xs))
        GsText(
            text = value,
            style = GsTheme.typography.numberTitle,
            color = GsTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(spacing.xxs))
        GsText(
            text = caption,
            style = GsTheme.textStyles.footnote2,
            color = GsTheme.colorScheme.onSurfaceVariantSummary,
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
            delay(15_000L)
            nowMillis = System.currentTimeMillis()
        }
    }
    val elapsedSeconds = ((nowMillis - note.fetchedAtMillis) / 1_000L).coerceAtLeast(0L)
    val partitioned = remember(note.expeditions, elapsedSeconds) {
        val ongoing = mutableListOf<Pair<ExpeditionInfo, Long>>()
        val finished = mutableListOf<ExpeditionInfo>()
        note.expeditions.forEach { exp ->
            val rem = (exp.remainedTimeSeconds - elapsedSeconds).coerceAtLeast(0L)
            if (exp.status.equals("Finished", ignoreCase = true) || rem == 0L) {
                finished += exp
            } else {
                ongoing += exp to rem
            }
        }
        ongoing to finished
    }
    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = "探索派遣",
                style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                color = GsTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            GsText(
                text = "${note.currentExpeditionNum}/${note.maxExpeditionNum}",
                style = GsTheme.typography.numberBody,
                color = GsTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(spacing.md))
        if (note.expeditions.isEmpty()) {
            GsText(
                text = "暂无探索派遣",
                style = GsTheme.textStyles.body2,
                color = GsTheme.colorScheme.onSurfaceVariantSummary,
            )
        } else {
            val (ongoing, finished) = partitioned
            if (ongoing.isEmpty() || finished.isEmpty()) {
                val singleHeader = if (ongoing.isEmpty()) {
                    "已完成 (${finished.size})"
                } else {
                    "进行中 (${ongoing.size})"
                }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    GsText(
                        text = singleHeader,
                        style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    val entries: List<Pair<ExpeditionInfo, String>> = if (ongoing.isEmpty()) {
                        finished.map { it to "可领取" }
                    } else {
                        ongoing.map { (exp, rem) -> exp to ResinEstimator.formatExpeditionRemaining(rem) }
                    }
                    entries.chunked(2).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            rowItems.forEach { (exp, label) ->
                                Box(modifier = Modifier.weight(1f)) {
                                    LiveNoteExpeditionCompactRow(
                                        expedition = exp,
                                        statusText = label,
                                        highlighted = ongoing.isEmpty(),
                                    )
                                }
                            }
                            if (rowItems.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        GsText(
                            text = "进行中 (${ongoing.size})",
                            style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        ongoing.forEach { (exp, remaining) ->
                            LiveNoteExpeditionCompactRow(
                                expedition = exp,
                                statusText = ResinEstimator.formatExpeditionRemaining(remaining),
                                highlighted = false,
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        GsText(
                            text = "已完成 (${finished.size})",
                            style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        finished.forEach { exp ->
                            LiveNoteExpeditionCompactRow(
                                expedition = exp,
                                statusText = "可领取",
                                highlighted = true,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveNoteExpeditionCompactRow(
    expedition: ExpeditionInfo,
    statusText: String,
    highlighted: Boolean,
) {
    val spacing = GsTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .gsBackground(
                color = GsTheme.colorScheme.surfaceContainerHigh,
                cornerRadius = GsTheme.shapes.cardInner,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .gsClip(GsTheme.shapes.avatarSmall)
                .background(GsTheme.colorScheme.surfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            GsNetworkImage(
                icon = expedition.avatarSideIcon,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = 1.32f
                        scaleY = 1.32f
                        translationY = -size.height * 0.14f
                    },
                alignment = Alignment.BottomCenter,
                contentScale = ContentScale.Crop,
                fallback = {
                    GsText(
                        text = "派",
                        style = GsTheme.textStyles.footnote2,
                        color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                },
            )
        }
        Spacer(Modifier.width(spacing.xs))
        GsText(
            text = statusText,
            style = if (highlighted) {
                GsTheme.emphasized(GsTheme.typography.numberCaption, FontWeight.Medium)
            } else {
                GsTheme.typography.numberCaption
            },
            color = GsTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TodayPlanMaterialsCard(
    state: TodayUiState,
    onAction: (TodayAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    GsCard {
        GsText(
            text = "选择星期",
            style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
            color = GsTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(spacing.md))
        DaySwitcherRow(
            selectedDay = state.selectedDay,
            today = state.today,
            onSelectDay = { onAction(TodayAction.SelectDay(it)) },
        )
        Spacer(Modifier.height(spacing.lg))

        if (state.isSyncing) {
            GsText(
                text = state.syncMessage ?: "正在同步中文图鉴…",
                style = GsTheme.textStyles.body2,
                color = GsTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(spacing.sm))
        }

        if (!state.hasDomainData) {
            if (!state.isSyncing) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        GsText(
                            text = "未同步图鉴数据",
                            style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                            color = GsTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        GsText(
                            text = state.errorMessage ?: "同步后展示当日秘境与待刷材料",
                            style = GsTheme.textStyles.footnote1,
                            color = if (state.errorMessage != null) {
                                GsTheme.colorScheme.error
                            } else {
                                GsTheme.colorScheme.onSurfaceVariantSummary
                            },
                        )
                    }
                    GsTextButton(
                        text = "同步",
                        onClick = { onAction(TodayAction.SyncWiki) },
                        minHeight = 36.dp,
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        primary = true,
                    )
                }
            }
        } else {
            val match = state.match
            if (match.matchedMaterials.isNotEmpty()) {
                var expandMatchedMaterials by remember(state.selectedDay) { mutableStateOf(false) }
                val visibleMatched = if (expandMatchedMaterials || match.matchedMaterials.size <= 3) {
                    match.matchedMaterials
                } else {
                    match.matchedMaterials.take(3)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GsText(
                        text = "养成计划待刷 (${match.matchedMaterials.size})",
                        style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                        color = GsTheme.colorScheme.onSurface,
                    )
                    if (match.matchedMaterials.size > 3) {
                        GsText(
                            text = if (expandMatchedMaterials) "收起" else "展开全部",
                            modifier = Modifier
                                .gsClip(GsTheme.shapes.tag)
                                .clickable { expandMatchedMaterials = !expandMatchedMaterials }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            style = GsTheme.textStyles.footnote2,
                            color = GsTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.height(spacing.sm))
                visibleMatched.forEachIndexed { index, material ->
                    if (index > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = spacing.xs)
                                .height(1.dp)
                                .background(GsTheme.colorScheme.dividerLine),
                        )
                    }
                    MatchedMaterialRow(
                        material = material,
                        onClick = {
                            val targets = material.targets
                            val action = if (targets.size == 1) {
                                val target = targets.first()
                                when (target.targetType) {
                                    BuildPlanTargetType.CHARACTER ->
                                        TodayAction.OpenCharacter(target.targetId)
                                    BuildPlanTargetType.WEAPON ->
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        GsText(
                            text = if (state.hasPlans) {
                                "${state.selectedDay.displayName}无计划材料"
                            } else {
                                "暂无养成计划"
                            },
                            style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                            color = GsTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        GsText(
                            text = if (state.hasPlans) {
                                "可切换其他星期查看"
                            } else {
                                "在图鉴添加后自动匹配"
                            },
                            style = GsTheme.textStyles.footnote1,
                            color = GsTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    GsTextButton(
                        text = if (state.hasPlans) "管理计划" else "去添加",
                        onClick = {
                            if (state.hasPlans) {
                                onAction(TodayAction.OpenBuildPlans)
                            } else {
                                onAction(TodayAction.OpenWiki)
                            }
                        },
                        primary = true,
                    )
                }
            }

            if (state.errorMessage != null && match.matchedMaterials.isEmpty()) {
                Spacer(Modifier.height(spacing.sm))
                GsText(
                    text = state.errorMessage,
                    style = GsTheme.textStyles.body2,
                    color = GsTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun TodayOpenDomainsCard(
    openDomains: List<TodayOpenDomain>,
) {
    val spacing = GsTheme.spacing
    val visibleCategories = remember(openDomains) {
        TodayDomainCategory.entries.filter { cat ->
            openDomains.any { it.category == cat }
        }
    }
    var expandedCategories by remember(openDomains.size) {
        mutableStateOf(
            if (openDomains.size > 6) {
                setOfNotNull(visibleCategories.firstOrNull())
            } else {
                visibleCategories.toSet()
            },
        )
    }

    GsCard {
        visibleCategories.forEachIndexed { catIndex, category ->
            if (catIndex > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.md)
                        .height(1.dp)
                        .background(GsTheme.colorScheme.dividerLine),
                )
            }
            val domains = openDomains.filter { it.category == category }
            val isExpanded = category in expandedCategories
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .gsClip(GsTheme.shapes.tag)
                    .clickable {
                        expandedCategories = if (isExpanded) {
                            expandedCategories - category
                        } else {
                            expandedCategories + category
                        }
                    }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsText(
                    text = "${category.displayName} (${domains.size})",
                    style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                    color = GsTheme.colorScheme.onSurface,
                )
                GsText(
                    text = if (isExpanded) "收起" else "展开",
                    style = GsTheme.textStyles.footnote2,
                    color = GsTheme.colorScheme.primary,
                )
            }
            if (isExpanded) {
                Spacer(Modifier.height(spacing.sm))
                domains.forEachIndexed { index, openDomain ->
                    if (index > 0) {
                        Spacer(Modifier.height(spacing.sm))
                    }
                    OpenDomainRow(openDomain = openDomain)
                }
            }
        }
    }
}

@Composable
private fun TodayEventCalendarCard(
    events: List<GameEvent>,
    isLoading: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
) {
    val spacing = GsTheme.spacing
    var tickMinute by remember(events) { mutableStateOf(System.currentTimeMillis() / 60_000L) }
    LaunchedEffect(events) {
        while (true) {
            delay(60_000L)
            tickMinute = System.currentTimeMillis() / 60_000L
        }
    }

    when {
        isLoading && events.isEmpty() -> {
            GsCard {
                GsText(
                    text = "正在加载国服活动日历…",
                    style = GsTheme.textStyles.body2,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }

        events.isEmpty() -> {
            GsCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GsText(
                        text = errorMessage ?: "暂无活动数据",
                        style = GsTheme.textStyles.body2,
                        color = if (errorMessage != null) {
                            GsTheme.colorScheme.error
                        } else {
                            GsTheme.colorScheme.onSurfaceVariantSummary
                        },
                        modifier = Modifier.weight(1f),
                    )
                    GsTextButton(
                        text = "重试",
                        onClick = onRefresh,
                        primary = true,
                    )
                }
            }
        }

        else -> {
            val activeEvents = remember(events, tickMinute) {
                events.filter { formatEventCountdown(it.endTime) != "已结束" }
                    .ifEmpty { events }
                    .take(8)
            }
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.cardGap),
                contentPadding = PaddingValues(horizontal = spacing.pageHorizontal),
                horizontalArrangement = Arrangement.spacedBy(spacing.cardGap),
            ) {
                lazyItems(
                    items = activeEvents,
                    key = { "${it.title}_${it.endTime}" },
                ) { event ->
                    Column(
                        modifier = Modifier
                            .width(292.dp)
                            .gsClip(GsTheme.shapes.card)
                            .gsBackground(
                                color = com.itos.coui.theme.CouiTheme.colorScheme.card,
                                cornerRadius = GsTheme.shapes.card,
                            )
                            .padding(spacing.cardInner),
                    ) {
                        GameEventRow(event = event, refreshKey = tickMinute)
                    }
                }
            }
        }
    }
}

@Composable
private fun GameEventRow(
    event: GameEvent,
    refreshKey: Long = 0L,
) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    val countdown = remember(event.endTime, refreshKey) { formatEventCountdown(event.endTime) }
    val endDateLabel = remember(event.endTime) { event.endTime.take(10) }
    val hasBanner = event.bannerUrl.isNotBlank()

    Column(modifier = Modifier.fillMaxWidth()) {
        if (hasBanner) {
            val bannerBackdrop = rememberGsBackdrop()
            val badgeShape = RoundedCornerShape(GsTheme.shapes.tag)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2.6f)
                    .gsClip(GsTheme.shapes.cardInner)
                    .background(colorScheme.surfaceContainerHigh),
            ) {
                GsNetworkImage(
                    icon = event.bannerUrl,
                    contentDescription = event.title,
                    modifier = Modifier
                        .fillMaxSize()
                        .gsBackdropSource(bannerBackdrop),
                    contentScale = ContentScale.Crop,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .gsFrostedSurface(
                            backdrop = bannerBackdrop,
                            shape = badgeShape,
                            cornerRadius = GsTheme.shapes.tag,
                            tintAlphaOverride = if (GsTheme.isDark) 0.60f else 0.72f,
                        )
                        .border(
                            width = 0.75.dp,
                            color = colorScheme.outline.copy(alpha = 0.45f),
                            shape = badgeShape,
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    GsText(
                        text = countdown,
                        style = GsTheme.textStyles.footnote2.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (event.isWishBanner) {
                            colorScheme.primary
                        } else {
                            colorScheme.onSurface
                        },
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(spacing.sm))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                GsText(
                    text = event.subtitle.ifBlank { event.title },
                    style = GsTheme.emphasized(GsTheme.textStyles.body1, FontWeight.Medium),
                    color = colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (endDateLabel.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    GsText(
                        text = "截止 $endDateLabel",
                        style = GsTheme.textStyles.footnote2,
                        color = colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
            }
            if (!hasBanner) {
                Box(
                    modifier = Modifier
                        .gsBackground(
                            color = if (event.isWishBanner) {
                                colorScheme.primaryContainer
                            } else {
                                colorScheme.surfaceContainerHigh
                            },
                            cornerRadius = GsTheme.shapes.tag,
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    GsText(
                        text = countdown,
                        style = GsTheme.textStyles.footnote2.copy(
                            fontWeight = FontWeight.Medium,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (event.isWishBanner) {
                            colorScheme.onPrimaryContainer
                        } else {
                            colorScheme.onSurfaceVariantSummary
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun DaySwitcherRow(
    selectedDay: DayOfWeekKey,
    today: DayOfWeekKey,
    onSelectDay: (DayOfWeekKey) -> Unit,
) {
    val days = DayOfWeekKey.entries
    val selectedIndex = remember(selectedDay) { days.indexOf(selectedDay).coerceAtLeast(0) }
    val rowState = rememberLazyListState(
        initialFirstVisibleItemIndex = (selectedIndex - 2).coerceAtLeast(0),
    )
    LaunchedEffect(selectedIndex) {
        val visible = rowState.layoutInfo.visibleItemsInfo
        val itemInfo = visible.firstOrNull { it.index == selectedIndex }
        val viewportEnd = rowState.layoutInfo.viewportEndOffset
        val fullyVisible = itemInfo != null &&
            itemInfo.offset >= 0 &&
            (itemInfo.offset + itemInfo.size) <= viewportEnd
        if (!fullyVisible) {
            rowState.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0))
        }
    }
    LazyRow(
        state = rowState,
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(days, key = { _, d -> d.name }) { _, day ->
            val selected = day == selectedDay
            val isToday = day == today
            Column(
                modifier = Modifier
                    .widthIn(min = 56.dp)
                    .height(48.dp)
                    .gsSpringPress(enabled = true, inScrollable = true)
                    .gsClip(GsTheme.shapes.chip)
                    .gsBackground(
                        color = if (selected) {
                            GsTheme.colorScheme.primary
                        } else {
                            GsTheme.colorScheme.surfaceContainerHigh
                        },
                        cornerRadius = GsTheme.shapes.chip,
                    )
                    .gsSpotlight(
                        enabled = true,
                        inScrollable = true,
                        preset = if (selected) SpotlightPreset.OpaqueSmall1 else SpotlightPreset.OpaqueSmall2,
                    )
                    .clickable { onSelectDay(day) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                GsText(
                    text = day.displayName,
                    style = GsTheme.textStyles.body2.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = if (selected) {
                        GsTheme.colorScheme.onPrimary
                    } else {
                        GsTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                !isToday -> GsTheme.colorScheme.surface.copy(alpha = 0f)
                                selected -> GsTheme.colorScheme.onPrimary
                                else -> GsTheme.colorScheme.primary
                            },
                        ),
                )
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
            .gsSpringPress(enabled = true, inScrollable = true)
            .gsClip(GsTheme.shapes.cardInner)
            .gsSpotlight(enabled = true, inScrollable = true, preset = SpotlightPreset.OpaqueMedium2)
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
            GsText(
                text = material.name,
                style = GsTheme.emphasized(GsTheme.textStyles.main, FontWeight.Medium),
                color = GsTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (material.targets.isNotEmpty()) {
                GsText(
                    text = "用于 " + material.targets.joinToString("、") { it.targetName },
                    style = GsTheme.textStyles.footnote1,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (material.domains.isNotEmpty()) {
                GsText(
                    text = material.domains.joinToString(" / ") {
                        "${it.cityName}：${cleanDomainDisplayName(it.name)}"
                    },
                    style = GsTheme.textStyles.footnote2,
                    color = GsTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(spacing.sm))
        GsText(
            text = "× ${formatMaterialCount(material.totalCount)}",
            style = GsTheme.typography.numberBody,
            color = GsTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun OpenDomainRow(openDomain: TodayOpenDomain) {
    val spacing = GsTheme.spacing
    val shortName = remember(openDomain.domain.name) {
        cleanDomainDisplayName(openDomain.domain.name)
    }
    // Show highest-tier representative material icons prominently (1 icon per material family, up to 3)
    val heroMaterials = remember(openDomain.materials) {
        openDomain.materials
            .sortedByDescending { it.rarity.stars }
            .distinctBy { it.icon }
            .take(3)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .gsBackground(
                color = GsTheme.colorScheme.surfaceContainerHigh,
                cornerRadius = GsTheme.shapes.cardInner,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            heroMaterials.forEach { material ->
                MaterialSwatch(
                    icon = material.icon,
                    rarity = material.rarity,
                    name = material.name,
                    size = 38.dp,
                )
            }
        }
        Spacer(Modifier.width(spacing.md))
        GsText(
            text = "${openDomain.domain.cityName}：$shortName",
            style = GsTheme.emphasized(GsTheme.textStyles.body1, FontWeight.Medium),
            color = GsTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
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
            .gsClip(cornerRadius = radius)
            .background(GsTheme.colors.rarity(rarity).brush())
            .padding(if (large) 4.dp else 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        GsNetworkImage(
            icon = icon,
            contentDescription = name,
            modifier = Modifier.fillMaxSize(),
            fallback = {
                GsText(
                    text = name.take(1),
                    style = if (large) GsTheme.textStyles.footnote1 else GsTheme.textStyles.footnote2,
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
