package com.mygenshin.feature.assistant

import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiContentBlock
import com.mygenshin.core.model.AiMessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantFollowUpAdvisorTest {
    private val message = AiChatMessage("reply", "session", AiMessageRole.ASSISTANT, "")

    private fun suggest(answer: String, question: String = "", reason: String? = null): List<String> =
        AssistantFollowUpAdvisor.suggestFollowUps(question, message.copy(content = answer), reason)

    @Test
    fun lengthTakesPrecedenceEvenAfterPunctuation() {
        val result = suggest("这是第一套配队。", reason = "length")
        assertEquals("继续输出未完成的内容", result.first())
        assertTrue(result.any { "循环" in it })
    }

    @Test
    fun detectsUnclosedFenceFormulaAndParenthesis() {
        for (text in listOf("```js\nreturn 1", "$$ x = y", "推荐这队（适合对群", "接下来，")) {
            assertEquals("继续输出未完成的内容", suggest(text).first())
        }
        assertTrue("继续输出未完成的内容" !in suggest("```js\nreturn 1\n```"))
    }

    @Test
    fun teamPromptsIncludeRotationAndSubstitutes() {
        val result = suggest("推荐这套配队，队友选行秋。")
        assertTrue(result.any { "循环" in it })
        assertTrue(result.any { "换谁" in it })
    }

    @Test
    fun artifactsTakePriorityOverEarlierTopic() {
        assertTrue(suggest("圣遗物双暴词条不足。", "抽卡规划").any { "词条" in it })
    }

    @Test
    fun gachaUsesBudgetAndPity() {
        val result = suggest("角色卡池保底快到了，先攒原石。")
        assertTrue(result.any { "原石" in it })
        assertTrue(result.any { "保底" in it })
    }

    @Test
    fun materialsSuggestFarming() {
        assertTrue(suggest("突破材料还差经验书和摩拉。").any { "树脂" in it })
    }

    @Test
    fun mechanicsUseVisibleMarkdownBlocks() {
        val result = AssistantFollowUpAdvisor.suggestFollowUps(
            "",
            message.copy(blocks = listOf(AiContentBlock.Reasoning("配队"), AiContentBlock.Markdown("增伤乘区。"))),
        )
        assertTrue(result.any { "伤害" in it })
    }

    @Test
    fun avoidsRepeatingQuestionAndKeepsPromptsShort() {
        val result = suggest("配队手法见上。", "请问，这队 怎么打循环？")
        assertTrue("这队怎么打循环" !in result)
        assertTrue(result.size in 2..3 && result.all { it.length in 1..14 })
        assertEquals(result.distinct(), result)
    }

    @Test
    fun emptyAnswerOnlyOffersExplicitContinuation() {
        assertTrue(suggest("  ", "配队").isEmpty())
        assertEquals("继续输出未完成的内容", suggest("", reason = "length").first())
    }
}
