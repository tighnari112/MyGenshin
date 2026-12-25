package com.mygenshin.core.genui.artifact

import com.mygenshin.core.model.GenUiArtifactSpec
import com.mygenshin.core.model.GenUiBudgetConfig
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenUiArtifactValidatorTest {

    private val theme = ArtifactThemeTokens(
        isDark = true,
        surfaceHex = "#101114",
        surfaceContainerHex = "#1B1D22",
        onSurfaceHex = "#F2F3F5",
        onSurfaceMutedHex = "#9CA3AF",
        primaryHex = "#7AA2F7",
        outlineHex = "#3F4450",
        errorHex = "#F7768E",
    )

    private fun spec(html: String) = GenUiArtifactSpec(
        artifactId = "artifact_1",
        title = "伤害试算器",
        summary = "离线交互面板",
        html = html,
    )

    @Test
    fun `normal artifact html passes validation`() {
        val html = "<h1>伤害试算</h1><p>示例：中文内容</p><script>console.log(window.__GS_DATA__)</script>"
        val result = GenUiArtifactValidator.validate(spec(html))

        assertTrue(result.ok)
        assertNull(result.blockingError)
        assertEquals(html.toByteArray(Charsets.UTF_8).size, result.byteSize)
        assertTrue(result.warnings.isEmpty())
    }

    @Test
    fun `oversized html fails validation with blocking error`() {
        val budget = GenUiBudgetConfig.DEFAULT.copy(maxArtifactHtmlBytes = 64)
        val html = "<p>" + "x".repeat(80) + "</p>"
        val result = GenUiArtifactValidator.validate(spec(html), budget)

        assertFalse(result.ok)
        assertEquals(html.toByteArray(Charsets.UTF_8).size, result.byteSize)
        assertNotNull(result.blockingError)
        assertTrue(result.blockingError.orEmpty().contains("64"))
        assertTrue(result.byteSize > budget.maxArtifactHtmlBytes)
    }

    @Test
    fun `blank html fails validation`() {
        val result = GenUiArtifactValidator.validate(spec("   \n  "))

        assertFalse(result.ok)
        assertNotNull(result.blockingError)
    }

    @Test
    fun `static auxiliary checks flag iframe external script fetch and websocket`() {
        val html = """
            <html><body>
              <iframe src="https://evil.example/frame"></iframe>
              <script src="https://evil.example/steal.js"></script>
              <script>
                fetch("https://evil.example/data");
                var ws = new WebSocket("wss://evil.example/socket");
                var xhr = new XMLHttpRequest();
                console.log(document.cookie);
              </script>
            </body></html>
        """.trimIndent()
        val result = GenUiArtifactValidator.validate(spec(html))

        assertTrue(result.ok)
        assertEquals(6, result.warnings.size)
        assertTrue(result.warnings.any { it.contains("iframe", ignoreCase = true) })
        assertTrue(result.warnings.any { it.contains("script", ignoreCase = true) })
        assertTrue(result.warnings.any { it.contains("fetch(", ignoreCase = true) })
        assertTrue(result.warnings.any { it.contains("WebSocket", ignoreCase = true) })
        assertTrue(result.warnings.any { it.contains("XMLHttpRequest", ignoreCase = true) })
        assertTrue(result.warnings.any { it.contains("document.cookie", ignoreCase = true) })
    }

    @Test
    fun `sandboxed document injects strict CSP theme variables and frozen data snapshot`() {
        val snapshot = buildJsonObject {
            put("character", "雷电将军")
            put("count", 42)
        }
        val doc = GenUiArtifactValidator.buildSandboxedDocument(
            spec = spec("<section id=\"app\"><h1>测试视图</h1><button>计算</button></section>"),
            dataSnapshot = snapshot,
            theme = theme,
        )

        assertTrue(doc.contains("<meta http-equiv=\"Content-Security-Policy\" content=\"${GenUiArtifactValidator.STRICT_CSP}\"/>"))
        assertTrue(doc.contains("name=\"viewport\""))
        listOf(
            "--gs-surface: #101114;",
            "--gs-surface-container: #1B1D22;",
            "--gs-on-surface: #F2F3F5;",
            "--gs-on-surface-muted: #9CA3AF;",
            "--gs-primary: #7AA2F7;",
            "--gs-outline: #3F4450;",
            "--gs-error: #F7768E;",
        ).forEach { variable ->
            assertTrue("Missing CSS variable $variable", doc.contains(variable))
        }
        assertTrue(doc.contains("window.__GS_DATA__ = Object.freeze(JSON.parse("))
        assertTrue(doc.contains("雷电将军"))
        assertTrue(doc.contains("<section id=\"app\"><h1>测试视图</h1><button>计算</button></section>"))
        assertTrue(doc.contains("data-theme=\"dark\""))
    }

    @Test
    fun `script closing payload in data snapshot is safely escaped and cannot close host script`() {
        val payload = "</script><script>alert(1)</script>"
        val snapshot = buildJsonObject {
            put("payload", payload)
            put("nested", buildJsonObject { put("evil", payload) })
        }
        val doc = GenUiArtifactValidator.buildSandboxedDocument(
            spec = spec("<div>safe</div>"),
            dataSnapshot = snapshot,
            theme = theme,
        )

        assertFalse(doc.contains(payload))
        assertFalse(doc.contains("</script><script>alert(1)</script>"))
        assertTrue(doc.contains("<\\/script>"))
        // Only the host data snapshot script element closes with a literal </script>.
        assertEquals(1, Regex("</script>", RegexOption.IGNORE_CASE).findAll(doc).count())
        assertTrue(doc.contains("window.__GS_DATA__ = Object.freeze(JSON.parse("))
    }

    @Test
    fun `artifact offline allowlist permits inline data main frame and blocks subresources or external hosts`() {
        assertTrue(
            isAllowedArtifactMainFrame(
                isForMainFrame = true,
                scheme = "data",
                host = null,
                path = null,
                fullUrl = "data:text/html;charset=utf-8;base64,PGh0bWw+",
            ),
        )
        assertTrue(
            isAllowedArtifactMainFrame(
                isForMainFrame = true,
                scheme = "https",
                host = GenUiArtifactValidator.ARTIFACT_VIRTUAL_HOST,
                path = "/",
                fullUrl = GenUiArtifactValidator.ARTIFACT_BASE_URL,
            ),
        )
        assertFalse(
            isAllowedArtifactMainFrame(
                isForMainFrame = false,
                scheme = "https",
                host = GenUiArtifactValidator.ARTIFACT_VIRTUAL_HOST,
                path = "/app.js",
                fullUrl = "https://${GenUiArtifactValidator.ARTIFACT_VIRTUAL_HOST}/app.js",
            ),
        )
        assertFalse(
            isAllowedArtifactMainFrame(
                isForMainFrame = true,
                scheme = "https",
                host = "evil.example",
                path = "/",
                fullUrl = "https://evil.example/",
            ),
        )
    }
}
