package com.mygenshin.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WikiMechanicIndexTest {
    private val index = WikiMechanicIndex
    private fun character(text: String, id: String = "1", constellation: String = "") = WikiCharacterDetail(
        WikiCharacter(id, "角色$id", ElementType.HYDRO, WeaponType.SWORD, Rarity.FOUR, "", "", "", "", "", ""),
        talents = listOf(CharacterTalent("skill", 1, 0, "战技", text, "")),
        constellations = listOf(CharacterConstellation(1, "命座", constellation, "")),
    )

    private fun weapon(text: String) = WikiWeaponDetail(
        WikiWeapon(1, "武器", WeaponType.BOW, Rarity.FIVE, "", "", "", ""),
        refinements = (1..5).map { WeaponRefinement(it, text) },
    )

    private fun artifact(two: String, four: String = "") = WikiArtifact(1, "套装", Rarity.FIVE, two, four, "", "")

    @Test
    fun cleansTalentMarkupAndUsesConstellations() {
        val detail = character(
            "降低附近敌人的<color=#ff0000>水元素抗性</color>，提高当前场上角色的抗打断能力。",
            constellation = "形成护盾，为队伍中所有角色恢复生命值。",
        )
        assertEquals(listOf("减抗", "抗打断", "护盾", "治疗"), index.extractCharacterTags(detail))
        val match = index.searchMechanics("谁可以减抗", listOf(detail), emptyList(), emptyList()).single()
        assertTrue(match.snippet.contains("水元素抗性"))
        assertFalse(match.snippet.contains("color"))
    }

    @Test
    fun indexesPassivesAndBothSetBonusesOnce() {
        val passive = weapon("元素充能效率提升，普通攻击速度提高。牵引附近的敌人。")
        assertEquals(listOf("聚怪", "充能", "攻速"), index.extractWeaponTags(passive))
        val set = artifact("火元素伤害加成提高15%。", "蒸发、融化反应造成的伤害提升。")
        assertEquals(listOf("增伤", "蒸发", "融化"), index.extractArtifactTags(set))
        val hits = index.searchMechanics("吸怪和增伤", emptyList(), listOf(passive), listOf(set))
        assertEquals(setOf("weapon", "artifact"), hits.map { it.entityType }.toSet())
    }

    @Test
    fun aliasesMatchAcrossDifferentEntitiesWithSameNumericId() {
        for (alias in listOf("减抗", "降抗", "抗性降低", "降低元素抗性")) {
            val matches = index.searchMechanics(
                alias, listOf(character("敌人的物理抗性下降。")),
                listOf(weapon("附近敌人的雷元素抗性降低10%。")), listOf(artifact("降低敌人的风元素抗性。")),
            )
            assertEquals(3, matches.size)
            assertTrue(matches.all { it.matchedTags == listOf("减抗") && it.id == "1" })
        }
    }

    @Test
    fun avoidsLoreGlossarySelfBuffAndUnrelatedStats() {
        val unrelated = character("造成水元素伤害，提升自己的元素精通、暴击率、攻击力和防御力。抗性提高。")
            .copy(detail = "治疗", linkDefinitions = mapOf("x" to WikiLinkDefinition("x", "冻结", "减抗")))
        assertTrue(index.extractCharacterTags(unrelated).isEmpty())
        assertTrue(index.extractWeaponTags(weapon("提升生命值上限。").copy(description = "护盾")).isEmpty())
        assertFalse("减抗" in index.extractCharacterTags(character("打断抗性降低。")))
        assertFalse("减抗" in index.extractCharacterTags(character("降低受到的伤害并提高自身元素抗性。")))
        assertFalse("增伤" in index.extractCharacterTags(character("受到的伤害提高。")))
    }

    @Test
    fun coordinatedHitsNeedTheMatchingElementAndOffFieldContext() {
        for (element in "水火冰雷草") {
            val detail = character("发动协同攻击，造成${element}元素范围伤害。")
            assertEquals(listOf("后台挂$element"), index.extractCharacterTags(detail))
            assertEquals(1, index.searchMechanics("谁能挂$element", listOf(detail), emptyList(), emptyList()).size)
        }
        assertTrue(index.extractCharacterTags(character("角色离场后效果消失。重返场上造成水元素伤害。")).isEmpty())
    }

    @Test
    fun teamBuffsRequireBeneficiaries() {
        val tags = index.extractCharacterTags(character(
            "队伍中所有角色的元素精通提升。提高全队暴击率。为队友提供攻击力加成。全队生命值上限提高。",
        ))
        assertTrue(tags.containsAll(listOf("精通拐", "暴击拐", "攻击拐", "生命拐")))
    }

    @Test
    fun specificReactionsAndAttackModesAreSearchable() {
        val tags = listOf("下落攻击", "重击", "星扩散", "星超导", "月感电", "绽放", "激化", "蒸发", "融化", "冻结")
        assertEquals(tags, index.extractArtifactTags(artifact(tags.joinToString("、"))))
        assertTrue(index.suggestedMechanicTags.all(index::isMechanicQuery))
        assertEquals(index.suggestedMechanicTags.distinct(), index.suggestedMechanicTags)
    }

    @Test
    fun ranksCoverageBeforeLiteralThenUsesStableIdAndCapsResults() {
        val weak = character("减抗", "2")
        val strong = character("背景".repeat(100) + "使敌人防御力降低，抗性降低。" + "后续".repeat(100), "3")
        val details = listOf(weak, strong, character("减抗", "1"), character("降抗", "0"))
        val hits = index.searchMechanics("减防与减抗", details, emptyList(), emptyList())
        assertEquals(listOf("3", "1", "2", "0"), hits.map { it.id })
        assertTrue(hits.first().score > hits[1].score)
        assertTrue(hits.first().snippet.length <= 112 && "抗性降低" in hits.first().snippet)
        assertEquals(hits.take(2), index.searchMechanics("减防与减抗", details.reversed(), emptyList(), emptyList(), 2))
    }

    @Test
    fun emptyUnknownAndNonpositiveLimitsYieldNoMatches() {
        val details = listOf(character("减抗"))
        for (query in listOf("", " ", "未知机制", "[.*]")) {
            assertTrue(index.searchMechanics(query, details, emptyList(), emptyList()).isEmpty())
        }
        for (limit in listOf(-1, 0)) {
            assertTrue(index.searchMechanics("减抗", details, emptyList(), emptyList(), limit).isEmpty())
        }
        assertTrue(index.searchMechanics("减抗", emptyList(), emptyList(), emptyList()).isEmpty())
    }
}
