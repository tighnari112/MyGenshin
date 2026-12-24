package com.mygenshin.core.database.mapper

import com.mygenshin.core.database.entity.BattleChronicleCacheEntity
import com.mygenshin.core.database.entity.DailyNoteCacheEntity
import com.mygenshin.core.database.entity.MiyousheAccountEntity
import com.mygenshin.core.database.entity.OwnedCharacterEntity
import com.mygenshin.core.model.BattleChronicle
import com.mygenshin.core.model.DailyNote
import com.mygenshin.core.model.GenshinGameRole
import com.mygenshin.core.model.MiyousheAccount
import com.mygenshin.core.model.OwnedCharacter
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val playerJson = Json { ignoreUnknownKeys = true }

fun MiyousheAccountEntity.toDomain(): MiyousheAccount = MiyousheAccount(
    id = id,
    mid = mid,
    nickname = nickname,
    activeGameUid = activeGameUid,
    activeServer = activeServer,
    activeServerName = activeServerName,
    activeRoleNickname = activeRoleNickname,
    activeRoleLevel = activeRoleLevel,
    roles = runCatching { playerJson.decodeFromString<List<GenshinGameRole>>(rolesJson) }
        .getOrDefault(emptyList()),
    isSelected = isSelected,
    updatedAtMillis = updatedAtMillis,
)

fun MiyousheAccount.toEntity(): MiyousheAccountEntity = MiyousheAccountEntity(
    id = id,
    mid = mid,
    nickname = nickname,
    activeGameUid = activeGameUid,
    activeServer = activeServer,
    activeServerName = activeServerName,
    activeRoleNickname = activeRoleNickname,
    activeRoleLevel = activeRoleLevel,
    rolesJson = playerJson.encodeToString(roles),
    isSelected = isSelected,
    updatedAtMillis = updatedAtMillis,
)

fun DailyNoteCacheEntity.toDomain(): DailyNote? =
    runCatching { playerJson.decodeFromString<DailyNote>(noteJson) }.getOrNull()

fun DailyNote.toCacheEntity(): DailyNoteCacheEntity = DailyNoteCacheEntity(
    gameUid = gameUid,
    noteJson = playerJson.encodeToString(this),
    fetchedAtMillis = fetchedAtMillis,
)

fun OwnedCharacterEntity.toDomain(): OwnedCharacter? =
    runCatching { playerJson.decodeFromString<OwnedCharacter>(characterJson) }.getOrNull()

fun OwnedCharacter.toEntity(): OwnedCharacterEntity = OwnedCharacterEntity(
    gameUid = gameUid,
    characterId = id,
    name = name,
    element = element?.name,
    rarity = rarity.stars,
    level = level,
    constellation = activedConstellationNum,
    fetter = fetter,
    characterJson = playerJson.encodeToString(this),
    hasFullDetail = hasFullDetail,
    fetchedAtMillis = fetchedAtMillis,
)

fun BattleChronicleCacheEntity.toDomain(): BattleChronicle? =
    runCatching { playerJson.decodeFromString<BattleChronicle>(chronicleJson) }.getOrNull()

fun BattleChronicle.toCacheEntity(): BattleChronicleCacheEntity = BattleChronicleCacheEntity(
    gameUid = gameUid,
    chronicleJson = playerJson.encodeToString(this),
    fetchedAtMillis = fetchedAtMillis,
)
