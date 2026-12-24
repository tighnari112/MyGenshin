package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TravelerIdResolverTest {

    @Test
    fun resolvesBareTravelerIdsWithPreferredElement() {
        assertEquals("10000005-anemo", TravelerIdResolver.resolveWikiCharacterId("10000005"))
        assertEquals("10000005-pyro", TravelerIdResolver.resolveWikiCharacterId("10000005", ElementType.PYRO))
        assertEquals("10000007-hydro", TravelerIdResolver.resolveWikiCharacterId("10000007", ElementType.HYDRO))
        assertEquals("10000007-dendro", TravelerIdResolver.resolveWikiCharacterId("10000007", ElementType.DENDRO))
        assertEquals("10000052", TravelerIdResolver.resolveWikiCharacterId("10000052", ElementType.ELECTRO))
        assertEquals("10000005-geo", TravelerIdResolver.resolveWikiCharacterId("10000005-geo", ElementType.PYRO))
    }

    @Test
    fun extractsNumericIdForBothBareAndElementedTraveler() {
        assertEquals(10000005, TravelerIdResolver.numericCharacterId("10000005"))
        assertEquals(10000005, TravelerIdResolver.numericCharacterId("10000005-pyro"))
        assertEquals(10000007, TravelerIdResolver.numericCharacterId("10000007-anemo"))
        assertEquals(10000052, TravelerIdResolver.numericCharacterId("10000052"))
        assertNull(TravelerIdResolver.numericCharacterId("invalid"))
    }

    @Test
    fun sanitizesNumericCvHashesAndKeepsRealNames() {
        assertEquals("", TravelerIdResolver.sanitizeCvName("1249977488"))
        assertEquals("", TravelerIdResolver.sanitizeCvName("  3354392916 "))
        assertEquals("", TravelerIdResolver.sanitizeCvName(""))
        assertEquals("堀江瞬&古贺葵", TravelerIdResolver.sanitizeCvName("堀江瞬&古贺葵"))
        assertEquals("鹿喑&多多poi", TravelerIdResolver.sanitizeCvName("鹿喑&多多poi"))
    }

    @Test
    fun fallsBackToTravelerNameWhenBlank() {
        assertEquals("旅行者", TravelerIdResolver.fallbackCharacterName("10000005", ""))
        assertEquals("旅行者", TravelerIdResolver.fallbackCharacterName("10000007-pyro", "   "))
        assertEquals("雷电将军", TravelerIdResolver.fallbackCharacterName("10000052", "雷电将军"))
        assertEquals("", TravelerIdResolver.fallbackCharacterName("10000052", ""))
    }

    @Test
    fun detectsStaleOrBrokenTravelerDetailCache() {
        val broken = WikiCharacterDetail(
            summary = WikiCharacter(
                id = "10000005",
                name = "",
                element = null,
                weaponType = WeaponType.SWORD,
                rarity = Rarity.FIVE,
                region = "",
                regionDisplayName = "",
                specialProp = "",
                specialPropName = "",
                icon = "UI_AvatarIcon_PlayerBoy",
                route = "",
            ),
            cvJapanese = "1249977488",
        )
        assertTrue(TravelerIdResolver.isStaleOrBrokenDetail(broken))

        val healthy = broken.copy(
            summary = broken.summary.copy(
                id = "10000005-anemo",
                name = "旅行者",
                element = ElementType.ANEMO,
            ),
            cvChinese = "鹿喑&多多poi",
            cvJapanese = "堀江瞬&古贺葵",
        )
        assertFalse(TravelerIdResolver.isStaleOrBrokenDetail(healthy))
    }
}
