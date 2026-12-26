package com.mygenshin.core.genui.showcase

import com.mygenshin.core.genui.validation.GenUiWikiIndex
import com.mygenshin.core.model.ElementType
import com.mygenshin.core.model.GenUiArtifactSpec
import com.mygenshin.core.model.GenUiComponentNode
import com.mygenshin.core.model.GenUiExtensionMeta
import com.mygenshin.core.model.GenUiProvenanceRecord
import com.mygenshin.core.model.GenUiProvenanceSource
import com.mygenshin.core.model.GenUiReactiveLogic
import com.mygenshin.core.model.GenUiSurfaceRecord
import com.mygenshin.core.model.GenUiTier
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.WeaponType
import com.mygenshin.core.model.WikiCharacter
import com.mygenshin.core.model.WikiWeapon
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Catalog showcase entry for Phase G5A: real interactive L1–L4 scenarios rendered directly
 * inside 「我的 → 设计系统 Catalog」.
 */
data class GenUiShowcasePreset(
    val id: String,
    val label: String,
    val tierLabel: String,
    val surface: GenUiSurfaceRecord,
)

/**
 * Six real interactive Generative UI showcase presets covering:
 * 1. Team comparison (L1): Card + Tabs + GsTeamRoster + MetricGrid + write.save_team
 * 2. Material plan intake (L1): Card + GsCharacterBadge + ProgressBar + GsMaterialList + write.add_character_plan
 * 3. Character & artifact checkup (L1 + L3): GsCharacterCard + GsArtifactStrip + native Canvas bars/tooltips
 * 4. Dynamic damage calculator (L1 + L2 + L3): 100% generic primitives + QuickJS compute + reset handler
 * 5. Substat ROI simulator (L1 + L2 + L3): generic controls + QuickJS compute + Canvas forEach ROI chart
 * 6. Isolated artifact sandbox (L4): ArtifactCard + self-contained offline HTML/CSS/JS document
 */
object GenUiShowcasePresets {

    // Presets use illustrative builds, never a measured account snapshot.
    private val SAMPLE_PROVENANCE = GenUiProvenanceRecord()

    private val SANDBOX_PROVENANCE = GenUiProvenanceRecord(
        sources = setOf(
            GenUiProvenanceSource.MODEL_ASSUMED,
            GenUiProvenanceSource.DETERMINISTIC_COMPUTED,
        ),
    )

    private val presets: List<GenUiShowcasePreset> by lazy {
        listOf(
            teamComparePreset(),
            materialPlanPreset(),
            artifactCheckupPreset(),
            dynamicDamageCalculatorPreset(),
            substatRoiSimulatorPreset(),
            artifactSandboxPreset(),
        )
    }

    fun all(): List<GenUiShowcasePreset> = presets

    private val wikiIndex: GenUiWikiIndex by lazy {
        GenUiWikiIndex(
            characters = listOf(
                character(
                    id = "10000052",
                    name = "雷电将军",
                    element = ElementType.ELECTRO,
                    weaponType = WeaponType.POLEARM,
                    rarity = Rarity.FIVE,
                    region = "INAZUMA",
                    regionDisplayName = "稻妻",
                    specialProp = "ER",
                    specialPropName = "元素充能效率",
                    icon = "UI_AvatarIcon_Shougun",
                    route = "Raiden Shogun",
                ),
                character(
                    id = "10000025",
                    name = "行秋",
                    element = ElementType.HYDRO,
                    weaponType = WeaponType.SWORD,
                    rarity = Rarity.FOUR,
                    region = "LIYUE",
                    regionDisplayName = "璃月",
                    specialProp = "ATK",
                    specialPropName = "攻击力",
                    icon = "UI_AvatarIcon_Xingqiu",
                    route = "Xingqiu",
                ),
                character(
                    id = "10000023",
                    name = "香菱",
                    element = ElementType.PYRO,
                    weaponType = WeaponType.POLEARM,
                    rarity = Rarity.FOUR,
                    region = "LIYUE",
                    regionDisplayName = "璃月",
                    specialProp = "EM",
                    specialPropName = "元素精通",
                    icon = "UI_AvatarIcon_Xiangling",
                    route = "Xiangling",
                ),
                character(
                    id = "10000032",
                    name = "班尼特",
                    element = ElementType.PYRO,
                    weaponType = WeaponType.SWORD,
                    rarity = Rarity.FOUR,
                    region = "MONDSTADT",
                    regionDisplayName = "蒙德",
                    specialProp = "ER",
                    specialPropName = "元素充能效率",
                    icon = "UI_AvatarIcon_Bennett",
                    route = "Bennett",
                ),
                character(
                    id = "10000089",
                    name = "芙宁娜",
                    element = ElementType.HYDRO,
                    weaponType = WeaponType.SWORD,
                    rarity = Rarity.FIVE,
                    region = "FONTAINE",
                    regionDisplayName = "枫丹",
                    specialProp = "HP",
                    specialPropName = "生命值",
                    icon = "UI_AvatarIcon_Furina",
                    route = "Furina",
                ),
                character(
                    id = "10000047",
                    name = "枫原万叶",
                    element = ElementType.ANEMO,
                    weaponType = WeaponType.SWORD,
                    rarity = Rarity.FIVE,
                    region = "INAZUMA",
                    regionDisplayName = "稻妻",
                    specialProp = "EM",
                    specialPropName = "元素精通",
                    icon = "UI_AvatarIcon_Kazuha",
                    route = "Kaedehara Kazuha",
                ),
                character(
                    id = "10000056",
                    name = "九条裟罗",
                    element = ElementType.ELECTRO,
                    weaponType = WeaponType.BOW,
                    rarity = Rarity.FOUR,
                    region = "INAZUMA",
                    regionDisplayName = "稻妻",
                    specialProp = "ATK",
                    specialPropName = "攻击力",
                    icon = "UI_AvatarIcon_Sara",
                    route = "Kujou Sara",
                ),
            ),
            weapons = listOf(
                weapon(
                    id = 13509,
                    name = "薙草之稻光",
                    weaponType = WeaponType.POLEARM,
                    rarity = Rarity.FIVE,
                    specialProp = "ER",
                    specialPropName = "元素充能效率",
                    icon = "UI_EquipIcon_Pole_Narukami",
                    route = "Engulfing Lightning",
                ),
                weapon(
                    id = 13414,
                    name = "祭礼剑",
                    weaponType = WeaponType.SWORD,
                    rarity = Rarity.FOUR,
                    specialProp = "ER",
                    specialPropName = "元素充能效率",
                    icon = "UI_EquipIcon_Sword_Fossil",
                    route = "Sacrificial Sword",
                ),
                weapon(
                    id = 13407,
                    name = "西风长枪",
                    weaponType = WeaponType.POLEARM,
                    rarity = Rarity.FOUR,
                    specialProp = "ER",
                    specialPropName = "元素充能效率",
                    icon = "UI_EquipIcon_Pole_Zephyrus",
                    route = "Favonius Lance",
                ),
                weapon(
                    id = 11503,
                    name = "天空之刃",
                    weaponType = WeaponType.SWORD,
                    rarity = Rarity.FIVE,
                    specialProp = "ER",
                    specialPropName = "元素充能效率",
                    icon = "UI_EquipIcon_Sword_Dvalin",
                    route = "Skyward Blade",
                ),
                weapon(
                    id = 11512,
                    name = "苍古自由之誓",
                    weaponType = WeaponType.SWORD,
                    rarity = Rarity.FIVE,
                    specialProp = "EM",
                    specialPropName = "元素精通",
                    icon = "UI_EquipIcon_Sword_Widsith",
                    route = "Freedom-Sworn",
                ),
                weapon(
                    id = 11514,
                    name = "静水流涌之辉",
                    weaponType = WeaponType.SWORD,
                    rarity = Rarity.FIVE,
                    specialProp = "HP",
                    specialPropName = "生命值",
                    icon = "UI_EquipIcon_Sword_Vorpal",
                    route = "Splendor of Tranquil Waters",
                ),
            ),
        )
    }

    fun sampleWikiIndex(): GenUiWikiIndex = wikiIndex

    private fun character(
        id: String,
        name: String,
        element: ElementType,
        weaponType: WeaponType,
        rarity: Rarity,
        region: String,
        regionDisplayName: String,
        specialProp: String,
        specialPropName: String,
        icon: String,
        route: String,
    ) = WikiCharacter(
        id = id,
        name = name,
        element = element,
        weaponType = weaponType,
        rarity = rarity,
        region = region,
        regionDisplayName = regionDisplayName,
        specialProp = specialProp,
        specialPropName = specialPropName,
        icon = icon,
        route = route,
    )

    private fun weapon(
        id: Int,
        name: String,
        weaponType: WeaponType,
        rarity: Rarity,
        specialProp: String,
        specialPropName: String,
        icon: String,
        route: String,
    ) = WikiWeapon(
        id = id,
        name = name,
        weaponType = weaponType,
        rarity = rarity,
        specialProp = specialProp,
        specialPropName = specialPropName,
        icon = icon,
        route = route,
    )

    // ---------------------------------------------------------------------
    // 1. Team compare (L1)
    // ---------------------------------------------------------------------

    private fun teamComparePreset(): GenUiShowcasePreset {
        val components = listOf(
            node(
                id = "root",
                component = "Card",
                props = buildJsonObject {
                    put("title", "配队对比")
                    put("subtitle", "雷国队 vs 雷九万班 · 切换页签即可本地对比，点击成员可跳本地图鉴")
                    children("body")
                },
            ),
            node(
                id = "body",
                component = "Column",
                props = buildJsonObject {
                    put("gap", 10)
                    children("team_tabs", "hint")
                },
            ),
            node(
                id = "team_tabs",
                component = "Tabs",
                props = buildJsonObject {
                    put("selectedPath", "/ui/teamTab")
                    put(
                        "tabs",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("label", "雷国队")
                                    put("child", "team_guo")
                                },
                            )
                            add(
                                buildJsonObject {
                                    put("label", "雷九万班")
                                    put("child", "team_jiu")
                                },
                            )
                        },
                    )
                },
            ),
            node(
                id = "team_guo",
                component = "Column",
                props = buildJsonObject {
                    put("gap", 8)
                    children("roster_guo", "metrics_guo", "save_guo")
                },
            ),
            node(
                id = "roster_guo",
                component = "GsTeamRoster",
                props = buildJsonObject {
                    put("title", "雷神国家队")
                    put("subtitle", "四星低成本 · 循环丝滑")
                    put(
                        "members",
                        buildJsonArray {
                            add(teamMember("雷电将军", "主C / 充能", "薙草之稻光"))
                            add(teamMember("行秋", "副C / 挂水减伤", "祭礼剑"))
                            add(teamMember("香菱", "后台火C", "西风长枪"))
                            add(teamMember("班尼特", "加攻 / 治疗", "天空之刃"))
                        },
                    )
                    put("rotation", "班尼特Q → 行秋EQE → 香菱QE → 雷电将军Q重击循环")
                    put("substitutes", "行秋→夜兰 · 班尼特→托马 · 香菱→迪希雅")
                    put(
                        "tags",
                        buildJsonArray {
                            add(JsonPrimitive("低金"))
                            add(JsonPrimitive("对群"))
                            add(JsonPrimitive("蒸发"))
                            add(JsonPrimitive("充能友好"))
                        },
                    )
                },
            ),
            node(
                id = "metrics_guo",
                component = "MetricGrid",
                props = buildJsonObject {
                    put("columns", 3)
                    put(
                        "items",
                        buildJsonArray {
                            add(metricValue("期望DPS", "68,500", tone = "primary"))
                            add(metricValue("循环时长", "22.0s"))
                            add(metricValue("充能需求", "雷神220%"))
                        },
                    )
                },
            ),
            node(
                id = "save_guo",
                component = "Button",
                props = buildJsonObject {
                    put("label", "收藏雷国队方案")
                    put("variant", "primary")
                    put(
                        "action",
                        buildJsonObject {
                            put(
                                "event",
                                buildJsonObject {
                                    put("name", "write.save_team")
                                    put(
                                        "context",
                                        buildJsonObject {
                                            put("title", "雷神国家队")
                                            put("subtitle", "四星低成本循环")
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            ),
            node(
                id = "team_jiu",
                component = "Column",
                props = buildJsonObject {
                    put("gap", 8)
                    children("roster_jiu", "metrics_jiu", "save_jiu")
                },
            ),
            node(
                id = "roster_jiu",
                component = "GsTeamRoster",
                props = buildJsonObject {
                    put("title", "雷九万班")
                    put("subtitle", "高上限爆发 · 二命雷神 / 万叶减抗")
                    put(
                        "members",
                        buildJsonArray {
                            add(teamMember("雷电将军", "主C / 梦想一刀", "薙草之稻光"))
                            add(teamMember("九条裟罗", "攻击拐 / 雷伤", "祭礼弓"))
                            add(teamMember("万叶", "减抗 / 聚怪增伤", "苍古自由之誓"))
                            add(teamMember("班尼特", "加攻 / 治疗", "天空之刃"))
                        },
                    )
                    put("rotation", "雷电将军E → 班尼特Q → 万叶EQ → 九条E/Q → 雷电将军Q重击")
                    put("substitutes", "九条→八重神子 · 万叶→砂糖")
                    put(
                        "tags",
                        buildJsonArray {
                            add(JsonPrimitive("高上限"))
                            add(JsonPrimitive("爆发"))
                            add(JsonPrimitive("二命雷神"))
                        },
                    )
                },
            ),
            node(
                id = "metrics_jiu",
                component = "MetricGrid",
                props = buildJsonObject {
                    put("columns", 3)
                    put(
                        "items",
                        buildJsonArray {
                            add(metricValue("期望DPS", "92,300", tone = "primary"))
                            add(metricValue("循环时长", "24.0s"))
                            add(metricValue("核心面板", "2命 / 薙草1精"))
                        },
                    )
                },
            ),
            node(
                id = "save_jiu",
                component = "Button",
                props = buildJsonObject {
                    put("label", "收藏雷九万班方案")
                    put("variant", "primary")
                    put(
                        "action",
                        buildJsonObject {
                            put(
                                "event",
                                buildJsonObject {
                                    put("name", "write.save_team")
                                    put(
                                        "context",
                                        buildJsonObject {
                                            put("title", "雷九万班")
                                            put("subtitle", "二命雷神爆发轴")
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            ),
            node(
                id = "hint",
                component = "Text",
                props = buildJsonObject {
                    put("text", "提示：点击成员头像跳转本地图鉴；点击收藏会触发 Miuix 确认弹窗后再写入。")
                    put("tone", "muted")
                },
            ),
        )

        return GenUiShowcasePreset(
            id = "team_compare",
            label = "配队对比",
            tierLabel = "L1 · 布局交互",
            surface = showcaseSurface(
                surfaceId = "showcase_team_compare",
                tier = GenUiTier.L1,
                components = components,
                dataModel = buildJsonObject {
                    put(
                        "ui",
                        buildJsonObject {
                            put("teamTab", 0)
                        },
                    )
                },
                provenance = SAMPLE_PROVENANCE,
            ),
        )
    }

    private fun teamMember(name: String, role: String, weapon: String): JsonObject =
        buildJsonObject {
            put("name", name)
            put("role", role)
            put("weapon", weapon)
        }

    // ---------------------------------------------------------------------
    // 2. Material plan intake (L1)
    // ---------------------------------------------------------------------

    private fun materialPlanPreset(): GenUiShowcasePreset {
        val components = listOf(
            node(
                id = "root",
                component = "Card",
                props = buildJsonObject {
                    put("title", "养成材料入库")
                    put("subtitle", "香菱 80→90 突破与天赋 6→10 缺口（今日可刷已标注）")
                    children("body")
                },
            ),
            node(
                id = "body",
                component = "Column",
                props = buildJsonObject {
                    put("gap", 10)
                    children(
                        "char_badge",
                        "progress_asc",
                        "progress_talent",
                        "materials",
                        "plan_btn",
                    )
                },
            ),
            node(
                id = "char_badge",
                component = "GsCharacterBadge",
                props = buildJsonObject {
                    put("characterName", "香菱")
                    put("characterId", "10000023")
                    put("level", 90)
                    put("constellation", 4)
                    put("subtitle", "火 · 后台主C")
                },
            ),
            node(
                id = "progress_asc",
                component = "ProgressBar",
                props = buildJsonObject {
                    put("label", "突破进度 80→90")
                    put("value", pathRef("/progress/ascension"))
                    put("trailing", "68%")
                },
            ),
            node(
                id = "progress_talent",
                component = "ProgressBar",
                props = buildJsonObject {
                    put("label", "天赋进度 6→10")
                    put("value", pathRef("/progress/talent"))
                    put("trailing", "45%")
                },
            ),
            node(
                id = "materials",
                component = "GsMaterialList",
                props = buildJsonObject {
                    put("title", "突破与天赋材料缺口")
                    put(
                        "items",
                        buildJsonArray {
                            add(
                                materialItem(
                                    name = "燃愿玛瑙块",
                                    count = 6,
                                    rarity = 5,
                                    category = "角色突破",
                                    todayAvailable = false,
                                ),
                            )
                            add(
                                materialItem(
                                    name = "常燃火种",
                                    count = 20,
                                    rarity = 4,
                                    category = "角色突破",
                                    todayAvailable = true,
                                ),
                            )
                            add(
                                materialItem(
                                    name = "封魔绘卷",
                                    count = 36,
                                    rarity = 3,
                                    category = "角色突破",
                                    todayAvailable = true,
                                ),
                            )
                            add(
                                materialItem(
                                    name = "「勤劳」的指引",
                                    count = 42,
                                    rarity = 3,
                                    category = "天赋培养",
                                    todayAvailable = false,
                                ),
                            )
                            add(
                                materialItem(
                                    name = "东风之爪",
                                    count = 6,
                                    rarity = 5,
                                    category = "天赋培养",
                                    todayAvailable = false,
                                ),
                            )
                        },
                    )
                },
            ),
            node(
                id = "plan_btn",
                component = "Button",
                props = buildJsonObject {
                    put("label", "加入香菱养成计划")
                    put("variant", "primary")
                    put(
                        "action",
                        buildJsonObject {
                            put(
                                "event",
                                buildJsonObject {
                                    put("name", "write.add_character_plan")
                                    put(
                                        "context",
                                        buildJsonObject {
                                            put("characterName", "香菱")
                                            put("characterId", "10000023")
                                            put("from_level", 80)
                                            put("to_level", 90)
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            ),
        )

        return GenUiShowcasePreset(
            id = "material_plan",
            label = "养成材料入库",
            tierLabel = "L1 · 领域组件",
            surface = showcaseSurface(
                surfaceId = "showcase_material_plan",
                tier = GenUiTier.L1,
                components = components,
                dataModel = buildJsonObject {
                    put(
                        "progress",
                        buildJsonObject {
                            put("ascension", 0.68)
                            put("talent", 0.45)
                        },
                    )
                },
                provenance = SAMPLE_PROVENANCE,
            ),
        )
    }

    private fun materialItem(
        name: String,
        count: Int,
        rarity: Int,
        category: String,
        todayAvailable: Boolean,
    ): JsonObject = buildJsonObject {
        put("name", name)
        put("count", count)
        put("rarity", rarity)
        put("category", category)
        put("todayAvailable", todayAvailable)
    }

    // ---------------------------------------------------------------------
    // 3. Character & artifact checkup (L1 + L3)
    // ---------------------------------------------------------------------

    private fun artifactCheckupPreset(): GenUiShowcasePreset {
        val artifactItems = buildJsonArray {
            add(
                artifactItem(
                    slot = "生之花",
                    mainStat = "生命值 4780",
                    cv = 35.8,
                    subStats = listOf("暴击率+7.0%", "暴击伤害+14.0%", "攻击力+5.3%", "元素充能效率+11.0%"),
                    tooltip = "生之花 · 绝缘之旗印 · 双暴分 35.8（主词条：生命值 4780）",
                ),
            )
            add(
                artifactItem(
                    slot = "死之羽",
                    mainStat = "攻击力 311",
                    cv = 38.6,
                    subStats = listOf("暴击率+10.5%", "暴击伤害+7.8%", "攻击力+9.9%", "防御力+5.8%"),
                    tooltip = "死之羽 · 绝缘之旗印 · 双暴分 38.6（主词条：攻击力 311）",
                ),
            )
            add(
                artifactItem(
                    slot = "时之沙",
                    mainStat = "元素充能效率 51.8%",
                    cv = 42.1,
                    subStats = listOf("暴击率+10.9%", "暴击伤害+14.8%", "攻击力+5.3%", "生命值+4.7%"),
                    tooltip = "时之沙 · 绝缘之旗印 · 双暴分 42.1（主词条：元素充能效率 51.8%）",
                ),
            )
            add(
                artifactItem(
                    slot = "空之杯",
                    mainStat = "雷元素伤害加成 46.6%",
                    cv = 33.4,
                    subStats = listOf("暴击率+7.4%", "暴击伤害+12.4%", "元素充能效率+5.8%", "攻击力+5.3%"),
                    tooltip = "空之杯 · 绝缘之旗印 · 双暴分 33.4（主词条：雷元素伤害加成 46.6%）",
                ),
            )
            add(
                artifactItem(
                    slot = "理之冠",
                    mainStat = "暴击伤害 62.2%",
                    cv = 40.2,
                    subStats = listOf("暴击率+6.2%", "攻击力+9.9%", "元素充能效率+11.0%", "防御力+5.8%"),
                    tooltip = "理之冠 · 绝缘之旗印 · 双暴分 40.2（主词条：暴击伤害 62.2%）",
                ),
            )
        }

        val components = listOf(
            node(
                id = "root",
                component = "Card",
                props = buildJsonObject {
                    put("title", "角色与圣遗物体检")
                    put("subtitle", "雷电将军 · 绝缘之旗印 4 件套 · 双暴分与面板核验")
                    children("body")
                },
            ),
            node(
                id = "body",
                component = "Column",
                props = buildJsonObject {
                    put("gap", 10)
                    children("char_card", "artifact_strip", "cv_chart")
                },
            ),
            node(
                id = "char_card",
                component = "GsCharacterCard",
                props = buildJsonObject {
                    put("characterName", "雷电将军")
                    put("characterId", "10000052")
                    put("level", 90)
                    put("constellation", 2)
                    put("weaponName", "薙草之稻光")
                    put("artifactSet", "绝缘之旗印 4 件套")
                    put(
                        "metrics",
                        buildJsonArray {
                            add(metricValue("暴击率", "72.4%"))
                            add(metricValue("暴击伤害", "148.6%"))
                            add(metricValue("元素充能", "268.5%"))
                        },
                    )
                },
            ),
            node(
                id = "artifact_strip",
                component = "GsArtifactStrip",
                props = buildJsonObject {
                    put("items", pathRef("/artifacts/items"))
                    put("totalCv", pathRef("/artifacts/totalCv"))
                },
            ),
            node(
                id = "cv_chart",
                component = "CanvasView",
                props = buildJsonObject {
                    put("height", 172)
                    put(
                        "viewport",
                        buildJsonObject {
                            put("width", 320)
                            put("height", 170)
                        },
                    )
                    put(
                        "layers",
                        buildJsonArray {
                            add(rectLayer(16, 16, 288, 130, "surfaceContainer", rx = 10, alpha = 0.55))
                            add(textLayer(20, 25, "5 部位双暴分对比（满分 50）", 10, "onSurfaceVariantSummary"))
                            // Grid + baseline
                            add(lineLayer(24, 50, 296, 50, "outline", 0.75, alpha = 0.3))
                            add(lineLayer(24, 80, 296, 80, "outline", 0.75, alpha = 0.3))
                            add(lineLayer(24, 110, 296, 110, "outline", 0.75, alpha = 0.3))
                            add(lineLayer(24, 140, 296, 140, "outline", 1.2, alpha = 0.7))
                            // 5 bars: roundRect with tap tooltip
                            add(
                                artifactBar(
                                    id = "cv_bar_0",
                                    x = 44,
                                    y = 61.24,
                                    fill = "element.electro",
                                    tooltipPath = "/artifacts/items/0/tooltip",
                                ),
                            )
                            add(
                                artifactBar(
                                    id = "cv_bar_1",
                                    x = 96,
                                    y = 55.08,
                                    fill = "element.electro",
                                    tooltipPath = "/artifacts/items/1/tooltip",
                                ),
                            )
                            add(
                                artifactBar(
                                    id = "cv_bar_2",
                                    x = 148,
                                    y = 47.38,
                                    fill = "primary",
                                    tooltipPath = "/artifacts/items/2/tooltip",
                                ),
                            )
                            add(
                                artifactBar(
                                    id = "cv_bar_3",
                                    x = 200,
                                    y = 66.52,
                                    fill = "element.electro",
                                    tooltipPath = "/artifacts/items/3/tooltip",
                                ),
                            )
                            add(
                                artifactBar(
                                    id = "cv_bar_4",
                                    x = 252,
                                    y = 51.56,
                                    fill = "element.electro",
                                    tooltipPath = "/artifacts/items/4/tooltip",
                                ),
                            )
                            // Trend polyline connecting bar tops
                            add(lineLayer(60, 61.24, 112, 55.08, "primary", 2, alpha = 0.85))
                            add(lineLayer(112, 55.08, 164, 47.38, "primary", 2, alpha = 0.85))
                            add(lineLayer(164, 47.38, 216, 66.52, "primary", 2, alpha = 0.85))
                            add(lineLayer(216, 66.52, 268, 51.56, "primary", 2, alpha = 0.85))
                            // Bar value labels bound to data model
                            add(boundTextLayer(60, 53.24, "/artifacts/items/0/cv", 10, "onSurface", "center"))
                            add(boundTextLayer(112, 47.08, "/artifacts/items/1/cv", 10, "onSurface", "center"))
                            add(boundTextLayer(164, 39.38, "/artifacts/items/2/cv", 10, "primary", "center"))
                            add(boundTextLayer(216, 58.52, "/artifacts/items/3/cv", 10, "onSurface", "center"))
                            add(boundTextLayer(268, 43.56, "/artifacts/items/4/cv", 10, "onSurface", "center"))
                            // Slot labels
                            add(textLayer(60, 156, "花", 11, "onSurfaceVariantSummary", "center"))
                            add(textLayer(112, 156, "羽", 11, "onSurfaceVariantSummary", "center"))
                            add(textLayer(164, 156, "沙", 11, "onSurfaceVariantSummary", "center"))
                            add(textLayer(216, 156, "杯", 11, "onSurfaceVariantSummary", "center"))
                            add(textLayer(268, 156, "冠", 11, "onSurfaceVariantSummary", "center"))
                        },
                    )
                },
            ),
        )

        return GenUiShowcasePreset(
            id = "artifact_checkup",
            label = "角色与圣遗物体检",
            tierLabel = "L1 + L3 · 原生 Canvas",
            surface = showcaseSurface(
                surfaceId = "showcase_artifact_checkup",
                tier = GenUiTier.L3,
                components = components,
                dataModel = buildJsonObject {
                    put(
                        "artifacts",
                        buildJsonObject {
                            put("totalCv", 190.1)
                            put("items", artifactItems)
                        },
                    )
                },
                provenance = SAMPLE_PROVENANCE,
            ),
        )
    }

    private fun artifactItem(
        slot: String,
        mainStat: String,
        cv: Double,
        subStats: List<String>,
        tooltip: String,
    ): JsonObject = buildJsonObject {
        put("slot", slot)
        put("setName", "绝缘之旗印")
        put("mainStat", mainStat)
        put("level", 20)
        put("cv", cv)
        put(
            "subStats",
            buildJsonArray { subStats.forEach { add(JsonPrimitive(it)) } },
        )
        put("tooltip", tooltip)
    }

    private fun artifactBar(
        id: String,
        x: Number,
        y: Number,
        fill: String,
        tooltipPath: String,
    ): JsonObject = buildJsonObject {
        put("type", "roundRect")
        put("x", x)
        put("y", y)
        put("width", 32)
        put("height", 140 - y.toDouble())
        put("rx", 7)
        put("fill", fill)
        put("hitId", id)
        put("tooltip", pathRef(tooltipPath))
        put("hitSlopDp", 10)
    }

    // ---------------------------------------------------------------------
    // 4. Dynamic damage calculator (L1 + L2 + L3, 100% generic primitives)
    // ---------------------------------------------------------------------

    private fun dynamicDamageCalculatorPreset(): GenUiShowcasePreset {
        val components = listOf(
            node(
                id = "root",
                component = "Card",
                props = buildJsonObject {
                    put("title", "动态伤害计算器")
                    put("subtitle", "L1 通用控件 + L2 QuickJS 实时计算 + L3 Canvas（零专用计算器组件）")
                    children("body")
                },
            ),
            node(
                id = "body",
                component = "Column",
                props = buildJsonObject {
                    put("gap", 10)
                    children("inputs", "buffs", "metrics", "multiplier_chart", "reset_btn")
                },
            ),
            node(
                id = "inputs",
                component = "Column",
                props = buildJsonObject {
                    put("gap", 6)
                    children(
                        "slider_atk",
                        "slider_cr",
                        "slider_cd",
                        "slider_dmg",
                        "slider_mult",
                        "reaction_picker",
                    )
                },
            ),
            node(
                id = "slider_atk",
                component = "Slider",
                props = buildJsonObject {
                    put("label", "攻击力")
                    put("valuePath", "/inputs/atk")
                    put("min", 1200)
                    put("max", 3200)
                    put("step", 10)
                },
            ),
            node(
                id = "slider_cr",
                component = "Slider",
                props = buildJsonObject {
                    put("label", "暴击率")
                    put("valuePath", "/inputs/critRate")
                    put("min", 5)
                    put("max", 100)
                    put("step", 1)
                    put("unit", "%")
                },
            ),
            node(
                id = "slider_cd",
                component = "Slider",
                props = buildJsonObject {
                    put("label", "暴击伤害")
                    put("valuePath", "/inputs/critDmg")
                    put("min", 50)
                    put("max", 300)
                    put("step", 5)
                    put("unit", "%")
                },
            ),
            node(
                id = "slider_dmg",
                component = "Slider",
                props = buildJsonObject {
                    put("label", "增伤加成")
                    put("valuePath", "/inputs/dmgBonus")
                    put("min", 0)
                    put("max", 200)
                    put("step", 5)
                    put("unit", "%")
                },
            ),
            node(
                id = "slider_mult",
                component = "Slider",
                props = buildJsonObject {
                    put("label", "技能倍率")
                    put("valuePath", "/inputs/multPct")
                    put("min", 100)
                    put("max", 1200)
                    put("step", 10)
                    put("unit", "%")
                },
            ),
            node(
                id = "reaction_picker",
                component = "ChoicePicker",
                props = buildJsonObject {
                    put("label", "元素反应")
                    put("valuePath", "/inputs/reaction")
                    put(
                        "options",
                        buildJsonArray {
                            add(option("none", "无反应"))
                            add(option("vape", "蒸发 ×1.5"))
                            add(option("melt", "融化 ×2.0"))
                        },
                    )
                },
            ),
            node(
                id = "buffs",
                component = "Column",
                props = buildJsonObject {
                    put("gap", 6)
                    children("switch_bennett", "switch_kazuha")
                },
            ),
            node(
                id = "switch_bennett",
                component = "Switch",
                props = buildJsonObject {
                    put("label", "班尼特 Q 加攻")
                    put("summary", "等效 +1200 基础攻击力")
                    put("valuePath", "/inputs/bennettQ")
                },
            ),
            node(
                id = "switch_kazuha",
                component = "Switch",
                props = buildJsonObject {
                    put("label", "万叶 减抗增伤")
                    put("summary", "等效 +40% 增伤乘区")
                    put("valuePath", "/inputs/kazuhaBuff")
                },
            ),
            node(
                id = "metrics",
                component = "MetricGrid",
                props = buildJsonObject {
                    put("columns", 3)
                    put(
                        "items",
                        buildJsonArray {
                            add(metricBinding("非暴击伤害", "/computed/nonCritText"))
                            add(metricBinding("暴击伤害", "/computed/critText", tone = "primary"))
                            add(metricBinding("期望伤害", "/computed/expectedText", tone = "primary"))
                        },
                    )
                },
            ),
            node(
                id = "multiplier_chart",
                component = "CanvasView",
                props = buildJsonObject {
                    put("height", 162)
                    put(
                        "viewport",
                        buildJsonObject {
                            put("width", 320)
                            put("height", 160)
                        },
                    )
                    put(
                        "layers",
                        buildJsonArray {
                            add(textLayer(12, 14, "乘区对比（相对暴击伤害）", 10, "onSurfaceVariantSummary"))
                            add(textLayer(12, 33, "基础", 11, "onSurface"))
                            add(rectLayer(62, 26, 230, 14, "surfaceContainerHigh", rx = 7))
                            add(scaleBarGroup("/computed/barAtk", 62, 26, "element.electro"))
                            add(textLayer(12, 73, "增伤", 11, "onSurface"))
                            add(rectLayer(62, 66, 230, 14, "surfaceContainerHigh", rx = 7))
                            add(scaleBarGroup("/computed/barDmg", 62, 66, "element.pyro"))
                            add(textLayer(12, 113, "双暴", 11, "onSurface"))
                            add(rectLayer(62, 106, 230, 14, "surfaceContainerHigh", rx = 7))
                            add(scaleBarGroup("/computed/barCrit", 62, 106, "primary"))
                        },
                    )
                },
            ),
            node(
                id = "reset_btn",
                component = "Button",
                props = buildJsonObject {
                    put("label", "恢复默认参数")
                    put("variant", "primary")
                    put(
                        "action",
                        buildJsonObject {
                            put(
                                "functionCall",
                                buildJsonObject {
                                    put("call", "resetDefaults")
                                    put("args", buildJsonObject {})
                                },
                            )
                        },
                    )
                },
            ),
        )

        val extension = GenUiExtensionMeta(
            tier = GenUiTier.L3,
            logic = GenUiReactiveLogic(
                entry = "compute",
                script = DAMAGE_COMPUTE_SCRIPT,
                handlers = mapOf("resetDefaults" to RESET_DEFAULTS_HANDLER),
                computedDependencies = mapOf("/computed" to listOf("/inputs")),
            ),
        )

        val dataModel = buildJsonObject {
            put(
                "inputs",
                buildJsonObject {
                    put("atk", 2000)
                    put("critRate", 60)
                    put("critDmg", 180)
                    put("dmgBonus", 46.6)
                    put("multPct", 480)
                    put("reaction", "none")
                    put("bennettQ", false)
                    put("kazuhaBuff", false)
                },
            )
            put(
                "computed",
                buildJsonObject {
                    put("nonCritText", "14,074")
                    put("critText", "39,406")
                    put("expectedText", "29,273")
                    put("barAtk", 0.2436)
                    put("barDmg", 0.3571)
                    put("barCrit", 1.0)
                },
            )
        }

        return GenUiShowcasePreset(
            id = "dynamic_damage_calculator",
            label = "动态伤害计算器",
            tierLabel = "L1 + L2 + L3 · 动态计算",
            surface = showcaseSurface(
                surfaceId = "showcase_dynamic_damage_calc",
                tier = GenUiTier.L3,
                components = components,
                dataModel = dataModel,
                extensionMeta = extension,
                provenance = SANDBOX_PROVENANCE,
            ),
        )
    }

    // ---------------------------------------------------------------------
    // 5. Substat ROI simulator (L1 + L2 + L3)
    // ---------------------------------------------------------------------

    private fun substatRoiSimulatorPreset(): GenUiShowcasePreset {
        val components = listOf(
            node(
                id = "root",
                component = "Card",
                props = buildJsonObject {
                    put("title", "词条收益模拟器")
                    put("subtitle", "L1 控件 + L2 QuickJS 边际收益 + L3 Canvas ROI（双指缩放 / 点击圆点看 tooltip）")
                    children("body")
                },
            ),
            node(
                id = "body",
                component = "Column",
                props = buildJsonObject {
                    put("gap", 10)
                    children("extra_stepper", "base_cr", "base_cd", "metrics", "roi_chart", "legend")
                },
            ),
            node(
                id = "extra_stepper",
                component = "Stepper",
                props = buildJsonObject {
                    put("label", "追加有效词条数")
                    put("valuePath", "/inputs/extraRolls")
                    put("min", 0)
                    put("max", 20)
                    put("step", 1)
                    put("unit", "条")
                },
            ),
            node(
                id = "base_cr",
                component = "Slider",
                props = buildJsonObject {
                    put("label", "基础暴击率")
                    put("valuePath", "/inputs/baseCr")
                    put("min", 5)
                    put("max", 100)
                    put("step", 1)
                    put("unit", "%")
                },
            ),
            node(
                id = "base_cd",
                component = "Slider",
                props = buildJsonObject {
                    put("label", "基础暴击伤害")
                    put("valuePath", "/inputs/baseCd")
                    put("min", 50)
                    put("max", 300)
                    put("step", 5)
                    put("unit", "%")
                },
            ),
            node(
                id = "metrics",
                component = "MetricGrid",
                props = buildJsonObject {
                    put("columns", 3)
                    put(
                        "items",
                        buildJsonArray {
                            add(metricBinding("最优分配", "/computed/bestStat", tone = "primary"))
                            add(
                                metricBinding(
                                    label = "词条总收益",
                                    valuePath = "/computed/deltaCritPct",
                                    unit = "%",
                                    tone = "primary",
                                ),
                            )
                            add(
                                metricBinding(
                                    label = "攻击%单词条",
                                    valuePath = "/computed/deltaAtkPct",
                                    unit = "%",
                                ),
                            )
                        },
                    )
                },
            ),
            node(
                id = "roi_chart",
                component = "CanvasView",
                props = buildJsonObject {
                    put("height", 200)
                    put(
                        "viewport",
                        buildJsonObject {
                            put("width", 320)
                            put("height", 200)
                        },
                    )
                    put(
                        "coordinateMapping",
                        buildJsonObject {
                            put(
                                "domainX",
                                buildJsonArray {
                                    add(JsonPrimitive(0))
                                    add(JsonPrimitive(20))
                                },
                            )
                            put(
                                "domainY",
                                buildJsonArray {
                                    add(JsonPrimitive(0))
                                    add(JsonPrimitive(12))
                                },
                            )
                            put(
                                "padding",
                                buildJsonObject {
                                    put("left", 28)
                                    put("right", 12)
                                    put("top", 16)
                                    put("bottom", 26)
                                },
                            )
                        },
                    )
                    put(
                        "panZoom",
                        buildJsonObject {
                            put("enabled", true)
                            put("minScale", 1.0)
                            put("maxScale", 3.0)
                        },
                    )
                    put(
                        "layers",
                        buildJsonArray {
                            add(rectLayer(28, 16, 280, 158, "surfaceContainer", rx = 8, alpha = 0.45))
                            add(dataLineLayer(JsonPrimitive(0), JsonPrimitive(4), JsonPrimitive(20), JsonPrimitive(4), "outline", 0.75, 0.35))
                            add(dataLineLayer(JsonPrimitive(0), JsonPrimitive(8), JsonPrimitive(20), JsonPrimitive(8), "outline", 0.75, 0.35))
                            add(dataLineLayer(JsonPrimitive(0), JsonPrimitive(12), JsonPrimitive(20), JsonPrimitive(12), "outline", 0.75, 0.35))
                            add(dataLineLayer(JsonPrimitive(0), JsonPrimitive(0), JsonPrimitive(20), JsonPrimitive(0), "outline", 1.2, 0.7))
                            add(textLayer(8, 10, "边际收益 (%)", 10, "onSurfaceVariantSummary"))
                            add(textLayer(308, 188, "追加词条序号 →", 10, "onSurfaceVariantSummary", "right"))
                            add(
                                buildJsonObject {
                                    put("type", "group")
                                    put(
                                        "forEach",
                                        buildJsonObject {
                                            put("path", "/computed/roiPoints")
                                        },
                                    )
                                    put(
                                        "layers",
                                        buildJsonArray {
                                            // Crit-rate marginal bar
                                            add(
                                                dataLineLayer(
                                                    dx1 = pathRef("xc"),
                                                    dy1 = JsonPrimitive(0),
                                                    dx2 = pathRef("xc"),
                                                    dy2 = pathRef("yc"),
                                                    stroke = "element.electro",
                                                    strokeWidth = 4,
                                                    alpha = 0.85,
                                                ),
                                            )
                                            // Crit-damage marginal bar
                                            add(
                                                dataLineLayer(
                                                    dx1 = pathRef("xd"),
                                                    dy1 = JsonPrimitive(0),
                                                    dx2 = pathRef("xd"),
                                                    dy2 = pathRef("yd"),
                                                    stroke = "element.pyro",
                                                    strokeWidth = 4,
                                                    alpha = 0.85,
                                                ),
                                            )
                                            // Optimal-choice marginal trend segment
                                            add(
                                                dataLineLayer(
                                                    dx1 = pathRef("px"),
                                                    dy1 = pathRef("py"),
                                                    dx2 = pathRef("x"),
                                                    dy2 = pathRef("chosen"),
                                                    stroke = "primary",
                                                    strokeWidth = 2,
                                                    alpha = 0.9,
                                                ),
                                            )
                                            // Tappable point with tooltip
                                            add(
                                                buildJsonObject {
                                                    put("type", "circle")
                                                    put("dx", pathRef("x"))
                                                    put("dy", pathRef("chosen"))
                                                    put("r", 3.4)
                                                    put("fill", "primary")
                                                    put("hitId", pathRef("hitId"))
                                                    put("tooltip", pathRef("tooltip"))
                                                    put("hitSlopDp", 14)
                                                },
                                            )
                                        },
                                    )
                                },
                            )
                        },
                    )
                },
            ),
            node(
                id = "legend",
                component = "Text",
                props = buildJsonObject {
                    put("text", "青柱：暴击率边际收益 · 橙柱：暴击伤害边际收益 · 主线：每词条最优选择（单条攻击%按 5.8% 对当前 100% 攻击加成估算）")
                    put("tone", "muted")
                },
            ),
        )

        val extension = GenUiExtensionMeta(
            tier = GenUiTier.L3,
            logic = GenUiReactiveLogic(
                entry = "compute",
                script = ROI_COMPUTE_SCRIPT,
                computedDependencies = mapOf("/computed" to listOf("/inputs")),
            ),
        )

        val dataModel = buildJsonObject {
            put(
                "inputs",
                buildJsonObject {
                    put("extraRolls", 5)
                    put("baseCr", 70)
                    put("baseCd", 140)
                },
            )
            put(
                "computed",
                buildJsonObject {
                    put("bestStat", "暴击3/暴伤2")
                    put("deltaCritPct", 12.33)
                    put("deltaAtkPct", 2.9)
                    put(
                        "roiPoints",
                        buildJsonArray {
                            add(roiPoint(1, 0.76, 1.24, 0, 0.0, 2.33, 2.33, 2.33, "roi_1", "第 1 词条 · 暴击率 边际 +2.33%"))
                            add(roiPoint(2, 1.76, 2.24, 1, 2.33, 2.28, 2.39, 2.39, "roi_2", "第 2 词条 · 暴击伤害 边际 +2.39%"))
                            add(roiPoint(3, 2.76, 3.24, 2, 2.39, 2.33, 2.33, 2.33, "roi_3", "第 3 词条 · 暴击率 边际 +2.33%"))
                            add(roiPoint(4, 3.76, 4.24, 3, 2.33, 2.28, 2.38, 2.38, "roi_4", "第 4 词条 · 暴击伤害 边际 +2.38%"))
                            add(roiPoint(5, 4.76, 5.24, 4, 2.38, 2.33, 2.33, 2.33, "roi_5", "第 5 词条 · 暴击率 边际 +2.33%"))
                        },
                    )
                },
            )
        }

        return GenUiShowcasePreset(
            id = "substat_roi_simulator",
            label = "词条收益模拟器",
            tierLabel = "L1 + L2 + L3 · 边际收益",
            surface = showcaseSurface(
                surfaceId = "showcase_substat_roi",
                tier = GenUiTier.L3,
                components = components,
                dataModel = dataModel,
                extensionMeta = extension,
                provenance = SANDBOX_PROVENANCE,
            ),
        )
    }

    private fun roiPoint(
        x: Int,
        xc: Double,
        xd: Double,
        px: Int,
        py: Double,
        yc: Double,
        yd: Double,
        chosen: Double,
        hitId: String,
        tooltip: String,
    ): JsonObject = buildJsonObject {
        put("x", x)
        put("xc", xc)
        put("xd", xd)
        put("px", px)
        put("py", py)
        put("yc", yc)
        put("yd", yd)
        put("chosen", chosen)
        put("hitId", hitId)
        put("tooltip", tooltip)
    }

    // ---------------------------------------------------------------------
    // 6. Isolated artifact sandbox (L4)
    // ---------------------------------------------------------------------

    private fun artifactSandboxPreset(): GenUiShowcasePreset {
        val components = listOf(
            node(
                id = "root",
                component = "Card",
                props = buildJsonObject {
                    put("title", "隔离 Artifact 沙盒")
                    put("subtitle", "L4 按需打开离线 WebView · 零网络访问 · 只读数据快照")
                    children("body")
                },
            ),
            node(
                id = "body",
                component = "Column",
                props = buildJsonObject {
                    put("gap", 8)
                    children("desc", "artifact_card")
                },
            ),
            node(
                id = "desc",
                component = "Text",
                props = buildJsonObject {
                    put("text", "点击下方「打开」会在独立隔离沙盒中加载自包含 HTML/CSS/JS 面板；主题变量与 window.__GS_DATA__ 只读快照由宿主注入。")
                    put("tone", "muted")
                },
            ),
            node(
                id = "artifact_card",
                component = "ArtifactCard",
                props = buildJsonObject {
                    put("artifactId", "demo_artifact")
                    put("title", "雷国队循环配装模拟器")
                    put("summary", "离线交互演示：拖动元素充能效率与暴伤滑块，实时估算循环评分")
                    put(
                        "tags",
                        buildJsonArray {
                            add(JsonPrimitive("离线"))
                            add(JsonPrimitive("隔离"))
                            add(JsonPrimitive("L4"))
                        },
                    )
                },
            ),
        )

        val extension = GenUiExtensionMeta(
            tier = GenUiTier.L4,
            artifact = GenUiArtifactSpec(
                artifactId = "demo_artifact",
                title = "雷国队循环配装模拟器",
                summary = "自包含离线 HTML/CSS/JS 面板，读取宿主注入的只读数据快照与 Miuix 主题变量。",
                tags = listOf("离线", "隔离", "交互演示"),
                html = ARTIFACT_DEMO_HTML,
            ),
        )

        val dataModel = buildJsonObject {
            put(
                "artifactDemo",
                buildJsonObject {
                    put("title", "雷国队循环配装模拟器")
                    put("subtitle", "绝缘之旗印 4 件套 · 22 秒标准轴")
                    put("rotation", "班尼特Q → 行秋EQE → 香菱QE → 雷电将军Q重击循环")
                    put("baseDps", 68500)
                    put("baseEr", 220)
                    put(
                        "members",
                        buildJsonArray {
                            add(artifactMember("雷电将军", "主C / 充能", 90))
                            add(artifactMember("行秋", "副C / 挂水减伤", 80))
                            add(artifactMember("香菱", "后台火C", 80))
                            add(artifactMember("班尼特", "加攻 / 治疗", 60))
                        },
                    )
                },
            )
        }

        return GenUiShowcasePreset(
            id = "artifact_sandbox",
            label = "隔离 Artifact 沙盒",
            tierLabel = "L4 · 隔离 Artifact",
            surface = showcaseSurface(
                surfaceId = "showcase_artifact_sandbox",
                tier = GenUiTier.L4,
                components = components,
                dataModel = dataModel,
                extensionMeta = extension,
                provenance = SAMPLE_PROVENANCE,
            ),
        )
    }

    private fun artifactMember(name: String, role: String, burstCost: Int): JsonObject =
        buildJsonObject {
            put("name", name)
            put("role", role)
            put("burstCost", burstCost)
        }

    // ---------------------------------------------------------------------
    // Shared helpers
    // ---------------------------------------------------------------------

    private fun showcaseSurface(
        surfaceId: String,
        tier: GenUiTier,
        components: List<GenUiComponentNode>,
        dataModel: JsonObject,
        extensionMeta: GenUiExtensionMeta? = null,
        provenance: GenUiProvenanceRecord,
    ): GenUiSurfaceRecord = GenUiSurfaceRecord(
        surfaceId = surfaceId,
        messageId = "catalog_showcase_message",
        sessionId = "catalog_showcase_session",
        tier = tier,
        components = components,
        initialDataModel = dataModel,
        extensionMeta = extensionMeta ?: GenUiExtensionMeta(tier = tier),
        provenance = provenance,
    )

    private fun node(id: String, component: String, props: JsonObject): GenUiComponentNode =
        GenUiComponentNode(id = id, component = component, props = props)

    private fun JsonObjectBuilder.children(vararg ids: String) {
        put(
            "children",
            buildJsonArray {
                ids.forEach { add(JsonPrimitive(it)) }
            },
        )
    }

    private fun pathRef(path: String): JsonObject = buildJsonObject { put("path", path) }

    private fun option(value: String, label: String): JsonObject = buildJsonObject {
        put("value", value)
        put("label", label)
    }

    private fun metricValue(label: String, value: String, tone: String? = null): JsonObject =
        buildJsonObject {
            put("label", label)
            put("value", value)
            if (tone != null) put("tone", tone)
        }

    private fun metricBinding(
        label: String,
        valuePath: String,
        unit: String? = null,
        tone: String? = null,
    ): JsonObject = buildJsonObject {
        put("label", label)
        put("value", pathRef(valuePath))
        if (unit != null) put("unit", unit)
        if (tone != null) put("tone", tone)
    }

    private fun textLayer(
        x: Number,
        y: Number,
        text: String,
        size: Number = 10,
        color: String = "onSurface",
        align: String? = null,
    ): JsonObject = buildJsonObject {
        put("type", "text")
        put("x", x)
        put("y", y)
        put("text", text)
        put("size", size)
        put("color", color)
        if (align != null) put("align", align)
    }

    private fun boundTextLayer(
        x: Number,
        y: Number,
        textPath: String,
        size: Number = 10,
        color: String = "onSurface",
        align: String? = null,
    ): JsonObject = buildJsonObject {
        put("type", "text")
        put("x", x)
        put("y", y)
        put("text", pathRef(textPath))
        put("size", size)
        put("color", color)
        if (align != null) put("align", align)
    }

    private fun lineLayer(
        x1: Number,
        y1: Number,
        x2: Number,
        y2: Number,
        stroke: String = "outline",
        strokeWidth: Number = 1,
        alpha: Number? = null,
    ): JsonObject = buildJsonObject {
        put("type", "line")
        put("x1", x1)
        put("y1", y1)
        put("x2", x2)
        put("y2", y2)
        put("stroke", stroke)
        put("strokeWidth", strokeWidth)
        if (alpha != null) put("alpha", alpha)
    }

    private fun dataLineLayer(
        dx1: JsonElement,
        dy1: JsonElement,
        dx2: JsonElement,
        dy2: JsonElement,
        stroke: String,
        strokeWidth: Number = 1,
        alpha: Number? = null,
    ): JsonObject = buildJsonObject {
        put("type", "line")
        put("dx1", dx1)
        put("dy1", dy1)
        put("dx2", dx2)
        put("dy2", dy2)
        put("stroke", stroke)
        put("strokeWidth", strokeWidth)
        if (alpha != null) put("alpha", alpha)
    }

    private fun rectLayer(
        x: Number,
        y: Number,
        width: Number,
        height: Number,
        fill: String,
        rx: Number = 0,
        alpha: Number? = null,
    ): JsonObject = buildJsonObject {
        put("type", "rect")
        put("x", x)
        put("y", y)
        put("width", width)
        put("height", height)
        if (rx.toInt() > 0) put("rx", rx)
        put("fill", fill)
        if (alpha != null) put("alpha", alpha)
    }

    private fun scaleBarGroup(
        scalePath: String,
        translateX: Number,
        translateY: Number,
        fill: String,
    ): JsonObject = buildJsonObject {
        put("type", "group")
        put(
            "transform",
            buildJsonObject {
                put("translateX", translateX)
                put("translateY", translateY)
                put("scaleX", pathRef(scalePath))
                put("scaleY", 1)
            },
        )
        put(
            "layers",
            buildJsonArray {
                add(rectLayer(0, 0, 230, 14, fill, rx = 7))
            },
        )
    }

    // ---------------------------------------------------------------------
    // L2 QuickJS scripts (pure ES2023, zero gs.* host calls)
    // ---------------------------------------------------------------------

    private val DAMAGE_COMPUTE_SCRIPT = """
        function compute(state) {
          var inputs = (state && state.inputs) || {};
          var atk = Number(inputs.atk) || 0;
          var critRate = Math.max(0, Math.min(100, Number(inputs.critRate) || 0)) / 100;
          var critDmg = Math.max(0, Number(inputs.critDmg) || 0) / 100;
          var dmgBonus = Math.max(0, Number(inputs.dmgBonus) || 0) / 100;
          var mult = Math.max(0, Number(inputs.multPct) || 0) / 100;
          var reaction = String(inputs.reaction || "none");
          var reactionMult = reaction === "vape" ? 1.5 : (reaction === "melt" ? 2.0 : 1.0);
          var effectiveAtk = atk + (inputs.bennettQ ? 1200 : 0);
          var effectiveBonus = dmgBonus + (inputs.kazuhaBuff ? 0.4 : 0);
          var basePart = effectiveAtk * mult;
          var nonCrit = basePart * (1 + effectiveBonus) * reactionMult;
          var crit = nonCrit * (1 + critDmg);
          var expected = nonCrit * (1 + critRate * critDmg);
          var maxVal = Math.max(nonCrit, crit, 1);
          function fmt(n) {
            return Math.round(n).toString().replace(/\B(?=(\d{3})+(?!\d))/g, ",");
          }
          function r4(n) {
            return Math.round(n * 10000) / 10000;
          }
          return {
            nonCritText: fmt(nonCrit),
            critText: fmt(crit),
            expectedText: fmt(expected),
            barAtk: r4(basePart / maxVal),
            barDmg: r4(nonCrit / maxVal),
            barCrit: r4(crit / maxVal)
          };
        }
    """.trimIndent()

    private val RESET_DEFAULTS_HANDLER = """
        function(state, payload) {
          return {
            "/inputs/atk": 2000,
            "/inputs/critRate": 60,
            "/inputs/critDmg": 180,
            "/inputs/dmgBonus": 46.6,
            "/inputs/multPct": 480,
            "/inputs/reaction": "none",
            "/inputs/bennettQ": false,
            "/inputs/kazuhaBuff": false
          };
        }
    """.trimIndent()

    private val ROI_COMPUTE_SCRIPT = """
        function compute(state) {
          var inputs = (state && state.inputs) || {};
          var extra = Math.max(0, Math.min(20, Math.round(Number(inputs.extraRolls) || 0)));
          var cr = Math.max(0, Math.min(100, Number(inputs.baseCr) || 0)) / 100;
          var cd = Math.max(0, Number(inputs.baseCd) || 0) / 100;
          function expected(crV, cdV) {
            return 1 + crV * cdV;
          }
          function r2(n) {
            return Math.round(n * 100) / 100;
          }
          var baseE = expected(cr, cd);
          var points = [];
          var crRolls = 0;
          var cdRolls = 0;
          var prevX = 0;
          var prevY = 0;
          for (var i = 1; i <= extra; i++) {
            var e = Math.max(1e-9, expected(cr, cd));
            var gainCr = cr < 1 ? (Math.min(0.033, 1 - cr) * cd) / e : 0;
            var gainCd = (cr * 0.066) / e;
            var chooseCr = gainCr >= gainCd && gainCr > 1e-9;
            var gain = chooseCr ? gainCr : gainCd;
            if (chooseCr) {
              cr = Math.min(1, cr + 0.033);
              crRolls++;
            } else {
              cd = cd + 0.066;
              cdRolls++;
            }
            var chosenPct = r2(gain * 100);
            points.push({
              x: i,
              xc: r2(i - 0.24),
              xd: r2(i + 0.24),
              px: prevX,
              py: prevY,
              yc: r2(gainCr * 100),
              yd: r2(gainCd * 100),
              chosen: chosenPct,
              hitId: "roi_" + i,
              tooltip: "第 " + i + " 词条 · " + (chooseCr ? "暴击率" : "暴击伤害") + " 边际 +" + chosenPct.toFixed(2) + "%"
            });
            prevX = i;
            prevY = chosenPct;
          }
          var finalE = expected(cr, cd);
          var deltaCritPct = baseE > 0 ? r2((finalE / baseE - 1) * 100) : 0;
          var deltaAtkPct = r2(5.8 / 200 * 100);
          var bestStat = extra === 0
            ? "无需追加"
            : (crRolls === 0 ? "全暴伤" : (cdRolls === 0 ? "全暴击" : "暴击" + crRolls + "/暴伤" + cdRolls));
          return {
            bestStat: bestStat,
            deltaCritPct: deltaCritPct,
            deltaAtkPct: deltaAtkPct,
            roiPoints: points
          };
        }
    """.trimIndent()

    private val ARTIFACT_DEMO_HTML = """
        <style>
          .gs-art-wrap { display: flex; flex-direction: column; gap: 10px; }
          .gs-art-hero { background: var(--gs-surface-container); border: 1px solid var(--gs-outline); border-radius: 14px; padding: 14px; }
          .gs-art-hero h2 { margin: 0 0 4px; color: var(--gs-primary); }
          .gs-art-muted { color: var(--gs-on-surface-muted); font-size: 12px; }
          .gs-art-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; }
          .gs-art-member { background: var(--gs-surface-container); border: 1px solid var(--gs-outline); border-radius: 10px; padding: 8px; }
          .gs-art-member b { color: var(--gs-on-surface); }
          .gs-art-member span { display: block; color: var(--gs-on-surface-muted); font-size: 11px; margin-top: 2px; }
          .gs-art-controls { background: var(--gs-surface-container); border: 1px solid var(--gs-outline); border-radius: 14px; padding: 12px; }
          .gs-art-row { display: flex; align-items: center; justify-content: space-between; margin: 10px 0; gap: 10px; }
          .gs-art-row input[type=range] { flex: 1; accent-color: var(--gs-primary); }
          .gs-art-pill { display: inline-block; padding: 2px 8px; border-radius: 999px; background: var(--gs-primary); color: var(--gs-surface); font-size: 11px; }
          .gs-art-controls button { border: 1px solid var(--gs-outline); background: var(--gs-surface); color: var(--gs-on-surface); border-radius: 999px; padding: 6px 12px; }
          .gs-art-controls button.on { background: var(--gs-primary); color: var(--gs-surface); border-color: var(--gs-primary); }
          .gs-art-score { font-size: 26px; font-weight: 700; color: var(--gs-primary); font-variant-numeric: tabular-nums; }
          .gs-art-bar { height: 8px; border-radius: 999px; background: var(--gs-outline); overflow: hidden; margin-top: 6px; }
          .gs-art-bar i { display: block; height: 100%; width: 4%; background: var(--gs-primary); }
        </style>
        <div class="gs-art-wrap">
          <div class="gs-art-hero">
            <h2 id="gsTitle">加载中…</h2>
            <div class="gs-art-muted" id="gsSubtitle"></div>
            <div style="margin-top:8px"><span class="gs-art-pill">22 秒标准轴</span></div>
            <p id="gsRotation" style="margin:8px 0 0;font-size:12px"></p>
          </div>
          <div class="gs-art-grid" id="gsMembers"></div>
          <div class="gs-art-controls">
            <div class="gs-art-row">
              <span>元素充能效率</span>
              <input id="gsEr" type="range" min="150" max="300" step="5"/>
              <b id="gsErVal"></b>
            </div>
            <div class="gs-art-row">
              <span>暴击伤害</span>
              <input id="gsCd" type="range" min="100" max="250" step="5"/>
              <b id="gsCdVal"></b>
            </div>
            <div class="gs-art-row">
              <button id="gsAxis22" class="on" type="button">22 秒轴</button>
              <button id="gsAxis25" type="button">25 秒轴（稳态）</button>
            </div>
            <div class="gs-art-row" style="align-items:flex-end">
              <div>
                <div class="gs-art-muted">实时循环评分</div>
                <div class="gs-art-score" id="gsScore">--</div>
              </div>
              <div class="gs-art-muted" id="gsDelta"></div>
            </div>
            <div class="gs-art-bar"><i id="gsBarFill"></i></div>
            <div class="gs-art-muted" style="margin-top:6px">数据来源：window.__GS_DATA__（只读快照） · 零网络请求</div>
          </div>
        </div>
        <script>
          (function () {
            var snapshot = window.__GS_DATA__ || {};
            var data = snapshot.artifactDemo || {};
            var title = data.title || "雷国队循环配装模拟器";
            var subtitle = data.subtitle || "离线交互演示";
            var rotation = data.rotation || "班尼特Q → 行秋EQE → 香菱QE → 雷电将军Q重击循环";
            var baseDps = Number(data.baseDps) || 68500;
            var baseEr = Number(data.baseEr) || 220;
            var members = data.members || [];
            document.getElementById("gsTitle").textContent = title;
            document.getElementById("gsSubtitle").textContent = subtitle;
            document.getElementById("gsRotation").textContent = rotation;
            var list = document.getElementById("gsMembers");
            while (list.firstChild) list.removeChild(list.firstChild);
            for (var i = 0; i < members.length; i++) {
              var m = members[i] || {};
              var card = document.createElement("div");
              card.className = "gs-art-member";
              var b = document.createElement("b");
              b.textContent = m.name || ("角色 " + (i + 1));
              var s = document.createElement("span");
              s.textContent = (m.role || "") + " · 爆发能量 " + (m.burstCost || 0);
              card.appendChild(b);
              card.appendChild(s);
              list.appendChild(card);
            }
            var er = document.getElementById("gsEr");
            var cd = document.getElementById("gsCd");
            var axis22 = document.getElementById("gsAxis22");
            var axis25 = document.getElementById("gsAxis25");
            var axis = 22;
            er.value = String(baseEr);
            cd.value = "160";
            function render() {
              var erVal = Number(er.value) || baseEr;
              var cdVal = Number(cd.value) || 160;
              document.getElementById("gsErVal").textContent = erVal + "%";
              document.getElementById("gsCdVal").textContent = cdVal + "%";
              var erFactor = 1 + (erVal - baseEr) / 900;
              var cdFactor = 1 + (cdVal - 160) / 500;
              var axisFactor = axis === 22 ? 1 : 0.96;
              var score = Math.round(baseDps * erFactor * cdFactor * axisFactor);
              document.getElementById("gsScore").textContent = score.toLocaleString("en-US");
              var pct = Math.max(4, Math.min(100, (score / (baseDps * 1.9)) * 100));
              document.getElementById("gsBarFill").style.width = pct.toFixed(1) + "%";
              var delta = score - baseDps;
              document.getElementById("gsDelta").textContent = (delta >= 0 ? "+" : "") + delta.toLocaleString("en-US") + " vs 基准";
            }
            er.addEventListener("input", render);
            cd.addEventListener("input", render);
            axis22.addEventListener("click", function () {
              axis = 22;
              axis22.className = "on";
              axis25.className = "";
              render();
            });
            axis25.addEventListener("click", function () {
              axis = 25;
              axis25.className = "on";
              axis22.className = "";
              render();
            });
            render();
          })();
        </script>
    """.trimIndent()
}
