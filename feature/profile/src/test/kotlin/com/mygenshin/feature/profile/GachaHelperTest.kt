package com.mygenshin.feature.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class GachaHelperTest {

    @Test
    fun `primogemsSpent converts pulls at 160 per pull and clamps negatives`() {
        assertEquals(0L, primogemsSpent(0))
        assertEquals(160L, primogemsSpent(1))
        assertEquals(28_800L, primogemsSpent(180))
        assertEquals(0L, primogemsSpent(-5))
    }

    @Test
    fun `formatPrimogems inserts thousands separators`() {
        assertEquals("0", formatPrimogems(0L))
        assertEquals("160", formatPrimogems(160L))
        assertEquals("12,345", formatPrimogems(12_345L))
        assertEquals("1,234,567", formatPrimogems(1_234_567L))
        assertEquals("0", formatPrimogems(-10L))
    }

    @Test
    fun `pityProgress is clamped between zero and one`() {
        assertEquals(0f, pityProgress(0, 90), 0.0001f)
        assertEquals(0.5f, pityProgress(45, 90), 0.0001f)
        assertEquals(1f, pityProgress(120, 90), 0.0001f)
        assertEquals(0f, pityProgress(-3, 90), 0.0001f)
        assertEquals(0f, pityProgress(20, 0), 0.0001f)
    }

    @Test
    fun `formatPityProgress shows current pity over hard pity`() {
        assertEquals("已垫 42 / 90", formatPityProgress(42, 90))
        assertEquals("已垫 0 / 80", formatPityProgress(-1, 80))
    }

    @Test
    fun `formatAverageFiveStarPity formats valid values and uses dash for missing data`() {
        assertEquals("62.5", formatAverageFiveStarPity(62.54))
        assertEquals("—", formatAverageFiveStarPity(0.0))
        assertEquals("—", formatAverageFiveStarPity(-1.0))
        assertEquals("—", formatAverageFiveStarPity(Double.NaN))
    }

    @Test
    fun `formatWinRate formats percentages and handles null or out of range values`() {
        assertEquals("66.7%", formatWinRate(2.0 / 3.0))
        assertEquals("100.0%", formatWinRate(1.8))
        assertEquals("0.0%", formatWinRate(-0.2))
        assertEquals("—", formatWinRate(null))
    }

    @Test
    fun `defaultUigfFileName trims uid and falls back when blank`() {
        assertEquals("mygenshin_uigf_100000001.json", defaultUigfFileName(" 100000001 "))
        assertEquals("mygenshin_uigf_unknown.json", defaultUigfFileName("   "))
    }
}
