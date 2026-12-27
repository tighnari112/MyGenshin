package com.mygenshin.app

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.mygenshin.core.designsystem.effect.ProvideGsWindowBackdrop
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.gsShape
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
private fun AnimatedContentScope.SecondaryScreenContainer(content: @Composable () -> Unit) {
    val surface = if (GsTheme.effects.animationsEnabled) {
        // Use the destination transition itself so cancelled back gestures unwind
        // the outline with the page. At rest no corners or shadow are visible.
        val distance by transition.animateFloat(
            transitionSpec = { tween(PageDurationMillis, easing = LinearEasing) },
            label = "Page outline",
        ) { if (it == EnterExitState.Visible) 0f else 1f }
        Modifier.graphicsLayer {
            val amount = (distance * 4f).coerceIn(0f, 1f)
            clip = amount > 0f
            shape = gsShape(24.dp * amount)
            shadowElevation = 10.dp.toPx() * amount
        }
    } else {
        Modifier
    }
    Box(Modifier.fillMaxSize().then(surface).background(GsTheme.colorScheme.background)) {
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

    ProvideGsWindowBackdrop { windowSource ->
        val animationsEnabled = !config.reduceEffects
        NavHost(
            modifier = Modifier.fillMaxSize().then(windowSource).background(GsTheme.colorScheme.background),
            navController = navController,
            startDestination = MainDestination,
            enterTransition = { if (animationsEnabled) PageMotion.pushEnter else EnterTransition.None },
            exitTransition = { if (animationsEnabled) PageMotion.pushExit else ExitTransition.None },
            popEnterTransition = { if (animationsEnabled) PageMotion.popEnter else EnterTransition.None },
            popExitTransition = { if (animationsEnabled) PageMotion.popExit else ExitTransition.None },
            predictivePopEnterTransition = { edge ->
                if (animationsEnabled) PageMotion.predictiveEnter(edge) else EnterTransition.None
            },
            predictivePopExitTransition = { edge ->
                if (animationsEnabled) PageMotion.predictiveExit(edge) else ExitTransition.None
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
                        accountRepository = container.accountRepository,
                        onOpenLogin = { navController.navigate(AccountLoginDestination) },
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
