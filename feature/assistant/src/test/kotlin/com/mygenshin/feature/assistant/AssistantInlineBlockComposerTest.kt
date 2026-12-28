package com.mygenshin.feature.assistant

import com.mygenshin.core.model.AiContentBlock
import com.mygenshin.core.model.GenUiSurfaceRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantInlineBlockComposerTest {

    private fun fakeSurface(id: String) = GenUiSurfaceRecord(
        surfaceId = id,
        sessionId = "s1",
        messageId = "msg1",
    )

    @Test
    fun `interleaves inline ui anchors inside markdown prose without duplicating top SurfaceRef`() {
        val chart = fakeSurface("msg1_dps_chart")
        val calc = fakeSurface("msg1_sandbox")
        val blocks = listOf(
            AiContentBlock.SurfaceRef("msg1_dps_chart"),
            AiContentBlock.SurfaceRef("msg1_sandbox"),
            AiContentBlock.Markdown(
                "先看团队输出占比：\n\n[[ui:dps_chart]]\n\n接下来你可以拖动下方滑块试算充能：\n\n[[ui:sandbox]]\n\n总结：优先拉满星扩散。",
            ),
        )

        val composed = AssistantInlineBlockComposer.compose(
            blocks = blocks,
            surfacesById = mapOf(chart.surfaceId to chart, calc.surfaceId to calc),
            messageId = "msg1",
        )

        assertEquals(5, composed.size)
        assertEquals(InterleavedAssistantBlock.Markdown("先看团队输出占比："), composed[0])
        assertEquals(InterleavedAssistantBlock.Surface(chart), composed[1])
        assertEquals(InterleavedAssistantBlock.Markdown("接下来你可以拖动下方滑块试算充能："), composed[2])
        assertEquals(InterleavedAssistantBlock.Surface(calc), composed[3])
        assertEquals(InterleavedAssistantBlock.Markdown("总结：优先拉满星扩散。"), composed[4])
    }

    @Test
    fun `preserves unanchored legacy surfaces and strips partial streaming anchors`() {
        val legacy = fakeSurface("msg1_legacy_card")
        val blocks = listOf(
            AiContentBlock.SurfaceRef("msg1_legacy_card"),
            AiContentBlock.Markdown("正在分析中 [[ui:next_ch"),
        )

        val composed = AssistantInlineBlockComposer.compose(
            blocks = blocks,
            surfacesById = mapOf(legacy.surfaceId to legacy),
            messageId = "msg1",
            isStreaming = true,
        )

        assertEquals(2, composed.size)
        assertEquals(InterleavedAssistantBlock.Surface(legacy), composed[0])
        assertEquals(InterleavedAssistantBlock.Markdown("正在分析中"), composed[1])
        assertTrue((composed[1] as InterleavedAssistantBlock.Markdown).text.none { it == '[' })
    }
}
