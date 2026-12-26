package com.mygenshin.feature.box

import com.mygenshin.core.model.DamageCalcInput
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.EnkaArtifact
import com.mygenshin.core.model.EnkaArtifactStat
import com.mygenshin.core.model.EnkaCharacter
import com.mygenshin.core.model.EnkaWeapon
import com.mygenshin.core.model.Rarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnkaHelperTest {
    @Test
    fun repeatedCritPresetStopsAtEffectiveCapAndResetRestoresBothStats() {
        val deltas = SimDeltas(DamageCalcInput(critRatePct = 98.0), rawBase = 850.0)
        repeat(30) { deltas.addCrit() }
        assertEquals(2f, deltas.cr.value, 0f)
        assertEquals(6.6f, deltas.cd.value, 0f)
        assertFalse(deltas.canAddCrit)
        deltas.reset()
        assertTrue(deltas.canAddCrit)
        assertEquals(0f, deltas.cr.value, 0f)
        assertEquals(0f, deltas.cd.value, 0f)
    }

    @Test
    fun bothSliderAndPresetWritesRespectStatFloorsAndSliderLimits() {
        val input = DamageCalcInput(critRatePct = 10.0, critDmgPct = 70.0, em = 15.0, dmgBonusPct = 0.0)
        val deltas = SimDeltas(input, rawBase = 850.0)
        deltas.cr.value = -31.1f
        deltas.cd.value = -62.2f
        deltas.em.value = -187f
        deltas.dmg.value = -46.6f
        deltas.base.value = -100f
        assertEquals(-10f, deltas.cr.value, 0f)
        assertEquals(-20f, deltas.cd.value, 0f)
        assertEquals(-15f, deltas.em.value, 0f)
        assertEquals(0f, deltas.dmg.value, 0f)
        assertEquals(-50f, deltas.base.value, 0f)
        deltas.reset()
        repeat(50) { deltas.addCrit() }
        assertEquals(65f, deltas.cd.value, 0f)
        assertTrue(deltas.cr.value in deltas.cr.range)
        assertFalse(deltas.canAddCrit)
    }


    private fun artifact(
        slot: String,
        level: Int,
        mainName: String,
        mainValue: String,
        subs: List<Pair<String, String>> = emptyList(),
        critValue: Double = 0.0,
    ) = EnkaArtifact(
        itemId = slot.hashCode(),
        equipType = slot,
        slotName = slot,
        setName = "绝缘之旗印",
        icon = "icon_$slot",
        rarity = Rarity.FIVE,
        level = level,
        mainStat = EnkaArtifactStat(
            propId = "FIGHT_PROP_HP",
            propName = mainName,
            valueText = mainValue,
        ),
        subStats = subs.map { (name, value) ->
            EnkaArtifactStat(
                propId = "FIGHT_PROP_SUB",
                propName = name,
                valueText = value,
            )
        },
        critValue = critValue,
    )

    private fun character(
        totalCritValue: Double = 0.0,
        artifacts: List<EnkaArtifact> = emptyList(),
    ) = EnkaCharacter(
        avatarId = 10000052,
        name = "雷电将军",
        element = ElementType.ELECTRO,
        rarity = Rarity.FIVE,
        icon = "UI_AvatarIcon_Shougun",
        level = 90,
        friendship = 10,
        constellation = 2,
        maxHp = 18752.4,
        atk = 1420.6,
        def = 812.0,
        critRate = 0.68,
        critDmg = 1.82,
        energyRecharge = 2.74,
        elementalMastery = 65.0,
        elementalBonusName = "雷伤加成",
        elementalBonusValue = 0.466,
        skillLevels = listOf(9, 10, 10),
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
        artifacts = artifacts,
        totalArtifactCritValue = totalCritValue,
    )

    @Test
    fun `validates nine to ten digit enka uid`() {
        assertTrue(isValidEnkaUid("100000001"))
        assertTrue(isValidEnkaUid("1000000012"))
        assertTrue(isValidEnkaUid(" 123456789 "))

        assertFalse(isValidEnkaUid(""))
        assertFalse(isValidEnkaUid("12345678"))
        assertFalse(isValidEnkaUid("12345678901"))
        assertFalse(isValidEnkaUid("12345678a"))
        assertFalse(isValidEnkaUid("100000001-"))
    }

    @Test
    fun `formats enka percentage integer and crit value`() {
        assertEquals("68.0%", formatEnkaPercent(0.68))
        assertEquals("182.0%", formatEnkaPercent(1.82))
        assertEquals("100.0%", formatEnkaPercent(1.0))
        assertEquals("274.0%", formatEnkaPercent(2.74))

        assertEquals("18752", formatEnkaInt(18752.4))
        assertEquals("1421", formatEnkaInt(1420.6))
        assertEquals("0", formatEnkaInt(0.0))

        assertEquals("42.0", formatEnkaCritValue(42.0))
        assertEquals("218.6", formatEnkaCritValue(218.64))
    }

    @Test
    fun `computes total crit value from artifacts with fallback`() {
        val artifacts = listOf(
            artifact("生之花", 20, "生命值", "4780", critValue = 25.0),
            artifact("死之羽", 20, "攻击力", "311", critValue = 17.5),
        )
        assertEquals(42.5, enkaTotalCritValue(character(artifacts = artifacts)), 0.001)
        assertEquals(188.8, enkaTotalCritValue(character(totalCritValue = 188.8)), 0.001)
    }

    @Test
    fun `maps enka character primary stats and skill summary`() {
        val stats = enkaPrimaryStats(character())
        assertEquals(
            listOf(
                "生命值" to "18752",
                "攻击力" to "1421",
                "防御力" to "812",
                "暴击率" to "68.0%",
                "暴击伤害" to "182.0%",
                "元素充能" to "274.0%",
                "元素精通" to "65",
                "雷伤加成" to "46.6%",
            ),
            stats,
        )

        assertEquals("A 9 / E 10 / Q 10", enkaSkillSummary(character()))
        assertTrue(enkaSkillSummary(character().copy(skillLevels = emptyList())).isEmpty())
    }

    @Test
    fun `builds share card data from enka character with artifacts`() {
        val artifacts = listOf(
            artifact(
                slot = "生之花",
                level = 20,
                mainName = "生命值",
                mainValue = "4780",
                subs = listOf("暴击率" to "10.5%", "暴击伤害" to "21.0%"),
                critValue = 42.0,
            ),
            artifact(
                slot = "空之杯",
                level = 20,
                mainName = "雷元素伤害加成",
                mainValue = "46.6%",
                subs = listOf("元素充能效率" to "11.7%"),
                critValue = 11.7,
            ),
        )
        val data = buildEnkaShareCardData("100000001", character(artifacts = artifacts))

        assertEquals("雷电将军", data.characterName)
        assertEquals("100000001", data.uid)
        assertEquals(ElementType.ELECTRO, data.element)
        assertEquals(Rarity.FIVE, data.rarity)
        assertEquals(90, data.level)
        assertEquals(2, data.constellation)
        assertEquals(10, data.friendship)
        assertEquals("薙草之稻光", data.weaponName)
        assertTrue(data.weaponDetail.contains("Lv.90"))
        assertTrue(data.weaponDetail.contains("精1"))
        assertTrue(data.weaponDetail.contains("608"))
        assertEquals(8, data.primaryStats.size)
        assertEquals("A 9 / E 10 / Q 10", data.skillSummary)
        assertEquals(2, data.artifactSummaries.size)
        assertEquals("生之花 +20", data.artifactSummaries[0].first)
        assertEquals("生命值 4780", data.artifactSummaries[0].second)
        assertEquals("暴击率 10.5% · 暴击伤害 21.0%", data.artifactSummaries[0].third)
        assertEquals(53.7, data.totalCritValue ?: 0.0, 0.001)

        val emptyData = buildEnkaShareCardData(
            "100000002",
            character().copy(weapon = null, elementalBonusName = "", elementalBonusValue = 0.0),
        )
        assertEquals("", emptyData.weaponName)
        assertEquals("", emptyData.weaponDetail)
        assertNull(emptyData.totalCritValue)
        assertEquals("元素/物伤加成" to "—", emptyData.primaryStats.last())
    }
}
