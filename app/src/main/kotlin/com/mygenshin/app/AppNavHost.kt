package com.mygenshin.app

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.feature.box.EnkaShowcaseRoute
import com.mygenshin.feature.profile.AccountLoginRoute
import com.mygenshin.feature.profile.AccountManageRoute
import com.mygenshin.feature.profile.AiSettingsRoute
import com.mygenshin.feature.profile.BattleChronicleRoute
import com.mygenshin.feature.profile.BuildPlanRoute
import com.mygenshin.feature.profile.CatalogRoute
import com.mygenshin.feature.profile.GachaRoute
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
data object EnkaShowcaseDestination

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
fun AppNavHost(
    container: AppContainer,
    config: GsThemeConfig,
    onThemeConfigChange: (GsThemeConfig) -> Unit,
) {
    val navController = rememberNavController()
    var pendingCharacterContext by remember { mutableStateOf<Pair<String, String>?>(null) }
    var requestedTab by remember { mutableStateOf<GsTab?>(null) }

    NavHost(
        navController = navController,
        startDestination = MainDestination,
        enterTransition = {
            slideInHorizontally(
                initialOffsetX = { fullWidth -> fullWidth },
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
        },
        exitTransition = {
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> -fullWidth / 4 },
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
        },
        popEnterTransition = {
            slideInHorizontally(
                initialOffsetX = { fullWidth -> -fullWidth / 4 },
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
        },
        popExitTransition = {
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> fullWidth },
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
        },
        predictivePopEnterTransition = { _ ->
            slideInHorizontally(
                initialOffsetX = { fullWidth -> -fullWidth / 4 },
                animationSpec = tween(durationMillis = 320, easing = LinearEasing),
            )
        },
        predictivePopExitTransition = { _ ->
            slideOutHorizontally(
                targetOffsetX = { fullWidth -> fullWidth },
                animationSpec = tween(durationMillis = 320, easing = LinearEasing),
            )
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
            CatalogRoute(
                themeConfig = config,
                onThemeConfigChange = onThemeConfigChange,
                onBack = { navController.popBackStack() },
            )
        }
        composable<BuildPlansDestination> {
            BuildPlanRoute(
                buildPlanRepository = container.buildPlanRepository,
                onBack = { navController.popBackStack() },
                onOpenCharacter = { characterId ->
                    navController.navigate(CharacterDetailDestination(characterId = characterId))
                },
                onOpenWeapon = { weaponId ->
                    navController.navigate(WeaponDetailDestination(weaponId = weaponId))
                },
            )
        }
        composable<AccountLoginDestination> {
            AccountLoginRoute(
                accountRepository = container.accountRepository,
                onBack = { navController.popBackStack() },
                onLoginSuccess = { navController.popBackStack() },
            )
        }
        composable<AccountManageDestination> {
            AccountManageRoute(
                accountRepository = container.accountRepository,
                onBack = { navController.popBackStack() },
                onAddAccount = { navController.navigate(AccountLoginDestination) },
            )
        }
        composable<BattleChronicleDestination> {
            BattleChronicleRoute(
                accountRepository = container.accountRepository,
                playerDataRepository = container.playerDataRepository,
                onBack = { navController.popBackStack() },
                onOpenLogin = { navController.navigate(AccountLoginDestination) },
            )
        }
        composable<AiSettingsDestination> {
            AiSettingsRoute(
                aiConfigRepository = container.aiConfigRepository,
                onBack = { navController.popBackStack() },
            )
        }
        composable<GachaDestination> {
            GachaRoute(
                gachaRepository = container.gachaRepository,
                onBack = { navController.popBackStack() },
            )
        }
        composable<EnkaShowcaseDestination> {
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
        composable<CharacterDetailDestination> { backStackEntry ->
            val route = backStackEntry.toRoute<CharacterDetailDestination>()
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
        composable<WeaponDetailDestination> { backStackEntry ->
            val route = backStackEntry.toRoute<WeaponDetailDestination>()
            WeaponDetailRoute(
                weaponId = route.weaponId,
                wikiRepository = container.wikiRepository,
                buildPlanRepository = container.buildPlanRepository,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
