package com.mygenshin.app

import android.view.RoundedCorner
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mygenshin.core.designsystem.effect.GsBackdrop
import com.mygenshin.core.designsystem.effect.gsBackdropSource
import com.mygenshin.core.designsystem.effect.gsLiquidGlassBar
import com.mygenshin.core.designsystem.effect.rememberGsBackdrop
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.model.AutoSignInPrefs
import com.mygenshin.core.model.WikiSyncStatus
import com.mygenshin.feature.assistant.AssistantRoute
import com.mygenshin.feature.box.BoxRoute
import com.mygenshin.feature.profile.ProfileRoute
import com.mygenshin.feature.today.TodayRoute
import com.mygenshin.feature.wiki.WikiRoute
import kotlin.math.abs
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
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

    Scaffold(
        bottomBar = {
            ConcentricFloatingNavBar(
                current = current,
                backdrop = backdrop,
                onSelect = { current = it },
            )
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

/**
 * Full-width liquid-frosted floating bottom navigation bar with hardware-concentric corners
 * and a spring-physics sliding crystal lens indicator.
 *
 * Reads Android 12+ physical screen bottom corner radius (`RoundedCorner.POSITION_BOTTOM_LEFT`)
 * and subtracts the bar's edge inset so the floating capsule traces the display bezel concentrically.
 */
@Composable
private fun ConcentricFloatingNavBar(
    current: GsTab,
    backdrop: GsBackdrop,
    onSelect: (GsTab) -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val isDark = GsTheme.isDark
    val animationsEnabled = GsTheme.effects.animationsEnabled
    val view = LocalView.current
    val density = LocalDensity.current
    val navInsetsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val horizontalMargin = GsTheme.spacing.pageHorizontal
    val bottomMargin = maxOf(horizontalMargin, navInsetsBottom - 4.dp)
    val barHeight = 64.dp
    val innerHorizontalPad = 6.dp
    val innerVerticalPad = 5.dp

    val screenCornerDp = remember(view, density, navInsetsBottom) {
        val insets = view.rootWindowInsets
        val cornerPx = insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius
            ?: insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius
            ?: 0
        if (cornerPx > 0) with(density) { cornerPx.toDp() } else 44.dp
    }
    val concentricRadius = (screenCornerDp - horizontalMargin).coerceIn(22.dp, barHeight / 2)
    val pillRadius = (concentricRadius - innerVerticalPad).coerceAtLeast(18.dp)
    val pillShape = RoundedCornerShape(pillRadius)

    val tabs = GsTab.entries
    val selectedIndex = current.ordinal
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = if (animationsEnabled) {
            spring(
                dampingRatio = 0.74f,
                stiffness = Spring.StiffnessMediumLow,
            )
        } else {
            snap()
        },
        label = "navPillIndex",
    )
    val travelFraction = abs(animatedIndex - selectedIndex.toFloat()).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = horizontalMargin, end = horizontalMargin, bottom = bottomMargin),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .gsLiquidGlassBar(
                    backdrop = backdrop,
                    cornerRadius = concentricRadius,
                )
                .padding(horizontal = innerHorizontalPad, vertical = innerVerticalPad),
        ) {
            val slotWidth = maxWidth / tabs.size
            val slotWidthPx = with(density) { slotWidth.toPx() }
            val pillSurfaceBrush = Brush.verticalGradient(
                colorStops = if (isDark) {
                    arrayOf(
                        0.0f to Color.White.copy(alpha = 0.21f),
                        0.52f to colorScheme.primary.copy(alpha = 0.22f),
                        1.0f to Color.White.copy(alpha = 0.08f),
                    )
                } else {
                    arrayOf(
                        0.0f to Color.White.copy(alpha = 0.88f),
                        0.58f to Color.White.copy(alpha = 0.62f),
                        1.0f to colorScheme.primary.copy(alpha = 0.14f),
                    )
                },
            )
            val pillBorderBrush = Brush.verticalGradient(
                colorStops = if (isDark) {
                    arrayOf(
                        0.0f to Color.White.copy(alpha = 0.38f),
                        0.5f to colorScheme.primary.copy(alpha = 0.22f),
                        1.0f to Color.White.copy(alpha = 0.08f),
                    )
                } else {
                    arrayOf(
                        0.0f to Color.White.copy(alpha = 0.96f),
                        0.6f to Color.White.copy(alpha = 0.45f),
                        1.0f to colorScheme.primary.copy(alpha = 0.18f),
                    )
                },
            )

            // Sliding crystal glass lens indicator
            Box(
                modifier = Modifier
                    .width(slotWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        translationX = animatedIndex * slotWidthPx
                        scaleX = 1f + travelFraction * 0.12f
                        scaleY = 1f - travelFraction * 0.04f
                    }
                    .clip(pillShape)
                    .background(pillSurfaceBrush, pillShape)
                    .border(width = 0.9.dp, brush = pillBorderBrush, shape = pillShape),
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEach { tab ->
                    val selected = tab == current
                    val interactionSource = remember { MutableInteractionSource() }
                    val pressed by interactionSource.collectIsPressedAsState()
                    val unselectedColor = colorScheme.onSurface.copy(
                        alpha = if (isDark) 0.68f else 0.60f,
                    )
                    val itemColor by animateColorAsState(
                        targetValue = if (selected) colorScheme.primary else unselectedColor,
                        animationSpec = if (animationsEnabled) tween(180) else snap(),
                        label = "navTabColor",
                    )
                    val contentScale by animateFloatAsState(
                        targetValue = when {
                            pressed -> 0.91f
                            selected -> 1.05f
                            else -> 1f
                        },
                        animationSpec = if (animationsEnabled) {
                            spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium)
                        } else {
                            snap()
                        },
                        label = "navTabScale",
                    )
                    val iconLift by animateDpAsState(
                        targetValue = if (selected) (-0.5).dp else 0.dp,
                        animationSpec = if (animationsEnabled) {
                            spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium)
                        } else {
                            snap()
                        },
                        label = "navTabLift",
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(pillShape)
                            .semantics { this.selected = selected }
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                                onClick = { onSelect(tab) },
                            )
                            .graphicsLayer {
                                scaleX = contentScale
                                scaleY = contentScale
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    ) {
                        Icon(
                            painter = rememberSymbolPainter(
                                symbol = tab.symbol,
                                weight = if (selected) SymbolWeights.Medium else SymbolWeights.Regular,
                            ),
                            contentDescription = tab.label,
                            tint = itemColor,
                            modifier = Modifier
                                .size(23.dp)
                                .offset(y = iconLift),
                        )
                        Text(
                            text = tab.label,
                            style = GsTheme.emphasized(
                                MiuixTheme.textStyles.footnote2.copy(fontSize = 10.5.sp, lineHeight = 12.sp),
                                if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = itemColor,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
