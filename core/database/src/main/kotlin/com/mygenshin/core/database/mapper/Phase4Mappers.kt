package com.mygenshin.core.database.mapper

import com.mygenshin.core.database.entity.EnkaProfileEntity
import com.mygenshin.core.database.entity.GachaRecordEntity
import com.mygenshin.core.model.EnkaProfile
import com.mygenshin.core.model.GachaRecord
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val phase4Json = Json { ignoreUnknownKeys = true }

fun GachaRecordEntity.toDomain(): GachaRecord = GachaRecord(
    id = id,
    uid = uid,
    gachaType = gachaType,
    uigfGachaType = uigfGachaType,
    itemId = itemId,
    name = name,
    itemType = itemType,
    rankType = rankType,
    time = time,
)

fun GachaRecord.toEntity(): GachaRecordEntity = GachaRecordEntity(
    uid = uid,
    id = id,
    gachaType = gachaType,
    uigfGachaType = uigfGachaType,
    itemId = itemId,
    name = name,
    itemType = itemType,
    rankType = rankType,
    time = time,
)

fun EnkaProfileEntity.toDomain(): EnkaProfile? =
    runCatching { phase4Json.decodeFromString<EnkaProfile>(profileJson) }.getOrNull()

fun EnkaProfile.toEntity(): EnkaProfileEntity = EnkaProfileEntity(
    uid = uid,
    nickname = nickname,
    level = level,
    profileJson = phase4Json.encodeToString(this),
    fetchedAtMillis = fetchedAtMillis,
)
