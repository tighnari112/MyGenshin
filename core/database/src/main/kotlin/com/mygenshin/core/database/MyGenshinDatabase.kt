package com.mygenshin.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.mygenshin.core.database.dao.BuildPlanDao
import com.mygenshin.core.database.dao.WikiDao
import com.mygenshin.core.database.entity.ArtifactEntity
import com.mygenshin.core.database.entity.BuildPlanEntity
import com.mygenshin.core.database.entity.CharacterEntity
import com.mygenshin.core.database.entity.DailyDomainEntity
import com.mygenshin.core.database.entity.MaterialEntity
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
    ],
    version = 1,
    exportSchema = false,
)
abstract class MyGenshinDatabase : RoomDatabase() {
    abstract fun wikiDao(): WikiDao
    abstract fun buildPlanDao(): BuildPlanDao

    companion object {
        fun create(context: Context): MyGenshinDatabase = Room.databaseBuilder(
            context.applicationContext,
            MyGenshinDatabase::class.java,
            "mygenshin.db",
        ).fallbackToDestructiveMigration(dropAllTables = true).build()
    }
}
