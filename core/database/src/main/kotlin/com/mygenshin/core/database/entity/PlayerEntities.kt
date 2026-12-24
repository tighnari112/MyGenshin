package com.mygenshin.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "miyoushe_accounts")
data class MiyousheAccountEntity(
    @PrimaryKey val id: String,
    val mid: String,
    val nickname: String,
    val activeGameUid: String,
    val activeServer: String,
    val activeServerName: String,
    val activeRoleNickname: String,
    val activeRoleLevel: Int,
    val rolesJson: String,
    val isSelected: Boolean,
    val updatedAtMillis: Long,
)

@Entity(tableName = "daily_note_cache")
data class DailyNoteCacheEntity(
    @PrimaryKey val gameUid: String,
    val noteJson: String,
    val fetchedAtMillis: Long,
)

@Entity(tableName = "owned_characters", primaryKeys = ["gameUid", "characterId"])
data class OwnedCharacterEntity(
    val gameUid: String,
    val characterId: Int,
    val name: String,
    val element: String?,
    val rarity: Int,
    val level: Int,
    val constellation: Int,
    val fetter: Int,
    val characterJson: String,
    val hasFullDetail: Boolean,
    val fetchedAtMillis: Long,
)

@Entity(tableName = "battle_chronicle_cache")
data class BattleChronicleCacheEntity(
    @PrimaryKey val gameUid: String,
    val chronicleJson: String,
    val fetchedAtMillis: Long,
)
