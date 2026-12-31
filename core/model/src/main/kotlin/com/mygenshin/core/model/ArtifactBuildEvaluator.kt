package com.mygenshin.core.model

import kotlin.math.round

/**
 * Multi-archetype artifact effective substat roll evaluator.
 *
 * Replaces pure-Crit-Value (CV) grading with character/archetype-aware effective roll counts
 * (暴击/暴伤/大生命/大攻击/大防御/元素精通/元素充能), giving accurate graduation ratings for
 * HP-scalers (Furina, Neuvillette, Yelan), EM/Star-reaction builds (Nahida, Kazuha, Vesna),
 * DEF-scalers (Chiori, Xilonen, Itto), and ER-dependent supports (Raiden, Bennett).
 */
enum class SubstatKind(
    val id: String,
    val displayName: String,
    val avgFiveStarRoll: Double,
) {
    CRIT_RATE("crit_rate", "暴击率", 3.3),
    CRIT_DMG("crit_dmg", "暴击伤害", 6.6),
    ATK_PCT("atk_pct", "攻击力%", 4.95),
    HP_PCT("hp_pct", "生命值%", 4.95),
    DEF_PCT("def_pct", "防御力%", 6.2),
    EM("em", "元素精通", 19.8),
    ER("er", "元素充能", 5.5),
    FLAT_ATK("flat_atk", "小攻击", 16.5),
    FLAT_HP("flat_hp", "小生命", 253.94),
    FLAT_DEF("flat_def", "小防御", 19.68),
    ;

    companion object {
        fun fromPropIdOrName(propId: String, propName: String, valueText: String = ""): SubstatKind? {
            val id = propId.trim().uppercase()
            when (id) {
                "FIGHT_PROP_CRITICAL" -> return CRIT_RATE
                "FIGHT_PROP_CRITICAL_HURT" -> return CRIT_DMG
                "FIGHT_PROP_ATTACK_PERCENT" -> return ATK_PCT
                "FIGHT_PROP_HP_PERCENT" -> return HP_PCT
                "FIGHT_PROP_DEFENSE_PERCENT" -> return DEF_PCT
                "FIGHT_PROP_ELEMENT_MASTERY" -> return EM
                "FIGHT_PROP_CHARGE_EFFICIENCY" -> return ER
                "FIGHT_PROP_ATTACK" -> return FLAT_ATK
                "FIGHT_PROP_HP" -> return FLAT_HP
                "FIGHT_PROP_DEFENSE" -> return FLAT_DEF
            }
            val n = propName.trim()
            val isPct = valueText.contains('%') || n.contains('%') || n.contains("百分比")
            return when {
                n.contains("暴击率") || n.equals("crit_rate", ignoreCase = true) -> CRIT_RATE
                n.contains("暴击伤害") || n.contains("暴伤") || n.equals("crit_dmg", ignoreCase = true) -> CRIT_DMG
                n.contains("精通") || n.equals("em", ignoreCase = true) -> EM
                n.contains("充能") || n.equals("er", ignoreCase = true) -> ER
                n.contains("攻击") || n.equals("atk_pct", ignoreCase = true) -> if (isPct || n.equals("atk_pct", ignoreCase = true)) ATK_PCT else FLAT_ATK
                n.contains("生命") || n.equals("hp_pct", ignoreCase = true) -> if (isPct || n.equals("hp_pct", ignoreCase = true)) HP_PCT else FLAT_HP
                n.contains("防御") || n.equals("def_pct", ignoreCase = true) -> if (isPct || n.equals("def_pct", ignoreCase = true)) DEF_PCT else FLAT_DEF
                else -> null
            }
        }
    }
}

enum class ArtifactBuildArchetype(
    val id: String,
    val displayName: String,
    val weights: Map<SubstatKind, Double>,
) {
    ATK_CRIT(
        id = "atk_crit",
        displayName = "攻双暴",
        weights = mapOf(
            SubstatKind.CRIT_RATE to 1.0,
            SubstatKind.CRIT_DMG to 1.0,
            SubstatKind.ATK_PCT to 0.75,
            SubstatKind.ER to 0.35,
            SubstatKind.FLAT_ATK to 0.25,
        ),
    ),
    ATK_CRIT_EM(
        id = "atk_crit_em",
        displayName = "攻双暴精通",
        weights = mapOf(
            SubstatKind.CRIT_RATE to 1.0,
            SubstatKind.CRIT_DMG to 1.0,
            SubstatKind.ATK_PCT to 0.75,
            SubstatKind.EM to 0.75,
            SubstatKind.ER to 0.30,
            SubstatKind.FLAT_ATK to 0.25,
        ),
    ),
    HP_CRIT(
        id = "hp_crit",
        displayName = "生命双暴",
        weights = mapOf(
            SubstatKind.CRIT_RATE to 1.0,
            SubstatKind.CRIT_DMG to 1.0,
            SubstatKind.HP_PCT to 0.85,
            SubstatKind.ER to 0.45,
            SubstatKind.FLAT_HP to 0.30,
        ),
    ),
    HP_CRIT_EM(
        id = "hp_crit_em",
        displayName = "生命双暴精通",
        weights = mapOf(
            SubstatKind.CRIT_RATE to 1.0,
            SubstatKind.CRIT_DMG to 1.0,
            SubstatKind.HP_PCT to 0.85,
            SubstatKind.EM to 0.75,
            SubstatKind.ER to 0.30,
            SubstatKind.FLAT_HP to 0.30,
        ),
    ),
    DEF_CRIT(
        id = "def_crit",
        displayName = "防御双暴",
        weights = mapOf(
            SubstatKind.CRIT_RATE to 1.0,
            SubstatKind.CRIT_DMG to 1.0,
            SubstatKind.DEF_PCT to 0.85,
            SubstatKind.ER to 0.40,
            SubstatKind.FLAT_DEF to 0.30,
        ),
    ),
    EM_CRIT(
        id = "em_crit",
        displayName = "精通双暴",
        weights = mapOf(
            SubstatKind.CRIT_RATE to 1.0,
            SubstatKind.CRIT_DMG to 1.0,
            SubstatKind.EM to 0.90,
            SubstatKind.ATK_PCT to 0.55,
            SubstatKind.ER to 0.40,
        ),
    ),
    PURE_EM_ER(
        id = "pure_em_er",
        displayName = "精通充能辅助",
        weights = mapOf(
            SubstatKind.EM to 1.0,
            SubstatKind.ER to 0.85,
            SubstatKind.CRIT_RATE to 0.35,
            SubstatKind.ATK_PCT to 0.25,
        ),
    ),
    HP_ER_SUPPORT(
        id = "hp_er_support",
        displayName = "生命充能辅助",
        weights = mapOf(
            SubstatKind.HP_PCT to 1.0,
            SubstatKind.ER to 0.90,
            SubstatKind.CRIT_RATE to 0.30,
            SubstatKind.FLAT_HP to 0.35,
        ),
    ),
    DEF_ER_SUPPORT(
        id = "def_er_support",
        displayName = "防御充能辅助",
        weights = mapOf(
            SubstatKind.DEF_PCT to 1.0,
            SubstatKind.ER to 0.90,
            SubstatKind.CRIT_RATE to 0.30,
            SubstatKind.FLAT_DEF to 0.35,
        ),
    ),
    ATK_ER_SUPPORT(
        id = "atk_er_support",
        displayName = "攻击充能辅助",
        weights = mapOf(
            SubstatKind.ATK_PCT to 0.95,
            SubstatKind.ER to 0.90,
            SubstatKind.CRIT_RATE to 0.45,
            SubstatKind.CRIT_DMG to 0.45,
            SubstatKind.FLAT_ATK to 0.30,
        ),
    ),
    ;

    companion object {
        fun parseOrNull(raw: String): ArtifactBuildArchetype? {
            val clean = raw.trim().lowercase().replace('-', '_')
            if (clean.isEmpty() || clean == "auto") return null
            return entries.firstOrNull { it.id == clean || it.displayName == raw.trim() }
        }
    }
}

enum class ArtifactBuildGrade(val code: String, val label: String) {
    ACE("ACE", "极品毕业"),
    S_PLUS("S+", "大毕业"),
    S("S", "毕业"),
    A("A", "小毕业"),
    B("B", "成型"),
    C("C", "过渡"),
}

data class ArtifactPieceEvalInput(
    val slotName: String,
    val setName: String = "",
    val mainStatName: String = "",
    val subStats: List<ArtifactSubstatEvalInput> = emptyList(),
)

data class ArtifactSubstatEvalInput(
    val propId: String = "",
    val propName: String,
    val valueText: String = "",
    val rawValue: Double = 0.0,
)

data class ArtifactPieceEvaluation(
    val slotName: String,
    val setName: String,
    val effectiveRolls: Double,
    val critValue: Double,
    val grade: ArtifactBuildGrade,
    val matchedSubstats: Map<String, Double>,
)

data class ArtifactBuildEvaluation(
    val archetype: ArtifactBuildArchetype,
    val totalEffectiveRolls: Double,
    val totalCritValue: Double,
    val grade: ArtifactBuildGrade,
    val pieces: List<ArtifactPieceEvaluation>,
) {
    val compactSummary: String
        get() = "${archetype.displayName} · 有效 ${String.format(java.util.Locale.US, "%.1f", totalEffectiveRolls)} 词条 (${grade.code} ${grade.label})"
}

object ArtifactBuildEvaluator {

    private val NUMBER_REGEX = Regex("""([0-9]+(?:\.[0-9]+)?)""")

    private val KNOWN_CHARACTER_ARCHETYPES: Map<String, ArtifactBuildArchetype> = mapOf(
        // HP + Crit
        "芙宁娜" to ArtifactBuildArchetype.HP_CRIT,
        "那维莱特" to ArtifactBuildArchetype.HP_CRIT,
        "夜兰" to ArtifactBuildArchetype.HP_CRIT,
        "玛拉妮" to ArtifactBuildArchetype.HP_CRIT_EM,
        "胡桃" to ArtifactBuildArchetype.HP_CRIT_EM,
        // HP + ER Support
        "钟离" to ArtifactBuildArchetype.HP_ER_SUPPORT,
        "白术" to ArtifactBuildArchetype.HP_ER_SUPPORT,
        "珊瑚宫心海" to ArtifactBuildArchetype.HP_ER_SUPPORT,
        "班尼特" to ArtifactBuildArchetype.HP_ER_SUPPORT,
        "妮露" to ArtifactBuildArchetype.HP_ER_SUPPORT,
        "夏沃蕾" to ArtifactBuildArchetype.HP_ER_SUPPORT,
        "希格雯" to ArtifactBuildArchetype.HP_ER_SUPPORT,
        "迪奥娜" to ArtifactBuildArchetype.HP_ER_SUPPORT,
        "莱依拉" to ArtifactBuildArchetype.HP_ER_SUPPORT,
        // DEF + Crit / Support
        "荒泷一斗" to ArtifactBuildArchetype.DEF_CRIT,
        "千织" to ArtifactBuildArchetype.DEF_CRIT,
        "阿贝多" to ArtifactBuildArchetype.DEF_CRIT,
        "诺艾尔" to ArtifactBuildArchetype.DEF_CRIT,
        "希诺宁" to ArtifactBuildArchetype.DEF_ER_SUPPORT,
        "五郎" to ArtifactBuildArchetype.DEF_ER_SUPPORT,
        "云堇" to ArtifactBuildArchetype.DEF_ER_SUPPORT,
        "卡齐娜" to ArtifactBuildArchetype.DEF_ER_SUPPORT,
        // EM + Crit / Quicken / Star-reaction
        "纳西妲" to ArtifactBuildArchetype.EM_CRIT,
        "艾尔海森" to ArtifactBuildArchetype.EM_CRIT,
        "提纳里" to ArtifactBuildArchetype.EM_CRIT,
        "赛诺" to ArtifactBuildArchetype.EM_CRIT,
        "八重神子" to ArtifactBuildArchetype.EM_CRIT,
        "赛索斯" to ArtifactBuildArchetype.EM_CRIT,
        "薇斯纳" to ArtifactBuildArchetype.EM_CRIT,
        "安娜丝塔夏" to ArtifactBuildArchetype.EM_CRIT,
        // Pure EM / ER Support
        "枫原万叶" to ArtifactBuildArchetype.PURE_EM_ER,
        "砂糖" to ArtifactBuildArchetype.PURE_EM_ER,
        "久岐忍" to ArtifactBuildArchetype.PURE_EM_ER,
        "茜特菈莉" to ArtifactBuildArchetype.PURE_EM_ER,
        "托马" to ArtifactBuildArchetype.PURE_EM_ER,
        "沃雅妮莎" to ArtifactBuildArchetype.PURE_EM_ER,
        // ATK + Crit + EM (Reaction DPS)
        "玛薇卡" to ArtifactBuildArchetype.ATK_CRIT_EM,
        "阿蕾奇诺" to ArtifactBuildArchetype.ATK_CRIT_EM,
        "宵宫" to ArtifactBuildArchetype.ATK_CRIT_EM,
        "香菱" to ArtifactBuildArchetype.ATK_CRIT_EM,
        "甘雨" to ArtifactBuildArchetype.ATK_CRIT_EM,
        "达达利亚" to ArtifactBuildArchetype.ATK_CRIT_EM,
        "克洛琳德" to ArtifactBuildArchetype.ATK_CRIT_EM,
        "刻晴" to ArtifactBuildArchetype.ATK_CRIT_EM,
        "菲谢尔" to ArtifactBuildArchetype.ATK_CRIT_EM,
        "恰斯卡" to ArtifactBuildArchetype.ATK_CRIT_EM,
        "基尼奇" to ArtifactBuildArchetype.ATK_CRIT,
        "娜维娅" to ArtifactBuildArchetype.ATK_CRIT,
        "丝柯克" to ArtifactBuildArchetype.ATK_CRIT,
        "雷电将军" to ArtifactBuildArchetype.ATK_CRIT,
        "神里绫华" to ArtifactBuildArchetype.ATK_CRIT,
        "流浪者" to ArtifactBuildArchetype.ATK_CRIT,
        "魈" to ArtifactBuildArchetype.ATK_CRIT,
        "行秋" to ArtifactBuildArchetype.ATK_CRIT,
        // ATK + ER Support
        "申鹤" to ArtifactBuildArchetype.ATK_ER_SUPPORT,
        "闲云" to ArtifactBuildArchetype.ATK_ER_SUPPORT,
        "九条裟罗" to ArtifactBuildArchetype.ATK_ER_SUPPORT,
        "珐露珊" to ArtifactBuildArchetype.ATK_ER_SUPPORT,
        "伊安珊" to ArtifactBuildArchetype.ATK_ER_SUPPORT,
    )

    fun inferArchetype(
        characterName: String,
        maxHp: Double = 0.0,
        atk: Double = 0.0,
        def: Double = 0.0,
        em: Double = 0.0,
        critRate: Double = 0.0,
        critDmg: Double = 0.0,
        artifacts: List<ArtifactPieceEvalInput> = emptyList(),
    ): ArtifactBuildArchetype {
        KNOWN_CHARACTER_ARCHETYPES[characterName.trim()]?.let { return it }

        // Universal stat-driven inference for any newly released or custom character
        val hasCritBuild = critRate >= 0.35 || critDmg >= 1.10 ||
            artifacts.any { it.mainStatName.contains("暴击") || it.mainStatName.contains("暴伤") }
        val mainStats = artifacts.map { it.mainStatName }
        val hpMainCount = mainStats.count { it.contains("生命") && it != "生命值" }
        val defMainCount = mainStats.count { it.contains("防御") }
        val emMainCount = mainStats.count { it.contains("精通") }

        return when {
            emMainCount >= 2 || (em >= 500.0 && !hasCritBuild) -> ArtifactBuildArchetype.PURE_EM_ER
            def >= 1800.0 || defMainCount >= 2 -> if (hasCritBuild) ArtifactBuildArchetype.DEF_CRIT else ArtifactBuildArchetype.DEF_ER_SUPPORT
            maxHp >= 28000.0 || hpMainCount >= 2 -> when {
                !hasCritBuild -> ArtifactBuildArchetype.HP_ER_SUPPORT
                em >= 140.0 -> ArtifactBuildArchetype.HP_CRIT_EM
                else -> ArtifactBuildArchetype.HP_CRIT
            }
            em >= 220.0 && hasCritBuild -> ArtifactBuildArchetype.EM_CRIT
            em >= 100.0 && hasCritBuild -> ArtifactBuildArchetype.ATK_CRIT_EM
            !hasCritBuild && atk >= 2200.0 -> ArtifactBuildArchetype.ATK_ER_SUPPORT
            else -> ArtifactBuildArchetype.ATK_CRIT
        }
    }

    fun evaluateEnkaCharacter(
        character: EnkaCharacter,
        archetypeOverride: ArtifactBuildArchetype? = null,
    ): ArtifactBuildEvaluation {
        val pieceInputs = character.artifacts.map { art ->
            ArtifactPieceEvalInput(
                slotName = art.slotName.ifBlank { art.equipType },
                setName = art.setName,
                mainStatName = art.mainStat.propName,
                subStats = art.subStats.map { sub ->
                    ArtifactSubstatEvalInput(
                        propId = sub.propId,
                        propName = sub.propName,
                        valueText = sub.valueText,
                        rawValue = sub.rawValue,
                    )
                },
            )
        }
        val archetype = archetypeOverride ?: inferArchetype(
            characterName = character.name,
            maxHp = character.maxHp,
            atk = character.atk,
            def = character.def,
            em = character.elementalMastery,
            critRate = character.critRate,
            critDmg = character.critDmg,
            artifacts = pieceInputs,
        )
        return evaluatePieces(pieceInputs, archetype)
    }

    fun evaluatePieces(
        pieces: List<ArtifactPieceEvalInput>,
        archetype: ArtifactBuildArchetype,
        customWeights: Map<SubstatKind, Double>? = null,
    ): ArtifactBuildEvaluation {
        val weights = customWeights?.takeIf { it.isNotEmpty() } ?: archetype.weights
        var totalRolls = 0.0
        var totalCv = 0.0

        val pieceResults = pieces.map { piece ->
            var pieceRolls = 0.0
            var pieceCv = 0.0
            val matched = LinkedHashMap<String, Double>()
            for (sub in piece.subStats) {
                val kind = SubstatKind.fromPropIdOrName(sub.propId, sub.propName, sub.valueText) ?: continue
                val numericValue = resolveNumericValue(kind, sub)
                if (kind == SubstatKind.CRIT_RATE) pieceCv += numericValue * 2.0
                if (kind == SubstatKind.CRIT_DMG) pieceCv += numericValue

                val weight = weights[kind] ?: 0.0
                if (weight > 0.0 && numericValue > 0.0) {
                    val rolls = (numericValue / kind.avgFiveStarRoll) * weight
                    pieceRolls += rolls
                    matched[kind.displayName] = round2((matched[kind.displayName] ?: 0.0) + rolls)
                }
            }
            totalRolls += pieceRolls
            totalCv += pieceCv
            ArtifactPieceEvaluation(
                slotName = piece.slotName,
                setName = piece.setName,
                effectiveRolls = round1(pieceRolls),
                critValue = round1(pieceCv),
                grade = gradePiece(pieceRolls),
                matchedSubstats = matched,
            )
        }

        return ArtifactBuildEvaluation(
            archetype = archetype,
            totalEffectiveRolls = round1(totalRolls),
            totalCritValue = round1(totalCv),
            grade = gradeTotal(totalRolls),
            pieces = pieceResults,
        )
    }

    private fun resolveNumericValue(kind: SubstatKind, sub: ArtifactSubstatEvalInput): Double {
        val fromText = NUMBER_REGEX.find(sub.valueText)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        if (fromText != null && fromText.isFinite() && fromText > 0.0) return fromText
        val raw = sub.rawValue
        if (!raw.isFinite() || raw <= 0.0) return 0.0
        // Enka stores percentage substats either as 6.6 (already pct) or 0.066 (decimal fraction).
        // Even 1-star CRIT Rate in pct units is >= 0.78, while max decimal-fraction substat is < 0.70.
        val isPctStat = kind in setOf(
            SubstatKind.CRIT_RATE,
            SubstatKind.CRIT_DMG,
            SubstatKind.ATK_PCT,
            SubstatKind.HP_PCT,
            SubstatKind.DEF_PCT,
            SubstatKind.ER,
        )
        return if (isPctStat && raw < 0.7) raw * 100.0 else raw
    }

    private fun gradePiece(rolls: Double): ArtifactBuildGrade = when {
        rolls >= 7.5 -> ArtifactBuildGrade.ACE
        rolls >= 6.2 -> ArtifactBuildGrade.S_PLUS
        rolls >= 5.0 -> ArtifactBuildGrade.S
        rolls >= 3.8 -> ArtifactBuildGrade.A
        rolls >= 2.5 -> ArtifactBuildGrade.B
        else -> ArtifactBuildGrade.C
    }

    private fun gradeTotal(totalRolls: Double): ArtifactBuildGrade = when {
        totalRolls >= 34.0 -> ArtifactBuildGrade.ACE
        totalRolls >= 28.0 -> ArtifactBuildGrade.S_PLUS
        totalRolls >= 23.0 -> ArtifactBuildGrade.S
        totalRolls >= 18.0 -> ArtifactBuildGrade.A
        totalRolls >= 13.0 -> ArtifactBuildGrade.B
        else -> ArtifactBuildGrade.C
    }

    private fun round1(v: Double): Double = round(v * 10.0) / 10.0
    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
}
