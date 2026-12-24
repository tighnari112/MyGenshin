package com.mygenshin.app

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.feature.profile.CatalogRoute
import kotlinx.serialization.Serializable

@Serializable
data object MainDestination

@Serializable
data object CatalogDestination

@Composable
fun AppNavHost(
    config: GsThemeConfig,
    onThemeConfigChange: (GsThemeConfig) -> Unit,
) {
    val navController = rememberNavController()
    NavHost(
        navController = navController,
        startDestination = MainDestination,
    ) {
        composable<MainDestination> {
            MainShell(
                themeConfig = config,
                onThemeConfigChange = onThemeConfigChange,
                onOpenCatalog = { navController.navigate(CatalogDestination) },
            )
        }
        composable<CatalogDestination> {
            CatalogRoute(
                themeConfig = config,
                onThemeConfigChange = onThemeConfigChange,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
