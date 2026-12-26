package com.mygenshin.core.model

import kotlin.math.nextDown

data class WishIncomeInput(
    val currentPrimogems: Int = 0,
    val currentIntertwinedFates: Int = 0,
    val daysRemaining: Int = 21,
    val hasWelkin: Boolean = false,
    val hasBattlePass: Boolean = false,
    val abyssStarsPerCycle: Int = 36,
    val theaterActsPerCycle: Int = 8,
    val extraPrimogems: Int = 0,
    val includeEventsEstimate: Boolean = true,
)

data class WishBudgetEstimate(
    val totalPulls: Int,
    val totalPrimogems: Int,
    val totalIntertwinedFates: Int,
    val commissionPrimogems: Int,
    val welkinPrimogems: Int,
    val battlePassPrimogems: Int,
    val battlePassFates: Int,
    val abyssPrimogems: Int,
    val theaterPrimogems: Int,
    val eventPrimogems: Int,
    val extraPrimogems: Int,
)

data class WishPlanTarget(
    val targetCharCopies: Int = 1,
    val targetWeaponCopies: Int = 0,
    val charPity: Int = 0,
    val charGuaranteed: Boolean = false,
    val charRadianceCounter: Int = 0,
    val weaponPity: Int = 0,
    val weaponFatePoints: Int = 0,
)

data class WishCurvePoint(val pulls: Int, val probability: Double)

data class WishPlanResult(
    val budgetPulls: Int,
    val successProbability: Double,
    val p25Pulls: Int,
    val p50Pulls: Int,
    val p75Pulls: Int,
    val p90Pulls: Int,
    val worstCasePulls: Int,
    val expectedPulls: Double,
    val curvePoints: List<WishCurvePoint>,
)

data class ExtractedWishPity(val charPity: Int, val charGuaranteed: Boolean, val weaponPity: Int)

object WishPlannerEngine {
    /** Pro-rate each source to whole units. A full theater cycle is modeled as ten acts. */
    fun estimateBudget(input: WishIncomeInput): WishBudgetEstimate = with(input) {
        val days = daysRemaining.coerceAtLeast(0)
        val commissions = days * 60
        val welkin = if (hasWelkin) days * 90 else 0
        val passGems = if (hasBattlePass) days * 680 / 42 else 0
        val passFates = if (hasBattlePass) days * 4 / 42 else 0
        val abyss = (days * 800L * abyssStarsPerCycle.coerceIn(0, 36) / (30 * 36)).toInt()
        val theater = (days * 800L * theaterActsPerCycle.coerceIn(0, 10) / (30 * 10)).toInt()
        val events = if (includeEventsEstimate) days * 40 else 0
        val extra = extraPrimogems.coerceAtLeast(0)
        val gems = currentPrimogems.coerceAtLeast(0) + commissions + welkin + passGems + abyss + theater + events + extra
        val fates = currentIntertwinedFates.coerceAtLeast(0) + passFates
        WishBudgetEstimate(
            totalPulls = gems / 160 + fates,
            totalPrimogems = gems,
            totalIntertwinedFates = fates,
            commissionPrimogems = commissions,
            welkinPrimogems = welkin,
            battlePassPrimogems = passGems,
            battlePassFates = passFates,
            abyssPrimogems = abyss,
            theaterPrimogems = theater,
            eventPrimogems = events,
            extraPrimogems = extra,
        )
    }

    fun extractPityFromSummary(summary: GachaAccountSummary?): ExtractedWishPity {
        val character = summary?.pools?.firstOrNull { it.pool == GachaPoolType.CHARACTER_EVENT }
        val weapon = summary?.pools?.firstOrNull { it.pool == GachaPoolType.WEAPON_EVENT }
        return ExtractedWishPity(
            charPity = (character?.currentFiveStarPity ?: 0).coerceIn(0, 89),
            charGuaranteed = character?.fiveStarHistory?.firstOrNull()?.isStandardLoss == true,
            weaponPity = (weapon?.currentFiveStarPity ?: 0).coerceIn(0, 79),
        )
    }

    fun computePlan(budgetPulls: Int, target: WishPlanTarget): WishPlanResult {
        val pmf = convolve(characterPmf(target), weaponPmf(target))
        val worst = pmf.lastIndex
        val budget = budgetPulls.coerceAtLeast(0)
        val cdf = pmf.copyOf()
        // Tiny tails can round away in Double. Only the hard ceiling is a guarantee.
        for (k in 1 until worst) cdf[k] = (cdf[k - 1] + pmf[k]).coerceAtMost(1.0.nextDown())
        cdf[worst] = 1.0
        fun quantile(p: Double) = cdf.indexOfFirst { it >= p }
        val p25 = quantile(0.25)
        val p50 = quantile(0.5)
        val p75 = quantile(0.75)
        val p90 = quantile(0.9)
        val samples = sortedSetOf(p25, p50, p75, p90, budget.coerceAtMost(worst))
        for (i in 0..18) samples += i * worst / 18
        return WishPlanResult(
            budgetPulls = budget,
            successProbability = cdf[budget.coerceAtMost(worst)],
            p25Pulls = p25,
            p50Pulls = p50,
            p75Pulls = p75,
            p90Pulls = p90,
            worstCasePulls = worst,
            expectedPulls = pmf.indices.sumOf { it * pmf[it] },
            curvePoints = samples.map { WishCurvePoint(it, cdf[it]) },
        )
    }

    // At each copy boundary a loss has already been followed by its guaranteed UP.
    // Only the radiance counter carries over. Keep its joint distribution with pull count.
    private fun characterPmf(target: WishPlanTarget): DoubleArray {
        var states = mapOf(target.charRadianceCounter.coerceIn(0, 3) to doubleArrayOf(1.0))
        val fresh = characterGold(0)
        repeat(target.targetCharCopies.coerceAtLeast(0)) { copy ->
            val gold = if (copy == 0) characterGold(target.charPity) else fresh
            val lossThenGuaranteed = convolve(gold, fresh)
            val next = mutableMapOf<Int, DoubleArray>()
            fun advance(counter: Int, probability: DoubleArray, weight: Double) {
                next[counter] = addWeighted(next[counter] ?: doubleArrayOf(), probability, weight)
            }
            for ((counter, pulls) in states) {
                val direct = convolve(pulls, gold)
                if (copy == 0 && target.charGuaranteed) {
                    advance(counter, direct, 1.0)
                } else if (counter == 3) {
                    advance(0, direct, 1.0)
                } else {
                    val win = if (counter == 2) 0.75 else 0.5
                    advance((counter - 1).coerceAtLeast(0), direct, win)
                    advance(counter + 1, convolve(pulls, lossThenGuaranteed), 1.0 - win)
                }
            }
            states = next
        }
        return states.values.reduce { sum, pmf -> addWeighted(sum, pmf, 1.0) }
    }

    private fun weaponPmf(target: WishPlanTarget): DoubleArray {
        var pulls = doubleArrayOf(1.0)
        val fresh = weaponGold(0)
        repeat(target.targetWeaponCopies.coerceAtLeast(0)) { copy ->
            val gold = if (copy == 0) weaponGold(target.weaponPity) else fresh
            val single = if (copy == 0 && target.weaponFatePoints >= 1) {
                gold
            } else {
                val direct = DoubleArray(gold.size) { gold[it] * 0.375 }
                addWeighted(direct, convolve(gold, fresh), 0.625)
            }
            pulls = convolve(pulls, single)
        }
        return pulls
    }

    private fun characterGold(pity: Int) = firstGold(pity, 90) { p ->
        when {
            p <= 73 -> 0.006
            p < 90 -> (0.006 + 0.06 * (p - 73)).coerceAtMost(1.0)
            else -> 1.0
        }
    }

    private fun weaponGold(pity: Int) = firstGold(pity, 80) { p ->
        when {
            p <= 62 -> 0.007
            p <= 72 -> 0.007 + 0.07 * (p - 62)
            p < 80 -> (0.707 + 0.035 * (p - 72)).coerceAtMost(1.0)
            else -> 1.0
        }
    }

    private inline fun firstGold(pity: Int, hard: Int, rate: (Int) -> Double): DoubleArray {
        val start = pity.coerceIn(0, hard - 1)
        val pmf = DoubleArray(hard - start + 1)
        var survival = 1.0
        for (k in 1..pmf.lastIndex) {
            val p = rate(start + k)
            pmf[k] = survival * p
            survival *= 1.0 - p
        }
        return pmf
    }

    private fun convolve(a: DoubleArray, b: DoubleArray): DoubleArray {
        val result = DoubleArray(a.size + b.size - 1)
        for (i in a.indices) {
            if (a[i] == 0.0) continue
            for (j in b.indices) result[i + j] += a[i] * b[j]
        }
        return result
    }

    private fun addWeighted(a: DoubleArray, b: DoubleArray, weight: Double): DoubleArray {
        val result = a.copyOf(maxOf(a.size, b.size))
        for (i in b.indices) result[i] += b[i] * weight
        return result
    }
}
