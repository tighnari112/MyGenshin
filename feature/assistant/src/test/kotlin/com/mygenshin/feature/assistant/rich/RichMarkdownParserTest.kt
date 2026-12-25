package com.mygenshin.feature.assistant.rich

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RichMarkdownParserTest {

    @Test
    fun `parses GFM headings, task lists, blockquotes, and aligned tables`() {
        val md = """
            ## 雷国循环分析

            > 核心要点：**先开班尼特Q**再锁面板。

            - [x] 雷神开 E
            - [ ] 香菱开 Q

            | 角色 | 充能建议 | 圣遗物 |
            | :--- | :---: | ---: |
            | 雷电将军 | 270% | 绝缘 4 |
            | 香菱 | 220% | 绝缘 4 |
        """.trimIndent()

        val blocks = RichMarkdownParser.parse(md)
        assertTrue(blocks[0] is RichBlock.Heading)
        assertEquals(2, (blocks[0] as RichBlock.Heading).level)

        assertTrue(blocks[1] is RichBlock.BlockQuote)
        val list = blocks[2] as RichBlock.ListBlock
        assertFalse(list.ordered)
        assertEquals(2, list.items.size)
        assertEquals(true, list.items[0].checked)
        assertEquals(false, list.items[1].checked)

        val table = blocks[3] as RichBlock.Table
        assertEquals(3, table.headers.size)
        assertEquals(listOf(TableAlignment.Left, TableAlignment.Center, TableAlignment.Right), table.alignments)
        assertEquals(2, table.rows.size)
    }

    @Test
    fun `parses display and inline LaTeX while ignoring currency values`() {
        val md = """
            期望伤害公式为 ${'$'}D = A \times (1 + C_r \cdot C_d)${'$'}，氪金成本约 ${'$'}50 左右。

            ${'$'}${'$'}
            \text{Damage} = \frac{\text{ATK} \times M}{1 + \text{DEF}}
            ${'$'}${'$'}
        """.trimIndent()

        val blocks = RichMarkdownParser.parse(md)
        assertEquals(2, blocks.size)

        val para = blocks[0] as RichBlock.Paragraph
        val mathInlines = para.inlines.filterIsInstance<RichInline.InlineMath>()
        assertEquals(1, mathInlines.size)
        assertEquals("""D = A \times (1 + C_r \cdot C_d)""", mathInlines[0].latex)

        val displayMath = blocks[1] as RichBlock.MathBlock
        assertTrue(displayMath.isClosed)
        assertTrue(displayMath.latex.contains("""\frac"""))
    }

    @Test
    fun `parses valid JSON into JsonTreeBlock and falls back to CodeBlock while streaming`() {
        val closedJson = """
            ```json
            {"name": "雷电将军", "level": 90, "crit": [72.5, 165.0]}
            ```
        """.trimIndent()
        val closedBlocks = RichMarkdownParser.parse(closedJson, isStreaming = false)
        assertTrue(closedBlocks.single() is RichBlock.JsonTreeBlock)

        val streamingJson = """
            ```json
            {"name": "雷电将军", "level":
        """.trimIndent()
        val streamingBlocks = RichMarkdownParser.parse(streamingJson, isStreaming = true)
        val code = streamingBlocks.single() as RichBlock.CodeBlock
        assertFalse(code.isClosed)
    }

    @Test
    fun `parses Mermaid, SVG, Image, and safe HTML subset while stripping script tags`() {
        val md = """
            <script>alert('xss')</script>
            ```mermaid
            graph LR
              A[雷神E] --> B[班尼特Q]
            ```

            <svg width="24" height="24"><circle cx="12" cy="12" r="10"/></svg>

            ![原神封面](https://example.com/banner.png)

            <details>
              <summary>展开详细倍率</summary>
              <p><b>梦想一刀</b>：<u>721.4%</u> <mark>雷伤</mark> H<sup>2</sup>O</p>
            </details>
        """.trimIndent()

        val blocks = RichMarkdownParser.parse(md)
        assertTrue(blocks.any { it is RichBlock.MermaidBlock })
        assertTrue(blocks.any { it is RichBlock.SvgBlock })
        val img = blocks.filterIsInstance<RichBlock.ImageBlock>().single()
        assertEquals("https://example.com/banner.png", img.url)
        assertEquals("原神封面", img.alt)

        val details = blocks.filterIsInstance<RichBlock.DetailsBlock>().single()
        assertEquals("展开详细倍率", details.summary)
        assertTrue(details.innerBlocks.isNotEmpty())
        assertFalse(blocks.toString().contains("alert('xss')"))
    }

    @Test
    fun `parses single-line and multi-line bracket display LaTeX and inline paren LaTeX`() {
        val md = """
            行内公式 \(E = mc^2\) 正常解析。

            \[ \text{DMG} = A \times B \]

            \[
            \frac{190}{190 + L + 100}
            \]
        """.trimIndent()

        val blocks = RichMarkdownParser.parse(md)
        assertEquals(3, blocks.size)

        val para = blocks[0] as RichBlock.Paragraph
        val inlineMath = para.inlines.filterIsInstance<RichInline.InlineMath>().single()
        assertEquals("E = mc^2", inlineMath.latex)

        val singleLineMath = blocks[1] as RichBlock.MathBlock
        assertTrue(singleLineMath.isClosed)
        assertEquals("""\text{DMG} = A \times B""", singleLineMath.latex)

        val multiLineMath = blocks[2] as RichBlock.MathBlock
        assertTrue(multiLineMath.isClosed)
        assertEquals("""\frac{190}{190 + L + 100}""", multiLineMath.latex)
    }

    @Test
    fun `offline rich main-frame allowlist permits inline data document and rejects external origins`() {
        assertTrue(
            isAllowedOfflineRichMainFrame(
                isForMainFrame = true,
                scheme = "data",
                host = null,
                path = null,
                fullUrl = "data:text/html;charset=utf-8;base64,PGh0bWw+",
            ),
        )
        assertTrue(
            isAllowedOfflineRichMainFrame(
                isForMainFrame = true,
                scheme = "https",
                host = "rich.local",
                path = "/",
                fullUrl = "https://rich.local/",
            ),
        )
        assertTrue(
            isAllowedOfflineRichMainFrame(
                isForMainFrame = true,
                scheme = "about",
                host = null,
                path = "blank",
                fullUrl = "about:blank",
            ),
        )
        // Subresources and external URLs must never bypass asset/403 enforcement.
        assertFalse(
            isAllowedOfflineRichMainFrame(
                isForMainFrame = false,
                scheme = "data",
                host = null,
                path = null,
                fullUrl = "data:text/html;base64,abc",
            ),
        )
        assertFalse(
            isAllowedOfflineRichMainFrame(
                isForMainFrame = true,
                scheme = "https",
                host = "evil.example",
                path = "/",
                fullUrl = "https://evil.example/",
            ),
        )
        assertFalse(
            isAllowedOfflineRichMainFrame(
                isForMainFrame = true,
                scheme = "https",
                host = "rich.local",
                path = "/katex/katex.min.js",
                fullUrl = "https://rich.local/katex/katex.min.js",
            ),
        )
    }
}
