package com.mygenshin.core.ptc

enum class PtcWriteScope { NONE, BUILD_PLAN, TEAM_SAVE, ALL }

class PtcWriteAuthorization internal constructor(
    val scope: PtcWriteScope,
    val overwritePlan: Boolean,
) {
    fun allows(toolName: String): Boolean {
        val required = GsPtcWritePolicy.requiredScope(toolName)
        return required != PtcWriteScope.NONE && (scope == required || scope == PtcWriteScope.ALL)
    }

    fun canOverwrite(confirmOverwrite: Boolean): Boolean =
        overwritePlan && confirmOverwrite && allows("plan.addCharacterPlan")
}

/** Derive permissions from the current user text only. Never infer permission from tool arguments. */
object GsPtcWritePolicy {
    private val separator = Regex("""[，,。！？!?；;\n]|然后|并且|同时|并(?=保存|收藏|添加|加入|修改|覆盖)|\band\b""", RegexOption.IGNORE_CASE)
    private val plan = Regex("""养成计划|培养计划|养成清单|\b(?:build\s+)?plan\b""", RegexOption.IGNORE_CASE)
    private val team = Regex("""配队|队伍|阵容|组队|\bteam\b""", RegexOption.IGNORE_CASE)
    private val edit = Regex("""覆盖|修改|替换|更新|改成|改为|重写|\b(?:overwrite|modify|replace|update)\b""", RegexOption.IGNORE_CASE)
    private val save = Regex("""加入|添加|加进|加到|写进|写入|记进|记入|创建|新增|新建|保存|存进|存入|存到|存下|存这|存个|存起来|\b(?:add|save|write|create|bookmark)\b""", RegexOption.IGNORE_CASE)
    private val teamSave = Regex("""保存|存进|存入|存到|存下|存这|存个|存起来|写进|写入|记进|记入|\b(?:save|bookmark)\b""", RegexOption.IGNORE_CASE)
    private val favorite = Regex("""^(?:请|帮我|给我|替我|直接|麻烦|把这支队伍|把这个配队)*收藏|(?:配队|队伍|阵容)(?:给我|帮我)?收藏(?:起来|一下|了)$""")
    private val deny = Regex("""只看|查看|看看|查询|已保存|已收藏|如何|怎么|是否|能否|禁止|取消|暂缓|如果|假如|哪些|多少|行不行|怎么样|好不好|参考|吗$|修改记录|\b(?:not|never|don't|how|without|avoid)\b""", RegexOption.IGNORE_CASE)
    private val negative = Regex("""不要|别|无需|不用|先不|暂不|不能|不想|不准|不许|不""")

    fun authorize(userText: String): PtcWriteAuthorization {
        var build = false
        var teams = false
        var overwrite = false
        var denyPlans = false
        var denyTeams = false
        val clauses = userText.split(separator).map { it.trim() }.filter { it.isNotEmpty() }
        val wholeTextIsQuestion = (userText.contains('？') || userText.contains('?')) &&
            !userText.contains("收藏") && !teamSave.containsMatchIn(userText)
        for (clause in clauses) {
            if (deny.containsMatchIn(clause)) continue
            val hasPlan = plan.containsMatchIn(clause)
            val hasTeam = team.containsMatchIn(clause)
            // "保存不用班尼特的配队" is positive. Only negate a subsequent action.
            val negation = negative.find(clause)
            if (negation != null) {
                val suffix = clause.substring(negation.range.last + 1)
                if (save.containsMatchIn(suffix) || edit.containsMatchIn(suffix) || suffix.contains("收藏")) {
                    if (!hasPlan && !hasTeam) return PtcWriteAuthorization(PtcWriteScope.NONE, false)
                    if (hasPlan) denyPlans = true
                    if (hasTeam) denyTeams = true
                    continue
                }
            }
            val writePlan = save.containsMatchIn(clause) && !wholeTextIsQuestion
            val writeTeam = teamSave.containsMatchIn(clause) || favorite.containsMatchIn(clause)
            val modification = edit.containsMatchIn(clause) && !wholeTextIsQuestion
            if (hasPlan && !hasTeam && (writePlan || modification)) {
                build = true
                if (modification) overwrite = true
            }
            if (hasTeam && !hasPlan && writeTeam) teams = true
        }
        if (denyPlans) {
            build = false
            overwrite = false
        }
        if (denyTeams) teams = false
        val scope = when {
            build && teams -> PtcWriteScope.ALL
            build -> PtcWriteScope.BUILD_PLAN
            teams -> PtcWriteScope.TEAM_SAVE
            else -> PtcWriteScope.NONE
        }
        return PtcWriteAuthorization(scope, overwrite)
    }

    fun hasExplicitWriteIntent(userText: String): Boolean = authorize(userText).scope != PtcWriteScope.NONE

    internal fun requiredScope(toolName: String): PtcWriteScope = when (toolName.lowercase()) {
        "plan.addcharacterplan", "plan.addweaponplan" -> PtcWriteScope.BUILD_PLAN
        "team.save" -> PtcWriteScope.TEAM_SAVE
        else -> PtcWriteScope.NONE
    }

    fun isWriteTool(toolName: String): Boolean = requiredScope(toolName) != PtcWriteScope.NONE
}
