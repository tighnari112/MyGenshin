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
    ],
    version = 7,
    exportSchema = false,
)
abstract class MyGenshinDatabase : RoomDatabase() {
    abstract fun wikiDao(): WikiDao
    abstract fun buildPlanDao(): BuildPlanDao
    abstract fun accountDao(): AccountDao
    abstract fun playerCacheDao(): PlayerCacheDao
    abstract fun aiDao(): AiDao
    abstract fun gachaDao(): GachaDao
    abstract fun enkaDao(): EnkaDao

    companion object {
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ai_provider_configs ADD COLUMN contextLength INTEGER")
                db.execSQL("ALTER TABLE ai_provider_configs ADD COLUMN maxOutputTokens INTEGER")
                db.execSQL("ALTER TABLE ai_provider_configs ADD COLUMN supportsReasoning INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN promptTokens INTEGER")
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN completionTokens INTEGER")
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN totalTokens INTEGER")
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN isUsageEstimated INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE ai_chat_messages ADD COLUMN tokensPerSecond REAL")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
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

        fun create(context: Context): MyGenshinDatabase = Room.databaseBuilder(
            context.applicationContext,
            MyGenshinDatabase::class.java,
            "mygenshin.db",
        )
            .addMigrations(MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }
}
