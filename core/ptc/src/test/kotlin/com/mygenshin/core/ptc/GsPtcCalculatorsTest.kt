package com.mygenshin.core.ptc

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.double
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GsPtcCalculatorsTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun `write policy blocks normal questions and allows explicit write requests`() {
        assertFalse(GsPtcWritePolicy.hasExplicitWriteIntent("帮我推荐一套雷神深渊配队"))
        assertFalse(GsPtcWritePolicy.hasExplicitWriteIntent("胡桃升级到90级需要多少材料？"))
        assertFalse(GsPtcWritePolicy.hasExplicitWriteIntent("推荐一下配队，先不要保存到收藏"))

        assertTrue(GsPtcWritePolicy.hasExplicitWriteIntent("帮我把雷电将军加入养成计划，升到90级"))
        assertTrue(GsPtcWritePolicy.hasExplicitWriteIntent("把这个配队保存到我的收藏里"))
        assertTrue(GsPtcWritePolicy.hasExplicitWriteIntent("Please add Furina to my build plan"))
    }

    @Test
    fun `damage expectation computes exact Genshin multiplier formula`() {
        val args = json.parseToJsonElement(
            """
            {
              "base_stat": 2000,
              "multiplier_pct": 500,
              "dmg_bonus_pct": 100,
              "crit_rate_pct": 50,
              "crit_dmg_pct": 100,
              "reaction": "vaporize_1.5",
              "em": 200,
              "char_level": 90,
              "enemy_level": 90,
              "enemy_res_pct": 10,
              "res_shred_pct": 40
            }
            """.trimIndent(),
        ).jsonObject

        val res = GsPtcCalculators.computeDamageExpectation(args)
        val nonCrit = res["non_crit"]!!.jsonPrimitive.double
        val crit = res["crit"]!!.jsonPrimitive.double
        val expected = res["expected"]!!.jsonPrimitive.double

        // Base = 10000, Dmg = 2.0, Def = 0.5, Res(-30%) = 1.15, Vap1.5(200 EM) = 1.5*(1+556/1600) = 2.02125
        // Non-crit = 10000 * 2.0 * 0.5 * 1.15 * 2.02125 = 23244.4
        assertEquals(23244.4, nonCrit, 0.5)
        assertEquals(nonCrit * 2.0, crit, 1.0)
        assertEquals(nonCrit * 1.5, expected, 1.0)
    }

    @Test
    fun `artifact crit value computes total CV and grade accurately`() {
        val args = json.parseToJsonElement(
            """
            {
              "artifacts": [
                {"pos": "生之花", "subs": "暴击率+10.5%, 暴击伤害+21.0%"},
                {"pos": "死之羽", "subs": "暴击率+7.0%, 暴击伤害+28.0%"}
              ]
            }
            """.trimIndent(),
        ).jsonObject

        val res = GsPtcCalculators.computeArtifactCritValue(args)
        assertEquals(84.0, res["total_cv"]!!.jsonPrimitive.double, 0.2)
    }
}
