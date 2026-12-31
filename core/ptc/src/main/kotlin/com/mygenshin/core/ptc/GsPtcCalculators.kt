package com.mygenshin.core.ptc

import com.mygenshin.core.model.ArtifactBuildArchetype
import com.mygenshin.core.model.ArtifactBuildEvaluator
import com.mygenshin.core.model.ArtifactPieceEvalInput
import com.mygenshin.core.model.ArtifactSubstatEvalInput
import com.mygenshin.core.model.DamageCalcInput
import com.mygenshin.core.model.GenshinDamageEngine
import com.mygenshin.core.model.GenshinReactionKind
import com.mygenshin.core.model.SubstatKind
import com.mygenshin.core.model.WishIncomeInput
import com.mygenshin.core.model.WishPlanTarget
import com.mygenshin.core.model.WishPlannerEngine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.math.round

/**
 * Deterministic Genshin Impact numeric calculators invoked by the PTC sandbox (`gs.calc.*`)
 * backed by [GenshinDamageEngine] and [ArtifactBuildEvaluator] so damage multipliers,
 * reaction curves (including 6.x/7.x Star-shining/Lunar reactions), and effective substat
 * rolls have zero LLM arithmetic error.
 */
object GsPtcCalculators {

    private val PERCENT_NUMBER = Regex("""([0-9]+(?:\.[0-9]+)?)""")

    fun computeDamageExpectation(args: JsonObject?): JsonObject {
        val input = parseDamageInput(args)
        val result = GenshinDamageEngine.computeDamage(input)
        return buildJsonObject {
            put("expected", result.expected)
            put("crit", result.crit)
            put("non_crit", result.nonCrit)
            put("reaction_kind", result.reaction.id)
            put("reaction_name", result.reaction.displayName)
            put("formula_summary", result.formulaSummary)
            put(
                "multipliers",
                buildJsonObject {
                    put("base", result.breakdown.baseDamage)
                    put("dmg_bonus", result.breakdown.dmgBonusMultiplier)
                    put("crit_expected", result.breakdown.critExpectedMultiplier)
                    put("crit_hit", result.breakdown.critHitMultiplier)
                    put("reaction", result.breakdown.reactionMultiplier)
                    put("em_bonus", result.breakdown.emBonusMultiplier)
                    put("def", result.breakdown.defenseMultiplier)
                    put("res", result.breakdown.resistanceMultiplier)
                    put("elevation", result.breakdown.elevationMultiplier)
                    put("level_multiplier", result.breakdown.levelMultiplier)
                },
            )
        }
    }

    fun computeBuildComparison(args: JsonObject?): JsonObject {
        val baselineObj = args?.get("baseline") as? JsonObject ?: args
        val baseline = parseDamageInput(baselineObj)
        val variantsArr = args?.get("variants") as? JsonArray ?: JsonArray(emptyList())
        val variants = variantsArr.mapIndexedNotNull { idx, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val label = obj.string("label", "name").ifBlank { "方案 ${idx + 1}" }
            val merged = mergeJsonObjects(baselineObj, obj)
            label to parseDamageInput(merged)
        }
        val (baseRes, comparisons) = GenshinDamageEngine.compareBuilds(baseline, variants)
        return buildJsonObject {
            put(
                "baseline",
                buildJsonObject {
                    put("expected", baseRes.expected)
                    put("crit", baseRes.crit)
                    put("non_crit", baseRes.nonCrit)
                    put("reaction_kind", baseRes.reaction.id)
                },
            )
            put(
                "variants",
                buildJsonArray {
                    comparisons.forEach { entry ->
                        add(
                            buildJsonObject {
                                put("label", entry.label)
                                put("expected", entry.expected)
                                put("crit", entry.crit)
                                put("non_crit", entry.nonCrit)
                                put("delta_expected", entry.deltaExpected)
                                put("delta_pct", entry.deltaPct)
                            },
                        )
                    }
                },
            )
        }
    }

    fun getReactionTable(args: JsonObject?): JsonObject {
        val level = args.int("char_level", "level", default = 90).coerceIn(1, 100)
        val table = GenshinDamageEngine.reactionReferenceTable(level)
        return buildJsonObject {
            table.forEach { (k, v) -> put(k, v) }
            put(
                "supported_reactions",
                buildJsonArray {
                    GenshinReactionKind.entries.forEach { kind ->
                        add(
                            buildJsonObject {
                                put("id", kind.id)
                                put("name", kind.displayName)
                                put("category", kind.category.name)
                                put("coeff", kind.defaultCoeff)
                                put("ignores_def", kind.ignoresDef)
                                put("can_crit", kind.defaultCanCrit)
                            },
                        )
                    }
                },
            )
        }
    }

    fun computeWishPlan(args: JsonObject?): JsonObject {
        val explicitPulls = args.int("budget_pulls", "budgetPulls", "pulls", default = -1)
        val incomeInput = WishIncomeInput(
            currentPrimogems = args.int("current_primogems", "primogems", default = 0).coerceIn(0, 100_000_000),
            currentIntertwinedFates = args.int("current_fates", "fates", default = 0).coerceIn(0, 1_000_000),
            daysRemaining = args.int("days_remaining", "days", default = 21).coerceIn(0, 3_650),
            hasWelkin = args.bool("has_welkin", "welkin", default = false),
            hasBattlePass = args.bool("has_battle_pass", "battle_pass", "bp", default = false),
            abyssStarsPerCycle = args.int("abyss_stars", default = 36).coerceIn(0, 36),
            theaterActsPerCycle = args.int("theater_acts", default = 8).coerceIn(0, 10),
            extraPrimogems = args.int("extra_primogems", default = 0).coerceIn(0, 100_000_000),
            includeEventsEstimate = args.bool("include_events", default = true),
        )
        val budget = WishPlannerEngine.estimateBudget(incomeInput)
        val effectivePulls = if (explicitPulls >= 0) explicitPulls.coerceAtMost(1_000_000) else budget.totalPulls
        val target = WishPlanTarget(
            targetCharCopies = args.int("target_char_copies", "char_copies", default = 1).coerceIn(0, 7),
            targetWeaponCopies = args.int("target_weapon_copies", "weapon_copies", default = 0).coerceIn(0, 5),
            charPity = args.int("char_pity", "pity", default = 0).coerceIn(0, 89),
            charGuaranteed = args.bool("char_guaranteed", "guaranteed", default = false),
            charRadianceCounter = args.int("char_radiance", "radiance", default = 0).coerceIn(0, 3),
            weaponPity = args.int("weapon_pity", default = 0).coerceIn(0, 79),
            weaponFatePoints = args.int("weapon_fate_points", "fate_points", default = 0).coerceIn(0, 1),
        )
        val result = WishPlannerEngine.computePlan(effectivePulls, target)
        return buildJsonObject {
            put("budget_pulls", result.budgetPulls)
            put("estimated_primogems", budget.totalPrimogems)
            put("estimated_fates", budget.totalIntertwinedFates)
            put("success_probability", round(result.successProbability * 10000.0) / 10000.0)
            put("success_pct", round1(result.successProbability * 100.0))
            put("expected_pulls", round1(result.expectedPulls))
            put("p25_pulls", result.p25Pulls)
            put("p50_pulls", result.p50Pulls)
            put("p75_pulls", result.p75Pulls)
            put("p90_pulls", result.p90Pulls)
            put("worst_case_pulls", result.worstCasePulls)
            put(
                "curve_points",
                buildJsonArray {
                    result.curvePoints.forEach { pt ->
                        add(
                            buildJsonObject {
                                put("pulls", pt.pulls)
                                put("probability", round(pt.probability * 10000.0) / 10000.0)
                            },
                        )
                    }
                },
            )
        }
    }

    fun computeArtifactCritValue(args: JsonObject?): JsonObject {
        val list = args?.get("artifacts") as? JsonArray ?: JsonArray(emptyList())
        var totalCv = 0.0
        val pieces = buildJsonArray {
            list.forEachIndexed { idx, el ->
                val obj = el as? JsonObject ?: return@forEachIndexed
                val pos = obj.string("pos", "slot").ifBlank { "piece_${idx + 1}" }
                var pieceCv = 0.0
                val subsEl = obj["subs"] ?: obj["sub_stats"]
                when (subsEl) {
                    is JsonArray -> {
                        subsEl.forEach { s ->
                            val so = s as? JsonObject ?: return@forEach
                            val name = so.string("name", "propName", "prop")
                            val v = so.double("value", default = parsePercent(so.string("value")))
                            pieceCv += cvContribution(name, v)
                        }
                    }
                    is JsonPrimitive -> {
                        subsEl.contentOrNull?.split(',', '·', '、')?.forEach { part ->
                            val num = parsePercent(part)
                            pieceCv += cvContribution(part, num)
                        }
                    }
                    else -> Unit
                }
                totalCv += pieceCv
                add(
                    buildJsonObject {
                        put("pos", pos)
                        put("cv", round1(pieceCv))
                    },
                )
            }
        }
        val grade = when {
            totalCv >= 220.0 -> "大毕业"
            totalCv >= 180.0 -> "毕业"
            totalCv >= 140.0 -> "小毕业"
            else -> "过渡"
        }
        return buildJsonObject {
            put("total_cv", round1(totalCv))
            put("piece_count", pieces.size)
            put("grade", grade)
            put("pieces", pieces)
        }
    }

    fun parseCustomSubstatWeights(weightsObj: JsonObject?): Map<SubstatKind, Double>? {
        if (weightsObj == null || weightsObj.isEmpty()) return null
        val out = LinkedHashMap<SubstatKind, Double>()
        weightsObj.forEach { (k, v) ->
            val kind = SubstatKind.fromPropIdOrName(k, k) ?: return@forEach
            val w = (v as? JsonPrimitive)?.doubleOrNull ?: return@forEach
            if (w >= 0.0 && w.isFinite()) {
                out[kind] = w.coerceIn(0.0, 2.0)
            }
        }
        return out.takeIf { it.isNotEmpty() }
    }

    fun evaluateArtifactPieces(
        pieces: List<ArtifactPieceEvalInput>,
        characterName: String,
        archetypeRaw: String = "",
        customWeights: Map<SubstatKind, Double>? = null,
    ): JsonObject {
        val archetype = ArtifactBuildArchetype.parseOrNull(archetypeRaw)
            ?: ArtifactBuildEvaluator.inferArchetype(characterName = characterName, artifacts = pieces)
        val eval = ArtifactBuildEvaluator.evaluatePieces(pieces, archetype, customWeights)
        return buildJsonObject {
            put("character", characterName)
            put("archetype_id", eval.archetype.id)
            put("archetype", eval.archetype.displayName)
            put("total_effective_rolls", eval.totalEffectiveRolls)
            put("total_cv", eval.totalCritValue)
            put("grade_code", eval.grade.code)
            put("grade_label", eval.grade.label)
            put("summary", eval.compactSummary)
            put(
                "pieces",
                buildJsonArray {
                    eval.pieces.forEach { p ->
                        add(
                            buildJsonObject {
                                put("slot", p.slotName)
                                put("set", p.setName)
                                put("effective_rolls", p.effectiveRolls)
                                put("cv", p.critValue)
                                put("grade", p.grade.code)
                                put(
                                    "substat_rolls",
                                    buildJsonObject {
                                        p.matchedSubstats.forEach { (k, v) -> put(k, v) }
                                    },
                                )
                            },
                        )
                    }
                },
            )
        }
    }

    fun cvContribution(statName: String, numericValue: Double): Double = when {
        statName.contains("暴击率") || statName.equals("crit_rate", ignoreCase = true) -> numericValue * 2.0
        statName.contains("暴击伤害") || statName.contains("暴伤") || statName.equals("crit_dmg", ignoreCase = true) -> numericValue
        else -> 0.0
    }

    fun parsePercent(raw: String): Double =
        PERCENT_NUMBER.find(raw)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0

    private fun parseDamageInput(args: JsonObject?): DamageCalcInput = DamageCalcInput(
        baseStat = args.double("base_stat", "atk", "hp", "def", default = 2000.0),
        multiplierPct = args.double("multiplier_pct", "multiplier", default = 100.0),
        flatBonus = args.double("flat_bonus", default = 0.0),
        dmgBonusPct = args.double("dmg_bonus_pct", "dmg_bonus", default = 46.6),
        critRatePct = args.double("crit_rate_pct", "crit_rate", default = 70.0),
        critDmgPct = args.double("crit_dmg_pct", "crit_dmg", default = 140.0),
        em = args.double("em", "elemental_mastery", default = 0.0),
        reaction = GenshinReactionKind.parse(args.string("reaction")),
        reactionBonusPct = args.double("reaction_bonus_pct", default = 0.0),
        reactionCoeffOverride = args.doubleOrNull("reaction_coeff", "reaction_coeff_override"),
        useSkillBaseForStarReaction = args.bool("use_skill_base", "considered_as_reaction", default = false),
        baseMultiplierBonusPct = args.double("base_multiplier_bonus_pct", default = 0.0),
        skillMultiplierBonusPct = args.double("skill_multiplier_bonus_pct", default = 0.0),
        reactionBaseFlatBonus = args.double("reaction_base_flat_bonus", default = 0.0),
        elevationPct = args.double("elevation_pct", "zhuosheng_pct", default = 0.0),
        canCritOverride = args.boolOrNull("can_crit"),
        charLevel = args.int("char_level", "level", default = 90),
        enemyLevel = args.int("enemy_level", default = 90),
        defReductionPct = args.double("def_reduction_pct", default = 0.0),
        defIgnorePct = args.double("def_ignore_pct", default = 0.0),
        enemyResPct = args.double("enemy_res_pct", default = 10.0),
        resShredPct = args.double("res_shred_pct", default = 0.0),
    )

    private fun mergeJsonObjects(base: JsonObject?, override: JsonObject): JsonObject = buildJsonObject {
        base?.forEach { (k, v) -> put(k, v) }
        override.forEach { (k, v) -> put(k, v) }
    }

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0

    private fun JsonObject?.string(vararg keys: String): String =
        keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.contentOrNull } ?: ""

    private fun JsonObject?.double(vararg keys: String, default: Double): Double =
        doubleOrNull(*keys) ?: default

    private fun JsonObject?.doubleOrNull(vararg keys: String): Double? =
        keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.doubleOrNull }

    private fun JsonObject?.int(vararg keys: String, default: Int): Int =
        keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.intOrNull } ?: default

    private fun JsonObject?.bool(vararg keys: String, default: Boolean): Boolean =
        boolOrNull(*keys) ?: default

    private fun JsonObject?.boolOrNull(vararg keys: String): Boolean? =
        keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.booleanOrNull }
}
