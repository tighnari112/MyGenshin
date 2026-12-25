package com.mygenshin.core.network

import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiArtifact
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiWeapon
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class EnkaParserTest {

    @Test
    fun `parses Enka showcase profile, resolves wiki names, and computes artifact crit value`() {
        val sample = """
            {
              "uid": "100010001",
              "ttl": 120,
              "playerInfo": {
                "nickname": "荧妹",
                "level": 60,
                "worldLevel": 9,
                "signature": "今天也在刷绝缘本",
                "finishAchievementNum": 1234,
                "towerFloorIndex": 12,
                "towerLevelIndex": 3
              },
              "avatarInfoList": [
                {
                  "avatarId": 10000052,
                  "propMap": {"4001": {"val": "90"}},
                  "talentIdList": [521, 522],
                  "fetterInfo": {"expLevel": 10},
                  "skillLevelMap": {"10521": 8, "10522": 9, "10525": 10},
                  "fightPropMap": {
                    "2000": 18200.5,
                    "2001": 2150.2,
                    "2002": 820.0,
                    "20": 0.725,
                    "22": 1.684,
                    "23": 2.71,
                    "28": 42.0,
                    "41": 0.684
                  },
                  "equipList": [
                    {
                      "itemId": 13509,
                      "weapon": {"level": 90, "promoteLevel": 6, "affixMap": {"113509": 0}},
                      "flat": {
                        "itemType": "ITEM_WEAPON",
                        "rankLevel": 5,
                        "icon": "UI_EquipIcon_Pole_Narukami",
                        "weaponStats": [
                          {"appendPropId": "FIGHT_PROP_BASE_ATK", "statValue": 608},
                          {"appendPropId": "FIGHT_PROP_CHARGE_EFFICIENCY", "statValue": 55.1}
                        ]
                      }
                    },
                    {
                      "itemId": 94442,
                      "reliquary": {"level": 21},
                      "flat": {
                        "itemType": "ITEM_RELIQUARY",
                        "equipType": "EQUIP_BRACER",
                        "rankLevel": 5,
                        "icon": "UI_RelicIcon_15020_4",
                        "reliquaryMainstat": {"mainPropId": "FIGHT_PROP_HP", "statValue": 4780},
                        "reliquarySubstats": [
                          {"appendPropId": "FIGHT_PROP_CRITICAL", "statValue": 10.5},
                          {"appendPropId": "FIGHT_PROP_CRITICAL_HURT", "statValue": 21.0},
                          {"appendPropId": "FIGHT_PROP_ATTACK", "statValue": 19},
                          {"appendPropId": "FIGHT_PROP_DEFENSE", "statValue": 23},
                          {"appendPropId": "FIGHT_PROP_HP_PERCENT", "statValue": 5.8}
                        ]
                      }
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val wikiChars = mapOf(
            "10000052" to WikiCharacter(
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
        )
        val wikiWeapons = mapOf(
            13509 to WikiWeapon(
                id = 13509,
                name = "薙草之稻光",
                weaponType = WeaponType.POLEARM,
                rarity = Rarity.FIVE,
                specialProp = "FIGHT_PROP_CHARGE_EFFICIENCY",
                specialPropName = "元素充能效率",
                icon = "UI_EquipIcon_Pole_Narukami",
                route = "Engulfing Lightning",
            ),
        )

        val wikiArtifacts = mapOf(
            15020 to WikiArtifact(
                id = 15020,
                name = "绝缘之旗印",
                maxRarity = Rarity.FIVE,
                twoPieceBonus = "元素充能效率提高20%。",
                fourPieceBonus = "基于元素充能效率的25%，提高元素爆发造成的伤害。",
                icon = "UI_RelicIcon_15020_4",
                route = "Emblem of Severed Fate",
            ),
        )

        val client = EnkaApiClient()
        val profile = client.parseEnkaResponse("100010001", sample, wikiChars, wikiWeapons, wikiArtifacts)

        assertEquals("荧妹", profile.nickname)
        assertEquals(60, profile.level)
        assertEquals(1, profile.characters.size)

        val raiden = profile.characters[0]
        assertEquals("雷电将军", raiden.name)
        assertEquals(ElementType.ELECTRO, raiden.element)
        assertEquals(90, raiden.level)
        assertEquals(2, raiden.constellation)
        assertEquals("雷伤加成", raiden.elementalBonusName)
        assertNotNull(raiden.weapon)
        assertEquals("薙草之稻光", raiden.weapon?.name)
        assertEquals(1, raiden.weapon?.refinement)
        // Artifact CV = 10.5 * 2 + 21.0 = 42.0
        assertEquals(42.0, raiden.totalArtifactCritValue, 0.01)
        val flower = raiden.artifacts[0]
        assertEquals(20, flower.level)
        assertEquals("绝缘之旗印", flower.setName)
        // Flat HP/ATK/DEF must NEVER have a % suffix, while percentage props keep %.
        assertEquals("4780", flower.mainStat.valueText)
        assertEquals("10.5%", flower.subStats[0].valueText)
        assertEquals("21.0%", flower.subStats[1].valueText)
        assertEquals("19", flower.subStats[2].valueText)
        assertEquals("23", flower.subStats[3].valueText)
        assertEquals("5.8%", flower.subStats[4].valueText)
    }
}
