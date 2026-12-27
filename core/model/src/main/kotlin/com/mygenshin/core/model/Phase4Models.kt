package com.mygenshin.core.model

import kotlinx.serialization.Serializable

// ======================== UIGF v4 Gacha Models ========================

@Serializable
enum class GachaPoolType(val uigfCode: String, val displayName: String, val hardPity: Int) {
    CHARACTER_EVENT("301", "角色活动祈愿", 90),
    WEAPON_EVENT("302", "武器活动祈愿", 80),
    PERMANENT("200", "常驻祈愿", 90),
    CHRONICLED("500", "集录祈愿", 90),
    NOVICE("100", "新手祈愿", 20),
    ;

    companion object {
        fun fromUigfCode(code: String): GachaPoolType = when (code) {
            "301", "400" -> CHARACTER_EVENT
            "302" -> WEAPON_EVENT
            "200" -> PERMANENT
            "500" -> CHRONICLED
            "100" -> NOVICE
            else -> CHARACTER_EVENT
        }
    }
}

@Serializable
data class GachaRecord(
    val id: String,
    val uid: String,
    val gachaType: String,
    val uigfGachaType: String,
    val itemId: String = "",
    val name: String,
    val itemType: String, // 角色 / 武器 / Character / Weapon
    val rankType: Int, // 3 / 4 / 5
    val time: String,
)

data class FiveStarPullSummary(
    val record: GachaRecord,
    val pityUsed: Int,
    val isStandardLoss: Boolean = false,
)

data class GachaPoolStats(
    val pool: GachaPoolType,
    val totalPulls: Int,
    val currentFiveStarPity: Int,
    val currentFourStarPity: Int,
    val fiveStarCount: Int,
    val fourStarCount: Int,
    val averageFiveStarPity: Double,
    val fiftyFiftyWinRate: Double?, // Only meaningful for CHARACTER_EVENT when >=1 5★
    val fiveStarHistory: List<FiveStarPullSummary>, // newest first
)

data class GachaAccountSummary(
    val uid: String,
    val totalPulls: Int,
    val totalFiveStars: Int,
    val pools: List<GachaPoolStats>,
)

data class UigfImportBatch(
    val uid: String,
    val records: List<GachaRecord>,
)

// ======================== Enka.Network Showcase Models ========================

@Serializable
data class EnkaArtifactStat(
    val propId: String,
    val propName: String,
    val valueText: String,
    val rawValue: Double = 0.0,
)

@Serializable
data class EnkaArtifact(
    val itemId: Int,
    val equipType: String,
    val slotName: String,
    val setName: String = "",
    val icon: String,
    val rarity: Rarity,
    val level: Int, // 0..20
    val mainStat: EnkaArtifactStat,
    val subStats: List<EnkaArtifactStat> = emptyList(),
    val critValue: Double = 0.0,
)

@Serializable
data class EnkaWeapon(
    val itemId: Int,
    val name: String,
    val icon: String,
    val rarity: Rarity,
    val level: Int,
    val promoteLevel: Int,
    val refinement: Int, // 1..5
    val baseAtk: Double = 0.0,
    val subStatName: String = "",
    val subStatValueText: String = "",
)

@Serializable
data class EnkaCharacter(
    val avatarId: Int,
    val name: String,
    val element: ElementType?,
    val rarity: Rarity,
    val icon: String,
    val level: Int,
    val friendship: Int,
    val constellation: Int,
    val maxHp: Double,
    val atk: Double,
    val def: Double,
    val critRate: Double, // 0..1
    val critDmg: Double, // 0.5..3+
    val energyRecharge: Double, // 1.0..
    val elementalMastery: Double,
    val elementalBonusName: String = "",
    val elementalBonusValue: Double = 0.0,
    val skillLevels: List<Int> = emptyList(),
    val weapon: EnkaWeapon? = null,
    val artifacts: List<EnkaArtifact> = emptyList(),
    val totalArtifactCritValue: Double = 0.0,
    val skillDepotId: Int = 0,
    val baseHp: Double = 0.0,
    val baseAtk: Double = 0.0,
    val baseDef: Double = 0.0,
    val healingBonus: Double = 0.0,
    val damageBonuses: Map<String, Double> = emptyMap(),
    val skillLevelById: Map<Int, Int> = emptyMap(),
)

@Serializable
data class EnkaProfile(
    val uid: String,
    val nickname: String,
    val signature: String = "",
    val level: Int = 0,
    val worldLevel: Int = 0,
    val finishAchievementNum: Int = 0,
    val towerFloorIndex: Int = 0,
    val towerLevelIndex: Int = 0,
    val ttlSeconds: Int = 60,
    val characters: List<EnkaCharacter> = emptyList(),
    val fetchedAtMillis: Long = 0L,
    val parserVersion: Int = 0,
) {
    companion object {
        const val CURRENT_PARSER_VERSION: Int = 2
    }
}

// ======================== Character Share Card Payload ========================

enum class ShareCardTemplate(val displayName: String) {
    COMPACT("简洁卡片"),
    DETAILED("详表卡片"),
}

data class ShareCardSubstatItem(
    val label: String,
    val value: String,
    val isHighlighted: Boolean = false,
)

data class ShareCardArtifactItem(
    val slotName: String,
    val setName: String = "",
    val level: Int = 20,
    val mainStatName: String,
    val mainStatValue: String,
    val icon: String = "",
    val gradeCode: String = "",
    val effectiveRolls: Double? = null,
    val critValue: Double? = null,
    val subStats: List<ShareCardSubstatItem> = emptyList(),
)

data class CharacterShareCardData(
    val characterName: String,
    val uid: String,
    val element: ElementType?,
    val rarity: Rarity,
    val level: Int,
    val constellation: Int,
    val friendship: Int,
    val weaponName: String = "",
    val weaponDetail: String = "",
    val primaryStats: List<Pair<String, String>> = emptyList(),
    val skillSummary: String = "",
    val artifactSummaries: List<Triple<String, String, String>> = emptyList(), // (slot, mainStat, subStatsLine)
    val totalCritValue: Double? = null,
    val effectiveRollsSummary: String = "",
    val portraitIcon: String = "",
    val weaponIcon: String = "",
    val weaponRarity: Rarity = Rarity.FIVE,
    val weaponSubStat: String = "",
    val buildGradeCode: String = "",
    val buildGradeLabel: String = "",
    val buildArchetype: String = "",
    val totalEffectiveRolls: Double? = null,
    val artifactCards: List<ShareCardArtifactItem> = emptyList(),
)
