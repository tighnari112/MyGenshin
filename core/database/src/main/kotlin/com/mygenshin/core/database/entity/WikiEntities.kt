package com.mygenshin.core.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "wiki_characters")
data class CharacterEntity(
    @PrimaryKey val id: String,
    val name: String,
    val element: String?,
    val weaponType: String,
    val rarity: Int,
    val region: String,
    val regionDisplayName: String,
    val specialProp: String,
    val specialPropName: String,
    val icon: String,
    val route: String,
    val releaseTimestamp: Long,
    val detailJson: String? = null,
)

@Entity(tableName = "wiki_weapons")
data class WeaponEntity(
    @PrimaryKey val id: Int,
    val name: String,
    val weaponType: String,
    val rarity: Int,
    val specialProp: String,
    val specialPropName: String,
    val icon: String,
    val route: String,
    val detailJson: String? = null,
)

@Entity(tableName = "wiki_artifacts")
data class ArtifactEntity(
    @PrimaryKey val id: Int,
    val name: String,
    val maxRarity: Int,
    val twoPieceBonus: String,
    val fourPieceBonus: String,
    val icon: String,
    val route: String,
    val sortOrder: Int,
    val detailJson: String? = null,
)

@Entity(tableName = "wiki_materials")
data class MaterialEntity(
    @PrimaryKey val id: Int,
    val name: String,
    val type: String,
    val typeDisplayName: String,
    val rarity: Int,
    val icon: String,
    val route: String,
)

@Entity(tableName = "wiki_daily_domains", primaryKeys = ["id", "dayOfWeek"])
data class DailyDomainEntity(
    val id: Int,
    val dayOfWeek: String,
    val name: String,
    val cityId: Int,
    val cityName: String,
    val rewardMaterialIdsJson: String,
)

@Entity(tableName = "wiki_stat_curves")
data class StatCurveEntity(
    @PrimaryKey val kind: String,
    val curveJson: String,
)

@Entity(tableName = "build_plans")
data class BuildPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val targetType: String,
    val targetId: String,
    val targetName: String,
    val targetIcon: String,
    val rarity: Int,
    val element: String?,
    val currentLevel: Int,
    val targetLevel: Int,
    val currentNormalLevel: Int,
    val targetNormalLevel: Int,
    val currentSkillLevel: Int,
    val targetSkillLevel: Int,
    val currentBurstLevel: Int,
    val targetBurstLevel: Int,
    val requirementsJson: String,
    val updatedAtMillis: Long,
)
