package com.mygenshin.app

import android.os.Build
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.couiNavigationFeedback
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.layout.Scaffold
import com.itos.coui.motion.couiScaleVisibility
import com.itos.coui.motion.rememberCouiScaleVisibility
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar
import com.itos.coui.shape.CouiCapsuleShape
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.model.AiChatGenerationOptions
import com.mygenshin.core.model.AutoSignInPrefs
import com.mygenshin.core.model.GameReminderPrefs
import com.mygenshin.core.model.WikiSyncStatus
import com.mygenshin.core.ui.GsText
import com.mygenshin.feature.assistant.AssistantRoute
import com.mygenshin.feature.box.BoxRoute
import com.mygenshin.feature.profile.ProfileRoute
import com.mygenshin.feature.today.TodayRoute
import com.mygenshin.feature.wiki.WikiRoute
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

enum class GsTab(val label: String) {
    Today("今日"),
    Box("角色"),
    Wiki("图鉴"),
    Assistant("助手"),
    Profile("我的"),
}

@Composable
private fun GsTab.iconVector(): ImageVector = when (this) {
    GsTab.Today -> GsIcons.TabToday
    GsTab.Box -> GsIcons.TabBox
    GsTab.Wiki -> GsIcons.TabWiki
    GsTab.Assistant -> GsIcons.TabAssistant
    GsTab.Profile -> GsIcons.TabProfile
}

@Composable
private fun GsTab.selectedIconVector(): ImageVector = when (this) {
    GsTab.Today -> GsIcons.TabTodaySelected
    GsTab.Box -> GsIcons.TabBoxSelected
    GsTab.Wiki -> GsIcons.TabWikiSelected
    GsTab.Assistant -> GsIcons.TabAssistantSelected
    GsTab.Profile -> GsIcons.TabProfileSelected
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainShell(
    container: AppContainer,
    themeConfig: GsThemeConfig,
    onThemeConfigChange: (GsThemeConfig) -> Unit,
    requestedTab: GsTab?,
    onConsumeRequestedTab: () -> Unit,
    pendingCharacterContext: Pair<String, String>?,
    onConsumeCharacterContext: () -> Unit,
    onOpenCatalog: () -> Unit,
    onOpenBuildPlans: () -> Unit,
    onOpenLogin: () -> Unit,
    onOpenAccountManage: () -> Unit,
    onOpenBattleChronicle: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onOpenGacha: () -> Unit,
    onOpenEnka: () -> Unit,
    onOpenPinnedTool: (String) -> Unit,
    onOpenCharacter: (characterId: String, initialTab: Int) -> Unit,
    onOpenWeapon: (Int) -> Unit,
) {
    val pagerState = rememberPagerState { GsTab.entries.size }
    // Pager prunes offscreen items on save. Keep all five scroll positions across
    // destination changes and recreation, without keeping their UI composed.
    val stateHolder = rememberSaveableStateHolder()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val effects = GsTheme.effects
    val colorScheme = GsTheme.colorScheme

    val selectTab: (Int) -> Unit = { index ->
        coroutineScope.launch {
            if (effects.animationsEnabled) {
                pagerState.animateScrollToPage(index, animationSpec = TabScrollSpec)
            } else {
                pagerState.scrollToPage(index)
            }
        }
    }
    // Only dismiss input on a committed switch. A cancelled swipe keeps the editor active.
    LaunchedEffect(pagerState, focusManager, keyboard) {
        var previous = pagerState.settledPage
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page != previous && (previous == GsTab.Assistant.ordinal || previous == GsTab.Wiki.ordinal)) {
                focusManager.clearFocus(force = true)
                keyboard?.hide()
            }
            previous = page
        }
    }
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            selectTab(requestedTab.ordinal)
            onConsumeRequestedTab()
        }
    }

    val activePlanCountFlow = remember(container) {
        container.buildPlanRepository.observePlans().map { it.size }
    }
    val activePlanCount by activePlanCountFlow.collectAsStateWithLifecycle(initialValue = 0)
    val lastWikiSyncMillis by container.wikiRepository.observeLastSyncTimeMillis()
        .collectAsStateWithLifecycle(initialValue = 0L)
    val syncStatus by container.wikiRepository.syncStatus.collectAsStateWithLifecycle()
    val activeAccount by container.accountRepository.observeActiveAccount()
        .collectAsStateWithLifecycle(initialValue = null)
    val activeAiConfig by container.aiConfigRepository.observeActiveConfig()
        .collectAsStateWithLifecycle(initialValue = null)
    val autoSignInPrefs by container.preferencesStore.autoSignInPrefs
        .collectAsStateWithLifecycle(initialValue = AutoSignInPrefs())
    val reminderPrefs by container.preferencesStore.reminderPrefs
        .collectAsStateWithLifecycle(initialValue = GameReminderPrefs())
    val aiChatOptions by container.preferencesStore.aiChatOptions
        .collectAsStateWithLifecycle(initialValue = AiChatGenerationOptions())
    val activeAiSummary = activeAiConfig?.let { "${it.name} · ${it.model}" } ?: "未配置"

    val navRenderer = remember(effects.blurEnabled) {
        if (Build.VERSION.SDK_INT >= 34 && effects.blurEnabled) {
            runCatching { CouiFloatingRenderer() }.getOrNull()
        } else {
            null
        }
    }
    val navItems = GsTab.entries.map { tab ->
        CouiNavigationItem(
            title = tab.label,
            icon = tab.iconVector(),
            selectedIcon = tab.selectedIconVector(),
        )
    }
    val bottomBarVisible = WindowInsets.imeAnimationTarget.getBottom(density) == 0

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colorScheme.background,
        bottomBar = {
            if (Build.VERSION.SDK_INT >= 34 && effects.blurEnabled && navRenderer != null) {
                NavigationBar(
                    // 17.0.2 reserves two 68.dp action slots even when both actions are null.
                    // Give those empty slots space outside the viewport, keeping native margins.
                    modifier = Modifier.layout { measurable, constraints ->
                        val extra = 136.dp.roundToPx()
                        val bar = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth + extra))
                        layout(constraints.maxWidth, bar.height) { bar.placeRelative(-extra / 2, 0) }
                    },
                    showLabels = true,
                    showSelectionIndicator = true,
                    selectedColor = colorScheme.primary,
                    hapticFeedbackEnabled = effects.animationsEnabled,
                    items = navItems,
                    selectedIndex = pagerState.targetPage,
                    visible = bottomBarVisible,
                    pagerState = pagerState,
                    renderer = navRenderer,
                    onSelection = selectTab,
                )
            } else {
                PlainCouiBottomBar(
                    items = navItems,
                    selectedIndex = pagerState.targetPage,
                    visible = bottomBarVisible,
                    onSelect = selectTab,
                )
            }
        },
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().background(colorScheme.background),
            key = { GsTab.entries[it].name },
            beyondViewportPageCount = 0,
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                snapAnimationSpec = if (effects.animationsEnabled) TabScrollSpec else snap(),
            ),
            pageNestedScrollConnection = TabNestedScrollConnection,
        ) { page ->
            val tab = GsTab.entries[page]
            stateHolder.SaveableStateProvider(tab.name) {
                when (tab) {
                    GsTab.Today -> TodayRoute(
                        wikiRepository = container.wikiRepository,
                        buildPlanRepository = container.buildPlanRepository,
                        accountRepository = container.accountRepository,
                        playerDataRepository = container.playerDataRepository,
                        ownedInventoryFlow = container.preferencesStore.materialInventory,
                        contentPadding = innerPadding,
                        onOpenLogin = onOpenLogin,
                        onOpenAccountManage = onOpenAccountManage,
                        onOpenWiki = { selectTab(GsTab.Wiki.ordinal) },
                        onOpenBuildPlans = onOpenBuildPlans,
                        onOpenCharacter = { id -> onOpenCharacter(id, 0) },
                        onOpenWeapon = onOpenWeapon,
                    )
                    GsTab.Box -> BoxRoute(
                        accountRepository = container.accountRepository,
                        playerDataRepository = container.playerDataRepository,
                        contentPadding = innerPadding,
                        onOpenLogin = onOpenLogin,
                        onOpenCharacterDetail = { id -> onOpenCharacter(id, 4) },
                        onOpenEnka = onOpenEnka,
                        onOpenBattleChronicle = onOpenBattleChronicle,
                        onOpenGacha = onOpenGacha,
                    )
                    GsTab.Wiki -> WikiRoute(
                        isActive = pagerState.settledPage == page,
                        wikiRepository = container.wikiRepository,
                        contentPadding = innerPadding,
                        onOpenCharacter = { id -> onOpenCharacter(id, 0) },
                        onOpenWeapon = onOpenWeapon,
                    )
                    GsTab.Assistant -> AssistantRoute(
                        aiConfigRepository = container.aiConfigRepository,
                        aiChatRepository = container.aiChatRepository,
                        wikiRepository = container.wikiRepository,
                        pinnedToolRepository = container.pinnedGenUiToolRepository,
                        contentPadding = innerPadding,
                        pendingCharacterContext = pendingCharacterContext.takeIf { pagerState.settledPage == page },
                        onConsumeCharacterContext = onConsumeCharacterContext,
                        onOpenAiSettings = onOpenAiSettings,
                        onOpenCharacterDetail = { id -> onOpenCharacter(id, 0) },
                        onOpenWeaponDetail = onOpenWeapon,
                        onOpenPinnedToolFullScreen = onOpenPinnedTool,
                        genUiActionDispatcherFactory = { onSendFollowUp ->
                            container.createGenUiActionDispatcher(
                                onOpenCharacterDetail = { id -> onOpenCharacter(id, 0) },
                                onOpenWeaponDetail = onOpenWeapon,
                                onOpenBuildPlans = onOpenBuildPlans,
                                onOpenGacha = onOpenGacha,
                                onSendFollowUpPrompt = onSendFollowUp,
                            )
                        },
                        generationOptions = aiChatOptions,
                        onSaveGenerationOptions = { updated ->
                            coroutineScope.launch {
                                container.preferencesStore.saveAiChatOptions(updated)
                            }
                        },
                    )
                    GsTab.Profile -> ProfileRoute(
                        contentPadding = innerPadding,
                        themeConfig = themeConfig,
                        onThemeConfigChange = onThemeConfigChange,
                        onOpenCatalog = onOpenCatalog,
                        activePlanCount = activePlanCount,
                        lastWikiSyncMillis = lastWikiSyncMillis,
                        isWikiSyncing = syncStatus is WikiSyncStatus.Syncing,
                        onOpenBuildPlans = onOpenBuildPlans,
                        onSyncWiki = {
                            coroutineScope.launch {
                                container.wikiRepository.forceSyncMetadata()
                                    .onSuccess { container.preloadAllWikiAssets() }
                            }
                        },
                        activeAccount = activeAccount,
                        onOpenAccountManage = onOpenAccountManage,
                        onOpenLogin = onOpenLogin,
                        onOpenBattleChronicle = onOpenBattleChronicle,
                        activeAiSummary = activeAiSummary,
                        onOpenAiSettings = onOpenAiSettings,
                        onOpenGacha = onOpenGacha,
                        onOpenEnka = onOpenEnka,
                        autoSignInPrefs = autoSignInPrefs,
                        onToggleAutoSignIn = { enabled ->
                            coroutineScope.launch {
                                container.setAutoSignInEnabled(enabled)
                            }
                        },
                        reminderPrefs = reminderPrefs,
                        onUpdateReminderPrefs = { updated ->
                            coroutineScope.launch {
                                container.updateReminderPrefs(updated)
                            }
                        },
                        onExportBackupJson = { container.backupManager.exportBackupJson() },
                        onParseBackupJson = { raw -> container.backupManager.parseBackupJson(raw) },
                        onRestoreBackup = { env -> container.backupManager.restoreBackup(env) },
                    )
                }
            }
        }
    }
}

// Keep horizontal drags and flings that began in a child (chips, tables, etc.) there
// even at its boundary. Direct pager drags and vertical app-bar scrolling are unaffected.
internal object TabNestedScrollConnection : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) =
        Offset(available.x, 0f)

    override suspend fun onPostFling(consumed: Velocity, available: Velocity) =
        Velocity(available.x, 0f)
}

@Composable
private fun PlainCouiBottomBar(
    items: List<CouiNavigationItem>,
    selectedIndex: Int,
    visible: Boolean,
    onSelect: (Int) -> Unit,
) {
    val colorScheme = GsTheme.colorScheme
    val isDark = GsTheme.isDark
    val visibility = rememberCouiScaleVisibility(visible)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .couiScaleVisibility(visibility)
            .background(colorScheme.surfaceContainer)
            .windowInsetsPadding(
                WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Bottom),
            )
            .height(64.dp),
    ) {
        if (!visibility.isPresent) return@Box
        Row(
            modifier = Modifier
                .fillMaxSize()
                .then(if (visible) Modifier.selectableGroup() else Modifier.clearAndSetSemantics {}),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                val selected = index == selectedIndex
                val source = remember { MutableInteractionSource() }
                val tint = if (selected) colorScheme.primary else colorScheme.onSurfaceVariantSummary
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CouiCapsuleShape)
                        .couiNavigationFeedback(isDark, source)
                        .selectable(
                            selected = selected,
                            interactionSource = source,
                            indication = null,
                            enabled = visible,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        )
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    CouiIcon(
                        modifier = Modifier.size(24.dp),
                        imageVector = if (selected) item.selectedIcon else item.icon,
                        contentDescription = null,
                        tint = tint,
                    )
                    GsText(
                        text = item.title,
                        style = GsTheme.emphasized(
                            GsTheme.textStyles.footnote2.copy(fontSize = 10.5.sp, lineHeight = 12.sp),
                            if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = tint,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
