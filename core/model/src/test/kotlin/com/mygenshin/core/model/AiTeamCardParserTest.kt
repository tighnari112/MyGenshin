package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTeamCardParserTest {

    private val sampleWiki = listOf(
        WikiCharacter(
            id = "10000052",
            name = "雷电将军",
            element = ElementType.ELECTRO,
            weaponType = WeaponType.POLEARM,
            rarity = Rarity.FIVE,
            region = "INAZUMA",
            regionDisplayName = "稻妻",
            specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
            specialPropName = "元素充能效率",
            icon = "UI_AvatarIcon_Shougun",
            route = "Raiden Shogun",
        ),
        WikiCharacter(
            id = "10000025",
            name = "行秋",
            element = ElementType.HYDRO,
            weaponType = WeaponType.SWORD,
            rarity = Rarity.FOUR,
            region = "LIYUE",
            regionDisplayName = "璃月",
            specialProp = "FIGHT_PROP_ATTACK_PERCENT",
            specialPropName = "攻击力%",
            icon = "UI_AvatarIcon_Xingqiu",
            route = "Xingqiu",
        ),
    )

    @Test
    fun `parses gs-team block, verifies known aliases, and flags hallucinated characters`() {
        val md = """
            为你推荐经典配队：

            ```gs-team
            {
              "title": "雷国变体",
              "subtitle": "充能循环丝滑",
              "members": [
                {"name": "雷神", "role": "主C/充能"},
                {"name": "行秋", "role": "后台挂水"},
                {"name": "不存在的假角色", "role": "辅助"}
              ],
              "rotation": "雷神E -> 行秋EQ -> 雷神Q",
              "tags": ["深渊", "高频反应"]
            }
            ```

            祝你满星通关！
        """.trimIndent()

        val segments = AiTeamCardParser.parseSegments(md, sampleWiki, isStreaming = false)
        assertEquals(3, segments.size)
        assertTrue(segments[0] is AiMessageSegment.Text)
        assertTrue(segments[1] is AiMessageSegment.TeamCard)
        assertTrue(segments[2] is AiMessageSegment.Text)

        val card = (segments[1] as AiMessageSegment.TeamCard).suggestion
        assertEquals("雷国变体", card.title)
        assertEquals(3, card.members.size)

        // Alias "雷神" resolved to verified "雷电将军"
        assertTrue(card.members[0].isVerified)
        assertEquals("雷电将军", card.members[0].name)
        assertEquals("10000052", card.members[0].verifiedCharacterId)
        assertEquals(ElementType.ELECTRO, card.members[0].element)

        // Hallucinated character flagged unverified
        assertFalse(card.members[2].isVerified)
        assertEquals("不存在的假角色", card.members[2].name)
        assertTrue(card.hasUnverifiedMembers)
    }

    @Test
    fun `emits loading skeleton when gs-team block is still streaming`() {
        val partial = "正在配队：\n```gs-team\n{\"title\":\"草行久\""
        val segments = AiTeamCardParser.parseSegments(partial, sampleWiki, isStreaming = true)
        assertEquals(2, segments.size)
        assertTrue(segments[0] is AiMessageSegment.Text)
        assertTrue(segments[1] is AiMessageSegment.TeamCardLoading)
    }
}
