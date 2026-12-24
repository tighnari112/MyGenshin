package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WikiLogicTest {

    @Test
    fun `stat calculator resolves ascension boundaries accurately`() {
        assertEquals(0, GenshinStatCalculator.resolvePromoteLevel(1, ascended = false))
        assertEquals(0, GenshinStatCalculator.resolvePromoteLevel(20, ascended = false))
        assertEquals(1, GenshinStatCalculator.resolvePromoteLevel(20, ascended = true))
        assertEquals(1, GenshinStatCalculator.resolvePromoteLevel(21, ascended = false))
        assertEquals(5, GenshinStatCalculator.resolvePromoteLevel(80, ascended = false))
        assertEquals(6, GenshinStatCalculator.resolvePromoteLevel(80, ascended = true))
        assertEquals(6, GenshinStatCalculator.resolvePromoteLevel(90, ascended = false))
        assertEquals(6, GenshinStatCalculator.resolvePromoteLevel(90, ascended = true))
    }

    @Test
    fun `stat calculator computes character lv90 stats with curve and promote bonus`() {
        val summary = WikiCharacter(
            id = "10000052",
            name = "雷电将军",
            element = ElementType.ELECTRO,
            weaponType = WeaponType.POLEARM,
            rarity = Rarity.FIVE,
            region = "INAZUMA",
            regionDisplayName = "稻妻",
            specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
            specialPropName = "元素充能效率",
            icon = "UI_AvatarIcon_Shougun",
            route = "Raiden Shogun",
        )
        val detail = WikiCharacterDetail(
            summary = summary,
            baseProps = listOf(
                UpgradeProp("FIGHT_PROP_BASE_HP", 1004.79926, "GROW_CURVE_HP_S5"),
                UpgradeProp("FIGHT_PROP_BASE_ATTACK", 26.2542, "GROW_CURVE_ATTACK_S5"),
                UpgradeProp("FIGHT_PROP_BASE_DEFENSE", 61.44541, "GROW_CURVE_HP_S5"),
            ),
            promotes = listOf(
                PromoteTier(
                    promoteLevel = 6,
                    unlockMaxLevel = 90,
                    addProps = mapOf(
                        "FIGHT_PROP_BASE_HP" to 4126.13,
                        "FIGHT_PROP_BASE_ATTACK" to 107.80,
                        "FIGHT_PROP_BASE_DEFENSE" to 252.31,
                        "FIGHT_PROP_CHARGE_EFFICIENCY" to 0.32,
                    ),
                ),
            ),
        )
        val curve = StatCurveTable(
            kind = "avatar",
            levelCurves = mapOf(
                90 to mapOf(
                    "GROW_CURVE_HP_S5" to 8.739,
                    "GROW_CURVE_ATTACK_S5" to 8.739,
                ),
            ),
        )

        val stats = GenshinStatCalculator.calculateCharacterStats(detail, level = 90, ascended = false, curveTable = curve)
        assertEquals(12907.0, stats.maxHp, 2.0)
        assertEquals(337.2, stats.atk, 1.0)
        assertEquals(789.3, stats.def, 1.0)
        assertEquals(1.32, stats.specialPropValue, 0.001)
        assertEquals("132.0%", GenshinStatCalculator.formatPropValue(stats.specialPropType, stats.specialPropValue))
    }

    @Test
    fun `text formatter cleans tags and formats talent multiplier params`() {
        val cleaned = GenshinTextFormatter.cleanDescription("<color=#FFD780FF>普通攻击</color>\\n进行至多五段枪击。")
        assertEquals("普通攻击\n进行至多五段枪击。", cleaned)

        val row1 = GenshinTextFormatter.formatTalentRow("一段伤害|{param1:F1P}", listOf(0.39646))
        assertEquals("一段伤害" to "39.6%", row1)

        val row2 = GenshinTextFormatter.formatTalentRow("四段伤害|{param4:F1P}+{param5:F1P}", listOf(0.1, 0.2, 0.3, 0.28982, 0.28982))
        assertEquals("四段伤害" to "29.0%+29.0%", row2)

        val row3 = GenshinTextFormatter.formatTalentRow("重击体力消耗|{param1:F1}点", listOf(25.0))
        assertEquals("重击体力消耗" to "25.0点", row3)
    }

    @Test
    fun `search matcher matches chinese name, english route, initials, and community aliases`() {
        assertTrue(GenshinTextFormatter.matchesSearch("雷神", "雷电将军", "Raiden Shogun"))
        assertTrue(GenshinTextFormatter.matchesSearch("ldjj", "雷电将军", "Raiden Shogun"))
        assertTrue(GenshinTextFormatter.matchesSearch("rs", "雷电将军", "Raiden Shogun"))
        assertTrue(GenshinTextFormatter.matchesSearch("草神", "纳西妲", "Nahida"))
        assertTrue(GenshinTextFormatter.matchesSearch("芙芙", "芙宁娜", "Furina"))
        assertFalse(GenshinTextFormatter.matchesSearch("钟离", "雷电将军", "Raiden Shogun"))
    }

    @Test
    fun `build plan calculator aggregates ascension, talents, exp books, and mora`() {
        val summary = WikiCharacter(
            id = "10000052",
            name = "雷电将军",
            element = ElementType.ELECTRO,
            weaponType = WeaponType.POLEARM,
            rarity = Rarity.FIVE,
            region = "INAZUMA",
            regionDisplayName = "稻妻",
            specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
            specialPropName = "元素充能效率",
            icon = "UI_AvatarIcon_Shougun",
            route = "Raiden Shogun",
        )
        val detail = WikiCharacterDetail(
            summary = summary,
            promotes = listOf(
                PromoteTier(promoteLevel = 0, unlockMaxLevel = 20),
                PromoteTier(promoteLevel = 1, unlockMaxLevel = 40, coinCost = 20_000, costItems = mapOf(101208 to 3, 104141 to 1)),
            ),
            talents = listOf(
                CharacterTalent(
                    key = "0",
                    skillId = 1,
                    type = 0,
                    name = "普攻",
                    description = "",
                    icon = "",
                    levels = (1..10).map { lv ->
                        TalentLevelData(
                            level = lv,
                            coinCost = if (lv == 2) 12_500 else 0,
                            costItems = if (lv == 2) mapOf(104326 to 3) else emptyMap(),
                        )
                    },
                ),
            ),
        )
        val reqs = BuildPlanCalculator.calculateCharacterRequirements(
            detail = detail,
            fromLevel = 1,
            toLevel = 40,
            fromNormal = 1,
            toNormal = 2,
            fromSkill = 1,
            toSkill = 1,
            fromBurst = 1,
            toBurst = 1,
            materials = emptyMap(),
        )
        val byId = reqs.associateBy { it.materialId }
        assertEquals(3, byId[101208]?.count)
        assertEquals(1, byId[104141]?.count)
        assertEquals(3, byId[104326]?.count)
        assertTrue((byId[BuildPlanCalculator.HERO_WIT_ITEM_ID]?.count ?: 0) > 0)
        assertTrue((byId[BuildPlanCalculator.MORA_ITEM_ID]?.count ?: 0) > 32_500)

        val planA = BuildPlan(id = 1, targetType = BuildPlanTargetType.CHARACTER, targetId = "1", targetName = "A", targetIcon = "", rarity = Rarity.FIVE, requirements = reqs)
        val planB = planA.copy(id = 2)
        val aggregated = BuildPlanCalculator.aggregatePlans(listOf(planA, planB)).associateBy { it.materialId }
        assertEquals(6, aggregated[101208]?.count)
    }
}
