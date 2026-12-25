package com.mygenshin.core.ptc

import com.mygenshin.core.model.AiContextChip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GsIntentRouterTest {

    @Test
    fun `simple lore or concept question stays NONE without unnecessary GenUI`() {
        val intent = GsIntentRouter.analyze("蒸发反应的倍率系数是多少？")
        assertFalse(intent.needsPersonalData)
        assertEquals(GenUiIntentTier.NONE, intent.genUiIntent)
        assertFalse(intent.allowDirectWrite)
    }

    @Test
    fun `dynamic damage calculator and substat ROI trigger L2_L3_SIMULATOR`() {
        val dmg = GsIntentRouter.analyze("帮我基于我的雷电将军做一个可调暴击滑块的动态伤害计算器", listOf(AiContextChip.MyBox))
        assertTrue(dmg.needsPersonalData)
        assertEquals(GenUiIntentTier.L2_L3_SIMULATOR, dmg.genUiIntent)
        assertTrue(dmg.suggestedReadApis.contains("gs.box.list()"))

        val roi = GsIntentRouter.analyze("算下我的芙宁娜词条收益边际拐点")
        assertEquals(GenUiIntentTier.L2_L3_SIMULATOR, roi.genUiIntent)
    }

    @Test
    fun `team comparison and build plan intents classify accurately`() {
        val team = GsIntentRouter.analyze("结合我的 Box 推荐两队深渊 12 层配队对比")
        assertTrue(team.needsPersonalData)
        assertEquals(GenUiIntentTier.L1_TEAM_COMPARE, team.genUiIntent)
        assertTrue(team.suggestedReadApis.contains("gs.chronicle.getAbyss('current')"))

        val plan = GsIntentRouter.analyze("把万叶拉满90级需要哪些突破材料？先不要加入计划")
        assertEquals(GenUiIntentTier.L1_BUILD_PLAN, plan.genUiIntent)
        assertFalse(plan.allowDirectWrite)
    }

    @Test
    fun `explicit write intent unlocks write permission unless negated`() {
        assertTrue(GsPtcWritePolicy.hasExplicitWriteIntent("帮我把雷电将军加进养成计划"))
        assertTrue(GsPtcWritePolicy.hasExplicitWriteIntent("给我存这个雷国队到配队收藏"))
        assertTrue(GsPtcWritePolicy.hasExplicitWriteIntent("帮我保存这个不用班尼特的配队"))
        assertFalse(GsPtcWritePolicy.hasExplicitWriteIntent("只看看养成材料，先不要保存"))
    }

    @Test
    fun `enka showcase and character panel queries route to Enka APIs`() {
        val enkaIntent = GsIntentRouter.analyze("帮我读取 Enka 展柜的详细面板分析我的薇斯纳")
        assertTrue(enkaIntent.needsPersonalData)
        assertTrue(enkaIntent.suggestedReadApis.contains("gs.box.getEnkaShowcase()"))

        val checkupIntent = GsIntentRouter.analyze("帮我体检一下我的雷电将军圣遗物面板", listOf(AiContextChip.Character("10000052", "雷电将军")))
        assertEquals(GenUiIntentTier.L1_L3_CHECKUP, checkupIntent.genUiIntent)
        assertTrue(checkupIntent.suggestedReadApis.contains("gs.box.getEnkaShowcase()"))
        assertTrue(checkupIntent.suggestedReadApis.contains("gs.box.getEnkaCharacter(name)"))
    }
}
