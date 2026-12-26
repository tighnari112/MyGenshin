package com.mygenshin.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mygenshin.core.database.dao.AccountDao
import com.mygenshin.core.database.dao.AiDao
import com.mygenshin.core.database.dao.BuildPlanDao
import com.mygenshin.core.database.dao.EnkaDao
import com.mygenshin.core.database.dao.GachaDao
import com.mygenshin.core.database.dao.PinnedGenUiToolDao
import com.mygenshin.core.database.dao.PlayerCacheDao
import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.database.entity.AiChatMessageEntity
import com.mygenshin.core.database.entity.AiChatSessionEntity
import com.mygenshin.core.database.entity.AiProviderConfigEntity
import com.mygenshin.core.database.entity.AiUiSurfaceEntity
import com.mygenshin.core.database.entity.ArtifactEntity
import com.mygenshin.core.database.entity.BattleChronicleCacheEntity
import com.mygenshin.core.database.entity.BuildPlanEntity
import com.mygenshin.core.database.entity.CharacterEntity
import com.mygenshin.core.database.entity.DailyDomainEntity
import com.mygenshin.core.database.entity.DailyNoteCacheEntity
import com.mygenshin.core.database.entity.EnkaProfileEntity
import com.mygenshin.core.database.entity.GachaRecordEntity
import com.mygenshin.core.database.entity.MaterialEntity
import com.mygenshin.core.database.entity.MiyousheAccountEntity
import com.mygenshin.core.database.entity.OwnedCharacterEntity
import com.mygenshin.core.database.entity.PinnedGenUiToolEntity
import com.mygenshin.core.database.entity.SavedTeamPlanEntity
import com.mygenshin.core.database.entity.StatCurveEntity
import com.mygenshin.core.database.entity.WeaponEntity

@Database(
    entities = [
        CharacterEntity::class,
        WeaponEntity::class,
        ArtifactEntity::class,
        MaterialEntity::class,
        DailyDomainEntity::class,
        StatCurveEntity::class,
        BuildPlanEntity::class,
        MiyousheAccountEntity::class,
        DailyNoteCacheEntity::class,
        OwnedCharacterEntity::class,
        BattleChronicleCacheEntity::class,
        AiProviderConfigEntity::class,
        AiChatSessionEntity::class,
        AiChatMessageEntity::class,
        AiUiSurfaceEntity::class,
        SavedTeamPlanEntity::class,
        GachaRecordEntity::class,
        EnkaProfileEntity::class,
        PinnedGenUiToolEntity::class,
    ],
    version = 9,
    exportSchema = true,
)
abstract class MyGenshinDatabase : RoomDatabase() {
    abstract fun wikiDao(): WikiDao
    abstract fun buildPlanDao(): BuildPlanDao
    abstract fun accountDao(): AccountDao
    abstract fun playerCacheDao(): PlayerCacheDao
    abstract fun aiDao(): AiDao
    abstract fun gachaDao(): GachaDao
    abstract fun enkaDao(): EnkaDao
    abstract fun pinnedGenUiToolDao(): PinnedGenUiToolDao

    companion object {
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS miyoushe_accounts (
                        id TEXT NOT NULL PRIMARY KEY,
                        mid TEXT NOT NULL,
                        nickname TEXT NOT NULL,
                        activeGameUid TEXT NOT NULL,
                        activeServer TEXT NOT NULL,
                        activeServerName TEXT NOT NULL,
                        activeRoleNickname TEXT NOT NULL,
                        activeRoleLevel INTEGER NOT NULL,
                        rolesJson TEXT NOT NULL,
                        isSelected INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS daily_note_cache (
                        gameUid TEXT NOT NULL PRIMARY KEY,
                        noteJson TEXT NOT NULL,
                        fetchedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS owned_characters (
                        gameUid TEXT NOT NULL,
                        characterId INTEGER NOT NULL,
                        name TEXT NOT NULL,
                        element TEXT,
                        rarity INTEGER NOT NULL,
                        level INTEGER NOT NULL,
                        constellation INTEGER NOT NULL,
                        fetter INTEGER NOT NULL,
                        characterJson TEXT NOT NULL,
                        hasFullDetail INTEGER NOT NULL,
                        fetchedAtMillis INTEGER NOT NULL,
                        PRIMARY KEY(gameUid, characterId)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS battle_chronicle_cache (
                        gameUid TEXT NOT NULL PRIMARY KEY,
                        chronicleJson TEXT NOT NULL,
                        fetchedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ai_provider_configs (
                        id TEXT NOT NULL PRIMARY KEY,
                        name TEXT NOT NULL,
                        preset TEXT NOT NULL,
                        baseUrl TEXT NOT NULL,
                        model TEXT NOT NULL,
                        temperature REAL NOT NULL,
                        enableToolCalling INTEGER NOT NULL,
                        customSystemPrompt TEXT NOT NULL,
                        hasApiKey INTEGER NOT NULL,
                        isSelected INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ai_chat_sessions (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        lastMessagePreview TEXT NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ai_chat_messages (
                        id TEXT NOT NULL PRIMARY KEY,
                        sessionId TEXT NOT NULL,
                        role TEXT NOT NULL,
                        content TEXT NOT NULL,
                        toolTracesJson TEXT NOT NULL,
                        contextLabelsJson TEXT NOT NULL,
                        createdAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS saved_team_plans (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        subtitle TEXT NOT NULL,
                        membersJson TEXT NOT NULL,
                        rotation TEXT NOT NULL,
                        substitutes TEXT NOT NULL,
                        tagsJson TEXT NOT NULL,
                        createdAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS gacha_records (
                        uid TEXT NOT NULL,
                        id TEXT NOT NULL,
                        gachaType TEXT NOT NULL,
                        uigfGachaType TEXT NOT NULL,
                        itemId TEXT NOT NULL,
                        name TEXT NOT NULL,
                        itemType TEXT NOT NULL,
                        rankType INTEGER NOT NULL,
                        time TEXT NOT NULL,
                        PRIMARY KEY(uid, id)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS enka_profiles (
                        uid TEXT NOT NULL PRIMARY KEY,
                        nickname TEXT NOT NULL,
                        level INTEGER NOT NULL,
                        profileJson TEXT NOT NULL,
                        fetchedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        internal val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ai_provider_configs ADD COLUMN contextLength INTEGER")
                db.execSQL("ALTER TABLE ai_provider_configs ADD COLUMN maxOutputTokens INTEGER")
                db.execSQL("ALTER TABLE ai_provider_configs ADD COLUMN supportsReasoning INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN promptTokens INTEGER")
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN completionTokens INTEGER")
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN totalTokens INTEGER")
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN isUsageEstimated INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN tokensPerSecond REAL")
            }
        }

        internal val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN blocksJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS ai_ui_surfaces (
                        surfaceId TEXT NOT NULL PRIMARY KEY,
                        messageId TEXT NOT NULL,
                        sessionId TEXT NOT NULL,
                        catalogId TEXT NOT NULL,
                        tier TEXT NOT NULL,
                        componentsJson TEXT NOT NULL,
                        initialDataModelJson TEXT NOT NULL,
                        userDataModelJson TEXT NOT NULL,
                        stateRevision INTEGER NOT NULL DEFAULT 0,
                        computedRevision INTEGER NOT NULL DEFAULT 0,
                        extensionMetaJson TEXT,
                        provenanceJson TEXT NOT NULL DEFAULT '{}',
                        validationIssuesJson TEXT NOT NULL DEFAULT '[]',
                        orderIndex INTEGER NOT NULL DEFAULT 0,
                        updatedAtMillis INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_ai_ui_surfaces_sessionId ON ai_ui_surfaces(sessionId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_ai_ui_surfaces_messageId ON ai_ui_surfaces(messageId)")
            }
        }

        internal val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN status TEXT NOT NULL DEFAULT 'COMPLETED'")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_ai_chat_messages_sessionId_createdAtMillis_id " +
                        "ON ai_chat_messages(sessionId, createdAtMillis, id)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_gacha_records_uid_uigfGachaType " +
                        "ON gacha_records(uid, uigfGachaType)",
                )
            }
        }

        internal val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS pinned_genui_tools (
                        id TEXT NOT NULL,
                        title TEXT NOT NULL,
                        category TEXT NOT NULL,
                        sourceSessionId TEXT NOT NULL,
                        sourceMessageId TEXT NOT NULL,
                        surfaceJson TEXT NOT NULL,
                        userDataModelJson TEXT NOT NULL,
                        stateRevision INTEGER NOT NULL,
                        computedRevision INTEGER NOT NULL,
                        pinnedAtMillis INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL,
                        PRIMARY KEY(id)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_pinned_genui_tools_updatedAtMillis " +
                        "ON pinned_genui_tools(updatedAtMillis)",
                )
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
        )

        fun create(context: Context): MyGenshinDatabase = Room.databaseBuilder(
            context.applicationContext,
            MyGenshinDatabase::class.java,
            "mygenshin.db",
        )
            .addMigrations(*ALL_MIGRATIONS)
            .build()
    }
}
