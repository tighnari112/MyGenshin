package com.mygenshin.core.network

import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiLinkDefinition
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapMetadataParserTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = SnapMetadataApiClient()

    @Test
    fun `parses Snap Metadata avatar detail with talents, constellations, promotes, and hyperlinks`() {
        val avatarJson = """
            {
              "Id": 10000149,
              "PromoteId": 149,
              "Name": "安娜丝塔夏",
              "Description": "全至冬的女皇。",
              "BeginTime": "2026-12-15T00:00:00+08:00",
              "Quality": 5,
              "Weapon": 12,
              "Icon": "UI_AvatarIcon_Anastasya",
              "BaseValue": {"HpBase": 991.45, "AttackBase": 27.74, "DefenseBase": 60.60},
              "GrowCurves": [
                {"Type": 1, "Value": 21},
                {"Type": 4, "Value": 31},
                {"Type": 7, "Value": 21}
              ],
              "FetterInfo": {
                "Title": "霜冕昭苏",
                "Detail": "全至冬的女皇。",
                "Association": 15,
                "Native": "苍星王廷",
                "BirthMonth": 12,
                "BirthDay": 22,
                "VisionBefore": "冰",
                "ConstellationBefore": "复临主尊座",
                "CvChinese": "刘校妤",
                "CvJapanese": "户松遥"
              },
              "CultivationItems": [104164, 113093],
              "SkillDepot": {
                "Skills": [
                  {
                    "Id": 14931,
                    "Name": "长冬破晓",
                    "Description": "进行至多五段的连续弓箭射击。",
                    "Icon": "Skill_A_02",
                    "Proud": {
                      "Descriptions": ["一段伤害|{param1:F1P}"],
                      "Parameters": [{"Id": 1493101, "Level": 1, "Parameters": [0.396]}]
                    }
                  }
                ],
                "EnergySkill": {
                  "Id": 14939,
                  "Name": "致新世界",
                  "Description": "释放极寒裁决并触发{LINK#N11490002}<color=#FFD780FF>封存</color>{/LINK}。",
                  "Icon": "Skill_E_Anastasya_01",
                  "Proud": {
                    "Descriptions": ["技能伤害|{param1:F1P}"],
                    "Parameters": [{"Id": 1493901, "Level": 1, "Parameters": [2.4]}]
                  }
                },
                "Inherents": [
                  {
                    "Id": 1492101,
                    "Name": "煌夜的明威",
                    "Description": "暴击伤害提升12%。",
                    "Icon": "UI_Talent_S_Anastasya_05"
                  }
                ],
                "Talents": [
                  {
                    "Id": 1491,
                    "Name": "致往年，致未曾止熄的心",
                    "Description": "强化{LINK#P1492101}煌夜的明威{/LINK}。",
                    "Icon": "UI_Talent_S_Anastasya_01"
                  }
                ]
              }
            }
        """.trimIndent()

        val promotesJson = """
            [
              {"Id": 149, "Level": 0, "AddProperties": [{"Type": 1, "Value": 0}, {"Type": 4, "Value": 0}, {"Type": 7, "Value": 0}, {"Type": 22, "Value": 0}]},
              {"Id": 149, "Level": 6, "AddProperties": [{"Type": 1, "Value": 2918.0}, {"Type": 4, "Value": 81.6}, {"Type": 7, "Value": 178.4}, {"Type": 22, "Value": 0.384}]}
            ]
        """.trimIndent()

        val promotes = client.parsePromoteTable(json.parseToJsonElement(promotesJson).jsonArray, isWeapon = false)
        val hyperLinks = mapOf(
            11490002 to WikiLinkDefinition("N11490002", "封存", "暂时离场并将荣勋均分给队友。"),
        )

        val detail = client.parseAvatarDetail(
            requestedId = "10000149",
            obj = json.parseToJsonElement(avatarJson).jsonObject,
            avatarPromotesById = promotes,
            hyperLinksById = hyperLinks,
        )

        assertEquals("10000149", detail.summary.id)
        assertEquals("安娜丝塔夏", detail.summary.name)
        assertEquals(ElementType.CRYO, detail.summary.element)
        assertEquals(WeaponType.BOW, detail.summary.weaponType)
        assertEquals(Rarity.FIVE, detail.summary.rarity)
        assertEquals("至冬", detail.summary.regionDisplayName)
        assertEquals("FIGHT_PROP_CRITICAL_HURT", detail.summary.specialProp)
        assertEquals("刘校妤", detail.cvChinese)
        assertEquals("户松遥", detail.cvJapanese)
        assertEquals(3, detail.baseProps.size)
        assertEquals("GROW_CURVE_HP_S5", detail.baseProps[0].curveType)
        assertEquals(2, detail.promotes.size)
        assertEquals(3, detail.talents.size)
        assertEquals(1, detail.talents[0].levels.size)
        assertEquals(1, detail.constellations.size)
        assertTrue(detail.linkDefinitions.containsKey("N11490002"))
        assertTrue(detail.linkDefinitions.containsKey("P1492101"))
    }

    @Test
    fun `parses Snap Metadata weapon detail and artifact set detail`() {
        val weaponJson = """
            {
              "Id": 15517,
              "PromoteId": 15517,
              "WeaponType": 12,
              "RankLevel": 5,
              "Name": "银昼",
              "Description": "如冬日黎明般澄净的长弓。",
              "Icon": "UI_EquipIcon_Bow_Ullr",
              "GrowCurves": [
                {"InitValue": 47.537, "Type": 4, "Value": 1302},
                {"InitValue": 0.096, "Type": 22, "Value": 2301}
              ],
              "Affix": {
                "Name": "致白星的序礼",
                "Descriptions": [
                  {"Level": 0, "Description": "攻击力提升<color=#99FFFFFF>40%</color>。"},
                  {"Level": 1, "Description": "攻击力提升<color=#99FFFFFF>52%</color>。"}
                ]
              }
            }
        """.trimIndent()
        val weaponPromotesJson = """
            [{"Id": 15517, "Level": 6, "AddProperties": [{"Type": 4, "Value": 155.6}]}]
        """.trimIndent()
        val wPromotes = client.parsePromoteTable(json.parseToJsonElement(weaponPromotesJson).jsonArray, isWeapon = true)
        val wDetail = client.parseWeaponDetail(json.parseToJsonElement(weaponJson).jsonObject, wPromotes)

        assertEquals(15517, wDetail.summary.id)
        assertEquals("银昼", wDetail.summary.name)
        assertEquals("FIGHT_PROP_CRITICAL_HURT", wDetail.summary.specialProp)
        assertEquals("致白星的序礼", wDetail.affixName)
        assertEquals(2, wDetail.refinements.size)
        assertEquals("攻击力提升40%。", wDetail.refinements[0].description)
        assertEquals("GROW_CURVE_ATTACK_302", wDetail.baseProps[0].curveType)

        val setJson = """
            {
              "SetId": 15050,
              "Name": "遥天奉翠华引",
              "Icon": "UI_RelicIcon_15050_4",
              "Descriptions": ["元素充能效率提高20%。", "元素战技与爆发伤害提升25%。"]
            }
        """.trimIndent()
        val relJson = """
            [
              {"SetId": 15050, "EquipType": 1, "Name": "翠羽生花", "Description": "花朵。", "Icon": "UI_RelicIcon_15050_4"},
              {"SetId": 15050, "EquipType": 3, "Name": "玉漏眠迟", "Description": "日晷。", "Icon": "UI_RelicIcon_15050_5"}
            ]
        """.trimIndent()
        val aDetail = client.parseArtifactDetail(
            json.parseToJsonElement(setJson).jsonObject,
            json.parseToJsonElement(relJson).jsonArray.map { it.jsonObject },
        )
        assertEquals("遥天奉翠华引", aDetail.summary.name)
        assertEquals(2, aDetail.pieces.size)
        assertEquals("生之花", aDetail.pieces[0].slotName)
        assertEquals("时之沙", aDetail.pieces[1].slotName)
    }
}
