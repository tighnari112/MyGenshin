package com.mygenshin.core.model

import java.util.Locale
import kotlin.math.roundToInt

object GenshinStatCalculator {

    private val ASCENSION_CAPS = intArrayOf(20, 40, 50, 60, 70, 80, 90)

    /**
     * Resolves ascension phase (0..6) for a given [level] and [ascended] flag.
     * At boundary levels (20, 40, 50, 60, 70, 80), [ascended] = true picks the post-ascension phase.
     */
    fun resolvePromoteLevel(level: Int, ascended: Boolean, maxPromote: Int = 6): Int {
        val clamped = level.coerceIn(1, 90)
        var phase = 0
        for (i in 0 until ASCENSION_CAPS.size - 1) {
            val cap = ASCENSION_CAPS[i]
            if (clamped > cap || (clamped == cap && ascended)) {
                phase = i + 1
            }
        }
        return phase.coerceIn(0, maxPromote)
    }

    fun calculateCharacterStats(
        detail: WikiCharacterDetail,
        level: Int,
        ascended: Boolean,
        curveTable: StatCurveTable?,
    ): ComputedCharacterStats {
        val clampedLevel = level.coerceIn(1, 90)
        val maxPromote = detail.promotes.maxOfOrNull { it.promoteLevel } ?: 6
        val promoteLevel = resolvePromoteLevel(clampedLevel, ascended, maxPromote)
        val promote = detail.promotes.firstOrNull { it.promoteLevel == promoteLevel }
        val levelCurve = curveTable?.levelCurves?.get(clampedLevel).orEmpty()

        val totals = LinkedHashMap<String, Double>()
        for (prop in detail.baseProps) {
            val mult = levelCurve[prop.curveType] ?: 1.0
            totals[prop.propType] = prop.initValue * mult
        }
        if (promote != null) {
            for ((propType, addValue) in promote.addProps) {
                totals[propType] = (totals[propType] ?: 0.0) + addValue
            }
        }

        val specialProp = detail.summary.specialProp
        val baseBonus = when (specialProp) {
            "FIGHT_PROP_CRITICAL" -> 0.05
            "FIGHT_PROP_CRITICAL_HURT" -> 0.50
            "FIGHT_PROP_CHARGE_EFFICIENCY" -> 1.00
            else -> 0.0
        }
        val specialValue = (totals[specialProp] ?: 0.0) + baseBonus

        return ComputedCharacterStats(
            level = clampedLevel,
            ascended = ascended && clampedLevel in listOf(20, 40, 50, 60, 70, 80),
            maxHp = totals["FIGHT_PROP_BASE_HP"] ?: 0.0,
            atk = totals["FIGHT_PROP_BASE_ATTACK"] ?: 0.0,
            def = totals["FIGHT_PROP_BASE_DEFENSE"] ?: 0.0,
            specialPropType = specialProp,
            specialPropName = detail.summary.specialPropName,
            specialPropValue = specialValue,
        )
    }

    fun calculateWeaponStats(
        detail: WikiWeaponDetail,
        level: Int,
        ascended: Boolean,
        curveTable: StatCurveTable?,
    ): ComputedWeaponStats {
        val maxCap = detail.promotes.maxOfOrNull { it.unlockMaxLevel } ?: 90
        val clampedLevel = level.coerceIn(1, maxCap)
        val maxPromote = detail.promotes.maxOfOrNull { it.promoteLevel } ?: 6
        val promoteLevel = resolvePromoteLevel(clampedLevel, ascended, maxPromote)
        val promote = detail.promotes.firstOrNull { it.promoteLevel == promoteLevel }
        val levelCurve = curveTable?.levelCurves?.get(clampedLevel).orEmpty()

        val totals = LinkedHashMap<String, Double>()
        for (prop in detail.baseProps) {
            val mult = levelCurve[prop.curveType] ?: 1.0
            totals[prop.propType] = prop.initValue * mult
        }
        if (promote != null) {
            for ((propType, addValue) in promote.addProps) {
                totals[propType] = (totals[propType] ?: 0.0) + addValue
            }
        }

        val subType = detail.summary.specialProp
        return ComputedWeaponStats(
            level = clampedLevel,
            ascended = ascended && clampedLevel in listOf(20, 40, 50, 60, 70, 80) && clampedLevel < maxCap,
            baseAtk = totals["FIGHT_PROP_BASE_ATTACK"] ?: 0.0,
            subStatType = subType,
            subStatName = detail.summary.specialPropName,
            subStatValue = if (subType == "NONE") 0.0 else (totals[subType] ?: 0.0),
        )
    }

    fun isPercentageProp(propType: String): Boolean = when (propType) {
        "FIGHT_PROP_BASE_HP",
        "FIGHT_PROP_HP",
        "FIGHT_PROP_MAX_HP",
        "FIGHT_PROP_CUR_HP",
        "FIGHT_PROP_BASE_ATTACK",
        "FIGHT_PROP_BASE_ATK",
        "FIGHT_PROP_ATTACK",
        "FIGHT_PROP_CUR_ATTACK",
        "FIGHT_PROP_BASE_DEFENSE",
        "FIGHT_PROP_DEFENSE",
        "FIGHT_PROP_CUR_DEFENSE",
        "FIGHT_PROP_ELEMENT_MASTERY",
        "NONE",
        "" -> false
        else -> true
    }

    fun formatPropValue(propType: String, value: Double): String {
        return if (isPercentageProp(propType)) {
            String.format(Locale.US, "%.1f%%", value * 100.0)
        } else {
            value.roundToInt().toString()
        }
    }

    /**
     * Formats an Enka flat stat value where percentages are already scaled to 0..100+
     * (e.g. `31.1` for `31.1%` crit rate, `4780.0` for flat `4780` HP).
     */
    fun formatEnkaFlatStat(propType: String, rawValue: Double): String {
        return if (isPercentageProp(propType)) {
            String.format(Locale.US, "%.1f%%", rawValue)
        } else {
            rawValue.roundToInt().toString()
        }
    }
}
