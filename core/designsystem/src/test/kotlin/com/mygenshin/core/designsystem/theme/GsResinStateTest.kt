package com.mygenshin.core.designsystem.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import com.mygenshin.core.model.ElementType

class GsResinStateTest {

    @Test
    fun `normal below threshold`() {
        assertEquals(GsResinState.Normal, gsResinStateOf(0, 200))
        assertEquals(GsResinState.Normal, gsResinStateOf(159, 200))
    }

    @Test
    fun `near full at threshold and below max`() {
        assertEquals(GsResinState.NearFull, gsResinStateOf(160, 200))
        assertEquals(GsResinState.NearFull, gsResinStateOf(199, 200))
    }

    @Test
    fun `full at or above max`() {
        assertEquals(GsResinState.Full, gsResinStateOf(200, 200))
        assertEquals(GsResinState.Full, gsResinStateOf(250, 200))
    }

    @Test
    fun `non positive max is handled safely`() {
        assertEquals(GsResinState.Full, gsResinStateOf(0, 0))
        assertEquals(GsResinState.Full, gsResinStateOf(5, 0))
        assertEquals(GsResinState.Full, gsResinStateOf(0, -1))
        assertEquals(GsResinState.Normal, gsResinStateOf(-5, -1))
    }
}

class GsThemeConfigTest {

    @Test
    fun `mode without monet or accent maps directly`() {
        assertEquals(
            ColorSchemeMode.System,
            resolveMiuixColorSchemeMode(GsThemeConfig(mode = GsThemeMode.System)),
        )
        assertEquals(
            ColorSchemeMode.Light,
            resolveMiuixColorSchemeMode(GsThemeConfig(mode = GsThemeMode.Light)),
        )
        assertEquals(
            ColorSchemeMode.Dark,
            resolveMiuixColorSchemeMode(GsThemeConfig(mode = GsThemeMode.Dark)),
        )
    }

    @Test
    fun `monet without accent maps to monet modes`() {
        assertEquals(
            ColorSchemeMode.MonetSystem,
            resolveMiuixColorSchemeMode(GsThemeConfig(mode = GsThemeMode.System, monet = true)),
        )
        assertEquals(
            ColorSchemeMode.MonetLight,
            resolveMiuixColorSchemeMode(GsThemeConfig(mode = GsThemeMode.Light, monet = true)),
        )
        assertEquals(
            ColorSchemeMode.MonetDark,
            resolveMiuixColorSchemeMode(GsThemeConfig(mode = GsThemeMode.Dark, monet = true)),
        )
    }

    @Test
    fun `accent overrides monet regardless of monet switch`() {
        for (monet in listOf(false, true)) {
            assertEquals(
                ColorSchemeMode.MonetSystem,
                resolveMiuixColorSchemeMode(
                    GsThemeConfig(mode = GsThemeMode.System, monet = monet, accentElement = ElementType.PYRO),
                ),
            )
            assertEquals(
                ColorSchemeMode.MonetLight,
                resolveMiuixColorSchemeMode(
                    GsThemeConfig(mode = GsThemeMode.Light, monet = monet, accentElement = ElementType.HYDRO),
                ),
            )
            assertEquals(
                ColorSchemeMode.MonetDark,
                resolveMiuixColorSchemeMode(
                    GsThemeConfig(mode = GsThemeMode.Dark, monet = monet, accentElement = ElementType.GEO),
                ),
            )
        }
    }

    @Test
    fun `key color is set only by accent element`() {
        assertNull(resolveMiuixKeyColor(GsThemeConfig()))
        assertNull(resolveMiuixKeyColor(GsThemeConfig(monet = true)))
        for (element in ElementType.entries) {
            val config = GsThemeConfig(accentElement = element)
            assertEquals(LightGsColors.element(element).primary, resolveMiuixKeyColor(config))
            assertEquals(
                LightGsColors.element(element).primary,
                resolveMiuixKeyColor(config.copy(monet = true)),
            )
        }
    }
}
