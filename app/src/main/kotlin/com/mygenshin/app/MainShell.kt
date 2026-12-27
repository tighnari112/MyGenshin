package com.mygenshin.app

import android.os.Build
import android.view.RoundedCorner
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiGlassPanel
import com.itos.coui.effect.couiNavigationFeedback
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.Scaffold
import com.itos.coui.messageinput.CouiMessageInputBarDefaults
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.couiScaleVisibility
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.motion.rememberCouiScaleVisibility
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.shape.CouiShape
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
import kotlin.math.abs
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
    var current by rememberSaveable { mutableStateOf(GsTab.Today) }
    val stateHolder = rememberSaveableStateHolder()
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val effects = GsTheme.effects
    val colorScheme = GsTheme.colorScheme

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
        .collectAsStateWithLifecycle(initialValue = GameReminderPrefs())
    val aiChatOptions by container.preferencesStore.aiChatOptions
        .collectAsStateWithLifecycle(initialValue = AiChatGenerationOptions())
    val activeAiSummary = activeAiConfig?.let { "${it.name} · ${it.model}" } ?: "未配置"

    // Stable standalone renderer for full-width COUI liquid-glass 5-tab capsule on API 34+
    val navRenderer = remember {
        if (Build.VERSION.SDK_INT >= 34) {
            runCatching { CouiFloatingRenderer.standalone() }.getOrNull()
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
                FullWidthCouiGlassNavBar(
                    items = navItems,
                    selectedIndex = current.ordinal,
                    visible = bottomBarVisible,
                    renderer = navRenderer,
                    onSelection = { idx ->
                        current = GsTab.entries[idx.coerceIn(0, GsTab.entries.lastIndex)]
                    },
                )
            } else {
                PlainCouiBottomBar(
                    items = navItems,
                    selectedIndex = current.ordinal,
                    visible = bottomBarVisible,
                    onSelect = { idx ->
                        current = GsTab.entries[idx.coerceIn(0, GsTab.entries.lastIndex)]
                    },
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colorScheme.background),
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
 * Full-width ColorOS 17 liquid-glass 5-tab navigation capsule built directly on COUI-Kit's
 * native `couiGlassPanel` shader (`CouiNavigationBarDefaults.material` + `CouiCapsuleShape`),
 * avoiding COUI `NavigationBar`'s hardcoded `136.dp` left/right FAB reservation while keeping
 * genuine ColorOS 17 refraction, contour glow, drag-to-scrub haptics, and a spring-physics
 * sliding crystal selection pill aligned concentrically with the display bezel.
 */
@androidx.annotation.RequiresApi(34)
@Composable
private fun FullWidthCouiGlassNavBar(
    items: List<CouiNavigationItem>,
    selectedIndex: Int,
    visible: Boolean,
    renderer: CouiFloatingRenderer,
    onSelection: (Int) -> Unit,
) {
    val isDark = GsTheme.isDark
    val colorScheme = GsTheme.colorScheme
    val effects = GsTheme.effects
    val view = LocalView.current
    val density = LocalDensity.current
    val navInsetsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val visibility = rememberCouiScaleVisibility(visible)

    val horizontalMargin = GsTheme.spacing.pageHorizontal
    val bottomMargin = maxOf(horizontalMargin, navInsetsBottom - 2.dp)
    val barHeight = 62.dp
    val innerPadH = 5.dp
    val innerPadV = 5.dp

    val screenCornerDp = remember(view, density, navInsetsBottom) {
        val insets = view.rootWindowInsets
        val cornerPx = insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius
            ?: insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius
            ?: 0
        if (cornerPx > 0) with(density) { cornerPx.toDp() } else 44.dp
    }
    val concentricRadius = (screenCornerDp - horizontalMargin).coerceIn(24.dp, barHeight / 2)
    val barShape = CouiShape(concentricRadius, cornerWeight = 2f)
    val pillShape = CouiShape((concentricRadius - innerPadV).coerceAtLeast(20.dp))

    var scrubbingIndex by remember { mutableIntStateOf(-1) }
    val activeIndex = if (scrubbingIndex in items.indices) scrubbingIndex else selectedIndex

    val animatedIndex by animateFloatAsState(
        targetValue = activeIndex.toFloat(),
        animationSpec = if (effects.animationsEnabled) {
            spring(dampingRatio = 0.76f, stiffness = Spring.StiffnessMediumLow)
        } else {
            snap()
        },
        label = "couiNavPillIndex",
    )
    val travelFraction = abs(animatedIndex - activeIndex.toFloat()).coerceIn(0f, 1f)

    val navMaterial = CouiNavigationBarDefaults.material(dark = isDark)
    val navShadow = remember(isDark, density.density, effects.contourGlowEnabled) {
        CouiMessageInputBarDefaults.shadow(
            dark = isDark,
            density = density.density,
            contourGlowEnabled = effects.contourGlowEnabled,
        )
    }

    val barPress = rememberCouiPressMotion()
    val (barLightInput, barLightDraw) = rememberCouiSpotlight(
        interactive = visible && effects.animationsEnabled && effects.contourGlowEnabled,
        preset = SpotlightPreset.TranslucentLarge1,
        dark = isDark,
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .couiScaleVisibility(visibility)
            .padding(start = horizontalMargin, end = horizontalMargin, top = 8.dp, bottom = bottomMargin),
    ) {
        if (!visibility.isPresent) return@Box
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .graphicsLayer {
                    if (effects.animationsEnabled) {
                        val s = 1f - (1f - barPress.scale.value) * 0.35f
                        scaleX = s
                        scaleY = s
                    }
                }
                .couiPressMotion(barPress, enabled = visible && effects.animationsEnabled)
                .then(barLightInput)
                .couiGlassPanel(
                    renderer = renderer,
                    dark = isDark,
                    shape = barShape,
                    material = navMaterial,
                    shadow = navShadow,
                    contourGlowEnabled = effects.contourGlowEnabled,
                )
                .drawWithContent {
                    drawContent()
                    barLightDraw?.invoke(this)
                }
                .padding(horizontal = innerPadH, vertical = innerPadV),
        ) {
            val slotWidth = maxWidth / items.size
            val slotWidthPx = with(density) { slotWidth.toPx() }.coerceAtLeast(1f)
            val indicatorColor = if (isDark) {
                Color.White.copy(alpha = 0.14f)
            } else {
                Color.Black.copy(alpha = 0.065f)
            }

            // Sliding translucent selection pill (ColorOS 17 NavigationBar indicator style)
            Box(
                modifier = Modifier
                    .width(slotWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        translationX = animatedIndex * slotWidthPx
                        scaleX = 1f + travelFraction * 0.10f
                        scaleY = 1f - travelFraction * 0.03f
                    }
                    .clip(pillShape)
                    .background(indicatorColor, pillShape),
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(items.size, visible, slotWidthPx, effects.animationsEnabled) {
                        if (!visible) return@pointerInput
                        var dragX = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                dragX = offset.x
                                val idx = (dragX / slotWidthPx).toInt().coerceIn(0, items.lastIndex)
                                scrubbingIndex = idx
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                dragX = (dragX + dragAmount).coerceIn(0f, size.width.toFloat())
                                val idx = (dragX / slotWidthPx).toInt().coerceIn(0, items.lastIndex)
                                if (idx != scrubbingIndex) {
                                    scrubbingIndex = idx
                                    view.performCouiHapticFeedback(
                                        CouiHapticFeedback.Switch,
                                        effects.animationsEnabled,
                                    )
                                }
                            },
                            onDragEnd = {
                                val target = scrubbingIndex
                                scrubbingIndex = -1
                                if (target in items.indices && target != selectedIndex) {
                                    onSelection(target)
                                }
                            },
                            onDragCancel = {
                                scrubbingIndex = -1
                            },
                        )
                    }
                    .then(if (visible) Modifier.selectableGroup() else Modifier.clearAndSetSemantics {}),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, item ->
                    val selected = index == activeIndex
                    val source = remember { MutableInteractionSource() }
                    val pressed by source.collectIsPressedAsState()
                    val unselectedColor = (if (isDark) Color.White else Color.Black).copy(alpha = 0.62f)
                    val itemColor by animateColorAsState(
                        targetValue = if (selected) colorScheme.primary else unselectedColor,
                        animationSpec = if (effects.animationsEnabled) tween(160) else snap(),
                        label = "couiNavTabColor",
                    )
                    val scale by animateFloatAsState(
                        targetValue = if (pressed) 0.90f else 1f,
                        animationSpec = if (effects.animationsEnabled) {
                            spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium)
                        } else {
                            snap()
                        },
                        label = "couiNavTabScale",
                    )
                    val lift by animateDpAsState(
                        targetValue = if (selected) (-0.5).dp else 0.dp,
                        animationSpec = if (effects.animationsEnabled) {
                            spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)
                        } else {
                            snap()
                        },
                        label = "couiNavTabLift",
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(pillShape)
                            .selectable(
                                selected = selected,
                                interactionSource = source,
                                indication = null,
                                enabled = visible,
                                role = Role.Tab,
                                onClick = { onSelection(index) },
                            )
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    ) {
                        CouiIcon(
                            modifier = Modifier
                                .size(23.dp)
                                .offset(y = lift),
                            imageVector = if (selected) item.selectedIcon else item.icon,
                            contentDescription = null,
                            tint = itemColor,
                        )
                        GsText(
                            text = item.title,
                            style = GsTheme.emphasized(
                                GsTheme.textStyles.footnote2.copy(fontSize = 10.5.sp, lineHeight = 12.sp),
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
