package com.mygenshin.core.database.mapper

import com.mygenshin.core.database.dao.ArtifactSummaryRow
import com.mygenshin.core.database.dao.CharacterSummaryRow
import com.mygenshin.core.database.dao.WeaponSummaryRow
import com.mygenshin.core.database.entity.ArtifactEntity
import com.mygenshin.core.database.entity.BuildPlanEntity
import com.mygenshin.core.database.entity.CharacterEntity
import com.mygenshin.core.database.entity.DailyDomainEntity
import com.mygenshin.core.database.entity.MaterialEntity
import com.mygenshin.core.database.entity.WeaponEntity
import com.mygenshin.core.model.BuildPlan
import com.mygenshin.core.model.BuildPlanTargetType
import com.mygenshin.core.model.DailyDomain
import com.mygenshin.core.model.DayOfWeekKey
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.MaterialRequirement
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiArtifact
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiMaterial
import com.mygenshin.core.model.WikiWeapon
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val mapperJson = Json { ignoreUnknownKeys = true }

fun CharacterSummaryRow.toDomain(): WikiCharacter = WikiCharacter(
    id = id,
    name = name,
    element = element?.let { runCatching { ElementType.valueOf(it) }.getOrNull() },
    weaponType = runCatching { WeaponType.valueOf(weaponType) }.getOrDefault(WeaponType.SWORD),
    rarity = rarityFromStars(rarity),
    region = region,
    regionDisplayName = regionDisplayName,
    specialProp = specialProp,
    specialPropName = specialPropName,
    icon = icon,
    route = route,
    releaseTimestamp = releaseTimestamp,
    hasDetailCached = hasDetailCached,
)

fun CharacterEntity.toDomain(): WikiCharacter = WikiCharacter(
    id = id,
    name = name,
    element = element?.let { runCatching { ElementType.valueOf(it) }.getOrNull() },
    weaponType = runCatching { WeaponType.valueOf(weaponType) }.getOrDefault(WeaponType.SWORD),
    rarity = rarityFromStars(rarity),
    region = region,
    regionDisplayName = regionDisplayName,
    specialProp = specialProp,
    specialPropName = specialPropName,
    icon = icon,
    route = route,
    releaseTimestamp = releaseTimestamp,
    hasDetailCached = !detailJson.isNullOrBlank(),
)

fun WikiCharacter.toEntity(existingDetailJson: String? = null): CharacterEntity = CharacterEntity(
    id = id,
    name = name,
    element = element?.name,
    weaponType = weaponType.name,
    rarity = rarity.stars,
    region = region,
    regionDisplayName = regionDisplayName,
    specialProp = specialProp,
    specialPropName = specialPropName,
    icon = icon,
    route = route,
    releaseTimestamp = releaseTimestamp,
    detailJson = existingDetailJson,
)

fun WeaponSummaryRow.toDomain(): WikiWeapon = WikiWeapon(
    id = id,
    name = name,
    weaponType = runCatching { WeaponType.valueOf(weaponType) }.getOrDefault(WeaponType.SWORD),
    rarity = rarityFromStars(rarity),
    specialProp = specialProp,
    specialPropName = specialPropName,
    icon = icon,
    route = route,
    hasDetailCached = hasDetailCached,
)

fun WeaponEntity.toDomain(): WikiWeapon = WikiWeapon(
    id = id,
    name = name,
    weaponType = runCatching { WeaponType.valueOf(weaponType) }.getOrDefault(WeaponType.SWORD),
    rarity = rarityFromStars(rarity),
    specialProp = specialProp,
    specialPropName = specialPropName,
    icon = icon,
    route = route,
    hasDetailCached = !detailJson.isNullOrBlank(),
)

fun WikiWeapon.toEntity(existingDetailJson: String? = null): WeaponEntity = WeaponEntity(
    id = id,
    name = name,
    weaponType = weaponType.name,
    rarity = rarity.stars,
    specialProp = specialProp,
    specialPropName = specialPropName,
    icon = icon,
    route = route,
    detailJson = existingDetailJson,
)

fun ArtifactSummaryRow.toDomain(): WikiArtifact = WikiArtifact(
    id = id,
    name = name,
    maxRarity = rarityFromStars(maxRarity),
    twoPieceBonus = twoPieceBonus,
    fourPieceBonus = fourPieceBonus,
    icon = icon,
    route = route,
    sortOrder = sortOrder,
    hasDetailCached = hasDetailCached,
)

fun ArtifactEntity.toDomain(): WikiArtifact = WikiArtifact(
    id = id,
    name = name,
    maxRarity = rarityFromStars(maxRarity),
    twoPieceBonus = twoPieceBonus,
    fourPieceBonus = fourPieceBonus,
    icon = icon,
    route = route,
    sortOrder = sortOrder,
    hasDetailCached = !detailJson.isNullOrBlank(),
)

fun WikiArtifact.toEntity(existingDetailJson: String? = null): ArtifactEntity = ArtifactEntity(
    id = id,
    name = name,
    maxRarity = maxRarity.stars,
    twoPieceBonus = twoPieceBonus,
    fourPieceBonus = fourPieceBonus,
    icon = icon,
    route = route,
    sortOrder = sortOrder,
    detailJson = existingDetailJson,
)

fun MaterialEntity.toDomain(): WikiMaterial = WikiMaterial(
    id = id,
    name = name,
    type = type,
    typeDisplayName = typeDisplayName,
    rarity = rarityFromStars(rarity),
    icon = icon,
    route = route,
)

fun WikiMaterial.toEntity(): MaterialEntity = MaterialEntity(
    id = id,
    name = name,
    type = type,
    typeDisplayName = typeDisplayName,
    rarity = rarity.stars,
    icon = icon,
    route = route,
)

fun DailyDomainEntity.toDomain(): DailyDomain = DailyDomain(
    id = id,
    dayOfWeek = DayOfWeekKey.fromApiKey(dayOfWeek) ?: DayOfWeekKey.MONDAY,
    name = name,
    cityId = cityId,
    cityName = cityName,
    rewardMaterialIds = runCatching {
        mapperJson.decodeFromString<List<Int>>(rewardMaterialIdsJson)
    }.getOrDefault(emptyList()),
)

fun DailyDomain.toEntity(): DailyDomainEntity = DailyDomainEntity(
    id = id,
    dayOfWeek = dayOfWeek.apiKey,
    name = name,
    cityId = cityId,
    cityName = cityName,
    rewardMaterialIdsJson = mapperJson.encodeToString(rewardMaterialIds),
)

fun BuildPlanEntity.toDomain(): BuildPlan = BuildPlan(
    id = id,
    targetType = runCatching { BuildPlanTargetType.valueOf(targetType) }.getOrDefault(BuildPlanTargetType.CHARACTER),
    targetId = targetId,
    targetName = targetName,
    targetIcon = targetIcon,
    rarity = rarityFromStars(rarity),
    element = element?.let { runCatching { ElementType.valueOf(it) }.getOrNull() },
    currentLevel = currentLevel,
    targetLevel = targetLevel,
    currentNormalLevel = currentNormalLevel,
    targetNormalLevel = targetNormalLevel,
    currentSkillLevel = currentSkillLevel,
    targetSkillLevel = targetSkillLevel,
    currentBurstLevel = currentBurstLevel,
    targetBurstLevel = targetBurstLevel,
    requirements = runCatching {
        mapperJson.decodeFromString<List<MaterialRequirement>>(requirementsJson)
    }.getOrDefault(emptyList()),
    updatedAtMillis = updatedAtMillis,
)

fun BuildPlan.toEntity(): BuildPlanEntity = BuildPlanEntity(
    id = id,
    targetType = targetType.name,
    targetId = targetId,
    targetName = targetName,
    targetIcon = targetIcon,
    rarity = rarity.stars,
    element = element?.name,
    currentLevel = currentLevel,
    targetLevel = targetLevel,
    currentNormalLevel = currentNormalLevel,
    targetNormalLevel = targetNormalLevel,
    currentSkillLevel = currentSkillLevel,
    targetSkillLevel = targetSkillLevel,
    currentBurstLevel = currentBurstLevel,
    targetBurstLevel = targetBurstLevel,
    requirementsJson = mapperJson.encodeToString(requirements),
    updatedAtMillis = updatedAtMillis,
)

private fun rarityFromStars(stars: Int): Rarity = when (stars) {
    5 -> Rarity.FIVE
    4 -> Rarity.FOUR
    3 -> Rarity.THREE
    2 -> Rarity.TWO
    else -> Rarity.ONE
}
