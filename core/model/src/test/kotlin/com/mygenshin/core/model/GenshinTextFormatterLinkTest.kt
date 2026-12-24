package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenshinTextFormatterLinkTest {

    @Test
    fun parsesLinkMarkupAndStripsEmbeddedColorTags() {
        val raw = "进入{LINK#N11130006}<color=#FFD780FF>七相一闪</color>{/LINK}模式，消耗{LINK#N11130005}蛇之狡谋{/LINK}。"
        val segments = GenshinTextFormatter.parseLinkedText(raw)
        assertEquals(
            listOf(
                LinkedTextSegment.Plain("进入"),
                LinkedTextSegment.Link("N11130006", "七相一闪"),
                LinkedTextSegment.Plain("模式，消耗"),
                LinkedTextSegment.Link("N11130005", "蛇之狡谋"),
                LinkedTextSegment.Plain("。"),
            ),
            segments,
        )
    }

    @Test
    fun cleanDescriptionRemovesLinkTagsForPlainDisplay() {
        val raw = "施放{LINK#S11125}<color=#FFD780FF>花刀技法</color>{/LINK}后恢复生命"
        assertEquals("施放花刀技法后恢复生命", GenshinTextFormatter.cleanDescription(raw))
        assertTrue(GenshinTextFormatter.hasRawLinkMarkup(raw))
        assertFalse(GenshinTextFormatter.hasRawLinkMarkup("施放花刀技法后恢复生命"))
    }
}
