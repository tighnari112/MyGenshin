package com.mygenshin.core.ptc

import com.mygenshin.core.model.ArtifactPieceEvalInput
import com.mygenshin.core.model.ArtifactSubstatEvalInput
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GsPtcCalculatorsEngineTest {

    @Test
    fun `computeDamageExpectation supports star swirl and exposes full breakdown`() {
        val out = GsPtcCalculators.computeDamageExpectation(
            buildJsonObject {
                put("reaction", "star_swirl")
                put("em", 300.0)
                put("crit_rate_pct", 80.0)
                put("crit_dmg_pct", 160.0)
                put("reaction_bonus_pct", 100.0)
                put("elevation_pct", 10.0)
                put("res_shred_pct", 35.0)
            },
        )
        assertEquals("star_swirl", out["reaction_kind"]?.jsonPrimitive?.content)
        val multipliers = out["multipliers"]!!.jsonObject
        assertEquals(1.0, multipliers["def"]!!.jsonPrimitive.double, 1e-4)
        assertEquals(1.1, multipliers["elevation"]!!.jsonPrimitive.double, 1e-4)
        assertEquals(1446.85, multipliers["level_multiplier"]!!.jsonPrimitive.double, 0.05)
        assertTrue(out["expected"]!!.jsonPrimitive.double > 5000.0)
    }

    @Test
    fun `computeBuildComparison returns baseline and variant relative percentage gains`() {
        val out = GsPtcCalculators.computeBuildComparison(
            buildJsonObject {
                put(
                    "baseline",
                    buildJsonObject {
                        put("base_stat", 2000.0)
                        put("multiplier_pct", 150.0)
                        put("dmg_bonus_pct", 46.6)
                        put("crit_rate_pct", 70.0)
                        put("crit_dmg_pct", 140.0)
                    },
                )
                put(
                    "variants",
                    buildJsonArray {
                        add(buildJsonObject { put("label", "+20% 攻击"); put("base_stat", 2400.0) })
                        add(buildJsonObject { put("label", "+20% 暴伤"); put("crit_dmg_pct", 160.0) })
                    },
                )
            },
        )
        val variants = out["variants"]!!.jsonArray
        assertEquals(2, variants.size)
        assertEquals(20.0, variants[0].jsonObject["delta_pct"]!!.jsonPrimitive.double, 0.05)
        assertTrue(variants[1].jsonObject["delta_pct"]!!.jsonPrimitive.double > 6.0)
    }

    @Test
    fun `getReactionTable returns Lv90 multiplier and supported reactions list`() {
        val out = GsPtcCalculators.getReactionTable(buildJsonObject { put("char_level", 90) })
        assertEquals(1446.85, out["level_multiplier"]!!.jsonPrimitive.double, 0.05)
        val supported = out["supported_reactions"] as JsonArray
        assertTrue(supported.any { (it as JsonObject)["id"]?.jsonPrimitive?.content == "star_swirl" })
        assertTrue(supported.any { (it as JsonObject)["id"]?.jsonPrimitive?.content == "hyperbloom" })
    }

    @Test
    fun `evaluateArtifactPieces supports custom weights and produces graded JSON`() {
        val out = GsPtcCalculators.evaluateArtifactPieces(
            pieces = listOf(
                ArtifactPieceEvalInput(
                    slotName = "生之花",
                    setName = "绝缘之旗印",
                    subStats = listOf(
                        ArtifactSubstatEvalInput(propId = "FIGHT_PROP_CRITICAL", propName = "暴击率", valueText = "9.9%"),
                        ArtifactSubstatEvalInput(propId = "FIGHT_PROP_CHARGE_EFFICIENCY", propName = "元素充能效率", valueText = "16.5%"),
                    ),
                ),
            ),
            characterName = "雷电将军",
            customWeights = GsPtcCalculators.parseCustomSubstatWeights(
                buildJsonObject {
                    put("crit_rate", 1.0)
                    put("er", 0.8)
                },
            ),
        )
        // 3 CR rolls (3.0) + 3 ER rolls (3*0.8 = 2.4) = 5.4
        assertEquals(5.4, out["total_effective_rolls"]!!.jsonPrimitive.double, 0.1)
        assertEquals(19.8, out["total_cv"]!!.jsonPrimitive.double, 0.1)
    }
}
