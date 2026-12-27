package com.mygenshin.feature.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class TravelerDiaryFormatTest {

    @Test
    fun `formatting helpers produce readable primogems, mora, pulls and signed rates`() {
        assertEquals("8,420", formatDiaryInt(8420))
        assertEquals("625.0 万", formatDiaryMora(6_250_000))
        assertEquals("1.25 亿", formatDiaryMora(125_000_000))
        assertEquals("9,500", formatDiaryMora(9_500))
        assertEquals("+17%", formatDiaryRate(17))
        assertEquals("-8%", formatDiaryRate(-8))
        assertEquals("52.6 抽", formatDiaryPulls(8420))
    }
}
