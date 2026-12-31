package com.mygenshin.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mygenshin.core.model.AiChatGenerationOptions
import com.mygenshin.core.model.AiReasoningEffort
import com.mygenshin.core.model.AutoSignInPrefs
import com.mygenshin.core.model.GameReminderPrefs
import com.mygenshin.core.model.ReminderKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.myGenshinPrefsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mygenshin_preferences",
)

data class StoredThemePrefs(
    val modeName: String = "System",
    val monet: Boolean = false,
    val accentElementName: String? = null,
    val reduceEffects: Boolean = false,
    val fontPresetName: String = "SystemDefault",
    val fontWeight: Int = 400,
)

class AppPreferencesStore(context: Context) {
    private val dataStore = context.applicationContext.myGenshinPrefsDataStore

    val themePrefs: Flow<StoredThemePrefs> = dataStore.data.map { prefs ->
        StoredThemePrefs(
            modeName = prefs[KEY_THEME_MODE] ?: "System",
            monet = prefs[KEY_THEME_MONET] ?: false,
            accentElementName = prefs[KEY_THEME_ACCENT]?.takeIf { it.isNotBlank() },
            reduceEffects = prefs[KEY_REDUCE_EFFECTS] ?: false,
            fontPresetName = prefs[KEY_FONT_PRESET] ?: "SystemDefault",
            fontWeight = (prefs[KEY_FONT_WEIGHT] ?: 400).coerceIn(300, 700),
        )
    }

    val lastWikiSyncMillis: Flow<Long> = dataStore.data.map { prefs ->
        prefs[KEY_WIKI_SYNC_MILLIS] ?: 0L
    }

    val autoSignInPrefs: Flow<AutoSignInPrefs> = dataStore.data.map { prefs ->
        AutoSignInPrefs(
            enabled = prefs[KEY_AUTO_SIGNIN_ENABLED] ?: false,
            lastRunAtMillis = prefs[KEY_AUTO_SIGNIN_AT] ?: 0L,
            lastRunDate = prefs[KEY_AUTO_SIGNIN_DATE].orEmpty(),
            lastResultSummary = prefs[KEY_AUTO_SIGNIN_SUMMARY].orEmpty(),
        )
    }

    val reminderPrefs: Flow<GameReminderPrefs> = dataStore.data.map { prefs ->
        GameReminderPrefs(
            enabled = prefs[KEY_REMINDER_ENABLED] ?: false,
            resinThreshold = (prefs[KEY_REMINDER_RESIN_THRESHOLD] ?: 180).coerceIn(120, 200),
            notifyTransformer = prefs[KEY_REMINDER_TRANSFORMER] ?: true,
            notifyHomeCoin = prefs[KEY_REMINDER_HOME_COIN] ?: true,
            notifyExpeditions = prefs[KEY_REMINDER_EXPEDITIONS] ?: true,
        )
    }

    val aiChatOptions: Flow<AiChatGenerationOptions> = dataStore.data.map { prefs ->
        AiChatGenerationOptions(
            detailedOutput = prefs[KEY_AI_DETAILED_OUTPUT] ?: false,
            reasoningEffort = AiReasoningEffort.fromNameOrDefault(prefs[KEY_AI_REASONING_EFFORT]),
        )
    }

    val materialInventory: Flow<Map<Int, Int>> = dataStore.data.map { prefs ->
        parseMaterialInventory(prefs[KEY_MATERIAL_INVENTORY].orEmpty())
    }

    suspend fun saveMaterialInventory(inventory: Map<Int, Int>) {
        val cleaned = inventory.filterValues { it > 0 }
        dataStore.edit { mutable ->
            if (cleaned.isEmpty()) {
                mutable.remove(KEY_MATERIAL_INVENTORY)
            } else {
                mutable[KEY_MATERIAL_INVENTORY] = encodeMaterialInventory(cleaned)
            }
        }
    }

    suspend fun updateMaterialOwnedCount(materialId: Int, count: Int) {
        dataStore.edit { mutable ->
            val current = parseMaterialInventory(mutable[KEY_MATERIAL_INVENTORY].orEmpty()).toMutableMap()
            val clamped = count.coerceIn(0, 99_999_999)
            if (clamped == 0) {
                current.remove(materialId)
            } else {
                current[materialId] = clamped
            }
            if (current.isEmpty()) {
                mutable.remove(KEY_MATERIAL_INVENTORY)
            } else {
                mutable[KEY_MATERIAL_INVENTORY] = encodeMaterialInventory(current)
            }
        }
    }

    suspend fun saveAiChatOptions(options: AiChatGenerationOptions) {
        dataStore.edit { mutable ->
            mutable[KEY_AI_DETAILED_OUTPUT] = options.detailedOutput
            mutable[KEY_AI_REASONING_EFFORT] = options.reasoningEffort.name
        }
    }

    suspend fun saveReminderPrefs(prefs: GameReminderPrefs) {
        dataStore.edit { mutable ->
            mutable[KEY_REMINDER_ENABLED] = prefs.enabled
            mutable[KEY_REMINDER_RESIN_THRESHOLD] = prefs.clampedResinThreshold
            mutable[KEY_REMINDER_TRANSFORMER] = prefs.notifyTransformer
            mutable[KEY_REMINDER_HOME_COIN] = prefs.notifyHomeCoin
            mutable[KEY_REMINDER_EXPEDITIONS] = prefs.notifyExpeditions
        }
    }

    suspend fun getReminderLastNotifiedStamps(): Map<String, Long> {
        val prefs = dataStore.data.first()
        return ReminderKind.entries.associate { kind ->
            kind.id to (prefs[longPreferencesKey("reminder_last_${kind.id}")] ?: 0L)
        }
    }

    suspend fun markReminderNotified(kindId: String, timestampMillis: Long) {
        dataStore.edit { mutable ->
            mutable[longPreferencesKey("reminder_last_$kindId")] = timestampMillis
        }
    }

    suspend fun setAutoSignInEnabled(enabled: Boolean) {
        dataStore.edit { mutable ->
            mutable[KEY_AUTO_SIGNIN_ENABLED] = enabled
        }
    }

    suspend fun saveAutoSignInResult(
        date: String,
        summary: String,
        runAtMillis: Long = System.currentTimeMillis(),
        completedUids: Set<String>? = null,
    ) {
        dataStore.edit { mutable ->
            val previousDate = mutable[KEY_AUTO_SIGNIN_DATE].orEmpty()
            mutable[KEY_AUTO_SIGNIN_DATE] = date
            mutable[KEY_AUTO_SIGNIN_SUMMARY] = summary
            mutable[KEY_AUTO_SIGNIN_AT] = runAtMillis
            if (completedUids != null) {
                val base = if (previousDate == date) {
                    mutable[KEY_AUTO_SIGNIN_COMPLETED_UIDS]
                        .orEmpty()
                        .split(',')
                        .filter { it.isNotBlank() }
                        .toSet()
                } else {
                    emptySet()
                }
                mutable[KEY_AUTO_SIGNIN_COMPLETED_UIDS] = (base + completedUids)
                    .filter { it.isNotBlank() }
                    .sorted()
                    .joinToString(",")
            } else if (previousDate != date) {
                mutable.remove(KEY_AUTO_SIGNIN_COMPLETED_UIDS)
            }
        }
    }

    suspend fun getCompletedSignInUidsForDate(date: String): Set<String> {
        val prefs = dataStore.data.first()
        if (prefs[KEY_AUTO_SIGNIN_DATE] != date) return emptySet()
        return prefs[KEY_AUTO_SIGNIN_COMPLETED_UIDS]
            .orEmpty()
            .split(',')
            .filter { it.isNotBlank() }
            .toSet()
    }

    suspend fun mergeMaterialInventory(incoming: Map<Int, Int>) {
        if (incoming.isEmpty()) return
        dataStore.edit { mutable ->
            val current = parseMaterialInventory(mutable[KEY_MATERIAL_INVENTORY].orEmpty()).toMutableMap()
            incoming.forEach { (id, count) ->
                if (id > 0 && count > 0) {
                    current[id] = maxOf(current[id] ?: 0, count)
                }
            }
            if (current.isEmpty()) {
                mutable.remove(KEY_MATERIAL_INVENTORY)
            } else {
                mutable[KEY_MATERIAL_INVENTORY] = encodeMaterialInventory(current)
            }
        }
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
            mutable[KEY_FONT_PRESET] = prefs.fontPresetName
            mutable[KEY_FONT_WEIGHT] = prefs.fontWeight.coerceIn(300, 700)
        }
    }

    suspend fun saveLastWikiSyncMillis(millis: Long) {
        dataStore.edit { mutable ->
            mutable[KEY_WIKI_SYNC_MILLIS] = millis
        }
    }

    suspend fun getOrCreateDeviceId(generator: () -> String): String {
        val prefs = dataStore.edit { mutable ->
            if (mutable[KEY_DEVICE_ID].isNullOrBlank()) {
                mutable[KEY_DEVICE_ID] = generator()
            }
        }
        return checkNotNull(prefs[KEY_DEVICE_ID])
    }

    suspend fun getOrCreateDeviceSeed(): Pair<String, Long> {
        val prefs = dataStore.edit { mutable ->
            if (mutable[KEY_DEVICE_SEED] == null || mutable[KEY_DEVICE_SEED_TIME] == null) {
                mutable[KEY_DEVICE_SEED] = java.util.UUID.randomUUID().toString()
                mutable[KEY_DEVICE_SEED_TIME] = System.currentTimeMillis()
            }
        }
        return checkNotNull(prefs[KEY_DEVICE_SEED]) to checkNotNull(prefs[KEY_DEVICE_SEED_TIME])
    }

    suspend fun getCachedDeviceFp(): Pair<String, Long> {
        val prefs = dataStore.data.first()
        val fp = prefs[KEY_DEVICE_FP].orEmpty()
        val updatedAt = prefs[KEY_DEVICE_FP_UPDATED_AT] ?: 0L
        return fp to updatedAt
    }

    suspend fun saveDeviceFp(fp: String, updatedAtMillis: Long) {
        dataStore.edit { mutable ->
            mutable[KEY_DEVICE_FP] = fp
            mutable[KEY_DEVICE_FP_UPDATED_AT] = updatedAtMillis
        }
    }

    companion object {
        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_THEME_MONET = booleanPreferencesKey("theme_monet")
        private val KEY_THEME_ACCENT = stringPreferencesKey("theme_accent")
        private val KEY_REDUCE_EFFECTS = booleanPreferencesKey("reduce_effects")
        private val KEY_FONT_PRESET = stringPreferencesKey("theme_font_preset")
        private val KEY_FONT_WEIGHT = intPreferencesKey("theme_font_weight")
        private val KEY_WIKI_SYNC_MILLIS = longPreferencesKey("wiki_sync_millis")
        private val KEY_DEVICE_ID = stringPreferencesKey("miyoushe_device_id")
        private val KEY_DEVICE_SEED = stringPreferencesKey("miyoushe_device_seed")
        private val KEY_DEVICE_SEED_TIME = longPreferencesKey("miyoushe_device_seed_time")
        private val KEY_DEVICE_FP = stringPreferencesKey("miyoushe_device_fp_v3")
        private val KEY_DEVICE_FP_UPDATED_AT = longPreferencesKey("miyoushe_device_fp_updated_at_v3")
        private val KEY_AUTO_SIGNIN_ENABLED = booleanPreferencesKey("miyoushe_auto_signin_enabled")
        private val KEY_AUTO_SIGNIN_DATE = stringPreferencesKey("miyoushe_auto_signin_date")
        private val KEY_AUTO_SIGNIN_SUMMARY = stringPreferencesKey("miyoushe_auto_signin_summary")
        private val KEY_AUTO_SIGNIN_AT = longPreferencesKey("miyoushe_auto_signin_at")
        private val KEY_AUTO_SIGNIN_COMPLETED_UIDS = stringPreferencesKey("miyoushe_auto_signin_completed_uids")
        private val KEY_REMINDER_ENABLED = booleanPreferencesKey("game_reminder_enabled")
        private val KEY_REMINDER_RESIN_THRESHOLD = intPreferencesKey("game_reminder_resin_threshold")
        private val KEY_REMINDER_TRANSFORMER = booleanPreferencesKey("game_reminder_transformer")
        private val KEY_REMINDER_HOME_COIN = booleanPreferencesKey("game_reminder_home_coin")
        private val KEY_REMINDER_EXPEDITIONS = booleanPreferencesKey("game_reminder_expeditions")
        private val KEY_AI_DETAILED_OUTPUT = booleanPreferencesKey("ai_chat_detailed_output")
        private val KEY_AI_REASONING_EFFORT = stringPreferencesKey("ai_chat_reasoning_effort")
        private val KEY_MATERIAL_INVENTORY = stringPreferencesKey("material_inventory_v1")

        private fun parseMaterialInventory(raw: String): Map<Int, Int> {
            if (raw.isBlank()) return emptyMap()
            val out = LinkedHashMap<Int, Int>()
            raw.split(',').forEach { entry ->
                val idx = entry.indexOf('=')
                if (idx <= 0) return@forEach
                val id = entry.substring(0, idx).toIntOrNull() ?: return@forEach
                val count = entry.substring(idx + 1).toIntOrNull()?.coerceAtLeast(0) ?: return@forEach
                if (count > 0) out[id] = count
            }
            return out
        }

        private fun encodeMaterialInventory(map: Map<Int, Int>): String =
            map.entries
                .asSequence()
                .filter { it.value > 0 }
                .sortedBy { it.key }
                .joinToString(",") { "${it.key}=${it.value}" }
    }
}
