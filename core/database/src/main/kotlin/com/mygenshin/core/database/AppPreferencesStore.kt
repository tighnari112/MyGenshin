package com.mygenshin.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.myGenshinPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mygenshin_preferences",
)

data class StoredThemePrefs(
    val modeName: String = "System",
    val monet: Boolean = false,
    val accentElementName: String? = null,
    val reduceEffects: Boolean = false,
)

class AppPreferencesStore(context: Context) {
    private val dataStore = context.applicationContext.myGenshinPrefsDataStore

    val themePrefs: Flow<StoredThemePrefs> = dataStore.data.map { prefs ->
        StoredThemePrefs(
            modeName = prefs[KEY_THEME_MODE] ?: "System",
            monet = prefs[KEY_THEME_MONET] ?: false,
            accentElementName = prefs[KEY_THEME_ACCENT]?.takeIf { it.isNotBlank() },
            reduceEffects = prefs[KEY_REDUCE_EFFECTS] ?: false,
        )
    }

    val lastWikiSyncMillis: Flow<Long> = dataStore.data.map { prefs ->
        prefs[KEY_WIKI_SYNC_MILLIS] ?: 0L
    }

    suspend fun saveThemePrefs(prefs: StoredThemePrefs) {
        dataStore.edit { mutable ->
            mutable[KEY_THEME_MODE] = prefs.modeName
            mutable[KEY_THEME_MONET] = prefs.monet
            if (prefs.accentElementName == null) {
                mutable.remove(KEY_THEME_ACCENT)
            } else {
                mutable[KEY_THEME_ACCENT] = prefs.accentElementName
            }
            mutable[KEY_REDUCE_EFFECTS] = prefs.reduceEffects
        }
    }

    suspend fun saveLastWikiSyncMillis(millis: Long) {
        dataStore.edit { mutable ->
            mutable[KEY_WIKI_SYNC_MILLIS] = millis
        }
    }

    companion object {
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_THEME_MONET = booleanPreferencesKey("theme_monet")
        private val KEY_THEME_ACCENT = stringPreferencesKey("theme_accent")
        private val KEY_REDUCE_EFFECTS = booleanPreferencesKey("reduce_effects")
        private val KEY_WIKI_SYNC_MILLIS = longPreferencesKey("wiki_sync_millis")
    }
}
