package com.mygenshin.core.ptc

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlin.math.round

/**
 * Deterministic Genshin Impact numeric calculators invoked by the PTC sandbox (`gs.calc.*`)
 * so damage multipliers and artifact Crit Value calculations have zero LLM arithmetic error.
 */
object GsPtcCalculators {

    private val PERCENT_NUMBER = Regex("""([0-9]+(?:\.[0-9]+)?)""")

    fun computeDamageExpectation(args: JsonObject?): JsonObject {
        val baseStat = args.double("base_stat", "atk", "hp", "def", default = 2000.0)
        val multiplierPct = args.double("multiplier_pct", "multiplier", default = 100.0)
        val flatBonus = args.double("flat_bonus", default = 0.0)
        val dmgBonusPct = args.double("dmg_bonus_pct", "dmg_bonus", default = 46.6)
        val critRatePct = args.double("crit_rate_pct", "crit_rate", default = 70.0).coerceIn(0.0, 100.0)
        val critDmgPct = args.double("crit_dmg_pct", "crit_dmg", default = 140.0).coerceAtLeast(0.0)
        val em = args.double("em", "elemental_mastery", default = 0.0).coerceAtLeast(0.0)
        val reaction = args.string("reaction").lowercase()
        val reactionBonusPct = args.double("reaction_bonus_pct", default = 0.0)
        val charLevel = args.int("char_level", default = 90).coerceIn(1, 100)
        val enemyLevel = args.int("enemy_level", default = 90).coerceIn(1, 120)
        val defReductionPct = args.double("def_reduction_pct", default = 0.0).coerceIn(0.0, 90.0)
        val defIgnorePct = args.double("def_ignore_pct", default = 0.0).coerceIn(0.0, 100.0)
        val enemyResPct = args.double("enemy_res_pct", default = 10.0)
        val resShredPct = args.double("res_shred_pct", default = 0.0)

        val baseDmg = baseStat * (multiplierPct / 100.0) + flatBonus
        val dmgMult = 1.0 + dmgBonusPct / 100.0
        val cr = critRatePct / 100.0
        val cd = critDmgPct / 100.0
        val critExpectedMult = 1.0 + cr * cd
        val critHitMult = 1.0 + cd

        val ampBase = when (reaction) {
            "vaporize_2.0", "vaporize_hydro", "melt_2.0", "melt_pyro" -> 2.0
            "vaporize_1.5", "vaporize", "vaporize_pyro", "melt_1.5", "melt", "melt_cryo" -> 1.5
            else -> 1.0
        }
        val reactionMult = if (ampBase > 1.0) {
            val emBonus = (2.78 * em) / (em + 1400.0)
            ampBase * (1.0 + emBonus + reactionBonusPct / 100.0)
        } else {
            1.0
        }

        val defMult = (charLevel + 100.0) / (
            (charLevel + 100.0) + (enemyLevel + 100.0) * (1.0 - defReductionPct / 100.0) * (1.0 - defIgnorePct / 100.0)
        )

        val effRes = (enemyResPct - resShredPct) / 100.0
        val resMult = when {
            effRes < 0.0 -> 1.0 - effRes / 2.0
            effRes < 0.75 -> 1.0 - effRes
            else -> 1.0 / (4.0 * effRes + 1.0)
        }

        val nonCrit = baseDmg * dmgMult * reactionMult * defMult * resMult
        val crit = nonCrit * critHitMult
        val expected = nonCrit * critExpectedMult

        return buildJsonObject {
            put("expected", round1(expected))
            put("crit", round1(crit))
            put("non_crit", round1(nonCrit))
            put(
                "multipliers",
                buildJsonObject {
                    put("base", round1(baseDmg))
                    put("dmg_bonus", round4(dmgMult))
                    put("crit_expected", round4(critExpectedMult))
                    put("reaction", round4(reactionMult))
                    put("def", round4(defMult))
                    put("res", round4(resMult))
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

    fun cvContribution(statName: String, numericValue: Double): Double = when {
        statName.contains("暴击率") || statName.equals("crit_rate", ignoreCase = true) -> numericValue * 2.0
        statName.contains("暴击伤害") || statName.contains("暴伤") || statName.equals("crit_dmg", ignoreCase = true) -> numericValue
        else -> 0.0
    }

    fun parsePercent(raw: String): Double =
        PERCENT_NUMBER.find(raw)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0
    private fun round4(v: Double): Double = round(v * 10000.0) / 10000.0

    private fun JsonObject?.string(vararg keys: String): String =
        keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.contentOrNull } ?: ""

    private fun JsonObject?.double(vararg keys: String, default: Double): Double =
        keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.doubleOrNull } ?: default

    private fun JsonObject?.int(vararg keys: String, default: Int): Int =
        keys.firstNotNullOfOrNull { (this?.get(it) as? JsonPrimitive)?.intOrNull } ?: default
}
