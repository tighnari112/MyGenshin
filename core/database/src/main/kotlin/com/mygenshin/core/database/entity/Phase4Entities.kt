package com.mygenshin.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "gacha_records",
    primaryKeys = ["uid", "id"],
    indices = [
        Index(value = ["uid", "uigfGachaType"]),
    ],
)
data class GachaRecordEntity(
    val uid: String,
    val id: String,
    val gachaType: String,
    val uigfGachaType: String,
    val itemId: String,
    val name: String,
    val itemType: String,
    val rankType: Int,
    val time: String,
)

@Entity(tableName = "enka_profiles")
data class EnkaProfileEntity(
    @PrimaryKey val uid: String,
    val nickname: String,
    val level: Int,
    val profileJson: String,
    val fetchedAtMillis: Long,
)
