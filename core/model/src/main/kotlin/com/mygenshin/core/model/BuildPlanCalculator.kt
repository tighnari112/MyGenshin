package com.mygenshin.core.model

import kotlin.math.ceil

object BuildPlanCalculator {

    const val MORA_ITEM_ID = 202
    const val HERO_WIT_ITEM_ID = 104003 // 大英雄的经验 (20,000 EXP)
    const val MYSTIC_ENHANCEMENT_ORE_ID = 104013 // 精锻用魔矿 (10,000 EXP)

    // Cumulative EXP needed to reach each character milestone (1, 20, 40, 50, 60, 70, 80, 90)
    private val CHAR_CUMULATIVE_EXP = listOf(
        1 to 0,
        20 to 120_175,
        40 to 698_500,
        50 to 1_277_600,
        60 to 2_131_725,
        70 to 3_327_650,
        80 to 4_939_500,
        90 to 8_362_650,
    )

    // Cumulative EXP for 5-star weapons (4-star ~2/3, 3-star ~4/9)
    private val WEAPON_5_CUMULATIVE_EXP = listOf(
        1 to 0,
        20 to 121_075,
        40 to 743_875,
        50 to 1_371_725,
        60 to 2_318_600,
        70 to 3_666_700,
        80 to 5_519_050,
        90 to 9_064_450,
    )

    fun estimateCharacterExp(fromLevel: Int, toLevel: Int): Int {
        val from = fromLevel.coerceIn(1, 90)
        val to = toLevel.coerceIn(from, 90)
        return (interpolateExp(CHAR_CUMULATIVE_EXP, to) - interpolateExp(CHAR_CUMULATIVE_EXP, from)).coerceAtLeast(0)
    }

    fun estimateWeaponExp(rarity: Rarity, fromLevel: Int, toLevel: Int): Int {
        val from = fromLevel.coerceIn(1, 90)
        val to = toLevel.coerceIn(from, 90)
        val base = (interpolateExp(WEAPON_5_CUMULATIVE_EXP, to) - interpolateExp(WEAPON_5_CUMULATIVE_EXP, from)).coerceAtLeast(0)
        val scale = when (rarity) {
            Rarity.FIVE -> 1.0
            Rarity.FOUR -> 0.6667
            Rarity.THREE -> 0.4444
            else -> 0.3
        }
        return (base * scale).toInt()
    }

    private fun interpolateExp(table: List<Pair<Int, Int>>, level: Int): Int {
        for (i in 0 until table.size - 1) {
            val (l1, e1) = table[i]
            val (l2, e2) = table[i + 1]
            if (level <= l1) return e1
            if (level in l1..l2) {
                val ratio = (level - l1).toDouble() / (l2 - l1).toDouble()
                return e1 + ((e2 - e1) * ratio).toInt()
            }
        }
        return table.last().second
    }

    fun calculateCharacterRequirements(
        detail: WikiCharacterDetail,
        fromLevel: Int,
        toLevel: Int,
        fromNormal: Int,
        toNormal: Int,
        fromSkill: Int,
        toSkill: Int,
        fromBurst: Int,
        toBurst: Int,
        materials: Map<Int, WikiMaterial>,
    ): List<MaterialRequirement> {
        val counts = LinkedHashMap<Int, Int>()
        var totalMora = 0

        val startPhase = GenshinStatCalculator.resolvePromoteLevel(fromLevel, ascended = false)
        val endPhase = GenshinStatCalculator.resolvePromoteLevel(toLevel, ascended = false)
        for (tier in detail.promotes) {
            if (tier.promoteLevel in (startPhase + 1)..endPhase) {
                totalMora += tier.coinCost
                for ((itemId, count) in tier.costItems) {
                    counts[itemId] = (counts[itemId] ?: 0) + count
                }
            }
        }

        // Character EXP books + Mora (1 Mora per 5 EXP)
        val neededExp = estimateCharacterExp(fromLevel, toLevel)
        if (neededExp > 0) {
            val heroWits = ceil(neededExp / 20_000.0).toInt()
            counts[HERO_WIT_ITEM_ID] = (counts[HERO_WIT_ITEM_ID] ?: 0) + heroWits
            totalMora += neededExp / 5
        }

        // Combat talents (type 0 and type 1 with upgradeable levels; typically first 3 combat talents)
        val upgradeableTalents = detail.talents.filter { it.levels.size >= 10 }
        val talentRanges = listOf(
            fromNormal.coerceIn(1, 10) to toNormal.coerceIn(1, 10),
            fromSkill.coerceIn(1, 10) to toSkill.coerceIn(1, 10),
            fromBurst.coerceIn(1, 10) to toBurst.coerceIn(1, 10),
        )
        upgradeableTalents.take(3).forEachIndexed { idx, talent ->
            val (fromLv, toLv) = talentRanges[idx]
            if (toLv > fromLv) {
                for (lvData in talent.levels) {
                    if (lvData.level in (fromLv + 1)..toLv) {
                        totalMora += lvData.coinCost
                        for ((itemId, count) in lvData.costItems) {
                            counts[itemId] = (counts[itemId] ?: 0) + count
                        }
                    }
                }
            }
        }

        if (totalMora > 0) {
            counts[MORA_ITEM_ID] = (counts[MORA_ITEM_ID] ?: 0) + totalMora
        }

        return buildSortedRequirements(counts, materials)
    }

    fun calculateWeaponRequirements(
        detail: WikiWeaponDetail,
        fromLevel: Int,
        toLevel: Int,
        materials: Map<Int, WikiMaterial>,
    ): List<MaterialRequirement> {
        val counts = LinkedHashMap<Int, Int>()
        var totalMora = 0

        val maxPromote = detail.promotes.maxOfOrNull { it.promoteLevel } ?: 6
        val maxLevelCap = detail.promotes.maxOfOrNull { it.unlockMaxLevel }?.coerceIn(1, 90) ?: 90
        val clampedFrom = fromLevel.coerceIn(1, maxLevelCap)
        val clampedTo = toLevel.coerceIn(clampedFrom, maxLevelCap)
        val startPhase = GenshinStatCalculator.resolvePromoteLevel(clampedFrom, ascended = false, maxPromote = maxPromote)
        val endPhase = GenshinStatCalculator.resolvePromoteLevel(clampedTo, ascended = false, maxPromote = maxPromote)
        for (tier in detail.promotes) {
            if (tier.promoteLevel in (startPhase + 1)..endPhase) {
                totalMora += tier.coinCost
                for ((itemId, count) in tier.costItems) {
                    counts[itemId] = (counts[itemId] ?: 0) + count
                }
            }
        }

        val neededExp = estimateWeaponExp(detail.summary.rarity, clampedFrom, clampedTo)
        if (neededExp > 0) {
            val ores = ceil(neededExp / 10_000.0).toInt()
            counts[MYSTIC_ENHANCEMENT_ORE_ID] = (counts[MYSTIC_ENHANCEMENT_ORE_ID] ?: 0) + ores
            totalMora += neededExp / 10
        }

        if (totalMora > 0) {
            counts[MORA_ITEM_ID] = (counts[MORA_ITEM_ID] ?: 0) + totalMora
        }

        return buildSortedRequirements(counts, materials)
    }

    fun aggregatePlans(plans: List<BuildPlan>): List<MaterialRequirement> {
        val merged = LinkedHashMap<Int, MaterialRequirement>()
        for (plan in plans) {
            for (req in plan.requirements) {
                val existing = merged[req.materialId]
                merged[req.materialId] = if (existing == null) {
                    req
                } else {
                    existing.copy(count = existing.count + req.count)
                }
            }
        }
        return merged.values.sortedWith(
            compareBy<MaterialRequirement> { materialSortBucket(it.materialId, it.category) }
                .thenByDescending { it.rarity.stars }
                .thenByDescending { it.count },
        )
    }

    private fun buildSortedRequirements(
        counts: Map<Int, Int>,
        materials: Map<Int, WikiMaterial>,
    ): List<MaterialRequirement> = counts.entries
        .filter { it.value > 0 }
        .map { (id, count) ->
            val mat = materials[id]
            MaterialRequirement(
                materialId = id,
                name = mat?.name ?: defaultMaterialName(id),
                icon = mat?.icon ?: defaultMaterialIcon(id),
                rarity = mat?.rarity ?: defaultMaterialRarity(id),
                count = count,
                category = mat?.typeDisplayName ?: defaultMaterialCategory(id),
            )
        }
        .sortedWith(
            compareBy<MaterialRequirement> { materialSortBucket(it.materialId, it.category) }
                .thenByDescending { it.rarity.stars }
                .thenBy { it.materialId },
        )

    private fun materialSortBucket(id: Int, category: String): Int = when {
        id == MORA_ITEM_ID -> 0
        id == HERO_WIT_ITEM_ID || id == MYSTIC_ENHANCEMENT_ORE_ID -> 1
        category.contains("天赋") || category.contains("武器突破") -> 2
        category.contains("培养") || category.contains("突破") -> 3
        category.contains("特产") -> 4
        else -> 5
    }

    private fun defaultMaterialName(id: Int): String = when (id) {
        MORA_ITEM_ID -> "摩拉"
        HERO_WIT_ITEM_ID -> "大英雄的经验"
        MYSTIC_ENHANCEMENT_ORE_ID -> "精锻用魔矿"
        else -> "材料 #$id"
    }

    private fun defaultMaterialIcon(id: Int): String = when (id) {
        MORA_ITEM_ID -> "UI_ItemIcon_202"
        HERO_WIT_ITEM_ID -> "UI_ItemIcon_104003"
        MYSTIC_ENHANCEMENT_ORE_ID -> "UI_ItemIcon_104013"
        else -> "UI_ItemIcon_$id"
    }

    private fun defaultMaterialRarity(id: Int): Rarity = when (id) {
        MORA_ITEM_ID -> Rarity.THREE
        HERO_WIT_ITEM_ID -> Rarity.FOUR
        MYSTIC_ENHANCEMENT_ORE_ID -> Rarity.THREE
        else -> Rarity.THREE
    }

    private fun defaultMaterialCategory(id: Int): String = when (id) {
        MORA_ITEM_ID -> "货币"
        HERO_WIT_ITEM_ID -> "经验书"
        MYSTIC_ENHANCEMENT_ORE_ID -> "强化矿"
        else -> "养成材料"
    }
}
