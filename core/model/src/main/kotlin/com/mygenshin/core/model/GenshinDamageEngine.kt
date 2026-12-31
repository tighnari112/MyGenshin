package com.mygenshin.core.model

import kotlin.math.round

/**
 * Deterministic Genshin Impact damage & elemental reaction formula engine.
 *
 * Covers:
 * - Standard direct hits (Base × DMG% × Crit × DEF × RES)
 * - Amplifying reactions (Vaporize 1.5x/2.0x, Melt 1.5x/2.0x; EM curve 2.78*EM/(EM+1400))
 * - Additive Quicken reactions (Aggravate 1.15, Spread 1.25; EM curve 5*EM/(EM+1200))
 * - Transformative reactions (Swirl 0.6, Superconduct 1.5, Electro-Charged 2.0, Shatter 3.0,
 *   Overload 2.75, Bloom 2.0, Hyperbloom 3.0, Burgeon 3.0, Burning 0.25; EM curve 16*EM/(EM+2000), ignores DEF)
 * - 6.x/7.x Lunar & Star-shining reactions (Star-Swirl 0.75, Star-Vortex L1 2.0 / L2 3.0,
 *   Star-Superconduct 1.0, Lunar-Charged 3.0; EM curve 6*EM/(EM+2000), ignores DEF, supports Crit,
 *   Elevation / 擢升区, Base/Skill multiplier boosts, and both real-reaction LevelMultiplier vs
 *   "considered as reaction" SkillMultiplier modes)
 */
enum class GenshinReactionKind(
    val id: String,
    val displayName: String,
    val category: Category,
    val defaultCoeff: Double,
    val ignoresDef: Boolean = false,
    val defaultCanCrit: Boolean = true,
) {
    NONE("none", "无反应直伤", Category.DIRECT, 1.0),

    // Amplifying reactions (增幅反应)
    VAPORIZE_1_5("vaporize_1.5", "蒸发 (火打水 1.5×)", Category.AMPLIFYING, 1.5),
    VAPORIZE_2_0("vaporize_2.0", "蒸发 (水打火 2.0×)", Category.AMPLIFYING, 2.0),
    MELT_1_5("melt_1.5", "融化 (冰打火 1.5×)", Category.AMPLIFYING, 1.5),
    MELT_2_0("melt_2.0", "融化 (火打冰 2.0×)", Category.AMPLIFYING, 2.0),

    // Additive Quicken reactions (激化反应)
    AGGRAVATE("aggravate", "超激化 (1.15)", Category.ADDITIVE, 1.15),
    SPREAD("spread", "蔓激化 (1.25)", Category.ADDITIVE, 1.25),

    // Transformative reactions (剧变反应 — 5.2+ coefficients)
    BURNING("burning", "燃烧 (0.25)", Category.TRANSFORMATIVE, 0.25, ignoresDef = true, defaultCanCrit = false),
    SWIRL("swirl", "扩散 (0.60)", Category.TRANSFORMATIVE, 0.60, ignoresDef = true, defaultCanCrit = false),
    SUPERCONDUCT("superconduct", "超导 (1.50)", Category.TRANSFORMATIVE, 1.50, ignoresDef = true, defaultCanCrit = false),
    ELECTRO_CHARGED("electro_charged", "感电 (2.00)", Category.TRANSFORMATIVE, 2.00, ignoresDef = true, defaultCanCrit = false),
    BLOOM("bloom", "绽放 (2.00)", Category.TRANSFORMATIVE, 2.00, ignoresDef = true, defaultCanCrit = false),
    OVERLOAD("overload", "超载 (2.75)", Category.TRANSFORMATIVE, 2.75, ignoresDef = true, defaultCanCrit = false),
    SHATTER("shatter", "碎冰 (3.00)", Category.TRANSFORMATIVE, 3.00, ignoresDef = true, defaultCanCrit = false),
    HYPERBLOOM("hyperbloom", "超绽放 (3.00)", Category.TRANSFORMATIVE, 3.00, ignoresDef = true, defaultCanCrit = false),
    BURGEON("burgeon", "烈绽放 (3.00)", Category.TRANSFORMATIVE, 3.00, ignoresDef = true, defaultCanCrit = false),

    // 6.x/7.x Star-shining & Lunar reactions (星烁/月感电体系 — EM 曲线 6*EM/(EM+2000), 无防御区, 可暴击, 含擢升区)
    STAR_SWIRL("star_swirl", "星扩散 (0.75)", Category.STAR_LUNAR, 0.75, ignoresDef = true, defaultCanCrit = true),
    STAR_VORTEX_L1("star_vortex_l1", "星辉风旋·一级 (2.00)", Category.STAR_LUNAR, 2.00, ignoresDef = true, defaultCanCrit = true),
    STAR_VORTEX_L2("star_vortex_l2", "星辉风旋·二级 (3.00)", Category.STAR_LUNAR, 3.00, ignoresDef = true, defaultCanCrit = true),
    STAR_SUPERCONDUCT("star_superconduct", "星超导 (1.00)", Category.STAR_LUNAR, 1.00, ignoresDef = true, defaultCanCrit = true),
    LUNAR_CHARGED("lunar_charged", "月感电 (3.00)", Category.STAR_LUNAR, 3.00, ignoresDef = true, defaultCanCrit = true),
    ;

    enum class Category {
        DIRECT,
        AMPLIFYING,
        ADDITIVE,
        TRANSFORMATIVE,
        STAR_LUNAR,
    }

    companion object {
        fun parse(raw: String): GenshinReactionKind {
            val normalized = raw.trim().lowercase().replace('-', '_').replace(' ', '_')
            return when (normalized) {
                "", "none", "direct", "normal", "无" -> NONE
                "vaporize_2.0", "vaporize_2", "vaporize_hydro", "vape_2.0", "vape_2", "水蒸发" -> VAPORIZE_2_0
                "vaporize_1.5", "vaporize", "vaporize_pyro", "vape", "vape_1.5", "蒸发", "火蒸发" -> VAPORIZE_1_5
                "melt_2.0", "melt_2", "melt_pyro", "火融化" -> MELT_2_0
                "melt_1.5", "melt", "melt_cryo", "融化", "冰融化" -> MELT_1_5
                "aggravate", "超激化" -> AGGRAVATE
                "spread", "蔓激化" -> SPREAD
                "burning", "燃烧" -> BURNING
                "swirl", "扩散" -> SWIRL
                "superconduct", "超导" -> SUPERCONDUCT
                "electro_charged", "electrocharged", "ec", "感电" -> ELECTRO_CHARGED
                "bloom", "绽放" -> BLOOM
                "overload", "overloaded", "超载" -> OVERLOAD
                "shatter", "shattered", "碎冰" -> SHATTER
                "hyperbloom", "超绽放" -> HYPERBLOOM
                "burgeon", "烈绽放" -> BURGEON
                "star_swirl", "starswirl", "星扩散" -> STAR_SWIRL
                "star_vortex_l1", "star_vortex_1", "星辉风旋一级", "风旋一级" -> STAR_VORTEX_L1
                "star_vortex_l2", "star_vortex_2", "star_vortex", "星辉风旋", "星辉风旋二级", "风旋二级" -> STAR_VORTEX_L2
                "star_superconduct", "星超导" -> STAR_SUPERCONDUCT
                "lunar_charged", "lunarcharged", "月感电" -> LUNAR_CHARGED
                else -> entries.firstOrNull { it.id == normalized } ?: NONE
            }
        }
    }
}

data class DamageCalcInput(
    val baseStat: Double = 2000.0,
    val multiplierPct: Double = 100.0,
    val flatBonus: Double = 0.0,
    val dmgBonusPct: Double = 46.6,
    val critRatePct: Double = 70.0,
    val critDmgPct: Double = 140.0,
    val em: Double = 0.0,
    val reaction: GenshinReactionKind = GenshinReactionKind.NONE,
    val reactionBonusPct: Double = 0.0,
    val reactionCoeffOverride: Double? = null,
    val useSkillBaseForStarReaction: Boolean = false,
    val baseMultiplierBonusPct: Double = 0.0,
    val skillMultiplierBonusPct: Double = 0.0,
    val reactionBaseFlatBonus: Double = 0.0,
    val elevationPct: Double = 0.0,
    val canCritOverride: Boolean? = null,
    val charLevel: Int = 90,
    val enemyLevel: Int = 90,
    val defReductionPct: Double = 0.0,
    val defIgnorePct: Double = 0.0,
    val enemyResPct: Double = 10.0,
    val resShredPct: Double = 0.0,
)

data class DamageMultiplierBreakdown(
    val baseDamage: Double,
    val dmgBonusMultiplier: Double,
    val critExpectedMultiplier: Double,
    val critHitMultiplier: Double,
    val reactionMultiplier: Double,
    val emBonusMultiplier: Double,
    val defenseMultiplier: Double,
    val resistanceMultiplier: Double,
    val elevationMultiplier: Double,
    val levelMultiplier: Double,
)

data class DamageCalcResult(
    val expected: Double,
    val crit: Double,
    val nonCrit: Double,
    val reaction: GenshinReactionKind,
    val breakdown: DamageMultiplierBreakdown,
    val formulaSummary: String,
)

data class BuildComparisonEntry(
    val label: String,
    val expected: Double,
    val crit: Double,
    val nonCrit: Double,
    val deltaExpected: Double,
    val deltaPct: Double,
)

object GenshinDamageEngine {

    /**
     * Exact Genshin Impact character level multiplier anchors (等级系数表).
     * Intermediate levels use piecewise linear interpolation between anchor points.
     */
    private val LEVEL_MULTIPLIER_ANCHORS: List<Pair<Int, Double>> = listOf(
        1 to 17.1656,
        10 to 34.1433,
        20 to 80.5848,
        30 to 136.2929,
        40 to 207.3820,
        50 to 323.6016,
        60 to 492.8849,
        70 to 765.6402,
        75 to 914.2291,
        80 to 1077.4437,
        85 to 1253.8357,
        90 to 1446.8535,
        95 to 1561.4680,
        100 to 1674.8092,
    )

    fun levelMultiplier(level: Int): Double {
        val lv = level.coerceIn(1, 100)
        val exact = LEVEL_MULTIPLIER_ANCHORS.firstOrNull { it.first == lv }
        if (exact != null) return exact.second
        for (i in 0 until LEVEL_MULTIPLIER_ANCHORS.lastIndex) {
            val (l1, v1) = LEVEL_MULTIPLIER_ANCHORS[i]
            val (l2, v2) = LEVEL_MULTIPLIER_ANCHORS[i + 1]
            if (lv in l1..l2) {
                val t = (lv - l1).toDouble() / (l2 - l1).toDouble()
                return v1 + (v2 - v1) * t
            }
        }
        return LEVEL_MULTIPLIER_ANCHORS.last().second
    }

    fun amplifyingEmBonus(em: Double): Double {
        val safeEm = em.coerceAtLeast(0.0)
        return (2.78 * safeEm) / (safeEm + 1400.0)
    }

    fun additiveEmBonus(em: Double): Double {
        val safeEm = em.coerceAtLeast(0.0)
        return (5.0 * safeEm) / (safeEm + 1200.0)
    }

    fun transformativeEmBonus(em: Double): Double {
        val safeEm = em.coerceAtLeast(0.0)
        return (16.0 * safeEm) / (safeEm + 2000.0)
    }

    fun starLunarEmBonus(em: Double): Double {
        val safeEm = em.coerceAtLeast(0.0)
        return (6.0 * safeEm) / (safeEm + 2000.0)
    }

    fun defenseMultiplier(
        charLevel: Int,
        enemyLevel: Int,
        defReductionPct: Double = 0.0,
        defIgnorePct: Double = 0.0,
    ): Double {
        val c = charLevel.coerceIn(1, 100) + 100.0
        val e = enemyLevel.coerceIn(1, 120) + 100.0
        val defRed = defReductionPct.coerceIn(0.0, 90.0) / 100.0
        val defIgn = defIgnorePct.coerceIn(0.0, 100.0) / 100.0
        return c / (c + e * (1.0 - defRed) * (1.0 - defIgn))
    }

    fun resistanceMultiplier(enemyResPct: Double, resShredPct: Double = 0.0): Double {
        val effRes = (enemyResPct - resShredPct) / 100.0
        return when {
            effRes < 0.0 -> 1.0 - effRes / 2.0
            effRes < 0.75 -> 1.0 - effRes
            else -> 1.0 / (4.0 * effRes + 1.0)
        }
    }

    private fun Double.finiteOr(fallback: Double): Double = if (isFinite()) this else fallback

    fun computeDamage(input: DamageCalcInput): DamageCalcResult {
        val cr = input.critRatePct.finiteOr(0.0).coerceIn(0.0, 100.0) / 100.0
        val cd = input.critDmgPct.finiteOr(0.0).coerceAtLeast(0.0) / 100.0
        val canCrit = input.canCritOverride ?: input.reaction.defaultCanCrit
        val critExpectedMult = if (canCrit) 1.0 + cr * cd else 1.0
        val critHitMult = if (canCrit) 1.0 + cd else 1.0

        val baseStat = input.baseStat.finiteOr(0.0).coerceAtLeast(0.0)
        val multiplierPct = input.multiplierPct.finiteOr(0.0).coerceAtLeast(0.0)
        val flatBonus = input.flatBonus.finiteOr(0.0)
        val reactionBaseFlatBonus = input.reactionBaseFlatBonus.finiteOr(0.0)
        val dmgBonusPct = input.dmgBonusPct.finiteOr(0.0)
        val em = input.em.finiteOr(0.0).coerceAtLeast(0.0)
        val reactionBonusPct = input.reactionBonusPct.finiteOr(0.0)
        val baseMultiplierBonusPct = input.baseMultiplierBonusPct.finiteOr(0.0)
        val skillMultiplierBonusPct = input.skillMultiplierBonusPct.finiteOr(0.0)
        val elevationPct = input.elevationPct.finiteOr(0.0)
        val defReductionPct = input.defReductionPct.finiteOr(0.0)
        val defIgnorePct = input.defIgnorePct.finiteOr(0.0)
        val enemyResPct = input.enemyResPct.finiteOr(10.0)
        val resShredPct = input.resShredPct.finiteOr(0.0)

        val lvMult = levelMultiplier(input.charLevel)
        val defMult = if (input.reaction.ignoresDef) {
            1.0
        } else {
            defenseMultiplier(
                charLevel = input.charLevel,
                enemyLevel = input.enemyLevel,
                defReductionPct = defReductionPct,
                defIgnorePct = defIgnorePct,
            )
        }
        val resMult = resistanceMultiplier(enemyResPct, resShredPct)
        val elevationMult = (1.0 + elevationPct / 100.0).coerceAtLeast(0.0)
        val coeff = (input.reactionCoeffOverride?.takeIf { it.isFinite() && it >= 0.0 } ?: input.reaction.defaultCoeff)
        val baseSkillDmg = baseStat * (multiplierPct / 100.0) *
            (1.0 + baseMultiplierBonusPct / 100.0).coerceAtLeast(0.0) *
            (1.0 + skillMultiplierBonusPct / 100.0).coerceAtLeast(0.0)

        return when (input.reaction.category) {
            GenshinReactionKind.Category.DIRECT -> {
                val baseTotal = (baseSkillDmg + flatBonus).coerceAtLeast(0.0)
                val dmgMult = (1.0 + dmgBonusPct / 100.0).coerceAtLeast(0.0)
                val nonCrit = baseTotal * dmgMult * defMult * resMult * elevationMult
                val crit = nonCrit * critHitMult
                val expected = nonCrit * critExpectedMult
                DamageCalcResult(
                    expected = round1(expected),
                    crit = round1(crit),
                    nonCrit = round1(nonCrit),
                    reaction = input.reaction,
                    breakdown = DamageMultiplierBreakdown(
                        baseDamage = round1(baseTotal),
                        dmgBonusMultiplier = round4(dmgMult),
                        critExpectedMultiplier = round4(critExpectedMult),
                        critHitMultiplier = round4(critHitMult),
                        reactionMultiplier = 1.0,
                        emBonusMultiplier = 1.0,
                        defenseMultiplier = round4(defMult),
                        resistanceMultiplier = round4(resMult),
                        elevationMultiplier = round4(elevationMult),
                        levelMultiplier = round2(lvMult),
                    ),
                    formulaSummary = "直伤 = 基础区 × 增伤区 × 暴击区 × 防御区 × 抗性区 × 擢升区",
                )
            }

            GenshinReactionKind.Category.AMPLIFYING -> {
                val baseTotal = (baseSkillDmg + flatBonus).coerceAtLeast(0.0)
                val dmgMult = (1.0 + dmgBonusPct / 100.0).coerceAtLeast(0.0)
                val emBonus = amplifyingEmBonus(em)
                val reactionMult = coeff * (1.0 + emBonus + reactionBonusPct / 100.0).coerceAtLeast(0.0)
                val nonCrit = baseTotal * dmgMult * reactionMult * defMult * resMult * elevationMult
                val crit = nonCrit * critHitMult
                val expected = nonCrit * critExpectedMult
                DamageCalcResult(
                    expected = round1(expected),
                    crit = round1(crit),
                    nonCrit = round1(nonCrit),
                    reaction = input.reaction,
                    breakdown = DamageMultiplierBreakdown(
                        baseDamage = round1(baseTotal),
                        dmgBonusMultiplier = round4(dmgMult),
                        critExpectedMultiplier = round4(critExpectedMult),
                        critHitMultiplier = round4(critHitMult),
                        reactionMultiplier = round4(reactionMult),
                        emBonusMultiplier = round4(1.0 + emBonus),
                        defenseMultiplier = round4(defMult),
                        resistanceMultiplier = round4(resMult),
                        elevationMultiplier = round4(elevationMult),
                        levelMultiplier = round2(lvMult),
                    ),
                    formulaSummary = "${input.reaction.displayName} = 基础区 × 增伤区 × [${coeff}×(1+精通+反应增伤)] × 暴击区 × 防御区 × 抗性区",
                )
            }

            GenshinReactionKind.Category.ADDITIVE -> {
                val emBonus = additiveEmBonus(em)
                val quickenBonus = coeff * lvMult * (1.0 + emBonus + reactionBonusPct / 100.0).coerceAtLeast(0.0)
                val baseTotal = (baseSkillDmg + flatBonus + quickenBonus).coerceAtLeast(0.0)
                val dmgMult = (1.0 + dmgBonusPct / 100.0).coerceAtLeast(0.0)
                val nonCrit = baseTotal * dmgMult * defMult * resMult * elevationMult
                val crit = nonCrit * critHitMult
                val expected = nonCrit * critExpectedMult
                DamageCalcResult(
                    expected = round1(expected),
                    crit = round1(crit),
                    nonCrit = round1(nonCrit),
                    reaction = input.reaction,
                    breakdown = DamageMultiplierBreakdown(
                        baseDamage = round1(baseTotal),
                        dmgBonusMultiplier = round4(dmgMult),
                        critExpectedMultiplier = round4(critExpectedMult),
                        critHitMultiplier = round4(critHitMult),
                        reactionMultiplier = round1(quickenBonus),
                        emBonusMultiplier = round4(1.0 + emBonus),
                        defenseMultiplier = round4(defMult),
                        resistanceMultiplier = round4(resMult),
                        elevationMultiplier = round4(elevationMult),
                        levelMultiplier = round2(lvMult),
                    ),
                    formulaSummary = "${input.reaction.displayName} = (技能基础 + 等级系数×${coeff}×(1+精通+反应增伤)) × 增伤区 × 暴击区 × 防御区 × 抗性区",
                )
            }

            GenshinReactionKind.Category.TRANSFORMATIVE -> {
                val emBonus = transformativeEmBonus(em)
                val reactionStrength = (1.0 + emBonus + reactionBonusPct / 100.0).coerceAtLeast(0.0)
                val baseTotal = (lvMult * coeff * reactionStrength + reactionBaseFlatBonus + flatBonus).coerceAtLeast(0.0)
                val nonCrit = baseTotal * resMult * elevationMult
                val crit = nonCrit * critHitMult
                val expected = nonCrit * critExpectedMult
                DamageCalcResult(
                    expected = round1(expected),
                    crit = round1(crit),
                    nonCrit = round1(nonCrit),
                    reaction = input.reaction,
                    breakdown = DamageMultiplierBreakdown(
                        baseDamage = round1(baseTotal),
                        dmgBonusMultiplier = 1.0,
                        critExpectedMultiplier = round4(critExpectedMult),
                        critHitMultiplier = round4(critHitMult),
                        reactionMultiplier = round4(coeff * reactionStrength),
                        emBonusMultiplier = round4(1.0 + emBonus),
                        defenseMultiplier = 1.0,
                        resistanceMultiplier = round4(resMult),
                        elevationMultiplier = round4(elevationMult),
                        levelMultiplier = round2(lvMult),
                    ),
                    formulaSummary = "${input.reaction.displayName} = 等级系数 × ${coeff} × (1 + 16EM/(EM+2000) + 反应增伤) × 抗性区（无防御区）",
                )
            }

            GenshinReactionKind.Category.STAR_LUNAR -> {
                // Official Star-shining / Lunar formula:
                // [ (LevelMult OR SkillBase) * (1 + BaseMultBonus) * (1 + SkillMultBonus) * ReactionCoeff * (1 + 6EM/(EM+2000) + ReactionBonus) + ReactionFlatBonus + FlatBonus ] * Res * Crit * Elevation
                val emBonus = starLunarEmBonus(em)
                val reactionStrength = (1.0 + emBonus + reactionBonusPct / 100.0).coerceAtLeast(0.0)
                val coreBase = if (input.useSkillBaseForStarReaction) {
                    baseStat * (multiplierPct / 100.0)
                } else {
                    lvMult
                }
                val boostedCore = coreBase *
                    (1.0 + baseMultiplierBonusPct / 100.0).coerceAtLeast(0.0) *
                    (1.0 + skillMultiplierBonusPct / 100.0).coerceAtLeast(0.0)
                val bracket = (boostedCore * coeff * reactionStrength + reactionBaseFlatBonus + flatBonus).coerceAtLeast(0.0)
                val nonCrit = bracket * resMult * elevationMult
                val crit = nonCrit * critHitMult
                val expected = nonCrit * critExpectedMult
                val modeTag = if (input.useSkillBaseForStarReaction) "视为反应直伤（技能倍率）" else "真实反应（等级系数）"
                DamageCalcResult(
                    expected = round1(expected),
                    crit = round1(crit),
                    nonCrit = round1(nonCrit),
                    reaction = input.reaction,
                    breakdown = DamageMultiplierBreakdown(
                        baseDamage = round1(bracket),
                        dmgBonusMultiplier = 1.0,
                        critExpectedMultiplier = round4(critExpectedMult),
                        critHitMultiplier = round4(critHitMult),
                        reactionMultiplier = round4(coeff * reactionStrength),
                        emBonusMultiplier = round4(1.0 + emBonus),
                        defenseMultiplier = 1.0,
                        resistanceMultiplier = round4(resMult),
                        elevationMultiplier = round4(elevationMult),
                        levelMultiplier = round2(lvMult),
                    ),
                    formulaSummary = "${input.reaction.displayName} [$modeTag] = [基数×${coeff}×(1+6EM/(EM+2000)+反应增伤)+基础附加] × 抗性区 × 暴击区 × 擢升区（无防御区）",
                )
            }
        }
    }

    fun compareBuilds(
        baseline: DamageCalcInput,
        variants: List<Pair<String, DamageCalcInput>>,
    ): Pair<DamageCalcResult, List<BuildComparisonEntry>> {
        val baseRes = computeDamage(baseline)
        val entries = variants.map { (label, variantInput) ->
            val res = computeDamage(variantInput)
            val delta = res.expected - baseRes.expected
            val deltaPct = if (baseRes.expected > 0.0) (delta / baseRes.expected) * 100.0 else 0.0
            BuildComparisonEntry(
                label = label,
                expected = res.expected,
                crit = res.crit,
                nonCrit = res.nonCrit,
                deltaExpected = round1(delta),
                deltaPct = round2(deltaPct),
            )
        }
        return baseRes to entries
    }

    fun reactionReferenceTable(charLevel: Int = 90): Map<String, Double> {
        val lv = levelMultiplier(charLevel)
        return linkedMapOf(
            "level" to charLevel.coerceIn(1, 100).toDouble(),
            "level_multiplier" to round2(lv),
            "swirl_base" to round1(lv * GenshinReactionKind.SWIRL.defaultCoeff),
            "superconduct_base" to round1(lv * GenshinReactionKind.SUPERCONDUCT.defaultCoeff),
            "electro_charged_base" to round1(lv * GenshinReactionKind.ELECTRO_CHARGED.defaultCoeff),
            "overload_base" to round1(lv * GenshinReactionKind.OVERLOAD.defaultCoeff),
            "bloom_base" to round1(lv * GenshinReactionKind.BLOOM.defaultCoeff),
            "hyperbloom_base" to round1(lv * GenshinReactionKind.HYPERBLOOM.defaultCoeff),
            "burgeon_base" to round1(lv * GenshinReactionKind.BURGEON.defaultCoeff),
            "aggravate_flat_base" to round1(lv * GenshinReactionKind.AGGRAVATE.defaultCoeff),
            "spread_flat_base" to round1(lv * GenshinReactionKind.SPREAD.defaultCoeff),
            "star_swirl_base" to round1(lv * GenshinReactionKind.STAR_SWIRL.defaultCoeff),
            "star_vortex_l1_base" to round1(lv * GenshinReactionKind.STAR_VORTEX_L1.defaultCoeff),
            "star_vortex_l2_base" to round1(lv * GenshinReactionKind.STAR_VORTEX_L2.defaultCoeff),
            "lunar_charged_base" to round1(lv * GenshinReactionKind.LUNAR_CHARGED.defaultCoeff),
        )
    }

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0
    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
    private fun round4(v: Double): Double = round(v * 10000.0) / 10000.0
}
