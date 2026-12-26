package com.mygenshin.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mygenshin.core.designsystem.effect.gsBackdropSource
import com.mygenshin.core.designsystem.effect.gsFrostedSurface
import com.mygenshin.core.designsystem.effect.rememberGsBackdrop
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.model.AutoSignInPrefs
import com.mygenshin.core.model.WikiSyncStatus
import com.mygenshin.feature.assistant.AssistantRoute
import com.mygenshin.feature.box.BoxRoute
import com.mygenshin.feature.profile.ProfileRoute
import com.mygenshin.feature.today.TodayRoute
import com.mygenshin.feature.wiki.WikiRoute
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

enum class GsTab(val label: String, val symbol: VariableSymbol) {
    Today("今日", GsIcons.TabToday),
    Box("角色", GsIcons.TabBox),
    Wiki("图鉴", GsIcons.TabWiki),
    Assistant("助手", GsIcons.TabAssistant),
    Profile("我的", GsIcons.TabProfile),
}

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
    var current by rememberSaveable { mutableStateOf(GsTab.Today) }
    val stateHolder = rememberSaveableStateHolder()
    val backdrop = rememberGsBackdrop()
    val coroutineScope = rememberCoroutineScope()
    val vectors = remember {
        GsTab.entries.associateWith { tab ->
            tab.symbol.toImageVector(weight = SymbolWeights.Medium)
        }
    }

    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            current = requestedTab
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
        .collectAsStateWithLifecycle(initialValue = com.mygenshin.core.model.GameReminderPrefs())
    val aiChatOptions by container.preferencesStore.aiChatOptions
        .collectAsStateWithLifecycle(initialValue = com.mygenshin.core.model.AiChatGenerationOptions())
    val activeAiSummary = activeAiConfig?.let { "${it.name} · ${it.model}" } ?: "未配置"

    val floatingBarShape = RoundedCornerShape(32.dp)
    Scaffold(
        bottomBar = {
            FloatingNavigationBar(
                modifier = Modifier
                    .gsFrostedSurface(backdrop, floatingBarShape)
                    .border(
                        width = 0.75.dp,
                        color = MiuixTheme.colorScheme.outline.copy(alpha = 0.45f),
                        shape = floatingBarShape,
                    ),
                color = Color.Transparent,
                cornerRadius = 32.dp,
                showDivider = false,
            ) {
                GsTab.entries.forEach { tab ->
                    FloatingNavigationBarItem(
                        selected = tab == current,
                        onClick = { current = tab },
                        icon = vectors.getValue(tab),
                        label = tab.label,
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .gsBackdropSource(backdrop)
                .background(MiuixTheme.colorScheme.surface),
        ) {
            stateHolder.SaveableStateProvider(current.name) {
                when (current) {
                    GsTab.Today -> TodayRoute(
                        wikiRepository = container.wikiRepository,
                        buildPlanRepository = container.buildPlanRepository,
                        accountRepository = container.accountRepository,
                        playerDataRepository = container.playerDataRepository,
                        ownedInventoryFlow = container.preferencesStore.materialInventory,
                        contentPadding = innerPadding,
                        onOpenLogin = onOpenLogin,
                        onOpenAccountManage = onOpenAccountManage,
                        onOpenWiki = { current = GsTab.Wiki },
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
                        pendingCharacterContext = pendingCharacterContext,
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
