package com.mygenshin.app

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.mygenshin.core.designsystem.effect.LocalGsOverlayBackdrop
import com.mygenshin.core.designsystem.effect.gsBackdropSource
import com.mygenshin.core.designsystem.effect.rememberGsBackdrop
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.feature.assistant.PinnedToolRoute
import com.mygenshin.feature.box.EnkaShowcaseRoute
import com.mygenshin.feature.profile.AccountLoginRoute
import com.mygenshin.feature.profile.AccountManageRoute
import com.mygenshin.feature.profile.AiSettingsRoute
import com.mygenshin.feature.profile.BattleChronicleRoute
import com.mygenshin.feature.profile.BuildPlanRoute
import com.mygenshin.feature.profile.CatalogRoute
import com.mygenshin.feature.profile.GachaRoute
import com.mygenshin.feature.profile.WishPlannerRoute
import com.mygenshin.feature.wiki.CharacterDetailRoute
import com.mygenshin.feature.wiki.WeaponDetailRoute
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Serializable
data object MainDestination

@Serializable
data object CatalogDestination

@Serializable
data object BuildPlansDestination

@Serializable
data object AccountLoginDestination

@Serializable
data object AccountManageDestination

@Serializable
data object BattleChronicleDestination

@Serializable
data object AiSettingsDestination

@Serializable
data object GachaDestination

@Serializable
data class WishPlannerDestination(
    val selectedUid: String? = null,
)

@Serializable
data object EnkaShowcaseDestination

@Serializable
data class PinnedToolDestination(
    val toolId: String,
)

@Serializable
data class CharacterDetailDestination(
    val characterId: String,
    val initialTab: Int = 0,
)

@Serializable
data class WeaponDetailDestination(
    val weaponId: Int,
)

@Composable
private fun SecondaryScreenContainer(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .shadow(elevation = 16.dp, clip = false)
            .background(MiuixTheme.colorScheme.surface),
    ) {
        content()
    }
}

@Composable
fun AppNavHost(
    container: AppContainer,
    config: GsThemeConfig,
    onThemeConfigChange: (GsThemeConfig) -> Unit,
) {
    val navController = rememberNavController()
    var pendingCharacterContext by remember { mutableStateOf<Pair<String, String>?>(null) }
    var requestedTab by remember { mutableStateOf<GsTab?>(null) }
    val overlayBackdrop = rememberGsBackdrop()

    CompositionLocalProvider(LocalGsOverlayBackdrop provides overlayBackdrop) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Black,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { _ ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .gsBackdropSource(overlayBackdrop)
                    .background(Color.Black),
            ) {
                val animationsEnabled = !config.reduceEffects
                NavHost(
            navController = navController,
            startDestination = MainDestination,
            enterTransition = {
                if (!animationsEnabled) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> fullWidth },
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                    )
                }
            },
            exitTransition = {
                if (!animationsEnabled) {
                    ExitTransition.None
                } else {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> -fullWidth / 4 },
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                    ) + fadeOut(
                        targetAlpha = 0.86f,
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                    )
                }
            },
            popEnterTransition = {
                if (!animationsEnabled) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> -fullWidth / 4 },
                        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                    ) + fadeIn(
                        initialAlpha = 0.86f,
                        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                    )
                }
            },
            popExitTransition = {
                if (!animationsEnabled) {
                    ExitTransition.None
                } else {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> fullWidth },
                        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
                    )
                }
            },
            predictivePopEnterTransition = { _ ->
                if (!animationsEnabled) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> -fullWidth / 4 },
                        animationSpec = tween(durationMillis = 320, easing = LinearEasing),
                    ) + fadeIn(
                        initialAlpha = 0.85f,
                        animationSpec = tween(durationMillis = 320, easing = LinearEasing),
                    )
                }
            },
            predictivePopExitTransition = { _ ->
                if (!animationsEnabled) {
                    ExitTransition.None
                } else {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> fullWidth },
                        animationSpec = tween(durationMillis = 320, easing = LinearEasing),
                    )
                }
            },
        ) {
            composable<MainDestination> {
                MainShell(
                    container = container,
                    themeConfig = config,
                    onThemeConfigChange = onThemeConfigChange,
                    requestedTab = requestedTab,
                    onConsumeRequestedTab = { requestedTab = null },
                    pendingCharacterContext = pendingCharacterContext,
                    onConsumeCharacterContext = { pendingCharacterContext = null },
                    onOpenCatalog = { navController.navigate(CatalogDestination) },
                    onOpenBuildPlans = { navController.navigate(BuildPlansDestination) },
                    onOpenLogin = { navController.navigate(AccountLoginDestination) },
                    onOpenAccountManage = { navController.navigate(AccountManageDestination) },
                    onOpenBattleChronicle = { navController.navigate(BattleChronicleDestination) },
                    onOpenAiSettings = { navController.navigate(AiSettingsDestination) },
                    onOpenGacha = { navController.navigate(GachaDestination) },
                    onOpenEnka = { navController.navigate(EnkaShowcaseDestination) },
                    onOpenPinnedTool = { toolId ->
                        navController.navigate(PinnedToolDestination(toolId = toolId))
                    },
                    onOpenCharacter = { characterId, initialTab ->
                        navController.navigate(
                            CharacterDetailDestination(
                                characterId = characterId,
                                initialTab = initialTab,
                            ),
                        )
                    },
                    onOpenWeapon = { weaponId ->
                        navController.navigate(WeaponDetailDestination(weaponId = weaponId))
                    },
                )
            }
            composable<CatalogDestination> {
                SecondaryScreenContainer {
                    CatalogRoute(
                        themeConfig = config,
                        onThemeConfigChange = onThemeConfigChange,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable<BuildPlansDestination> {
                SecondaryScreenContainer {
                    BuildPlanRoute(
                        buildPlanRepository = container.buildPlanRepository,
                        wikiRepository = container.wikiRepository,
                        ownedInventoryFlow = container.preferencesStore.materialInventory,
                        onUpdateOwnedCount = { materialId, count ->
                            container.preferencesStore.updateMaterialOwnedCount(materialId, count)
                        },
                        onClearInventory = {
                            container.preferencesStore.saveMaterialInventory(emptyMap())
                        },
                        onBack = { navController.popBackStack() },
                        onOpenCharacter = { characterId ->
                            navController.navigate(CharacterDetailDestination(characterId = characterId))
                        },
                        onOpenWeapon = { weaponId ->
                            navController.navigate(WeaponDetailDestination(weaponId = weaponId))
                        },
                    )
                }
            }
            composable<AccountLoginDestination> {
                SecondaryScreenContainer {
                    AccountLoginRoute(
                        accountRepository = container.accountRepository,
                        onBack = { navController.popBackStack() },
                        onLoginSuccess = { navController.popBackStack() },
                    )
                }
            }
            composable<AccountManageDestination> {
                SecondaryScreenContainer {
                    AccountManageRoute(
                        accountRepository = container.accountRepository,
                        onBack = { navController.popBackStack() },
                        onAddAccount = { navController.navigate(AccountLoginDestination) },
                    )
                }
            }
            composable<BattleChronicleDestination> {
                SecondaryScreenContainer {
                    BattleChronicleRoute(
                        accountRepository = container.accountRepository,
                        playerDataRepository = container.playerDataRepository,
                        onBack = { navController.popBackStack() },
                        onOpenLogin = { navController.navigate(AccountLoginDestination) },
                    )
                }
            }
            composable<AiSettingsDestination> {
                SecondaryScreenContainer {
                    AiSettingsRoute(
                        aiConfigRepository = container.aiConfigRepository,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable<GachaDestination> {
                SecondaryScreenContainer {
                    GachaRoute(
                        gachaRepository = container.gachaRepository,
                        onBack = { navController.popBackStack() },
                        onOpenWishPlanner = { uid ->
                            navController.navigate(WishPlannerDestination(selectedUid = uid))
                        },
                    )
                }
            }
            composable<WishPlannerDestination> { backStackEntry ->
                val route = backStackEntry.toRoute<WishPlannerDestination>()
                SecondaryScreenContainer {
                    WishPlannerRoute(
                        gachaRepository = container.gachaRepository,
                        selectedUid = route.selectedUid,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable<EnkaShowcaseDestination> {
                SecondaryScreenContainer {
                    EnkaShowcaseRoute(
                        enkaRepository = container.enkaRepository,
                        onBack = { navController.popBackStack() },
                        onOpenCharacterDetail = { characterId ->
                            navController.navigate(
                                CharacterDetailDestination(
                                    characterId = characterId,
                                    initialTab = 0,
                                ),
                            )
                        },
                    )
                }
            }
            composable<PinnedToolDestination> { backStackEntry ->
                val route = backStackEntry.toRoute<PinnedToolDestination>()
                SecondaryScreenContainer {
                    PinnedToolRoute(
                        toolId = route.toolId,
                        pinnedToolRepository = container.pinnedGenUiToolRepository,
                        wikiRepository = container.wikiRepository,
                        genUiActionDispatcher = remember(container, navController) {
                            container.createGenUiActionDispatcher(
                                onOpenCharacterDetail = { id ->
                                    navController.navigate(CharacterDetailDestination(characterId = id))
                                },
                                onOpenWeaponDetail = { id ->
                                    navController.navigate(WeaponDetailDestination(weaponId = id))
                                },
                                onOpenBuildPlans = { navController.navigate(BuildPlansDestination) },
                                onOpenGacha = { navController.navigate(GachaDestination) },
                                onSendFollowUpPrompt = {},
                            )
                        },
                        onOpenCharacterDetail = { id ->
                            navController.navigate(CharacterDetailDestination(characterId = id))
                        },
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable<CharacterDetailDestination> { backStackEntry ->
                val route = backStackEntry.toRoute<CharacterDetailDestination>()
                SecondaryScreenContainer {
                    CharacterDetailRoute(
                        characterId = route.characterId,
                        wikiRepository = container.wikiRepository,
                        buildPlanRepository = container.buildPlanRepository,
                        themeConfig = config,
                        onBack = { navController.popBackStack() },
                        initialTab = route.initialTab,
                        accountRepository = container.accountRepository,
                        playerDataRepository = container.playerDataRepository,
                        onAskAssistant = { characterId, characterName ->
                            pendingCharacterContext = characterId to characterName
                            requestedTab = GsTab.Assistant
                            navController.popBackStack(MainDestination, inclusive = false)
                        },
                    )
                }
            }
            composable<WeaponDetailDestination> { backStackEntry ->
                val route = backStackEntry.toRoute<WeaponDetailDestination>()
                SecondaryScreenContainer {
                    WeaponDetailRoute(
                        weaponId = route.weaponId,
                        wikiRepository = container.wikiRepository,
                        buildPlanRepository = container.buildPlanRepository,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
                }
            }
        }
    }
}
