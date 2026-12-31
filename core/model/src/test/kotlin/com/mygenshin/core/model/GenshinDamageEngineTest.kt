package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenshinDamageEngineTest {

    @Test
    fun `resistance piecewise curve handles negative, standard, and high resistance accurately`() {
        // 10% base - 40% shred = -30% -> 1 - (-0.30)/2 = 1.15
        assertEquals(1.15, GenshinDamageEngine.resistanceMultiplier(10.0, 40.0), 1e-4)
        // 10% base - 0% shred = 10% -> 0.90
        assertEquals(0.90, GenshinDamageEngine.resistanceMultiplier(10.0, 0.0), 1e-4)
        // 90% resistance -> 1 / (1 + 4 * 0.9) = 1 / 4.6 = 0.21739...
        assertEquals(1.0 / 4.6, GenshinDamageEngine.resistanceMultiplier(90.0, 0.0), 1e-4)
    }

    @Test
    fun `defense multiplier matches standard Lv90 vs Lv90 with shred and ignore`() {
        assertEquals(0.5, GenshinDamageEngine.defenseMultiplier(90, 90, 0.0, 0.0), 1e-4)
        // Raiden C2 60% DEF ignore vs Lv90 -> 190 / (190 + 190 * 0.4) = 190 / 266 = 0.714285...
        assertEquals(190.0 / 266.0, GenshinDamageEngine.defenseMultiplier(90, 90, 0.0, 60.0), 1e-4)
    }

    @Test
    fun `vaporize amplifying reaction applies 2_78 EM curve and crit expectation`() {
        val result = GenshinDamageEngine.computeDamage(
            DamageCalcInput(
                baseStat = 2000.0,
                multiplierPct = 200.0,
                dmgBonusPct = 50.0,
                critRatePct = 80.0,
                critDmgPct = 160.0,
                em = 200.0,
                reaction = GenshinReactionKind.VAPORIZE_1_5,
                charLevel = 90,
                enemyLevel = 90,
                enemyResPct = 10.0,
            ),
        )
        val emBonus = 2.78 * 200.0 / 1600.0
        val expectedNonCrit = 4000.0 * 1.5 * (1.5 * (1.0 + emBonus)) * 0.5 * 0.9
        assertEquals(expectedNonCrit, result.nonCrit, 0.2)
        assertEquals(expectedNonCrit * (1.0 + 0.8 * 1.6), result.expected, 0.2)
        assertEquals(expectedNonCrit * 2.6, result.crit, 0.2)
    }

    @Test
    fun `transformative hyperbloom ignores DEF, does not crit by default, and uses Lv90 1446_8535`() {
        val result = GenshinDamageEngine.computeDamage(
            DamageCalcInput(
                em = 1000.0,
                reaction = GenshinReactionKind.HYPERBLOOM,
                charLevel = 90,
                enemyLevel = 100,
                enemyResPct = 10.0,
                resShredPct = 30.0, // Deepwood 4pc -> -20% -> 1.10 res mult
            ),
        )
        val expectedVal = 1446.8535 * 3.0 * (1.0 + 16.0 * 1000.0 / 3000.0) * 1.10
        assertEquals(1.0, result.breakdown.defenseMultiplier, 1e-4)
        assertEquals(1.0, result.breakdown.critExpectedMultiplier, 1e-4)
        assertEquals(result.nonCrit, result.expected, 0.1)
        assertEquals(expectedVal, result.expected, 0.5)
    }

    @Test
    fun `star swirl 6_x reaction uses 6EM curve, 0_75 coeff, ignores DEF, crits, and applies elevation`() {
        val result = GenshinDamageEngine.computeDamage(
            DamageCalcInput(
                em = 300.0,
                critRatePct = 75.0,
                critDmgPct = 180.0,
                reaction = GenshinReactionKind.STAR_SWIRL,
                reactionBonusPct = 100.0,
                reactionBaseFlatBonus = 500.0,
                elevationPct = 10.0,
                charLevel = 90,
                enemyResPct = 10.0,
                resShredPct = 35.0, // -25% -> 1.125
            ),
        )
        val emBonus = 6.0 * 300.0 / 2300.0
        val bracket = 1446.8535 * 0.75 * (1.0 + emBonus + 1.0) + 500.0
        val nonCrit = bracket * 1.125 * 1.10
        val expected = nonCrit * (1.0 + 0.75 * 1.80)
        assertEquals(1.0, result.breakdown.defenseMultiplier, 1e-4)
        assertEquals(1.1, result.breakdown.elevationMultiplier, 1e-4)
        assertEquals(nonCrit, result.nonCrit, 0.5)
        assertEquals(expected, result.expected, 0.5)
    }

    @Test
    fun `compareBuilds computes exact relative gain percentages`() {
        val base = DamageCalcInput(
            baseStat = 2000.0,
            multiplierPct = 100.0,
            dmgBonusPct = 46.6,
            critRatePct = 70.0,
            critDmgPct = 140.0,
        )
        val (_, entries) = GenshinDamageEngine.compareBuilds(
            baseline = base,
            variants = listOf(
                "+10% 暴伤" to base.copy(critDmgPct = 150.0),
                "+200 攻击" to base.copy(baseStat = 2200.0),
            ),
        )
        assertEquals(2, entries.size)
        assertTrue(entries[0].deltaPct > 3.0)
        assertEquals(10.0, entries[1].deltaPct, 0.05)
    }

    @Test
    fun `sanitizes NaN Infinity and extreme negative bonuses without producing NaN or negative damage`() {
        val result = GenshinDamageEngine.computeDamage(
            DamageCalcInput(
                baseStat = Double.NaN,
                multiplierPct = Double.POSITIVE_INFINITY,
                dmgBonusPct = -250.0,
                critRatePct = Double.NaN,
                critDmgPct = Double.NaN,
                em = Double.NaN,
                elevationPct = -200.0,
            ),
        )
        assertTrue(result.expected.isFinite() && result.expected >= 0.0)
        assertTrue(result.crit.isFinite() && result.crit >= 0.0)
        assertTrue(result.breakdown.dmgBonusMultiplier >= 0.0)
    }

    @Test
    fun `clamps low-rarity weapon requirements to weapon max promote cap and computes exact diary month days`() {
        val twoStarWeapon = WikiWeaponDetail(
            summary = WikiWeapon(
                id = 11201,
                name = "银剑",
                weaponType = WeaponType.SWORD,
                rarity = Rarity.TWO,
                specialProp = "",
                specialPropName = "",
                icon = "",
                route = "Silver Sword",
            ),
            promotes = listOf(
                PromoteTier(promoteLevel = 1, unlockMaxLevel = 40, coinCost = 5_000),
                PromoteTier(promoteLevel = 4, unlockMaxLevel = 70, coinCost = 20_000),
            ),
        )
        val at70 = BuildPlanCalculator.calculateWeaponRequirements(twoStarWeapon, 1, 70, emptyMap())
        val at90 = BuildPlanCalculator.calculateWeaponRequirements(twoStarWeapon, 1, 90, emptyMap())
        assertEquals(at70, at90)

        val febSummary = TravelerDiarySummary(
            uid = "100010001",
            region = "cn_gf01",
            nickname = "旅行者",
            date = "2026-03-10",
            month = 3,
            dataMonth = 2,
            dataLastMonth = 1,
            optionalMonths = listOf(1, 2, 3),
            todayPrimogems = 0,
            todayMora = 0,
            yesterdayPrimogems = 0,
            yesterdayMora = 0,
            monthPrimogems = 2_800,
            monthMora = 0,
            lastMonthPrimogems = 0,
            lastMonthMora = 0,
            primogemsRate = 0,
            moraRate = 0,
            sources = emptyList(),
        )
        assertEquals(100, febSummary.dailyAveragePrimogems)

        val hugeBudget = WishPlannerEngine.estimateBudget(
            WishIncomeInput(
                currentPrimogems = Int.MAX_VALUE - 10,
                daysRemaining = 100_000,
                hasWelkin = true,
                hasBattlePass = true,
                extraPrimogems = 1_000_000,
            ),
        )
        assertTrue(hugeBudget.totalPrimogems > 0)
        assertTrue(hugeBudget.totalPulls > 0)
    }
}
