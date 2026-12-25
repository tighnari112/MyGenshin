package com.mygenshin.core.genui.catalog

import com.mygenshin.core.model.GenUiTier
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

@Serializable
data class GenUiComponentSpec(
    val name: String,
    val tier: GenUiTier,
    val category: String,
    val summary: String,
    val propsSchema: Map<String, String>,
    val supportsChildren: Boolean = false,
    val supportsTwoWayBinding: Boolean = false,
    val exampleJson: String,
)

/**
 * Authoritative catalog registry (`mygenshin://catalog/v1`) shared by:
 * - PTC dynamic catalog discovery (`gs.ui.catalog.list`, `gs.ui.catalog.describe`)
 * - `GenUiValidator` schema checks
 * - L1–L4 Compose + Miuix renderer
 */
object GenUiCatalogRegistry {

    const val CATALOG_ID = "mygenshin://catalog/v1"

    val ALLOWED_ACTION_NAMES: Set<String> = setOf(
        "nav.character",
        "nav.weapon",
        "nav.build_plan",
        "nav.gacha",
        "chat.send_prompt",
        "write.save_team",
        "write.add_character_plan",
        "write.add_weapon_plan",
        "artifact.open",
    )

    val WRITE_ACTION_NAMES: Set<String> = setOf(
        "write.save_team",
        "write.add_character_plan",
        "write.add_weapon_plan",
    )

    private val specs: Map<String, GenUiComponentSpec> = listOf(
        // ---------------- L1 Layout Primitives ----------------
        GenUiComponentSpec(
            name = "Column",
            tier = GenUiTier.L1,
            category = "layout",
            summary = "垂直布局容器，支持静态 children 数组或模板 {componentId, path}",
            propsSchema = mapOf(
                "children" to "ComponentId[] | {componentId, path}",
                "gap" to "number (dp, default 8)",
            ),
            supportsChildren = true,
            exampleJson = """{"id":"root","component":"Column","gap":10,"children":["title","body"]}""",
        ),
        GenUiComponentSpec(
            name = "Row",
            tier = GenUiTier.L1,
            category = "layout",
            summary = "水平布局容器，支持均分或换行",
            propsSchema = mapOf(
                "children" to "ComponentId[] | {componentId, path}",
                "gap" to "number (dp, default 8)",
                "wrap" to "boolean (default false)",
            ),
            supportsChildren = true,
            exampleJson = """{"id":"row1","component":"Row","gap":8,"children":["a","b"]}""",
        ),
        GenUiComponentSpec(
            name = "Grid",
            tier = GenUiTier.L1,
            category = "layout",
            summary = "固定列数网格容器（2~4列）",
            propsSchema = mapOf(
                "columns" to "number (2..4, default 2)",
                "gap" to "number (dp, default 8)",
                "children" to "ComponentId[] | {componentId, path}",
            ),
            supportsChildren = true,
            exampleJson = """{"id":"grid1","component":"Grid","columns":2,"children":["c1","c2"]}""",
        ),
        GenUiComponentSpec(
            name = "Card",
            tier = GenUiTier.L1,
            category = "layout",
            summary = "Miuix 超椭圆卡片容器（GsCard）",
            propsSchema = mapOf(
                "title" to "DynamicString (optional)",
                "subtitle" to "DynamicString (optional)",
                "children" to "ComponentId[] | {componentId, path}",
                "child" to "ComponentId (optional single child)",
            ),
            supportsChildren = true,
            exampleJson = """{"id":"root","component":"Card","title":"方案对比","children":["tabs"]}""",
        ),
        GenUiComponentSpec(
            name = "Tabs",
            tier = GenUiTier.L1,
            category = "layout",
            summary = "Miuix TabRow 本地切换容器（零 LLM 重请求）",
            propsSchema = mapOf(
                "tabs" to "[{label: DynamicString, child: ComponentId}]",
                "selectedPath" to "JSON Pointer (optional two-way index binding)",
            ),
            supportsChildren = true,
            exampleJson = """{"id":"tabs","component":"Tabs","tabs":[{"label":"方案一","child":"p1"},{"label":"方案二","child":"p2"}]}""",
        ),
        GenUiComponentSpec(
            name = "Collapsible",
            tier = GenUiTier.L1,
            category = "layout",
            summary = "可折叠面板",
            propsSchema = mapOf(
                "title" to "DynamicString",
                "expanded" to "boolean (default false)",
                "children" to "ComponentId[]",
                "child" to "ComponentId (optional)",
            ),
            supportsChildren = true,
            exampleJson = """{"id":"col1","component":"Collapsible","title":"详细说明","children":["detail"]}""",
        ),
        GenUiComponentSpec(
            name = "List",
            tier = GenUiTier.L1,
            category = "layout",
            summary = "列表容器，常与模板 ChildList {componentId, path} 配合展开数组",
            propsSchema = mapOf(
                "children" to "ComponentId[] | {componentId, path}",
                "gap" to "number (dp, default 8)",
                "dividers" to "boolean (default false)",
            ),
            supportsChildren = true,
            exampleJson = """{"id":"list1","component":"List","children":{"componentId":"row_tpl","path":"/items"}}""",
        ),
        GenUiComponentSpec(
            name = "Divider",
            tier = GenUiTier.L1,
            category = "layout",
            summary = "水平分隔线",
            propsSchema = emptyMap(),
            exampleJson = """{"id":"div1","component":"Divider"}""",
        ),
        GenUiComponentSpec(
            name = "Spacer",
            tier = GenUiTier.L1,
            category = "layout",
            summary = "垂直或水平间距占位",
            propsSchema = mapOf("size" to "number (dp, default 8)"),
            exampleJson = """{"id":"sp1","component":"Spacer","size":12}""",
        ),
        // ---------------- L1 Display Primitives ----------------
        GenUiComponentSpec(
            name = "Heading",
            tier = GenUiTier.L1,
            category = "display",
            summary = "标题文字（支持 level 1..3）",
            propsSchema = mapOf(
                "text" to "DynamicString",
                "level" to "number (1..3, default 2)",
            ),
            exampleJson = """{"id":"h1","component":"Heading","text":"配队对比","level":2}""",
        ),
        GenUiComponentSpec(
            name = "Text",
            tier = GenUiTier.L1,
            category = "display",
            summary = "正文/说明文字，支持 JSON Pointer 与 FunctionCall 绑定",
            propsSchema = mapOf(
                "text" to "DynamicString",
                "tone" to "'default'|'muted'|'primary'|'error' (optional)",
                "tabular" to "boolean (default false, 等宽数字)",
            ),
            exampleJson = """{"id":"t1","component":"Text","text":{"path":"/summary"}}""",
        ),
        GenUiComponentSpec(
            name = "MetricGrid",
            tier = GenUiTier.L1,
            category = "display",
            summary = "等宽数字 KPI 指标网格（2~4列）",
            propsSchema = mapOf(
                "columns" to "number (2..4, default 3)",
                "items" to "[{label: DynamicString, value: DynamicString, unit?: DynamicString, tone?: string}] | DataBinding",
            ),
            exampleJson = """{"id":"m1","component":"MetricGrid","columns":3,"items":[{"label":"期望伤害","value":{"path":"/computed/expected"}}]}""",
        ),
        GenUiComponentSpec(
            name = "ProgressBar",
            tier = GenUiTier.L1,
            category = "display",
            summary = "线性进度条（0..1），可选标题与右侧标签",
            propsSchema = mapOf(
                "value" to "DynamicNumber (0..1)",
                "label" to "DynamicString (optional)",
                "trailing" to "DynamicString (optional)",
            ),
            exampleJson = """{"id":"p1","component":"ProgressBar","label":"暴击率","value":0.75,"trailing":"75%"}""",
        ),
        GenUiComponentSpec(
            name = "Badge",
            tier = GenUiTier.L1,
            category = "display",
            summary = "胶囊标签徽章",
            propsSchema = mapOf(
                "label" to "DynamicString",
                "tone" to "'default'|'primary'|'error' (optional)",
                "element" to "'pyro'|'hydro'|'anemo'|'electro'|'dendro'|'cryo'|'geo' (optional)",
            ),
            exampleJson = """{"id":"b1","component":"Badge","label":"蒸发队","element":"pyro"}""",
        ),
        GenUiComponentSpec(
            name = "ChipGroup",
            tier = GenUiTier.L1,
            category = "display",
            summary = "横向流式标签组",
            propsSchema = mapOf("items" to "DynamicString[] | DataBinding"),
            exampleJson = """{"id":"cg1","component":"ChipGroup","items":["低金","对群","充能友好"]}""",
        ),
        GenUiComponentSpec(
            name = "Callout",
            tier = GenUiTier.L1,
            category = "display",
            summary = "提示/风险说明框",
            propsSchema = mapOf(
                "title" to "DynamicString (optional)",
                "text" to "DynamicString",
                "tone" to "'info'|'warning'|'error' (default 'info')",
            ),
            exampleJson = """{"id":"c1","component":"Callout","title":"充能提醒","text":"香菱建议堆到 220% 充能","tone":"warning"}""",
        ),
        GenUiComponentSpec(
            name = "DataTable",
            tier = GenUiTier.L1,
            category = "display",
            summary = "对齐数据表格（支持数据绑定行）",
            propsSchema = mapOf(
                "headers" to "string[]",
                "rows" to "DynamicString[][] | DataBinding",
            ),
            exampleJson = """{"id":"dt1","component":"DataTable","headers":["方案","预期DPS"],"rows":[["雷国","68500"]]}""",
        ),
        GenUiComponentSpec(
            name = "Image",
            tier = GenUiTier.L1,
            category = "display",
            summary = "网络图片（Coil，圆角展示）",
            propsSchema = mapOf(
                "url" to "DynamicString",
                "height" to "number (dp, default 120)",
                "caption" to "DynamicString (optional)",
            ),
            exampleJson = """{"id":"img1","component":"Image","url":{"path":"/bannerUrl"},"height":120}""",
        ),
        // ---------------- L1 Two-Way Bound Controls ----------------
        GenUiComponentSpec(
            name = "Button",
            tier = GenUiTier.L1,
            category = "input",
            summary = "Miuix 按钮，触发受控 action.event 或本地 action.functionCall",
            propsSchema = mapOf(
                "label" to "DynamicString",
                "variant" to "'primary'|'secondary' (default 'secondary')",
                "action" to "{event: {name, context}} | {functionCall: {call, args}}",
            ),
            exampleJson = """{"id":"btn1","component":"Button","label":"收藏配队","variant":"primary","action":{"event":{"name":"write.save_team","context":{"title":"雷国"}}}}""",
        ),
        GenUiComponentSpec(
            name = "Slider",
            tier = GenUiTier.L1,
            category = "input",
            summary = "Miuix 数值滑块，双向绑定 Data Model 路径",
            propsSchema = mapOf(
                "label" to "DynamicString",
                "valuePath" to "JSON Pointer (required, e.g. '/inputs/critRate')",
                "min" to "number",
                "max" to "number",
                "step" to "number (optional)",
                "unit" to "string (optional, e.g. '%')",
            ),
            supportsTwoWayBinding = true,
            exampleJson = """{"id":"sl1","component":"Slider","label":"暴击率","valuePath":"/inputs/critRate","min":5,"max":100,"step":1,"unit":"%"}""",
        ),
        GenUiComponentSpec(
            name = "Switch",
            tier = GenUiTier.L1,
            category = "input",
            summary = "Miuix 开关控件，双向绑定布尔路径",
            propsSchema = mapOf(
                "label" to "DynamicString",
                "summary" to "DynamicString (optional)",
                "valuePath" to "JSON Pointer (required)",
            ),
            supportsTwoWayBinding = true,
            exampleJson = """{"id":"sw1","component":"Switch","label":"班尼特 Q 加攻","valuePath":"/inputs/bennettBuff"}""",
        ),
        GenUiComponentSpec(
            name = "CheckBox",
            tier = GenUiTier.L1,
            category = "input",
            summary = "复选框控件，双向绑定布尔路径",
            propsSchema = mapOf(
                "label" to "DynamicString",
                "valuePath" to "JSON Pointer (required)",
            ),
            supportsTwoWayBinding = true,
            exampleJson = """{"id":"cb1","component":"CheckBox","label":"启用双火共鸣","valuePath":"/inputs/pyroResonance"}""",
        ),
        GenUiComponentSpec(
            name = "TextField",
            tier = GenUiTier.L1,
            category = "input",
            summary = "Miuix 文本/数字输入框，双向绑定路径",
            propsSchema = mapOf(
                "label" to "DynamicString",
                "valuePath" to "JSON Pointer (required)",
                "numeric" to "boolean (default false)",
            ),
            supportsTwoWayBinding = true,
            exampleJson = """{"id":"tf1","component":"TextField","label":"基础攻击力","valuePath":"/inputs/atk","numeric":true}""",
        ),
        GenUiComponentSpec(
            name = "ChoicePicker",
            tier = GenUiTier.L1,
            category = "input",
            summary = "单选胶囊选择器，双向绑定路径",
            propsSchema = mapOf(
                "label" to "DynamicString (optional)",
                "valuePath" to "JSON Pointer (required)",
                "options" to "[{value: string, label: string}]",
            ),
            supportsTwoWayBinding = true,
            exampleJson = """{"id":"cp1","component":"ChoicePicker","label":"元素反应","valuePath":"/inputs/reaction","options":[{"value":"none","label":"无"},{"value":"vape","label":"蒸发"}]}""",
        ),
        GenUiComponentSpec(
            name = "Stepper",
            tier = GenUiTier.L1,
            category = "input",
            summary = "整数步进器（+/-），适合命座/精炼/额外词条数调节",
            propsSchema = mapOf(
                "label" to "DynamicString",
                "valuePath" to "JSON Pointer (required)",
                "min" to "number (default 0)",
                "max" to "number (default 20)",
                "step" to "number (default 1)",
                "unit" to "string (optional)",
            ),
            supportsTwoWayBinding = true,
            exampleJson = """{"id":"st1","component":"Stepper","label":"追加词条数","valuePath":"/inputs/rolls","min":0,"max":20}""",
        ),
        // ---------------- L1 Verified Genshin Domain Presenters ----------------
        GenUiComponentSpec(
            name = "GsCharacterBadge",
            tier = GenUiTier.L1,
            category = "genshin",
            summary = "经本地图鉴核验的角色徽标行（头像+名称+元素+命座/等级），支持点击跳角色详情",
            propsSchema = mapOf(
                "characterName" to "DynamicString (自动核验 Wiki)",
                "characterId" to "DynamicString (optional)",
                "subtitle" to "DynamicString (optional)",
                "level" to "DynamicNumber (optional)",
                "constellation" to "DynamicNumber (optional)",
            ),
            exampleJson = """{"id":"gc1","component":"GsCharacterBadge","characterName":"雷电将军","level":90,"constellation":2}""",
        ),
        GenUiComponentSpec(
            name = "GsCharacterCard",
            tier = GenUiTier.L1,
            category = "genshin",
            summary = "经本地图鉴核验的角色练度体检卡（头像、武器、核心面板指标、点击跳详情）",
            propsSchema = mapOf(
                "characterName" to "DynamicString",
                "characterId" to "DynamicString (optional)",
                "level" to "DynamicNumber (optional)",
                "constellation" to "DynamicNumber (optional)",
                "weaponName" to "DynamicString (optional)",
                "artifactSet" to "DynamicString (optional)",
                "metrics" to "[{label, value}] (optional)",
            ),
            exampleJson = """{"id":"gcc1","component":"GsCharacterCard","characterName":"芙宁娜","level":90,"weaponName":"静水流涌之辉"}""",
        ),
        GenUiComponentSpec(
            name = "GsWeaponBadge",
            tier = GenUiTier.L1,
            category = "genshin",
            summary = "经本地图鉴核验的武器摘要行，支持点击跳武器详情",
            propsSchema = mapOf(
                "weaponName" to "DynamicString",
                "weaponId" to "DynamicNumber (optional)",
                "level" to "DynamicNumber (optional)",
                "refinement" to "DynamicNumber (optional)",
            ),
            exampleJson = """{"id":"gw1","component":"GsWeaponBadge","weaponName":"薙草之稻光","level":90,"refinement":1}""",
        ),
        GenUiComponentSpec(
            name = "GsArtifactStrip",
            tier = GenUiTier.L1,
            category = "genshin",
            summary = "5部位圣遗物词条与双暴分体检条",
            propsSchema = mapOf(
                "items" to "[{slot, setName, mainStat, level?, cv?, subStats?: string[]}] | DataBinding",
                "totalCv" to "DynamicNumber (optional)",
            ),
            exampleJson = """{"id":"ga1","component":"GsArtifactStrip","items":{"path":"/artifacts"},"totalCv":{"path":"/totalCv"}}""",
        ),
        GenUiComponentSpec(
            name = "GsTeamRoster",
            tier = GenUiTier.L1,
            category = "genshin",
            summary = "4人配队展示块（自动核验所有成员图鉴头像、元素、定位、输出手法与下位替代）",
            propsSchema = mapOf(
                "title" to "DynamicString",
                "subtitle" to "DynamicString (optional)",
                "members" to "[{name, role?, weapon?, artifact?}] | DataBinding",
                "rotation" to "DynamicString (optional)",
                "substitutes" to "DynamicString (optional)",
                "tags" to "string[] (optional)",
            ),
            exampleJson = """{"id":"gt1","component":"GsTeamRoster","title":"雷神国家队","members":[{"name":"雷电将军","role":"主C"}]}""",
        ),
        GenUiComponentSpec(
            name = "GsMaterialList",
            tier = GenUiTier.L1,
            category = "genshin",
            summary = "养成材料清单（自动核验材料星级与数量，配合 write.add_character_plan 确认入库）",
            propsSchema = mapOf(
                "title" to "DynamicString (optional)",
                "items" to "[{name, count, rarity?, category?, todayAvailable?}] | DataBinding",
            ),
            exampleJson = """{"id":"gm1","component":"GsMaterialList","title":"突破与天赋缺口","items":{"path":"/materials"}}""",
        ),
        // ---------------- L3 Interactive Native Canvas ----------------
        GenUiComponentSpec(
            name = "CanvasView",
            tier = GenUiTier.L3,
            category = "visualization",
            summary = "原生 Compose Canvas 2D 矢量绘制与交互视图（支持 path/几何/文字/变换/梯度/clip/数据绑定/forEach 与预留交互协议）",
            propsSchema = mapOf(
                "viewport" to "{width: number, height: number}",
                "height" to "number (dp, default 180)",
                "layers" to "[{type: 'path'|'line'|'rect'|'roundRect'|'circle'|'arc'|'polygon'|'text'|'group', ...}]",
                "coordinateMapping" to "{domainX, domainY, padding} (optional)",
                "panZoom" to "{enabled, minScale, maxScale} (optional)",
                "tooltip" to "{targetPath, format} (optional)",
            ),
            exampleJson = """{"id":"cv1","component":"CanvasView","viewport":{"width":320,"height":160},"layers":[{"type":"line","x1":16,"y1":140,"x2":304,"y2":140,"color":"outline"}]}""",
        ),
        // ---------------- L4 On-Demand Isolated Artifact ----------------
        GenUiComponentSpec(
            name = "ArtifactCard",
            tier = GenUiTier.L4,
            category = "artifact",
            summary = "按需打开的全屏隔离离线 WebView Artifact 封面卡（消息流内不实例化 WebView）",
            propsSchema = mapOf(
                "artifactId" to "string",
                "title" to "DynamicString",
                "summary" to "DynamicString (optional)",
                "tags" to "string[] (optional)",
            ),
            exampleJson = """{"id":"art1","component":"ArtifactCard","artifactId":"sim_01","title":"交互式模拟器"}""",
        ),
    ).associateBy { it.name }

    fun isKnownComponent(name: String): Boolean = specs.containsKey(name)

    fun getSpec(name: String): GenUiComponentSpec? = specs[name]

    fun listSpecs(tierFilter: GenUiTier? = null): List<GenUiComponentSpec> =
        specs.values.filter { tierFilter == null || it.tier == tierFilter }

    fun listAsJson(tierFilter: GenUiTier? = null): JsonObject = buildJsonObject {
        put("catalogId", CATALOG_ID)
        put("a2uiVersion", "v0.9")
        put(
            "components",
            buildJsonArray {
                listSpecs(tierFilter).forEach { s ->
                    add(
                        buildJsonObject {
                            put("name", s.name)
                            put("tier", s.tier.name)
                            put("category", s.category)
                            put("summary", s.summary)
                        },
                    )
                }
            },
        )
        put(
            "allowedActions",
            buildJsonArray {
                ALLOWED_ACTION_NAMES.sorted().forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
            },
        )
    }

    fun describeAsJson(componentName: String): JsonObject {
        val spec = specs[componentName]
            ?: return buildJsonObject {
                put("found", false)
                put("error", "未知组件：$componentName，请先调用 gs.ui.catalog.list() 查询可用组件")
            }
        return buildJsonObject {
            put("found", true)
            put("name", spec.name)
            put("tier", spec.tier.name)
            put("category", spec.category)
            put("summary", spec.summary)
            put("supportsChildren", spec.supportsChildren)
            put("supportsTwoWayBinding", spec.supportsTwoWayBinding)
            put(
                "props",
                buildJsonObject {
                    spec.propsSchema.forEach { (k, v) -> put(k, v) }
                },
            )
            put("example", spec.exampleJson)
        }
    }
}
