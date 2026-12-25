package com.mygenshin.core.network

import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiCharacter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WikiDataAndBwikiFixesTest {

    @Test
    fun `YattaApiClient parses both enum and Chinese weapon types correctly`() {
        val client = YattaApiClient()
        assertEquals(WeaponType.CATALYST, client.parseWeaponType("法器"))
        assertEquals(WeaponType.CATALYST, client.parseWeaponType("WEAPON_CATALYST"))
        assertEquals(WeaponType.CLAYMORE, client.parseWeaponType("双手剑"))
        assertEquals(WeaponType.CLAYMORE, client.parseWeaponType("WEAPON_CLAYMORE"))
        assertEquals(WeaponType.POLEARM, client.parseWeaponType("长柄武器"))
        assertEquals(WeaponType.POLEARM, client.parseWeaponType("WEAPON_POLE"))
        assertEquals(WeaponType.BOW, client.parseWeaponType("弓"))
        assertEquals(WeaponType.BOW, client.parseWeaponType("WEAPON_BOW"))
        assertEquals(WeaponType.SWORD, client.parseWeaponType("单手剑"))
        assertEquals(WeaponType.SWORD, client.parseWeaponType("WEAPON_SWORD_ONE_HAND"))
    }

    @Test
    fun `SnapMetadataApiClient resolves HyperLink PARAM placeholders accurately`() {
        val template =
            "基于生命值上限超过{PARAM#P1402201|3S1:I}的部分，每1000点提升{PARAM#P1402201|4S1}点星扩散、" +
                "{PARAM#P1402201|5S1}点水冰伤害；至多{PARAM#P1402201|6S1:I}点与{PARAM#P1402201|7S1:I}点；" +
                "额外比例{PARAM#P1132101|5S100}%。"
        val params = mapOf(
            1402201 to listOf(25.0, 10.0, 40000.0, 260.0, 140.0, 6500.0, 3500.0),
            1132101 to listOf(0.0, 0.0, 0.0, 0.0, 0.002),
        )
        val resolved = SnapMetadataApiClient.resolveParamPlaceholders(template, params)
        assertEquals(
            "基于生命值上限超过40000的部分，每1000点提升260点星扩散、140点水冰伤害；至多6500点与3500点；额外比例0.2%。",
            resolved,
        )
        assertFalse(resolved.contains("{PARAM#"))
    }

    @Test
    fun `EnkaApiClient resolves Cryo Traveler element, A-E-Q order, and proudSkillExtraLevelMap`() {
        val enkaJson = """
            {
              "playerInfo": {"nickname": "测试玩家", "level": 60, "worldLevel": 9},
              "avatarInfoList": [
                {
                  "avatarId": 10000007,
                  "skillDepotId": 705,
                  "propMap": {"4001": {"val": "90"}},
                  "talentIdList": [1, 2, 3, 4],
                  "skillLevelMap": {"10127": 8, "10128": 9, "100554": 6},
                  "proudSkillExtraLevelMap": {"832": 3, "839": 3},
                  "fightPropMap": {"1": 10875.0, "4": 820.0, "7": 683.0, "2000": 20000.0, "2001": 1800.0, "2002": 750.0, "20": 0.65, "22": 1.5, "23": 1.4, "26": 0.15, "28": 120.0, "44": 0.15, "46": 0.466},
                  "equipList": []
                }
              ],
              "ttl": 60
            }
        """.trimIndent()
        val wikiChars = mapOf(
            "10000007-pyro" to WikiCharacter(
                id = "10000007-pyro",
                name = "旅行者",
                element = ElementType.PYRO,
                weaponType = WeaponType.SWORD,
                rarity = Rarity.FIVE,
                region = "MAINACTOR",
                regionDisplayName = "旅途",
                specialProp = "FIGHT_PROP_ATTACK_PERCENT",
                specialPropName = "攻击力%",
                icon = "UI_AvatarIcon_PlayerGirl",
                route = "Traveler",
            ),
            "10000007-cryo" to WikiCharacter(
                id = "10000007-cryo",
                name = "旅行者",
                element = ElementType.CRYO,
                weaponType = WeaponType.SWORD,
                rarity = Rarity.FIVE,
                region = "MAINACTOR",
                regionDisplayName = "旅途",
                specialProp = "FIGHT_PROP_ATTACK_PERCENT",
                specialPropName = "攻击力%",
                icon = "UI_AvatarIcon_PlayerGirl",
                route = "Traveler",
            ),
        )
        val profile = EnkaApiClient().parseEnkaResponse(
            uid = "100000001",
            bodyJson = enkaJson,
            wikiCharactersById = wikiChars,
            wikiWeaponsById = emptyMap(),
            skillOrderByAvatarKey = mapOf("10000007-cryo" to listOf(100554, 10127, 10128)),
        )
        val ch = profile.characters.single()
        assertEquals(ElementType.CRYO, ch.element)
        assertEquals(4, ch.constellation)
        assertEquals(705, ch.skillDepotId)
        assertEquals(10875.0, ch.baseHp, 0.01)
        assertEquals(820.0, ch.baseAtk, 0.01)
        assertEquals(0.15, ch.healingBonus, 0.001)
        assertEquals(2, ch.damageBonuses.size)
        assertEquals(0.466, ch.damageBonuses["冰伤加成"] ?: 0.0, 0.001)
        assertEquals(0.15, ch.damageBonuses["风伤加成"] ?: 0.0, 0.001)
        // A=6 first (100554), E=8+3=11 (10127 + group 832), Q=9+3=12 (10128 + group 839)
        assertEquals(listOf(6, 11, 12), ch.skillLevels)
        assertEquals(mapOf(100554 to 6, 10127 to 11, 10128 to 12), ch.skillLevelById)
    }

    @Test
    fun `BwikiApiClient cleans tutorial and reaction formula wikitext and slices by keyword`() {
        val tutorialRaw = """
            {{教程|教程名称=元素反应：星扩散}}
            {{教程/列
            |分支=1
            |教程说明={{颜色|描述3|「风元素」}}触及{{颜色|描述3|「冰元素」}}时，引发{{颜色|描述3|「星扩散」}}反应，创造「星辉风旋」。<br>上述伤害均可触发暴击。
            }}
        """.trimIndent()
        val cleanedTutorial = BwikiApiClient.cleanWikitext(tutorialRaw)
        assertTrue(cleanedTutorial.contains("「风元素」触及「冰元素」时，引发「星扩散」反应"))
        assertFalse(cleanedTutorial.contains("{{颜色"))

        val reactionArticle = """
            ==增幅反应==
            ${"普通蒸发说明。".repeat(300)}
            ===反应强度===
            {| class="wikitable"
            |-
            ! 月曜/星烁反应
            | 1 + （ 6 × 元素精通 ）/（ 元素精通 + 2000 ）+ 反应伤害加成
            |}
            ==星烁反应==
            ===星扩散===
            *{{颜色|星扩散}}反应倍率：0.75，星辉风旋一级 2、二级 3，触发后8秒获得辉映·星扩散。
        """.trimIndent()
        val cleanedArticle = BwikiApiClient.cleanWikitext(reactionArticle)
        val (excerpt, truncated) = BwikiApiClient.extractRelevantSections(
            cleaned = cleanedArticle,
            keyword = "星扩散",
            maxChars = 1200,
        )
        assertTrue(truncated)
        assertTrue(excerpt.contains("星扩散"))
        assertTrue(excerpt.contains("0.75"))
    }

    @Test
    fun `SnapMetadataApiClient derives owning avatar IDs from ProudId placeholders universally`() {
        val text = "{PARAM#P1402201|3S1:I} / {PARAM#P1132101|5S100} / {PARAM#P1223201|3S1}"
        val avatarIds = SnapMetadataApiClient.extractReferencedAvatarIds(text)
        assertEquals(setOf(10000140, 10000113, 10000122), avatarIds)
    }

    @Test
    fun `BwikiApiClient generates core-term fallback queries for multi-word and suffixed Chinese queries`() {
        val q1 = BwikiApiClient.buildSearchFallbackQueries("星扩散 反应公式")
        assertTrue(q1.contains("星扩散 反应公式"))
        assertTrue(q1.contains("星扩散"))

        val q2 = BwikiApiClient.buildSearchFallbackQueries("星扩散反应")
        assertEquals(listOf("星扩散反应", "星扩散"), q2)

        // Must NOT degrade compound terms into overly broad generic stems like "等级"
        val q3 = BwikiApiClient.buildSearchFallbackQueries("等级系数")
        assertEquals(listOf("等级系数"), q3)
    }

    @Test
    fun `BwikiApiClient slices by section heading and prevents long intro from crowding out target section`() {
        val doc = """
            ==导语==
            ${"这里是很长的通用介绍段落，偶尔提到元素精通加成与星辉风旋。".repeat(120)}
            ===反应强度===
            | 月曜/星烁反应 | 1 + (6 × 元素精通) / (元素精通 + 2000) + 反应伤害加成
            ==星烁反应==
            ===星扩散===
            星扩散系数 0.75，星辉风旋一级 2、二级 3，触发 3 次升二级。
        """.trimIndent()

        val toc = BwikiApiClient.extractSectionIndex(doc)
        assertTrue(toc.any { it.heading == "反应强度" })
        assertTrue(toc.any { it.heading == "星扩散" })

        val (secText, _) = BwikiApiClient.extractBySectionHeading(doc, "反应强度", maxChars = 2000)
        assertTrue(secText.contains("6 × 元素精通"))

        val (kwText, _) = BwikiApiClient.extractRelevantSections(doc, "星扩散 星辉风旋", maxChars = 2000)
        assertTrue(kwText.contains("0.75"))
        assertTrue(kwText.contains("触发 3 次升二级"))
    }
}
