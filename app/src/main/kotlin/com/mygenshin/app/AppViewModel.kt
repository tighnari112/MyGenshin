package com.mygenshin.app

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mygenshin.core.database.AppPreferencesStore
import com.mygenshin.core.database.StoredThemePrefs
import com.mygenshin.core.designsystem.theme.GsFontManager
import com.mygenshin.core.designsystem.theme.GsFontPreset
import com.mygenshin.core.designsystem.theme.GsThemeConfig
import com.mygenshin.core.designsystem.theme.GsThemeMode
import com.mygenshin.core.designsystem.theme.gsClampFontWeight
import com.mygenshin.core.model.ElementType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(
    private val appContext: Context,
    private val preferencesStore: AppPreferencesStore,
) : ViewModel() {

    val themeConfig: StateFlow<GsThemeConfig> = preferencesStore.themePrefs
        .map { prefs ->
            GsThemeConfig(
                mode = runCatching { GsThemeMode.valueOf(prefs.modeName) }.getOrDefault(GsThemeMode.System),
                monet = prefs.monet,
                accentElement = prefs.accentElementName?.let { name ->
                    runCatching { ElementType.valueOf(name) }.getOrNull()
                },
                reduceEffects = prefs.reduceEffects,
                fontPreset = runCatching { GsFontPreset.valueOf(prefs.fontPresetName) }
                    .getOrDefault(GsFontPreset.SystemDefault),
                fontWeight = gsClampFontWeight(prefs.fontWeight),
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = GsThemeConfig(),
        )

    init {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                GsFontManager.cleanupRemovedPresets(appContext)
            }
            preferencesStore.themePrefs
                .map { prefs ->
                    runCatching { GsFontPreset.valueOf(prefs.fontPresetName) }
                        .getOrDefault(GsFontPreset.SystemDefault)
                }
                .distinctUntilChanged()
                .collectLatest { preset ->
                    if (preset != GsFontPreset.SystemDefault) {
                        val ready = withContext(Dispatchers.IO) {
                            GsFontManager.isPresetDownloaded(appContext, preset)
                        }
                        if (!ready) {
                            GsFontManager.ensurePresetDownloaded(appContext, preset)
                        }
                    }
                }
        }
    }

    fun updateThemeConfig(config: GsThemeConfig) {
        val normalizedWeight = gsClampFontWeight(config.fontWeight)
        viewModelScope.launch {
            preferencesStore.saveThemePrefs(
                StoredThemePrefs(
                    modeName = config.mode.name,
                    monet = config.monet,
                    accentElementName = config.accentElement?.name,
                    reduceEffects = config.reduceEffects,
                    fontPresetName = config.fontPreset.name,
                    fontWeight = normalizedWeight,
                ),
            )
        }
    }

    companion object {
        fun factory(
            context: Context,
            preferencesStore: AppPreferencesStore,
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    AppViewModel(context.applicationContext, preferencesStore) as T
            }
    }
}
