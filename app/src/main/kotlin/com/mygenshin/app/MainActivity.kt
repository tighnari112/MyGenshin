package com.mygenshin.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.genui.renderer.LocalGenUiScriptExecutor

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val container = (application as MyGenshinApplication).container
            val appViewModel: AppViewModel = viewModel(
                factory = AppViewModel.factory(applicationContext, container.preferencesStore),
            )
            val config by appViewModel.themeConfig.collectAsStateWithLifecycle()
            GsTheme(config = config) {
                val isDark = GsTheme.isDark
                LaunchedEffect(isDark) {
                    this@MainActivity.enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.auto(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        ) { isDark },
                        navigationBarStyle = SystemBarStyle.auto(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        ) { isDark },
                    )
                }
                CompositionLocalProvider(
                    LocalGenUiScriptExecutor provides container.genUiScriptExecutor,
                ) {
                    AppNavHost(
                        container = container,
                        config = config,
                        onThemeConfigChange = appViewModel::updateThemeConfig,
                    )
                }
            }
        }
    }
}
