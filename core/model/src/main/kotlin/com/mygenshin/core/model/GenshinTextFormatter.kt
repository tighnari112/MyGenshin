package com.mygenshin.core.model

import java.util.Locale
import kotlin.math.roundToInt

sealed interface LinkedTextSegment {
    data class Plain(val text: String) : LinkedTextSegment
    data class Link(val key: String, val label: String) : LinkedTextSegment
}

object GenshinTextFormatter {

    private val HTML_TAG_REGEX = Regex("</?(?:color|i|b|size)[^>]*>", RegexOption.IGNORE_CASE)
    private val LAYOUT_MARKER_REGEX = Regex("\\{LAYOUT_[^}]+\\}")
    private val LINK_BLOCK_REGEX = Regex("\\{LINK#([^}]+)\\}(.*?)\\{/LINK\\}", setOf(RegexOption.DOT_MATCHES_ALL))
    private val STRAY_LINK_TAG_REGEX = Regex("\\{/?LINK(?:#[^}]*)?\\}")
    private val PARAM_REGEX = Regex("\\{param(\\d+):([^}]+)\\}")

    /**
     * Strips Unity rich-text tags (<color=#...>, <i>, etc.) and `{LINK#...}` tags to plain text.
     */
    fun cleanDescription(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return cleanDescriptionKeepingLinks(raw)
            .replace(LINK_BLOCK_REGEX) { it.groupValues[2] }
            .replace(STRAY_LINK_TAG_REGEX, "")
            .trim()
    }

    /**
     * Strips HTML/layout tags while keeping `{LINK#key}label{/LINK}` markers intact for rich link rendering.
     */
    fun cleanDescriptionKeepingLinks(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace("\\n", "\n")
            .replace(HTML_TAG_REGEX, "")
            .replace(LAYOUT_MARKER_REGEX, "")
            .trim()
    }

    fun hasRawLinkMarkup(raw: String?): Boolean =
        !raw.isNullOrEmpty() && raw.contains("{LINK#")

    /**
     * Parses `{LINK#key}label{/LINK}` spans into alternating [LinkedTextSegment.Plain] and
     * [LinkedTextSegment.Link] segments after stripping Unity rich-text color/italic tags.
     */
    fun parseLinkedText(raw: String?): List<LinkedTextSegment> {
        val cleaned = cleanDescriptionKeepingLinks(raw)
        if (cleaned.isEmpty()) return emptyList()
        val out = mutableListOf<LinkedTextSegment>()
        var cursor = 0
        for (match in LINK_BLOCK_REGEX.findAll(cleaned)) {
            if (match.range.first > cursor) {
                val plain = cleaned.substring(cursor, match.range.first)
                    .replace(STRAY_LINK_TAG_REGEX, "")
                if (plain.isNotEmpty()) out += LinkedTextSegment.Plain(plain)
            }
            val key = match.groupValues[1].trim()
            val label = match.groupValues[2].replace(STRAY_LINK_TAG_REGEX, "").trim()
            if (key.isNotEmpty() && label.isNotEmpty()) {
                out += LinkedTextSegment.Link(key = key, label = label)
            } else if (label.isNotEmpty()) {
                out += LinkedTextSegment.Plain(label)
            }
            cursor = match.range.last + 1
        }
        if (cursor < cleaned.length) {
            val tail = cleaned.substring(cursor).replace(STRAY_LINK_TAG_REGEX, "")
            if (tail.isNotEmpty()) out += LinkedTextSegment.Plain(tail)
        }
        return out
    }

    /**
     * Formats a Project Amber talent multiplier row such as `"一段伤害|{param1:F1P}"` into `("一段伤害", "39.6%")`.
     */
    fun formatTalentRow(template: String, params: List<Double>): Pair<String, String>? {
        if (template.isBlank()) return null
        val sep = template.indexOf('|')
        if (sep <= 0) return null
        val label = template.substring(0, sep).trim()
        val expr = template.substring(sep + 1).trim()
        val formattedValue = PARAM_REGEX.replace(expr) { match ->
            val index = match.groupValues[1].toIntOrNull()?.minus(1) ?: return@replace ""
            val fmt = match.groupValues[2]
            val value = params.getOrNull(index) ?: 0.0
            formatParam(value, fmt)
        }
        return label to formattedValue
    }

    private fun formatParam(value: Double, fmt: String): String = when (fmt.uppercase(Locale.US)) {
        "P" -> "${(value * 100.0).roundToInt()}%"
        "F1P" -> String.format(Locale.US, "%.1f%%", value * 100.0)
        "F2P" -> String.format(Locale.US, "%.2f%%", value * 100.0)
        "F1" -> String.format(Locale.US, "%.1f", value)
        "F2" -> String.format(Locale.US, "%.2f", value)
        "I" -> value.roundToInt().toString()
        else -> String.format(Locale.US, "%.1f", value)
    }

    fun regionDisplayName(region: String?): String = when (region?.uppercase(Locale.US)) {
        "MONDSTADT" -> "蒙德"
        "LIYUE" -> "璃月"
        "INAZUMA" -> "稻妻"
        "SUMERU" -> "须弥"
        "FONTAINE" -> "枫丹"
        "NATLAN" -> "纳塔"
        "SNEZHNAYA", "SNEZHNAYA_STAR", "FATUI" -> "至冬"
        "NODKRAI", "NODKRAI_ZIBAI" -> "挪德卡莱"
        "MAINACTOR", "RANGER", "HVISION", "OMNI_SCOURGE" -> "旅途"
        else -> "其他"
    }

    fun cityDisplayName(cityId: Int): String = when (cityId) {
        1 -> "蒙德"
        2 -> "璃月"
        3 -> "稻妻"
        4 -> "须弥"
        5 -> "枫丹"
        6 -> "纳塔"
        7 -> "挪德卡莱"
        8 -> "至冬"
        else -> "秘境"
    }

    fun fightPropDisplayName(propType: String?): String = when (propType) {
        "FIGHT_PROP_BASE_HP", "FIGHT_PROP_HP" -> "生命值"
        "FIGHT_PROP_HP_PERCENT" -> "生命值%"
        "FIGHT_PROP_BASE_ATTACK", "FIGHT_PROP_ATTACK" -> "攻击力"
        "FIGHT_PROP_ATTACK_PERCENT" -> "攻击力%"
        "FIGHT_PROP_BASE_DEFENSE", "FIGHT_PROP_DEFENSE" -> "防御力"
        "FIGHT_PROP_DEFENSE_PERCENT" -> "防御力%"
        "FIGHT_PROP_CRITICAL" -> "暴击率"
        "FIGHT_PROP_CRITICAL_HURT" -> "暴击伤害"
        "FIGHT_PROP_CHARGE_EFFICIENCY" -> "元素充能效率"
        "FIGHT_PROP_ELEMENT_MASTERY" -> "元素精通"
        "FIGHT_PROP_HEAL_ADD" -> "治疗加成"
        "FIGHT_PROP_PHYSICAL_ADD_HURT" -> "物理伤害加成"
        "FIGHT_PROP_FIRE_ADD_HURT" -> "火元素伤害加成"
        "FIGHT_PROP_WATER_ADD_HURT" -> "水元素伤害加成"
        "FIGHT_PROP_WIND_ADD_HURT" -> "风元素伤害加成"
        "FIGHT_PROP_ELEC_ADD_HURT" -> "雷元素伤害加成"
        "FIGHT_PROP_GRASS_ADD_HURT" -> "草元素伤害加成"
        "FIGHT_PROP_ICE_ADD_HURT" -> "冰元素伤害加成"
        "FIGHT_PROP_ROCK_ADD_HURT" -> "岩元素伤害加成"
        "NONE", null, "" -> "无副属性"
        else -> propType
    }

    fun materialTypeDisplayName(type: String?): String = when (type) {
        "characterTalentMaterial" -> "天赋培养素材"
        "weaponAscensionMaterial" -> "武器突破素材"
        "characterLevelUpMaterial" -> "角色培养素材"
        "characterAscensionMaterial" -> "角色突破素材"
        "characterandWeaponEnhancementMaterial" -> "角色与武器培养素材"
        "characterEXPMaterial" -> "角色经验素材"
        "weaponEnhancementMaterial" -> "武器强化素材"
        "localSpecialtyMondstadt" -> "蒙德区域特产"
        "localSpecialtyLiyue" -> "璃月区域特产"
        "localSpecialtyInazuma" -> "稻妻区域特产"
        "localSpecialtySumeru" -> "须弥区域特产"
        "localSpecialtyFontaine" -> "枫丹区域特产"
        "localSpecialtyNatlan" -> "纳塔区域特产"
        "localSpecialtyNodKrai" -> "挪德卡莱特产"
        "localSpecialtySnezhnaya" -> "至冬区域特产"
        "commonCurrency", "specialCurrency" -> "货币"
        "forgingOre" -> "锻造矿石"
        else -> "其他材料"
    }

    /**
     * Community Chinese aliases & pinyin initials for fast wiki search.
     */
    private val CHARACTER_ALIASES: Map<String, List<String>> = mapOf(
        "雷电将军" to listOf("雷神", "影", "巴尔泽布", "煮饭婆", "ldjj", "ls", "raiden"),
        "纳西妲" to listOf("草神", "小草神", "布耶尔", "nxd", "cs", "nahida"),
        "芙宁娜" to listOf("水神", "芙芙", "芙卡洛斯", "fnn", "ss", "furina"),
        "钟离" to listOf("岩神", "帝君", "摩拉克斯", "岩王爷", "zl", "zhongli"),
        "温迪" to listOf("风神", "巴巴托斯", "摸鱼", "wd", "venti"),
        "玛薇卡" to listOf("火神", "mwk", "hs", "mavuika"),
        "安娜丝塔夏" to listOf("冰神", "女皇", "冰之女皇", "至冬女皇", "娜丝塔夏", "anstx", "bs", "anastasya"),
        "枫原万叶" to listOf("万叶", "叶天帝", "wy", "fywy", "kazuha"),
        "达达利亚" to listOf("公子", "鸭鸭", "ddly", "gz", "childe", "tartaglia"),
        "胡桃" to listOf("堂主", "ht", "hutao"),
        "夜兰" to listOf("夜天后", "yl", "yelan"),
        "那维莱特" to listOf("水龙", "水龙王", "龙王", "nwlt", "neuvillette"),
        "阿蕾奇诺" to listOf("仆人", "alqn", "pr", "arlecchino"),
        "神里绫华" to listOf("绫华", "龟龟", "sllh", "ayaka"),
        "神里绫人" to listOf("绫人", "大舅哥", "sllr", "ayato"),
        "甘雨" to listOf("椰羊", "王小美", "gy", "ganyu"),
        "魈" to listOf("降魔大圣", "xiao"),
        "行秋" to listOf("六星水神", "xq", "xingqiu"),
        "班尼特" to listOf("点赞哥", "六星火神", "bnt", "bennett"),
        "香菱" to listOf("灶神", "xl", "xiangling"),
        "艾尔海森" to listOf("海哥", "书记官", "aehs", "alhaitham"),
        "散兵" to listOf("流浪者", "帽帽", "llz", "wanderer"),
        "流浪者" to listOf("散兵", "帽帽", "llz", "sb", "wanderer"),
        "白术" to listOf("白大夫", "bz", "baizhu"),
        "希诺宁" to listOf("豹女", "xnn", "xilonen"),
        "茜特菈莉" to listOf("奶奶", "qtll", "citlali"),
        "丝柯克" to listOf("skk", "skirk"),
        "克洛琳德" to listOf("决斗代理人", "klld", "clorinde"),
        "娜维娅" to listOf("大小姐", "nwy", "navia"),
        "珊瑚宫心海" to listOf("心海", "观赏鱼", "shgxh", "xh", "kokomi"),
        "八重神子" to listOf("神子", "狐狸", "bcsz", "yae"),
        "久岐忍" to listOf("阿忍", "jqr", "kuki"),
        "妮露" to listOf("nl", "nilou"),
        "宵宫" to listOf("xg", "yoimiya"),
        "优菈" to listOf("yl", "eula"),
        "刻晴" to listOf("阿晴", "kq", "keqing"),
        "莫娜" to listOf("mn", "mona"),
        "迪卢克" to listOf("卢姥爷", "dlk", "diluc"),
    )

    fun matchesSearch(query: String, name: String, route: String): Boolean {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return true
        if (name.lowercase(Locale.US).contains(q)) return true
        if (route.lowercase(Locale.US).contains(q)) return true
        val routeInitials = route.split(' ', '-', '_')
            .mapNotNull { it.firstOrNull()?.lowercaseChar() }
            .joinToString("")
        if (routeInitials.contains(q)) return true
        val aliases = CHARACTER_ALIASES[name].orEmpty()
        return aliases.any { it.lowercase(Locale.US).contains(q) }
    }
}
