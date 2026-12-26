package com.mygenshin.feature.assistant

import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiContentBlock

object AssistantFollowUpAdvisor {
    private const val CONTINUE = "继续输出未完成的内容"

    private data class Topic(val keywords: List<String>, val prompts: List<String>)

    private val topics = listOf(
        Topic(
            listOf("配队", "阵容", "队伍", "队友", "循环", "手法", "组队", "队员", "gs-team"),
            listOf("这队怎么打循环", "缺人时能换谁", "全队充能要多少"),
        ),
        Topic(
            listOf("练度", "圣遗物", "词条", "配装", "面板", "双暴", "套装", "毕业"),
            listOf("优先换哪件圣遗物", "主副词条怎么选", "毕业面板要多少"),
        ),
        Topic(
            listOf("抽卡", "祈愿", "卡池", "保底", "原石", "垫抽", "抽取", "纠缠之缘", "抽数"),
            listOf("离保底还差多少抽", "还要攒多少原石", "命座和专武先抽哪个"),
        ),
        Topic(
            listOf("养成", "材料", "突破", "天赋书", "树脂", "摩拉", "周本", "秘境"),
            listOf("列出材料缺口", "每天该刷哪些秘境", "总共要花多少树脂"),
        ),
        Topic(
            listOf("伤害", "机制", "倍率", "乘区", "反应", "减抗", "公式", "增伤"),
            listOf("拆解伤害乘区", "算一下期望伤害", "哪个增益提升最大"),
        ),
    )
    private val general = listOf("下一步该做什么", "有更省资源的方案吗", "举个实战例子")
    private val fence = Regex("""(?m)^\s*(```|~~~)""")
    private val mathDelimiter = Regex("""(?<!\\)\$\$""")

    fun suggestFollowUps(
        lastUserText: String,
        lastAssistantMessage: AiChatMessage,
        finishReason: String? = null,
    ): List<String> {
        val answer = lastAssistantMessage.content.ifBlank {
            lastAssistantMessage.blocks.filterIsInstance<AiContentBlock.Markdown>().joinToString("\n") { it.text }
        }.trim()
        val unfinished = finishReason == "length" || looksUnfinished(answer)
        if (answer.isEmpty() && !unfinished) return emptyList()

        val question = lastUserText.filter(Char::isLetterOrDigit)
        // Prefer evidence in the reply. The question breaks ties and covers terse answers.
        val topic = topics.maxByOrNull { candidate ->
            candidate.keywords.sumOf { keyword ->
                (if (answer.contains(keyword)) 10 else 0) + (if (question.contains(keyword)) 1 else 0)
            }
        }?.takeIf { candidate -> candidate.keywords.any { it in answer || it in question } }
        return buildList {
            if (unfinished) add(CONTINUE)
            for (prompt in topic?.prompts.orEmpty() + general) {
                if (prompt in question) continue
                add(prompt)
                if (size == 3) break
            }
        }
    }

    private fun looksUnfinished(text: String): Boolean {
        if (text.isEmpty()) return false
        if (text.last() in "，、：,:(（【[{“" || text.endsWith("（已停止生成）")) return true
        if (fence.findAll(text).count() % 2 != 0 || mathDelimiter.findAll(text).count() % 2 != 0) return true
        return listOf("（）", "【】", "“”", "()", "[]").any { pair ->
            text.count { it == pair[0] } > text.count { it == pair[1] }
        }
    }
}
