package com.mygenshin.core.genui.artifact

import com.mygenshin.core.model.GenUiArtifactSpec
import com.mygenshin.core.model.GenUiBudgetConfig
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Theme tokens converted from the live Miuix/Gs theme palette into CSS color strings
 * injected into an isolated L4 artifact document. All values are host-resolved hex colors,
 * never authored by the model.
 */
data class ArtifactThemeTokens(
    val isDark: Boolean,
    val surfaceHex: String,
    val surfaceContainerHex: String,
    val onSurfaceHex: String,
    val onSurfaceMutedHex: String,
    val primaryHex: String,
    val outlineHex: String,
    val errorHex: String,
)

data class ArtifactValidationResult(
    val ok: Boolean,
    val byteSize: Int,
    val warnings: List<String>,
    val blockingError: String? = null,
)

/**
 * Validator and document compiler for L4 on-demand WebView artifacts.
 *
 * SECURITY NOTE: The static keyword checks in [validate] are auxiliary hints only (useful for
 * diagnostics and surfacing intent to the user). The real defense-in-depth boundary is enforced
 * at runtime by [GenUiArtifactSheet]: strict CSP meta, virtual-host-only offline interception
 * returning `403` for all non-local/network requests, navigation lock-down, disabled file/content
 * access, disabled DOM/database storage, and zero privileged `@JavascriptInterface` bridges.
 */
object GenUiArtifactValidator {

    const val ARTIFACT_VIRTUAL_HOST = "artifact.local"
    const val ARTIFACT_BASE_URL = "https://artifact.local/"

    const val STRICT_CSP =
        "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:;"

    private val externalScriptRegex = Regex(
        pattern = """<\s*script\b[^>]*\bsrc\s*=\s*["']?\s*https?://""",
        option = RegexOption.IGNORE_CASE,
    )

    private val cssHexColorRegex = Regex("""#[0-9A-Fa-f]{3,8}""")

    fun validate(
        spec: GenUiArtifactSpec,
        budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
    ): ArtifactValidationResult {
        val html = spec.html
        val byteSize = html.toByteArray(Charsets.UTF_8).size
        val warnings = collectStaticWarnings(html)
        val blockingError = when {
            html.isBlank() -> "Artifact HTML 内容为空"
            byteSize > budget.maxArtifactHtmlBytes ->
                "Artifact HTML 体积 ${byteSize}B 超出上限 ${budget.maxArtifactHtmlBytes}B"
            else -> null
        }
        return ArtifactValidationResult(
            ok = blockingError == null,
            byteSize = byteSize,
            warnings = warnings,
            blockingError = blockingError,
        )
    }

    fun buildSandboxedDocument(
        spec: GenUiArtifactSpec,
        dataSnapshot: JsonObject,
        theme: ArtifactThemeTokens,
    ): String {
        val snapshotQuoted = encodeSnapshotForScript(dataSnapshot.toString())
        val surface = safeCssColor(theme.surfaceHex, "#111111")
        val surfaceContainer = safeCssColor(theme.surfaceContainerHex, "#1C1C1E")
        val onSurface = safeCssColor(theme.onSurfaceHex, "#F5F5F5")
        val onSurfaceMuted = safeCssColor(theme.onSurfaceMutedHex, "#A1A1AA")
        val primary = safeCssColor(theme.primaryHex, "#4C8DFF")
        val outline = safeCssColor(theme.outlineHex, "#48484A")
        val error = safeCssColor(theme.errorHex, "#FF453A")
        val themeName = if (theme.isDark) "dark" else "light"

        val documentHead = """
            <!doctype html>
            <html lang="zh-CN" data-theme="$themeName">
            <head>
              <meta charset="utf-8"/>
              <meta http-equiv="Content-Security-Policy" content="$STRICT_CSP"/>
              <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no"/>
              <style>
                :root {
                  color-scheme: $themeName;
                  --gs-surface: $surface;
                  --gs-surface-container: $surfaceContainer;
                  --gs-on-surface: $onSurface;
                  --gs-on-surface-muted: $onSurfaceMuted;
                  --gs-primary: $primary;
                  --gs-outline: $outline;
                  --gs-error: $error;
                }
                *, *::before, *::after { box-sizing: border-box; }
                html, body {
                  margin: 0;
                  padding: 12px;
                  background: var(--gs-surface);
                  color: var(--gs-on-surface);
                  font-family: -apple-system, BlinkMacSystemFont, "HarmonyOS Sans", "Noto Sans SC", "Noto Sans CJK SC", sans-serif;
                  font-size: 14px;
                  line-height: 1.55;
                  -webkit-text-size-adjust: 100%;
                  word-wrap: break-word;
                  overflow-wrap: anywhere;
                }
                h1 { font-size: 20px; line-height: 1.3; font-weight: 600; margin: 0 0 10px; }
                h2 { font-size: 17px; line-height: 1.35; font-weight: 600; margin: 0 0 8px; }
                h3 { font-size: 15px; line-height: 1.4; font-weight: 600; margin: 0 0 6px; }
                p { margin: 0 0 10px; }
                small, .gs-muted { color: var(--gs-on-surface-muted); }
                a { color: var(--gs-primary); }
                hr { border: 0; border-top: 1px solid var(--gs-outline); margin: 12px 0; }
                button, input, select, textarea { font: inherit; color: inherit; }
                code, pre {
                  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
                  font-size: 12.5px;
                }
                .gs-card {
                  background: var(--gs-surface-container);
                  border: 1px solid var(--gs-outline);
                  border-radius: 12px;
                  padding: 12px;
                }
                .gs-error { color: var(--gs-error); }
              </style>
            </head>
            <body>
              <script>
                window.__GS_DATA__ = Object.freeze(JSON.parse($snapshotQuoted));
              </script>
        """.trimIndent()
        return buildString {
            append(documentHead)
            append('\n')
            append(spec.html)
            append("\n</body>\n</html>\n")
        }
    }

    /**
     * Statically scans the artifact HTML for network/storage patterns. These warnings are
     * informational only; runtime CSP and WebView interception remain the authoritative defense.
     */
    private fun collectStaticWarnings(html: String): List<String> {
        val warnings = mutableListOf<String>()
        val lower = html.lowercase()
        if (externalScriptRegex.containsMatchIn(html)) {
            warnings.add("静态提示：检测到外部脚本引用 <script src=\"http…\">，运行时将被 CSP 与离线拦截阻断")
        }
        if (lower.contains("<iframe")) {
            warnings.add("静态提示：检测到 <iframe> 嵌入框架，运行时将被 CSP 阻断")
        }
        if (lower.contains("fetch(")) {
            warnings.add("静态提示：检测到 fetch( 网络请求，运行时将被离线拦截阻断")
        }
        if (lower.contains("xmlhttprequest")) {
            warnings.add("静态提示：检测到 XMLHttpRequest 网络请求，运行时将被离线拦截阻断")
        }
        if (lower.contains("websocket")) {
            warnings.add("静态提示：检测到 WebSocket 连接，运行时将被 CSP 与离线拦截阻断")
        }
        if (lower.contains("document.cookie")) {
            warnings.add("静态提示：检测到 document.cookie 访问，运行时存储已禁用")
        }
        return warnings
    }

    /**
     * Encodes the serialized snapshot as a JS string literal and escapes any `</` sequence so the
     * payload can never terminate the host `<script>` element. `\/` is a valid JSON escape that
     * decodes back to `/` inside `JSON.parse(...)`, preserving the original data exactly.
     */
    private fun encodeSnapshotForScript(snapshotJson: String): String =
        JsonPrimitive(snapshotJson).toString()
            .replace("</", "<\\/")
            .replace("<!--", "<\\!--")

    private fun safeCssColor(value: String, fallback: String): String {
        val trimmed = value.trim()
        return if (cssHexColorRegex.matches(trimmed)) trimmed else fallback
    }
}
