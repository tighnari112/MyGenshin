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
    fun `preserves LaTeX backslashes and parses inline math inside Markdown tables`() {
        val md = """
            | 乘区 | 取值 | 来源 |
            | --- | --- | --- |
            | 有效系数 | ${'$'}0.75 \times 1.10 \times 1.14 \approx 1.0024${'$'} | 安娜 +10% |
            | EM 区 | ${'$'}1 + \frac{6 \times 302}{2302} = 1.787${'$'} | 精通 277 |
            | 绝对值 | ${'$'}|x| = 1${'$'} \| 说明 | 测试 |
            | 括号公式 | \(\alpha + \beta\) & ${'$'}${'$'}a^2 + b^2${'$'}${'$'} | 混合 |
        """.trimIndent()

        val blocks = RichMarkdownParser.parse(md)
        val table = blocks.single() as RichBlock.Table
        assertEquals(4, table.rows.size)

        val row0Math = table.rows[0][1].filterIsInstance<RichInline.InlineMath>().single()
        assertEquals("""0.75 \times 1.10 \times 1.14 \approx 1.0024""", row0Math.latex)

        val row1Math = table.rows[1][1].filterIsInstance<RichInline.InlineMath>().single()
        assertEquals("""1 + \frac{6 \times 302}{2302} = 1.787""", row1Math.latex)

        // Pipe inside $...$ does not split columns, and \| unescapes to a literal pipe
        assertEquals(3, table.rows[2].size)
        val row2Math = table.rows[2][1].filterIsInstance<RichInline.InlineMath>().single()
        assertEquals("|x| = 1", row2Math.latex)
        assertTrue(table.rows[2][1].filterIsInstance<RichInline.Text>().any { it.text.contains("| 说明") })

        // Both \(...\) and $$...$$ inside table cells parse as InlineMath
        val row3Maths = table.rows[3][1].filterIsInstance<RichInline.InlineMath>()
        assertEquals(listOf("""\alpha + \beta""", "a^2 + b^2"), row3Maths.map { it.latex })
    }

    @Test
    fun `recovers glued Markdown heading after sentence punctuation while leaving code untouched`() {
        val md = """
            我先确认一下「薇沃旅冰」这四位分别是谁，再拉取你的真实面板做分析。## 一、先说结论
            正文内容继续。

            ```kotlin
            val comment = "做分析。## 不是标题"
            ```
        """.trimIndent()

        val blocks = RichMarkdownParser.parse(md)
        assertEquals(4, blocks.size)
        assertTrue(blocks[0] is RichBlock.Paragraph)
        val heading = blocks[1] as RichBlock.Heading
        assertEquals(2, heading.level)
        assertEquals("一、先说结论", (heading.inlines.single() as RichInline.Text).text)
        assertTrue(blocks[2] is RichBlock.Paragraph)
        val code = blocks[3] as RichBlock.CodeBlock
        assertTrue(code.code.contains("做分析。## 不是标题"))
    }

    @Test
    fun `native inline LaTeX formatter handles 1D expressions natively and routes 2D expressions to KaTeX`() {
        assertFalse(NativeInlineLatexFormatter.requiresKatexWebView("""0.75 \times 1.10 \approx 1.0024"""))
        assertFalse(NativeInlineLatexFormatter.requiresKatexWebView("""1 + 0.898 \times 2.423 = 3.176"""))
        assertFalse(NativeInlineLatexFormatter.requiresKatexWebView("""\Delta\text{DPS} = +15\%"""))
        assertFalse(NativeInlineLatexFormatter.requiresKatexWebView("""C_r \cdot C_d + x^2"""))

        assertEquals("0.75 × 1.10 ≈ 1.0024", NativeInlineLatexFormatter.formatPlain("""0.75 \times 1.10 \approx 1.0024"""))
        assertEquals("1 + 0.898 × 2.423 = 3.176", NativeInlineLatexFormatter.formatPlain("""1 + 0.898 \times 2.423 = 3.176"""))
        assertEquals("ΔDPS = +15%", NativeInlineLatexFormatter.formatPlain("""\Delta\text{DPS} = +15\%"""))

        assertTrue(NativeInlineLatexFormatter.requiresKatexWebView("""1 + \frac{6 \times 302}{2302} = 1.787"""))
        assertTrue(NativeInlineLatexFormatter.requiresKatexWebView("""\sqrt{a^2 + b^2}"""))
        assertTrue(NativeInlineLatexFormatter.requiresKatexWebView("""\sum_{i=1}^{n} x_i"""))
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

    @Test
    fun `rejects non-https hrefs and handles deeply nested inline tags without stack overflow`() {
        val md = """<a href="javascript:alert(1)">XSS</a> <a href="http://plain.example">HTTP</a> <a href="https://example.com">OK</a>"""
        val blocks = RichMarkdownParser.parse(md)
        val para = blocks.single() as RichBlock.Paragraph
        val links = para.inlines.filterIsInstance<RichInline.Link>()
        assertEquals(1, links.size)
        assertEquals("https://example.com", links.single().url)

        val deep = "<b>".repeat(120) + "safe" + "</b>".repeat(120)
        val deepBlocks = RichMarkdownParser.parse(deep)
        assertTrue(deepBlocks.isNotEmpty())
    }
}
