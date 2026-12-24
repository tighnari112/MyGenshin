package com.mygenshin.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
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
        SavedTeamPlanEntity::class,
        GachaRecordEntity::class,
        EnkaProfileEntity::class,
    ],
    version = 4,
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
        fun create(context: Context): MyGenshinDatabase = Room.databaseBuilder(
            context.applicationContext,
            MyGenshinDatabase::class.java,
            "mygenshin.db",
        ).fallbackToDestructiveMigration(dropAllTables = true).build()
    }
}
