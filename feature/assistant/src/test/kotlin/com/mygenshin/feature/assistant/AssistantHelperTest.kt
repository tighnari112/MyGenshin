package com.mygenshin.feature.assistant

import com.mygenshin.core.model.AiChatMessage
import com.mygenshin.core.model.AiContentBlock
import com.mygenshin.core.model.AiContextChip
import com.mygenshin.core.model.AiMessageRole
import com.mygenshin.core.model.AiTeamMemberSuggestion
import com.mygenshin.core.model.AiToolCallTrace
import com.mygenshin.core.model.Rarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantHelperTest {
    @Test
    fun regenerateSkipsInternalBlocksAndAcceptsVisibleReplies() {
        val user = AiChatMessage("q", "session", AiMessageRole.USER, "问题")
        val steps = listOf(AiContentBlock.Reasoning("分析"), AiContentBlock.ToolCall("trace"))
        val reply = AiChatMessage("a", "session", AiMessageRole.ASSISTANT, "", blocks = steps)
        val state = AssistantUiState(messages = listOf(user, reply))
        assertNull(state.regeneratableReplyId())
        val visible = reply.copy(id = "visible", blocks = steps + AiContentBlock.Markdown("答案"))
        assertEquals("visible", state.copy(messages = listOf(user, visible, reply)).regeneratableReplyId())
    }

    @Test
    fun regenerateOnlyTargetsLatestAnsweredPrompt() {
        val user = AiChatMessage("q", "session", AiMessageRole.USER, "问题")
        val reply = AiChatMessage("a", "session", AiMessageRole.ASSISTANT, "回复")
        val state = AssistantUiState(messages = listOf(user, reply, reply.copy(id = "retry")))
        assertEquals("retry", state.regeneratableReplyId())
        assertNull(state.copy(isStreaming = true).regeneratableReplyId())
        assertNull(state.copy(isLoadingMessages = true).regeneratableReplyId())
        assertNull(state.copy(messages = state.messages + user.copy(id = "q2")).regeneratableReplyId())
        assertNull(state.copy(messages = listOf(user, reply.copy(content = " "))).regeneratableReplyId())
        assertNull(state.copy(messages = listOf(reply)).regeneratableReplyId())
    }


    @Test
    fun `toggleContextChip adds and removes chips without duplicates`() {
        val empty = emptyList<AiContextChip>()
        val withBox = toggleContextChip(empty, AiContextChip.MyBox)
        assertEquals(listOf<AiContextChip>(AiContextChip.MyBox), withBox)

        val withoutBox = toggleContextChip(withBox, AiContextChip.MyBox)
        assertTrue(withoutBox.isEmpty())

        val withAbyss = toggleContextChip(withBox, AiContextChip.CurrentAbyss)
        assertEquals(listOf<AiContextChip>(AiContextChip.MyBox, AiContextChip.CurrentAbyss), withAbyss)

        val toggledOff = toggleContextChip(withAbyss, AiContextChip.MyBox)
        assertEquals(listOf<AiContextChip>(AiContextChip.CurrentAbyss), toggledOff)
    }

    @Test
    fun `addCharacterContextChip deduplicates by character id and preserves base chips`() {
        val base = listOf<AiContextChip>(AiContextChip.MyBox, AiContextChip.BuildPlans)
        val withRaiden = addCharacterContextChip(
            current = base,
            chip = AiContextChip.Character("10000052", "雷电将军"),
        )
        assertEquals(
            base + AiContextChip.Character("10000052", "雷电将军"),
            withRaiden,
        )

        val renamed = addCharacterContextChip(
            current = withRaiden,
            chip = AiContextChip.Character("10000052", "雷神"),
        )
        assertEquals(base + AiContextChip.Character("10000052", "雷神"), renamed)

        val withXingqiu = addCharacterContextChip(
            current = renamed,
            chip = AiContextChip.Character("10000025", "行秋"),
        )
        assertEquals(4, withXingqiu.size)
        assertEquals("行秋", (withXingqiu.last() as AiContextChip.Character).characterName)
        assertEquals(1, withXingqiu.count { it is AiContextChip.Character && it.characterId == "10000052" })
    }

    @Test
    fun `removeContextChip removes only the matching chip`() {
        val character = AiContextChip.Character("10000025", "行秋")
        val current = listOf<AiContextChip>(AiContextChip.MyBox, character, AiContextChip.CurrentAbyss)
        val removed = removeContextChip(current, character)
        assertEquals(listOf<AiContextChip>(AiContextChip.MyBox, AiContextChip.CurrentAbyss), removed)
        assertEquals(current, removeContextChip(current, AiContextChip.Character("10000023", "香菱")))
    }

    @Test
    fun `applyScenarioContextChips preselects scenario chips and keeps character chips`() {
        val current = listOf<AiContextChip>(
            AiContextChip.MyBox,
            AiContextChip.BuildPlans,
            AiContextChip.Character("10000025", "行秋"),
        )

        val abyss = applyScenarioContextChips(current, AssistantScenario.ABYSS_TEAM)
        assertEquals(
            listOf<AiContextChip>(
                AiContextChip.MyBox,
                AiContextChip.CurrentAbyss,
                AiContextChip.Character("10000025", "行秋"),
            ),
            abyss,
        )

        val nextBuild = applyScenarioContextChips(current, AssistantScenario.NEXT_BUILD)
        assertEquals(
            listOf<AiContextChip>(
                AiContextChip.MyBox,
                AiContextChip.BuildPlans,
                AiContextChip.Character("10000025", "行秋"),
            ),
            nextBuild,
        )

        val wish = applyScenarioContextChips(abyss, AssistantScenario.WISH_PLANNING)
        assertEquals(
            listOf<AiContextChip>(
                AiContextChip.MyBox,
                AiContextChip.Character("10000025", "行秋"),
            ),
            wish,
        )

        val generic = applyScenarioContextChips(current, AssistantScenario.GENERIC_TEAM)
        assertEquals(listOf<AiContextChip>(AiContextChip.Character("10000025", "行秋")), generic)

        assertEquals(listOf(AiContextChip.MyBox, AiContextChip.CurrentAbyss), AssistantScenario.ABYSS_TEAM.contextChips)
        assertEquals(listOf(AiContextChip.MyBox, AiContextChip.BuildPlans), AssistantScenario.NEXT_BUILD.contextChips)
        assertEquals(listOf(AiContextChip.MyBox), AssistantScenario.WISH_PLANNING.contextChips)
        assertTrue(AssistantScenario.GENERIC_TEAM.contextChips.isEmpty())
    }

    @Test
    fun `cleanAssistantMarkdown removes bold and heading markers and normalizes spacing`() {
        val raw = "### 配队思路\n\n**核心**：雷神 + 行秋\n\n\n\n- 第一点\n- 第二点"
        val cleaned = cleanAssistantMarkdown(raw)
        assertEquals(
            "配队思路\n\n核心：雷神 + 行秋\n\n• 第一点\n• 第二点",
            cleaned,
        )
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("###"))
        assertEquals("", cleanAssistantMarkdown("   \n  "))
    }

    @Test
    fun `cleanAssistantMarkdown keeps plain text untouched`() {
        val plain = "第一段\n\n第二段 · 正常文本"
        assertEquals(plain, cleanAssistantMarkdown(plain))
    }

    @Test
    fun `toolStepsSummary reflects running and finished states`() {
        assertTrue(toolStepsSummary(emptyList()).isEmpty())

        val running = listOf(
            AiToolCallTrace(
                id = "trace-1",
                toolName = "get_user_box",
                displayTitle = "查询我的角色 Box",
                isRunning = true,
            ),
        )
        assertEquals("正在调用…", toolStepsSummary(running))

        val done = listOf(
            running.first().copy(isRunning = false, resultSummary = "共 14 名角色"),
            AiToolCallTrace(
                id = "trace-2",
                toolName = "query_wiki",
                displayTitle = "查询本地原神图鉴",
                resultSummary = "命中 4 条",
            ),
        )
        assertEquals("已调用 2 项本地工具（点击展开）", toolStepsSummary(done))
    }

    @Test
    fun `teamPlanKey matches suggestions and saved plans with the same team`() {
        assertEquals(
            teamPlanKey("雷国变体", listOf("雷电将军", "行秋")),
            teamPlanKey(" 雷国变体 ", listOf(" 雷电将军", "行秋 ")),
        )
        assertFalse(
            teamPlanKey("雷国变体", listOf("雷电将军", "行秋")) ==
                teamPlanKey("雷国变体", listOf("雷电将军", "香菱")),
        )
    }

    @Test
    fun `memberSummaryLine joins role weapon and artifact and returns null when empty`() {
        val full = AiTeamMemberSuggestion(
            name = "雷电将军",
            roleLabel = "主C",
            weaponName = "薙草之稻光",
            artifactSet = "绝缘之旗印",
            rarity = Rarity.FIVE,
        )
        assertEquals(
            "雷电将军 · 主C · 武器：薙草之稻光 · 圣遗物：绝缘之旗印",
            memberSummaryLine(full),
        )
        assertNull(memberSummaryLine(AiTeamMemberSuggestion(name = "空位")))
        assertEquals(
            "行秋 · 后台挂水",
            memberSummaryLine(AiTeamMemberSuggestion(name = "行秋", roleLabel = "后台挂水")),
        )
    }
}
