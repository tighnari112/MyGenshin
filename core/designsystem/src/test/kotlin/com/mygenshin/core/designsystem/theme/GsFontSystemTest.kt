package com.mygenshin.core.designsystem.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class GsFontSystemTest {

    @Test
    fun `font presets only keep SystemDefault, GoogleSansFlex+NotoSansCJK, and MiSans`() {
        assertEquals(
            listOf(GsFontPreset.SystemDefault, GsFontPreset.GoogleSansFlex, GsFontPreset.MiSans),
            GsFontPreset.entries,
        )
        assertEquals("Google Sans Flex", GsFontPreset.GoogleSansFlex.displayName)
    }

    @Test
    fun `font pack selects matching variable-weight family for each FontWeight tier`() {
        val pack = GsFontPack(
            regular = FontFamily.SansSerif,
            medium = FontFamily.Serif,
            semiBold = FontFamily.Monospace,
            bold = FontFamily.Cursive,
            baseWeight = 400,
        )
        assertSame(pack.regular, pack.forWeight(null))
        assertSame(pack.regular, pack.forWeight(FontWeight.Normal))
        assertSame(pack.medium, pack.forWeight(FontWeight.Medium))
        assertSame(pack.semiBold, pack.forWeight(FontWeight.SemiBold))
        assertSame(pack.bold, pack.forWeight(FontWeight.Bold))
    }
}
