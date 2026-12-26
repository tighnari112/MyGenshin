package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtifactBuildEvaluatorTest {

    @Test
    fun `Furina HP_CRIT archetype credits HP pct and ER rolls accurately beyond pure CV`() {
        val furinaPieces = listOf(
            ArtifactPieceEvalInput(
                slotName = "生之花",
                setName = "黄金剧团",
                mainStatName = "生命值",
                subStats = listOf(
                    ArtifactSubstatEvalInput(propId = "FIGHT_PROP_CRITICAL", propName = "暴击率", valueText = "6.6%"),
                    ArtifactSubstatEvalInput(propId = "FIGHT_PROP_CRITICAL_HURT", propName = "暴击伤害", valueText = "13.2%"),
                    ArtifactSubstatEvalInput(propId = "FIGHT_PROP_HP_PERCENT", propName = "生命值%", valueText = "14.85%"),
                    ArtifactSubstatEvalInput(propId = "FIGHT_PROP_CHARGE_EFFICIENCY", propName = "元素充能效率", valueText = "11.0%"),
                ),
            ),
        )
        val archetype = ArtifactBuildEvaluator.inferArchetype("芙宁娜")
        assertEquals(ArtifactBuildArchetype.HP_CRIT, archetype)

        val eval = ArtifactBuildEvaluator.evaluatePieces(furinaPieces, archetype)
        // 2 CR rolls (2.0) + 2 CD rolls (2.0) + 3 HP% rolls (3*0.85=2.55) + 2 ER rolls (2*0.45=0.90) = 7.45 -> 7.5
        assertEquals(26.4, eval.totalCritValue, 0.1)
        assertEquals(7.5, eval.totalEffectiveRolls, 0.15)
        assertEquals(ArtifactBuildGrade.S_PLUS, eval.pieces.single().grade)
    }

    @Test
    fun `pure EM support archetype rates Kazuha EM and ER pieces high even with zero CV`() {
        val kazuhaPieces = List(5) { idx ->
            ArtifactPieceEvalInput(
                slotName = "部位$idx",
                setName = "翠绿之影",
                mainStatName = "元素精通",
                subStats = listOf(
                    ArtifactSubstatEvalInput(propId = "FIGHT_PROP_ELEMENT_MASTERY", propName = "元素精通", valueText = "79.2"),
                    ArtifactSubstatEvalInput(propId = "FIGHT_PROP_CHARGE_EFFICIENCY", propName = "元素充能效率", valueText = "16.5%"),
                ),
            )
        }
        val eval = ArtifactBuildEvaluator.evaluatePieces(
            kazuhaPieces,
            ArtifactBuildEvaluator.inferArchetype("枫原万叶"),
        )
        assertEquals(ArtifactBuildArchetype.PURE_EM_ER, eval.archetype)
        assertEquals(0.0, eval.totalCritValue, 0.01)
        // Per piece: 4 EM (4.0) + 3 ER (2.55) = 6.55 -> total ~32.8 -> S+
        assertTrue("Expected S+ effective rolls (>= 28), got ${eval.totalEffectiveRolls}", eval.totalEffectiveRolls >= 32.0)
        assertEquals(ArtifactBuildGrade.S_PLUS, eval.grade)
    }

    @Test
    fun `universal stat-driven fallback infers DEF_CRIT for unknown new characters`() {
        val inferred = ArtifactBuildEvaluator.inferArchetype(
            characterName = "未来岩系新角色",
            maxHp = 16000.0,
            atk = 1100.0,
            def = 2450.0,
            em = 40.0,
            critRate = 0.72,
            critDmg = 1.85,
        )
        assertEquals(ArtifactBuildArchetype.DEF_CRIT, inferred)
    }
}
