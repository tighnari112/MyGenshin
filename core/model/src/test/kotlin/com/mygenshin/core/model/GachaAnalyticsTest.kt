package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class GachaAnalyticsTest {
    private fun pull(
        id: Int,
        rank: Int = 3,
        pool: String = "301",
        name: String = "芙宁娜",
        type: String = "角色",
        month: String = "2026-02",
    ) = GachaRecord(
        id.toString(), "42", pool, pool, name = name, rankType = rank,
        itemType = type, time = "$month-01 12:00:00",
    )

    private fun summary(records: List<GachaRecord>) = UigfGachaParser.analyze("42", records)
    private fun rate(records: List<GachaRecord>) = GachaAnalytics.rate(summary(records))

    @Test
    fun insufficientAndExtremeLuck() {
        assertEquals("蓄力待发", rate(emptyList()).title)
        assertEquals(0, rate(listOf(pull(1))).score)
        val lucky = rate(listOf(pull(1, 5)))
        assertEquals("天选欧皇", lucky.title)
        assertEquals(100, lucky.score)
        val unlucky = rate(List(89) { pull(it) } + pull(90, 5, name = "琴"))
        assertEquals("保底常客", unlucky.title)
        assertTrue(unlucky.score in 0..29)
        assertTrue(unlucky.comment.isNotBlank())
    }

    @Test
    fun earlierGoldImprovesRatingAcrossMiddleTiers() {
        fun goldAt(n: Int) = rate(List(n - 1) { pull(it) } + pull(n, 5))
        val early = goldAt(50)
        val average = goldAt(60)
        val late = goldAt(79)
        assertEquals("欧气满满", early.title)
        assertEquals("稳健旅行者", average.title)
        assertEquals("小非怡情", late.title)
        assertTrue(early.score > average.score && average.score > late.score)
    }

    @Test
    fun weightedPityIgnoresUnfinishedPullsAndMissingFactors() {
        val records = listOf(pull(1, 5), pull(2, 5), pull(3, pool = "302"), pull(4, 5, "302"), pull(5))
        val rating = rate(records)
        assertEquals(4.0 / 3, rating.limitedAverage!!, 0.0001)
        assertEquals(1.0, rating.winRate!!, 0.0001)
        val standard = rate(listOf(pull(1, 5, "200")))
        assertNull(standard.limitedAverage)
        assertNull(standard.winRate)
        assertEquals(100, standard.score)
        val weapon = rate(listOf(pull(1, 5, "302")))
        assertNull(weapon.winRate)
        assertEquals(100, weapon.score)
        assertTrue(rate(listOf(pull(1, 5, name = "琴"))).score < rating.score)
        assertTrue(rate(records + List(300) { pull(10 + it) }).score < rating.score)
    }

    @Test
    fun bucketsSortAcrossYearsAndSkipUnknownMonths() {
        val records = listOf(
            pull(1, 4), pull(2, 5, month = "2025-12"), pull(3, 5), pull(4),
            pull(5, month = ""), pull(6, month = "2026-13"), pull(7, month = "2026-00"),
        )
        val last = GachaMonthlyBucket("2026-02", 3, 1, 1)
        assertEquals(listOf(GachaMonthlyBucket("2025-12", 1, 1, 0), last), GachaAnalytics.monthly(records))
        assertEquals(480L, last.primogems)
        assertEquals(listOf(last), GachaAnalytics.monthly(records, 1))
        assertTrue(GachaAnalytics.monthly(records, 0).isEmpty())
        assertTrue(GachaAnalytics.monthly(records, -1).isEmpty())
        assertTrue(GachaAnalytics.monthly(emptyList()).isEmpty())
    }

    @Test
    fun pityIsSharedAcrossCharacterBannersAndIndependentAcrossPools() {
        val records = listOf(
            pull(12, 4), pull(11, 5, "400"), pull(10, 5, name = "琴"), pull(9, 4, "400"),
            pull(8, 5, "302"), pull(7, pool = "302"), pull(6), pull(15, month = "2025-01"),
        )
        val history = GachaAnalytics.history(records, summary(records))
        assertEquals(listOf("12", "11", "10", "9", "8", "7", "6", "15"), history.map { it.record.id })
        assertEquals(listOf(1, 1, 4, 3, 2, null, null, null), history.map { it.pityUsed })
        assertEquals(GachaPoolType.CHARACTER_EVENT, history[1].pool)
        assertTrue(history[2].isStandardLoss)
        assertFalse(history[1].isStandardLoss)
        assertEquals(1, history.count { it.isStandardLoss })
    }

    @Test
    fun filtersIntersectAfterPityCalculationAndSupportEnglishTypes() {
        val records = listOf(
            pull(1), pull(2, 5, name = "Diluc", type = "Character"),
            pull(3, 4, "200", "DILUC"), pull(4, 5, "302", "弓", "Weapon"),
            pull(5, 3, "100", "弓", "武器"), pull(6, 4, "500"),
        )
        val entries = GachaAnalytics.history(records, summary(records))
        fun matches(filter: GachaHistoryFilter) = GachaAnalytics.filter(entries, filter)
        assertSame(entries, matches(GachaHistoryFilter(keyword = "   ")))
        val query = GachaHistoryFilter(keyword = "  iLu  ")
        assertEquals(listOf("3", "2"), matches(query).map { it.record.id })
        val filtered = query.copy(pool = GachaPoolType.CHARACTER_EVENT, itemType = GachaItemType.CHARACTER, rank = 5)
        assertEquals(2, matches(filtered).single().pityUsed)
        assertTrue(matches(filtered.copy(rank = 3)).isEmpty())
        assertTrue(matches(filtered.copy(itemType = GachaItemType.WEAPON)).isEmpty())
        assertEquals(2, matches(GachaHistoryFilter(itemType = GachaItemType.WEAPON, keyword = "弓")).size)
        for (pool in GachaPoolType.entries) {
            assertEquals(records.count { it.gachaType == pool.uigfCode }, matches(GachaHistoryFilter(pool)).size)
        }
    }
}
