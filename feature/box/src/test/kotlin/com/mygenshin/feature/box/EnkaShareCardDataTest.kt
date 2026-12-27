package com.mygenshin.feature.box

import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.EnkaArtifact
import com.mygenshin.core.model.EnkaArtifactStat
import com.mygenshin.core.model.EnkaCharacter
import com.mygenshin.core.model.EnkaWeapon
import com.mygenshin.core.model.Rarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnkaShareCardDataTest {

    @Test
    fun `buildEnkaShareCardData populates icons, grade, and highlighted effective substats`() {
        val character = EnkaCharacter(
            avatarId = 10000052,
            name = "雷电将军",
            element = ElementType.ELECTRO,
            rarity = Rarity.FIVE,
            icon = "UI_AvatarIcon_Shougun",
            level = 90,
            friendship = 10,
            constellation = 2,
            maxHp = 18752.0,
            atk = 2120.0,
            def = 812.0,
            critRate = 0.68,
            critDmg = 1.65,
            energyRecharge = 2.74,
            elementalMastery = 40.0,
            elementalBonusName = "雷伤加成",
            elementalBonusValue = 0.466,
            skillLevels = listOf(6, 9, 10),
            weapon = EnkaWeapon(
                itemId = 13501,
                name = "薙草之稻光",
                icon = "UI_EquipIcon_Pole_Narukami",
                rarity = Rarity.FIVE,
                level = 90,
                promoteLevel = 6,
                refinement = 1,
                baseAtk = 608.0,
                subStatName = "元素充能效率",
                subStatValueText = "55.1%",
            ),
            artifacts = listOf(
                EnkaArtifact(
                    itemId = 1,
                    equipType = "EQUIP_BRACER",
                    slotName = "生之花",
                    setName = "绝缘之旗印",
                    icon = "UI_RelicIcon_15020_4",
                    rarity = Rarity.FIVE,
                    level = 20,
                    mainStat = EnkaArtifactStat("FIGHT_PROP_HP", "生命值", "4780", 4780.0),
                    subStats = listOf(
                        EnkaArtifactStat("FIGHT_PROP_CRITICAL", "暴击率", "10.5%", 10.5),
                        EnkaArtifactStat("FIGHT_PROP_CRITICAL_HURT", "暴击伤害", "21.0%", 21.0),
                        EnkaArtifactStat("FIGHT_PROP_DEFENSE", "防御力", "19", 19.0),
                    ),
                    critValue = 42.0,
                ),
            ),
            totalArtifactCritValue = 42.0,
        )

        val data = buildEnkaShareCardData("100000001", character)

        assertEquals("UI_AvatarIcon_Shougun", data.portraitIcon)
        assertEquals("UI_EquipIcon_Pole_Narukami", data.weaponIcon)
        assertEquals("元素充能效率 55.1%", data.weaponSubStat)
        assertTrue(data.buildGradeCode.isNotBlank())
        assertEquals("攻双暴", data.buildArchetype)
        assertEquals(1, data.artifactCards.size)
        val flower = data.artifactCards.first()
        assertEquals("生之花", flower.slotName)
        assertEquals("绝缘之旗印", flower.setName)
        assertEquals("UI_RelicIcon_15020_4", flower.icon)
        assertEquals(3, flower.subStats.size)
        assertTrue(flower.subStats[0].isHighlighted)
        assertTrue(flower.subStats[1].isHighlighted)
        assertFalse(flower.subStats[2].isHighlighted)
    }
}
