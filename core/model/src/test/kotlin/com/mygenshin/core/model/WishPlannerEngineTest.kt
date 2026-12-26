package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WishPlannerEngineTest {
    private val engine = WishPlannerEngine
    private val character = WishPlanTarget()
    private val weapon = WishPlanTarget(targetCharCopies = 0, targetWeaponCopies = 1)

    @Test
    fun `income prorates cycles and preserves fates and unspent gems`() {
        val budget = engine.estimateBudget(
            WishIncomeInput(
                currentPrimogems = 159, currentIntertwinedFates = 3, daysRemaining = 21,
                hasWelkin = true, hasBattlePass = true, abyssStarsPerCycle = 18, extraPrimogems = 1,
            ),
        )
        assertEquals(1260, budget.commissionPrimogems)
        assertEquals(1890, budget.welkinPrimogems)
        assertEquals(340, budget.battlePassPrimogems)
        assertEquals(2, budget.battlePassFates)
        assertEquals(280, budget.abyssPrimogems)
        assertEquals(448, budget.theaterPrimogems)
        assertEquals(840, budget.eventPrimogems)
        assertEquals(5218, budget.totalPrimogems)
        assertEquals(37, budget.totalPulls)
        val full = engine.estimateBudget(
            WishIncomeInput(daysRemaining = 30, theaterActsPerCycle = 10, includeEventsEstimate = false),
        )
        assertEquals(3400, full.totalPrimogems)
        assertEquals(0, engine.estimateBudget(WishIncomeInput(daysRemaining = 0)).totalPulls)
    }

    @Test
    fun `single character expectation and guarantees`() {
        val result = engine.computePlan(180, character)
        assertEquals(93.44599805944642, result.expectedPulls, 1e-10)
        assertEquals(180, result.worstCasePulls)
        assertEquals(1.0, result.successProbability, 0.0)
        assertEquals(0.003, engine.computePlan(1, character).successProbability, 1e-12)
        for (target in listOf(character.copy(charGuaranteed = true), character.copy(charRadianceCounter = 3))) {
            val guaranteed = engine.computePlan(90, target)
            assertEquals(90, guaranteed.worstCasePulls)
            assertEquals(1.0, guaranteed.successProbability, 0.0)
            assertEquals(result.expectedPulls / 1.5, guaranteed.expectedPulls, 1e-10)
        }
    }

    @Test
    fun `pity is already spent and only shortens the first gold`() {
        val guaranteed = character.copy(charGuaranteed = true)
        for ((pity, p) in listOf(72 to 0.006, 73 to 0.066, 88 to 0.966, 89 to 1.0)) {
            assertEquals(p, engine.computePlan(1, guaranteed.copy(charPity = pity)).successProbability, 1e-12)
        }
        assertEquals(91, engine.computePlan(0, character.copy(charPity = 89)).worstCasePulls)
        val fate = weapon.copy(weaponFatePoints = 1)
        for ((pity, p) in listOf(61 to 0.007, 62 to 0.077, 71 to 0.707, 72 to 0.742, 78 to 0.952, 79 to 1.0)) {
            assertEquals(p, engine.computePlan(1, fate.copy(weaponPity = pity)).successProbability, 1e-12)
        }
        assertEquals(81, engine.computePlan(0, weapon.copy(weaponPity = 79)).worstCasePulls)
    }

    @Test
    fun `radiance carries across guarantees and resets after forced win`() {
        val target = character.copy(charPity = 89, charRadianceCounter = 2)
        assertEquals(0.75, engine.computePlan(1, target).successProbability, 1e-12)
        val pair = target.copy(targetCharCopies = 2)
        assertEquals(0.75 * 0.006 * 0.5, engine.computePlan(2, pair).successProbability, 1e-12)
        assertEquals(181, engine.computePlan(0, pair).worstCasePulls)
        assertEquals(0.006 * 0.75, engine.computePlan(2, pair.copy(charGuaranteed = true)).successProbability, 1e-12)
        assertEquals(0.006 * 0.5, engine.computePlan(2, pair.copy(charRadianceCounter = 3)).successProbability, 1e-12)
    }

    @Test
    fun `weapon fate only guarantees the next weapon`() {
        val fate = weapon.copy(weaponFatePoints = 1)
        assertEquals(1.0, engine.computePlan(80, fate).successProbability, 0.0)
        assertEquals(80, engine.computePlan(0, fate).worstCasePulls)
        assertEquals(160, engine.computePlan(0, weapon).worstCasePulls)
        assertEquals(1.0, engine.computePlan(160, weapon).successProbability, 0.0)
        assertEquals(0.375 * 0.007, engine.computePlan(1, weapon).successProbability, 1e-12)
        assertEquals(240, engine.computePlan(0, fate.copy(targetWeaponCopies = 2)).worstCasePulls)
    }

    @Test
    fun `two characters plus one weapon has monotone CDF and correct quantiles`() {
        val target = WishPlanTarget(2, 1)
        val plan = engine.computePlan(238, target)
        assertEquals(520, plan.worstCasePulls)
        assertEquals(0.003 * 0.003 * 0.007 * 0.375, engine.computePlan(3, target).successProbability, 1e-15)
        assertEquals(0.0, engine.computePlan(2, target).successProbability, 0.0)
        assertTrue(engine.computePlan(519, target).successProbability < 1.0)
        assertEquals(1.0, engine.computePlan(521, target).successProbability, 0.0)
        val mean = 2 * engine.computePlan(0, character).expectedPulls + engine.computePlan(0, weapon).expectedPulls
        assertEquals(mean, plan.expectedPulls, 1e-9)
        assertTrue(plan.curvePoints.size in 16..24)
        assertEquals(WishCurvePoint(0, 0.0), plan.curvePoints.first())
        assertEquals(WishCurvePoint(520, 1.0), plan.curvePoints.last())
        assertTrue(plan.curvePoints.zipWithNext().all { (a, b) -> a.pulls < b.pulls && a.probability <= b.probability })
        for ((k, p) in listOf(plan.p25Pulls to 0.25, plan.p50Pulls to 0.5, plan.p75Pulls to 0.75, plan.p90Pulls to 0.9)) {
            assertTrue(engine.computePlan(k - 1, target).successProbability < p)
            assertTrue(engine.computePlan(k, target).successProbability >= p)
        }
    }

    @Test
    fun `empty plan always succeeds`() {
        val empty = engine.computePlan(0, WishPlanTarget(0, 0))
        assertEquals(0, empty.worstCasePulls)
        assertEquals(0.0, empty.expectedPulls, 0.0)
        assertEquals(listOf(WishCurvePoint(0, 1.0)), empty.curvePoints)
    }

    @Test
    fun `only newest character five star determines guarantee`() {
        val record = GachaRecord("1", "uid", "301", "301", name = "迪卢克", itemType = "角色", rankType = 5, time = "")
        val loss = FiveStarPullSummary(record, 70, true)
        val history = listOf(loss, loss.copy(isStandardLoss = false))
        val stats = GachaPoolStats(GachaPoolType.CHARACTER_EVENT, 152, 12, 2, 2, 14, 70.0, 0.5, history)
        val weapons = stats.copy(pool = GachaPoolType.WEAPON_EVENT, currentFiveStarPity = 39)
        val summary = GachaAccountSummary("uid", 304, 4, listOf(weapons, stats))
        assertEquals(ExtractedWishPity(12, true, 39), engine.extractPityFromSummary(summary))
        val win = summary.copy(pools = listOf(stats.copy(fiveStarHistory = history.reversed())))
        assertEquals(ExtractedWishPity(12, false, 0), engine.extractPityFromSummary(win))
        assertEquals(ExtractedWishPity(0, false, 0), engine.extractPityFromSummary(null))
    }
}
