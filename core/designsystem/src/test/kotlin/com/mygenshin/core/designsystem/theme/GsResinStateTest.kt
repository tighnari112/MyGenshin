package com.mygenshin.core.designsystem.theme

import com.mygenshin.core.model.ElementType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
    fun `mode without monet or accent resolves to native`() {
        assertEquals(GsAccentSource.Native, resolveGsAccentSource(GsThemeConfig(mode = GsThemeMode.System)))
        assertEquals(GsAccentSource.Native, resolveGsAccentSource(GsThemeConfig(mode = GsThemeMode.Light)))
        assertEquals(GsAccentSource.Native, resolveGsAccentSource(GsThemeConfig(mode = GsThemeMode.Dark)))
    }

    @Test
    fun `monet without accent resolves to monet`() {
        assertEquals(
            GsAccentSource.Monet,
            resolveGsAccentSource(GsThemeConfig(mode = GsThemeMode.System, monet = true)),
        )
        assertEquals(
            GsAccentSource.Monet,
            resolveGsAccentSource(GsThemeConfig(mode = GsThemeMode.Dark, monet = true)),
        )
    }

    @Test
    fun `accent element overrides monet regardless of monet switch`() {
        for (monet in listOf(false, true)) {
            assertEquals(
                GsAccentSource.Element,
                resolveGsAccentSource(
                    GsThemeConfig(mode = GsThemeMode.System, monet = monet, accentElement = ElementType.PYRO),
                ),
            )
            assertEquals(
                GsAccentSource.Element,
                resolveGsAccentSource(
                    GsThemeConfig(mode = GsThemeMode.Dark, monet = monet, accentElement = ElementType.HYDRO),
                ),
            )
        }
    }

    @Test
    fun `element accent color resolves only when accent element is set`() {
        assertNull(resolveGsElementAccentColor(GsThemeConfig()))
        assertNull(resolveGsElementAccentColor(GsThemeConfig(monet = true)))
        for (element in ElementType.entries) {
            val config = GsThemeConfig(accentElement = element)
            assertEquals(LightGsColors.element(element).primary, resolveGsElementAccentColor(config, isDark = false))
            assertEquals(DarkGsColors.element(element).primary, resolveGsElementAccentColor(config, isDark = true))
        }
    }
}
