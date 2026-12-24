package com.mygenshin.app

import androidx.lifecycle.ViewModel
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AppViewModel : ViewModel() {
    private val _themeConfig = MutableStateFlow(GsThemeConfig())
    val themeConfig: StateFlow<GsThemeConfig> = _themeConfig.asStateFlow()

    fun updateThemeConfig(config: GsThemeConfig) {
        _themeConfig.value = config
    }
}
