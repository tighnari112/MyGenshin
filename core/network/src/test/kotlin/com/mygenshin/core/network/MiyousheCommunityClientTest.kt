package com.mygenshin.core.network

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiyousheCommunityClientTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Test
    fun `cleanRichHtml strips HTML tags and preserves headings and paragraphs`() {
        val html = """
            <h2>一、核心机制</h2>
            <p>触发后造成<span style="color: rgb(2, 130, 104);">风元素伤害</span>，持续 8 秒。</p>
            <p>[图片]</p>
            <table><tr><td>等级</td><td>90级</td></tr><tr><td>系数</td><td>1446.85</td></tr></table>
        """.trimIndent()
        val cleaned = MiyousheCommunityClient.cleanRichHtml(html)
        assertTrue(cleaned.contains("一、核心机制"))
        assertTrue(cleaned.contains("触发后造成风元素伤害，持续 8 秒。"))
        assertTrue(cleaned.contains("1446.85"))
        assertFalse(cleaned.contains("<span"))
        assertFalse(cleaned.contains("[图片]"))
    }

    @Test
    fun `extractObcModulesText parses OBC entry_page modules JSON`() {
        val modulesJson = """
            [
              {
                "name": "文字说明",
                "components": [
                  {
                    "component_id": "collapse_panel",
                    "data": "{\"rich_text\":\"<p>「风元素」触及「冰元素」时触发反应。</p>\"}"
                  }
                ]
              },
              {
                "name": "基础信息",
                "components": [
                  {
                    "component_id": "baseInfo",
                    "data": "{\"list\":[{\"key\":\"类别\",\"value\":[\"元素反应\"]}]}"
                  }
                ]
              }
            ]
        """.trimIndent()
        val text = MiyousheCommunityClient.extractObcModulesText(json.parseToJsonElement(modulesJson).jsonArray, json)
        assertTrue(text.contains("## 文字说明"))
        assertTrue(text.contains("「风元素」触及「冰元素」时触发反应。"))
        assertTrue(text.contains("类别：元素反应"))
    }

    @Test
    fun `parseCommunityPostHits extracts post id, title, author, likes and snippet`() {
        val raw = """
            [
              {
                "post": {
                  "post_id": "78092595",
                  "subject": "深度实测解析",
                  "content": "<p>经过实测，该效果为独立乘区。</p>",
                  "created_at": 1760000000
                },
                "user": {"nickname": "考究作者"},
                "stat": {"like_num": 130, "reply_num": 42}
              }
            ]
        """.trimIndent()
        val hits = MiyousheCommunityClient.parseCommunityPostHits(json.parseToJsonElement(raw).jsonArray)
        assertEquals(1, hits.size)
        val hit = hits.single()
        assertEquals("78092595", hit.postId)
        assertEquals("深度实测解析", hit.title)
        assertEquals("考究作者", hit.author)
        assertEquals(130, hit.likes)
        assertEquals(42, hit.replies)
        assertTrue(hit.snippet.contains("独立乘区"))
    }

    @Test
    fun `sliceContent supports both offset pagination and keyword window extraction`() {
        val longText = buildString {
            repeat(60) { appendLine("普通段落内容第 $it 行，用于填充长度。") }
            appendLine("核心结论：实测每轮固定触发 12 次附着。")
            repeat(40) { appendLine("后续无关段落第 $it 行。") }
        }
        val kwSlice = MiyousheCommunityClient.sliceContent(longText, keyword = "实测 附着", offset = 0, maxChars = 600)
        assertTrue(kwSlice.truncated)
        assertTrue(kwSlice.text.contains("每轮固定触发 12 次附着"))

        val page1 = MiyousheCommunityClient.sliceContent(longText, keyword = "", offset = 0, maxChars = 400)
        assertTrue(page1.truncated)
        assertEquals(400, page1.nextOffset)
        val page2 = MiyousheCommunityClient.sliceContent(longText, keyword = "", offset = 400, maxChars = 400)
        assertEquals(400, page2.appliedOffset)
    }
}
