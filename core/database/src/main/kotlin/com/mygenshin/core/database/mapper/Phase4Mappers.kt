package com.mygenshin.core.database.mapper

import com.mygenshin.core.database.entity.EnkaProfileEntity
import com.mygenshin.core.database.entity.GachaRecordEntity
import com.mygenshin.core.model.EnkaArtifactStat
import com.mygenshin.core.model.EnkaProfile
import com.mygenshin.core.model.GachaRecord
import com.mygenshin.core.model.GenshinStatCalculator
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
    runCatching { phase4Json.decodeFromString<EnkaProfile>(profileJson) }
        .getOrNull()
        ?.normalizeStatFormatting()

fun EnkaProfile.toEntity(): EnkaProfileEntity = EnkaProfileEntity(
    uid = uid,
    nickname = nickname,
    level = level,
    profileJson = phase4Json.encodeToString(this),
    fetchedAtMillis = fetchedAtMillis,
)

/**
 * Normalizes persisted Enka artifact stat display strings using [GenshinStatCalculator.formatEnkaFlatStat]
 * so previously cached profiles (where flat HP/ATK/DEF had an erroneous `%` suffix) self-heal on read.
 */
private fun EnkaProfile.normalizeStatFormatting(): EnkaProfile = copy(
    characters = characters.map { ch ->
        ch.copy(
            artifacts = ch.artifacts.map { art ->
                art.copy(
                    mainStat = art.mainStat.normalized(),
                    subStats = art.subStats.map { it.normalized() },
                )
            },
        )
    },
)

private fun EnkaArtifactStat.normalized(): EnkaArtifactStat {
    if (propId.isBlank() || rawValue == 0.0) return this
    val formatted = GenshinStatCalculator.formatEnkaFlatStat(propId, rawValue)
    return if (formatted == valueText) this else copy(valueText = formatted)
}
