package com.mygenshin.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class DayOfWeekKey(val apiKey: String, val displayName: String) {
    MONDAY("monday", "周一"),
    TUESDAY("tuesday", "周二"),
    WEDNESDAY("wednesday", "周三"),
    THURSDAY("thursday", "周四"),
    FRIDAY("friday", "周五"),
    SATURDAY("saturday", "周六"),
    SUNDAY("sunday", "周日"),
    ;

    companion object {
        fun fromApiKey(key: String): DayOfWeekKey? = entries.firstOrNull { it.apiKey.equals(key, ignoreCase = true) }
    }
}

@Serializable
enum class WikiCategory(val displayName: String) {
    CHARACTER("角色"),
    WEAPON("武器"),
    ARTIFACT("圣遗物"),
    MATERIAL("材料"),
}

@Serializable
data class WikiCharacter(
    val id: String,
    val name: String,
    val element: ElementType?,
    val weaponType: WeaponType,
    val rarity: Rarity,
    val region: String,
    val regionDisplayName: String,
    val specialProp: String,
    val specialPropName: String,
    val icon: String,
    val route: String,
    val releaseTimestamp: Long = 0L,
    val hasDetailCached: Boolean = false,
)

@Serializable
data class UpgradeProp(
    val propType: String,
    val initValue: Double,
    val curveType: String,
)

@Serializable
data class PromoteTier(
    val promoteLevel: Int,
    val unlockMaxLevel: Int,
    val requiredPlayerLevel: Int = 0,
    val coinCost: Int = 0,
    val costItems: Map<Int, Int> = emptyMap(),
    val addProps: Map<String, Double> = emptyMap(),
)

@Serializable
data class TalentLevelData(
    val level: Int,
    val coinCost: Int = 0,
    val costItems: Map<Int, Int> = emptyMap(),
    val descriptions: List<String> = emptyList(),
    val params: List<Double> = emptyList(),
)

@Serializable
data class CharacterTalent(
    val key: String,
    val skillId: Int,
    val type: Int, // 0=normal/skill, 1=burst/alt-sprint, 2=passive
    val name: String,
    val description: String,
    val icon: String,
    val levels: List<TalentLevelData> = emptyList(),
)

@Serializable
data class CharacterConstellation(
    val index: Int, // 1..6
    val name: String,
    val description: String,
    val icon: String,
)

@Serializable
data class WikiLinkDefinition(
    val key: String,
    val name: String,
    val description: String,
)

@Serializable
data class WikiCharacterDetail(
    val summary: WikiCharacter,
    val title: String = "",
    val detail: String = "",
    val constellationName: String = "",
    val affiliation: String = "",
    val cvChinese: String = "",
    val cvJapanese: String = "",
    val birthdayMonth: Int = 0,
    val birthdayDay: Int = 0,
    val baseProps: List<UpgradeProp> = emptyList(),
    val promotes: List<PromoteTier> = emptyList(),
    val talents: List<CharacterTalent> = emptyList(),
    val constellations: List<CharacterConstellation> = emptyList(),
    val ascensionMaterialIds: List<Int> = emptyList(),
    val linkDefinitions: Map<String, WikiLinkDefinition> = emptyMap(),
)

@Serializable
data class WikiWeapon(
    val id: Int,
    val name: String,
    val weaponType: WeaponType,
    val rarity: Rarity,
    val specialProp: String,
    val specialPropName: String,
    val icon: String,
    val route: String,
    val hasDetailCached: Boolean = false,
)

@Serializable
data class WeaponRefinement(
    val level: Int, // 1..5
    val description: String,
)

@Serializable
data class WikiWeaponDetail(
    val summary: WikiWeapon,
    val description: String = "",
    val affixName: String = "",
    val refinements: List<WeaponRefinement> = emptyList(),
    val baseProps: List<UpgradeProp> = emptyList(),
    val promotes: List<PromoteTier> = emptyList(),
    val ascensionMaterialIds: List<Int> = emptyList(),
)

@Serializable
data class ArtifactPiece(
    val slotKey: String,
    val slotName: String,
    val name: String,
    val description: String,
    val icon: String,
)

@Serializable
data class WikiArtifact(
    val id: Int,
    val name: String,
    val maxRarity: Rarity,
    val twoPieceBonus: String,
    val fourPieceBonus: String,
    val icon: String,
    val route: String,
    val sortOrder: Int = 0,
    val hasDetailCached: Boolean = false,
)

@Serializable
data class WikiArtifactDetail(
    val summary: WikiArtifact,
    val pieces: List<ArtifactPiece> = emptyList(),
)

@Serializable
data class WikiMaterial(
    val id: Int,
    val name: String,
    val type: String,
    val typeDisplayName: String,
    val rarity: Rarity,
    val icon: String,
    val route: String,
)

@Serializable
data class DailyDomain(
    val id: Int,
    val dayOfWeek: DayOfWeekKey,
    val name: String,
    val cityId: Int,
    val cityName: String,
    val rewardMaterialIds: List<Int>,
)

@Serializable
data class GameEvent(
    val annId: Int,
    val title: String,
    val subtitle: String = "",
    val bannerUrl: String = "",
    val startTime: String = "",
    val endTime: String = "",
    val tagLabel: String = "",
    val isWishBanner: Boolean = false,
)

@Serializable
data class StatCurveTable(
    val kind: String, // "avatar" or "weapon"
    val levelCurves: Map<Int, Map<String, Double>>, // level (1..100) -> curveType -> multiplier
)

@Serializable
enum class BuildPlanTargetType {
    CHARACTER,
    WEAPON,
}

@Serializable
data class BuildPlan(
    val id: Long = 0L,
    val targetType: BuildPlanTargetType,
    val targetId: String,
    val targetName: String,
    val targetIcon: String,
    val rarity: Rarity,
    val element: ElementType? = null,
    val currentLevel: Int = 1,
    val targetLevel: Int = 90,
    val currentNormalLevel: Int = 1,
    val targetNormalLevel: Int = 9,
    val currentSkillLevel: Int = 1,
    val targetSkillLevel: Int = 9,
    val currentBurstLevel: Int = 1,
    val targetBurstLevel: Int = 9,
    val requirements: List<MaterialRequirement> = emptyList(),
    val updatedAtMillis: Long = 0L,
)

@Serializable
data class MaterialRequirement(
    val materialId: Int,
    val name: String,
    val icon: String,
    val rarity: Rarity,
    val count: Int,
    val category: String = "",
)

@Serializable
data class ComputedCharacterStats(
    val level: Int,
    val ascended: Boolean,
    val maxHp: Double,
    val atk: Double,
    val def: Double,
    val specialPropType: String,
    val specialPropName: String,
    val specialPropValue: Double,
)

@Serializable
data class ComputedWeaponStats(
    val level: Int,
    val ascended: Boolean,
    val baseAtk: Double,
    val subStatType: String,
    val subStatName: String,
    val subStatValue: Double,
)

sealed interface WikiSyncStatus {
    data object Idle : WikiSyncStatus
    data class Syncing(val message: String) : WikiSyncStatus
    data class Success(val syncedAtMillis: Long) : WikiSyncStatus
    data class Error(val message: String) : WikiSyncStatus
}
