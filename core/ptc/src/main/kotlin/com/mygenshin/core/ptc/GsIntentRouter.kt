package com.mygenshin.core.ptc

import com.mygenshin.core.model.AiContextChip

enum class GenUiIntentTier {
    NONE,
    L1_TEAM_COMPARE,
    L1_BUILD_PLAN,
    L1_L3_CHECKUP,
    L2_L3_SIMULATOR,
    L4_ARTIFACT,
}

data class GsTurnIntent(
    val needsPersonalData: Boolean,
    val suggestedReadApis: List<String>,
    val genUiIntent: GenUiIntentTier,
    val allowDirectWrite: Boolean,
    val routingDirective: String,
)

/**
 * Deterministic zero-latency intent router analyzing the user prompt and attached context chips.
 *
 * Produces a concise turn-level routing directive injected into the system prompt so the LLM:
 * 1. Batches the right `gs.*` reads in 1 script instead of blind multi-round probing;
 * 2. Emits GenUI ONLY when an interactive/visual surface genuinely improves the answer
 *    (avoiding unnecessary multi-round GenUI overhead for simple Q&A);
 * 3. Always finishes with a concise Chinese text explanation.
 */
object GsIntentRouter {

    private val PERSONAL_DATA_REGEX = Regex(
        """(我的|我box|我角色|我账号|树脂|便笺|委托|派遣|洞天|宝钱|周本|深渊|剧诗|战绩|抽卡|保底|欧非|养成计划|培养计划|展柜|enka|练度|我有哪些|帮我看下我|帮我看看我)""",
        RegexOption.IGNORE_CASE,
    )
    private val RESIN_NOTE_REGEX = Regex("""(树脂|便笺|委托|派遣|宝钱|参量质变仪|周本)""")
    private val ABYSS_REGEX = Regex("""(深渊|螺旋|剧诗|战绩|满星|12层)""")
    private val GACHA_REGEX = Regex("""(抽卡|祈愿|保底|垫了|歪|欧非|抽数|原石规划)""")
    private val PLAN_REGEX = Regex("""(养成计划|培养计划|今日可刷|秘境|天赋书|突破材料|缺口|养到|拉满|升到90|下一个养谁)""")
    private val ENKA_PANEL_REGEX = Regex("""(enka|展柜|面板|暴击|暴伤|双暴|圣遗物|词条|攻击力|生命值|充能|精通)""", RegexOption.IGNORE_CASE)
    private val CHECKUP_REGEX = Regex("""(体检|圣遗物|双暴分|词条评价|毕业|面板诊断|练度分析|看看.+练度|评价.+面板)""")
    private val TEAM_REGEX = Regex("""(配队|阵容|组队|两队|队伍|国家队|配队对比|换谁|替代)""")
    private val SIMULATOR_REGEX = Regex(
        """(计算器|试算|模拟|滑块|词条收益|边际|拐点|伤害对比|换武器提升|命座提升|期望伤害|算一下伤害|动态.+算)""",
        RegexOption.IGNORE_CASE,
    )
    private val MECHANIC_REACTION_REGEX = Regex(
        """(元素反应|反应公式|反应系数|反应机制|伤害公式|乘区|内置\s*CD|元素附着|精通公式|减抗|减防|增伤|倍率|触发条件|计算规则|原理|机制|手法|排轴|循环|攻略|实测)""",
        RegexOption.IGNORE_CASE,
    )
    private val ARTIFACT_REGEX = Regex("""(独立网页|artifact|html交互|全屏模拟器)""", RegexOption.IGNORE_CASE)

    fun analyze(
        userText: String,
        contextChips: List<AiContextChip> = emptyList(),
    ): GsTurnIntent {
        val text = userText.trim()
        val allowWrite = GsPtcWritePolicy.hasExplicitWriteIntent(text)

        val hasBoxChip = contextChips.any { it is AiContextChip.MyBox }
        val hasAbyssChip = contextChips.any { it is AiContextChip.CurrentAbyss }
        val hasPlanChip = contextChips.any { it is AiContextChip.BuildPlans }
        val charChips = contextChips.filterIsInstance<AiContextChip.Character>()

        val needsPersonal = hasBoxChip || hasAbyssChip || hasPlanChip || PERSONAL_DATA_REGEX.containsMatchIn(text)

        val apis = LinkedHashSet<String>()
        if (RESIN_NOTE_REGEX.containsMatchIn(text)) {
            apis += "gs.account.getDailyNote()"
        }
        if (hasBoxChip || TEAM_REGEX.containsMatchIn(text) || CHECKUP_REGEX.containsMatchIn(text) || SIMULATOR_REGEX.containsMatchIn(text)) {
            if (needsPersonal) apis += "gs.box.list()"
        }
        if (ENKA_PANEL_REGEX.containsMatchIn(text) || CHECKUP_REGEX.containsMatchIn(text) || SIMULATOR_REGEX.containsMatchIn(text)) {
            if (needsPersonal || text.contains("enka", ignoreCase = true) || text.contains("展柜")) {
                apis += "gs.box.getEnkaShowcase()"
            }
        }
        if (SIMULATOR_REGEX.containsMatchIn(text)) {
            apis += "gs.wiki.getCharacterMultipliers(name)"
        }
        if (MECHANIC_REACTION_REGEX.containsMatchIn(text) || SIMULATOR_REGEX.containsMatchIn(text) || TEAM_REGEX.containsMatchIn(text)) {
            apis += "gs.wiki.searchGlossary(term)"
            apis += "gs.community.searchAll(term)"
        }
        if (charChips.isNotEmpty() || CHECKUP_REGEX.containsMatchIn(text)) {
            if (needsPersonal) {
                apis += "gs.box.getCharacter(name)"
                apis += "gs.box.getEnkaCharacter(name)"
            }
            apis += "gs.wiki.getCharacter(name)"
        }
        if (hasAbyssChip || ABYSS_REGEX.containsMatchIn(text)) {
            if (needsPersonal) {
                apis += "gs.chronicle.getOverview()"
                apis += "gs.chronicle.getAbyss('current')"
            }
        }
        if (GACHA_REGEX.containsMatchIn(text) && needsPersonal) {
            apis += "gs.gacha.getStats()"
        }
        if (hasPlanChip || PLAN_REGEX.containsMatchIn(text)) {
            if (needsPersonal) apis += "gs.plan.list()"
            apis += "gs.calc.buildMaterials(...)"
            apis += "gs.wiki.getDailyDomains()"
        }

        val genUiIntent = when {
            ARTIFACT_REGEX.containsMatchIn(text) -> GenUiIntentTier.L4_ARTIFACT
            SIMULATOR_REGEX.containsMatchIn(text) -> GenUiIntentTier.L2_L3_SIMULATOR
            CHECKUP_REGEX.containsMatchIn(text) && needsPersonal -> GenUiIntentTier.L1_L3_CHECKUP
            PLAN_REGEX.containsMatchIn(text) && !text.contains("是什么") && !text.contains("在哪刷") -> GenUiIntentTier.L1_BUILD_PLAN
            TEAM_REGEX.containsMatchIn(text) -> GenUiIntentTier.L1_TEAM_COMPARE
            else -> GenUiIntentTier.NONE
        }

        val directive = buildString {
            append("【本轮意图路由提示】\n")
            if (apis.isNotEmpty()) {
                append("- 推荐在单次 `run_script` 中一次性组合查询：")
                append(apis.joinToString("、"))
                append("，避免拆成多轮零碎调用。\n")
            } else if (!needsPersonal && genUiIntent == GenUiIntentTier.NONE) {
                append("- 本轮为常规问答，如无需查询本地数据可直接简洁回答；若需核对数值/技能/材料，仅做 1 次 `run_script` 查 `gs.wiki.*`。\n")
            }
            when (genUiIntent) {
                GenUiIntentTier.L2_L3_SIMULATOR -> append(
                    "- 用户需要交互式试算/模拟：请先查真实面板与 `gs.ui.catalog.guide('reactive_l2')`，再用 1 次 `gs.ui.emit(envelopes, extension)` 推送由通用控件（Slider/Switch/ChoicePicker/Stepper/MetricGrid/CanvasView）+ L2 纯 JS `compute(state)` 组合的交互视图。\n",
                )
                GenUiIntentTier.L1_L3_CHECKUP -> append(
                    "- 用户需要角色/圣遗物体检：建议调用 `gs.ui.emit` 输出 `GsCharacterCard` + `GsArtifactStrip` + L3 `CanvasView`（词条/双暴分布图）。\n",
                )
                GenUiIntentTier.L1_BUILD_PLAN -> append(
                    "- 用户需要养成材料与计划：建议计算材料并用 `gs.ui.emit` 输出 `GsCharacterBadge` + `ProgressBar` + `GsMaterialList` + `Button(write.add_character_plan)` 供用户确认入库。\n",
                )
                GenUiIntentTier.L1_TEAM_COMPARE -> append(
                    "- 用户需要配队推荐/对比：建议用 `gs.ui.emit` 输出 `Tabs`/`Card` + `GsTeamRoster` + `MetricGrid` + `Button(write.save_team)` 供用户一键收藏。\n",
                )
                GenUiIntentTier.L4_ARTIFACT -> append(
                    "- 用户明确需要独立交互页：可先查 `gs.ui.catalog.guide('artifact_l4')` 并推送 `ArtifactCard` + 离线 HTML。\n",
                )
                GenUiIntentTier.NONE -> append(
                    "- 本轮无需强行生成复杂 UI 卡片，以清晰简明的中文 Markdown 回答即可。\n",
                )
            }
            append("- 若遇到任何未明写于技能原文的公式、附着/CD、触发判定或实战手法，先主动用 `gs.community.searchAll(词)` 联动检索 BWIKI（含角色攻略页）、观测枢与米游社实测帖并读取正文求证，勿轻易臆测或过早断言“数据缺失”。\n")
            append("- 无论是否调用工具或推送交互视图，最后务必输出一段简洁清晰的简体中文结论与建议给用户。")
        }

        return GsTurnIntent(
            needsPersonalData = needsPersonal,
            suggestedReadApis = apis.toList(),
            genUiIntent = genUiIntent,
            allowDirectWrite = allowWrite,
            routingDirective = directive,
        )
    }
}
