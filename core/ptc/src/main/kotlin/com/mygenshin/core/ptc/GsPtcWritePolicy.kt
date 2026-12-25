package com.mygenshin.core.ptc

import java.util.Locale

/**
 * Runtime write-permission policy for PTC Agent tool calls.
 *
 * By default, the Agent is strictly read-only + confirmation cards. Active local writes
 * (adding a build plan or saving a team plan) are only unlocked when the user's current
 * prompt explicitly requests saving / adding / writing.
 */
object GsPtcWritePolicy {

    private val EXPLICIT_WRITE_PATTERNS = listOf(
        Regex("""(加入|添加|加进|加到|写进|写入|记进|记入|创建|新增|新建|保存|存进|存入|存到|存下|存这|存个|收藏).{0,12}(养成计划|培养计划|养成|计划|配队|队伍|收藏)"""),
        Regex("""(帮我|替我|给我|直接|请|麻烦|顺便).{0,6}(加入|添加|写入|保存|存一下|存下|存进|存到|存这个|存个|收藏|创建|建个|记一下)"""),
        Regex("""(把.{1,16}(加到|加入|加进|写进|存到|存进|存起来|保存到|收藏到|收藏了))"""),
        Regex("""\b(add|save|write|create|bookmark)\b.{0,24}\b(plan|build|team|collection)\b""", RegexOption.IGNORE_CASE),
    )

    private val NEGATED_WRITE_PATTERNS = listOf(
        Regex("""(不要|别|无需|不用|先不|暂不).{0,8}(加入|添加|加进|加到|写入|写进|保存|存进|存入|存到|存下|收藏|创建|建个|记入|记一下)"""),
        Regex("""(只看看|仅查看|先不存|先不加|暂不保存|不用保存|别保存|不要保存)"""),
    )

    fun hasExplicitWriteIntent(userText: String): Boolean {
        val text = userText.trim()
        if (text.isEmpty()) return false
        if (NEGATED_WRITE_PATTERNS.any { it.containsMatchIn(text) }) return false
        return EXPLICIT_WRITE_PATTERNS.any { it.containsMatchIn(text) }
    }

    fun isWriteTool(toolName: String): Boolean = when (toolName.lowercase(Locale.ROOT)) {
        "plan.addcharacterplan",
        "plan.addweaponplan",
        "team.save" -> true
        else -> false
    }
}
