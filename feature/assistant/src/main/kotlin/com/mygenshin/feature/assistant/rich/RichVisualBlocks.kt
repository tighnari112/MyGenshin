package com.mygenshin.feature.assistant.rich

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.svg.SvgDecoder
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.ui.gsDialogSurface
import kotlinx.coroutines.delay
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.ByteArrayInputStream
import java.util.Locale

private const val RICH_VIRTUAL_HOST = "rich.local"
private const val RICH_BASE_URL = "https://$RICH_VIRTUAL_HOST/"

private fun Color.toCssHex(): String {
    val rgb = toArgb() and 0x00FFFFFF
    return String.format(Locale.US, "#%06X", rgb)
}

/**
 * Strictly offline asset-only WebViewClient: serves bundled KaTeX & Mermaid assets from
 * `assets/rich_render/` under virtual HTTPS origin `https://rich.local/` (zero CORS issues
 * for `.woff2` fonts, zero network access, zero external navigation).
 */
private class OfflineRichAssetWebViewClient(
    private val appContext: Context,
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?,
    ): WebResourceResponse? {
        val uri = request?.url ?: return emptyForbidden()
        if (!uri.host.equals(RICH_VIRTUAL_HOST, ignoreCase = true)) {
            return emptyForbidden()
        }
        val relPath = uri.path?.trimStart('/').orEmpty()
        if (relPath.isEmpty() || relPath.contains("..")) {
            return emptyForbidden()
        }
        val mime = when {
            relPath.endsWith(".js", ignoreCase = true) -> "application/javascript"
            relPath.endsWith(".css", ignoreCase = true) -> "text/css"
            relPath.endsWith(".woff2", ignoreCase = true) -> "font/woff2"
            relPath.endsWith(".woff", ignoreCase = true) -> "font/woff"
            relPath.endsWith(".ttf", ignoreCase = true) -> "font/ttf"
            relPath.endsWith(".svg", ignoreCase = true) -> "image/svg+xml"
            else -> "application/octet-stream"
        }
        return runCatching {
            val stream = appContext.assets.open("rich_render/$relPath")
            WebResourceResponse(mime, "UTF-8", stream)
        }.getOrElse { emptyForbidden() }
    }

    private fun emptyForbidden(): WebResourceResponse =
        WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
}

private class RichHeightBridge(
    private val onHeightDp: (Float) -> Unit,
    private val onRenderError: ((String) -> Unit)? = null,
) {
    @JavascriptInterface
    fun postHeight(heightCssPx: Float) {
        if (heightCssPx.isFinite() && heightCssPx > 0f) {
            onHeightDp(heightCssPx)
        }
    }

    @JavascriptInterface
    fun postError(message: String) {
        onRenderError?.invoke(message)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OfflineSandboxedWebView(
    html: String,
    initialHeightDp: Float,
    minHeightDp: Float,
    maxHeightDp: Float,
    modifier: Modifier = Modifier,
    onRenderError: ((String) -> Unit)? = null,
) {
    var contentHeightDp by remember(html) { mutableFloatStateOf(initialHeightDp) }
    var lastLoadedHtml by remember { mutableStateOf("") }

    AndroidView(
        factory = { ctx ->
            val appCtx = ctx.applicationContext
            WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = true
                overScrollMode = WebView.OVER_SCROLL_NEVER
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    allowFileAccess = false
                    allowContentAccess = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    setSupportZoom(false)
                    builtInZoomControls = false
                }
                webViewClient = OfflineRichAssetWebViewClient(appCtx)
                addJavascriptInterface(
                    RichHeightBridge(
                        onHeightDp = { h ->
                            post {
                                contentHeightDp = h.coerceIn(minHeightDp, maxHeightDp)
                            }
                        },
                        onRenderError = { err ->
                            post { onRenderError?.invoke(err) }
                        },
                    ),
                    "GsRichBridge",
                )
            }
        },
        update = { webView ->
            if (lastLoadedHtml != html) {
                lastLoadedHtml = html
                webView.loadDataWithBaseURL(
                    RICH_BASE_URL,
                    html,
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        },
        modifier = modifier
            .fillMaxWidth()
            .height(contentHeightDp.dp),
    )
}

@Composable
internal fun RichMathBlockCard(
    latex: String,
    isClosed: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    var showSource by remember(latex) { mutableStateOf(false) }
    var copied by remember(latex) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_600L)
            copied = false
        }
    }

    if (!isClosed) {
        RichCodeBlockCard(language = "latex", code = latex, modifier = modifier)
        return
    }

    val textHex = colorScheme.onSurface.toCssHex()
    val errHex = colorScheme.error.toCssHex()
    val html = remember(latex, textHex, errHex) {
        buildKatexDisplayHtml(latex = latex, textColor = textHex, errorColor = errHex)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleClip(GsTheme.shapes.cardInner)
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .squircleBorder(1.dp, colorScheme.outline.copy(alpha = 0.35f), GsTheme.shapes.cardInner),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "LaTeX",
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                ),
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
            RichHeaderChip(
                label = if (showSource) "公式" else "源码",
                onClick = { showSource = !showSource },
            )
            RichBlockCopyButton(
                copied = copied,
                onClick = {
                    clipboard.setText(AnnotatedString(latex))
                    copied = true
                },
            )
        }
        if (showSource) {
            Text(
                text = latex,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                color = colorScheme.onSurface,
            )
        } else {
            OfflineSandboxedWebView(
                html = html,
                initialHeightDp = 56f,
                minHeightDp = 42f,
                maxHeightDp = 420f,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * Renders a paragraph containing inline `$...$` / `\(...\)` LaTeX cleanly with exact typographic
 * baseline alignment via offline KaTeX.
 */
@Composable
internal fun RichInlineMathParagraph(
    inlines: List<RichInline>,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    val textHex = colorScheme.onSurface.toCssHex()
    val linkHex = colorScheme.primary.toCssHex()
    val codeBgHex = colorScheme.surfaceContainerHigh.toCssHex()
    val errHex = colorScheme.error.toCssHex()
    val html = remember(inlines, textHex, linkHex, codeBgHex, errHex) {
        buildKatexInlineParagraphHtml(
            inlines = inlines,
            textColor = textHex,
            linkColor = linkHex,
            codeBgColor = codeBgHex,
            errorColor = errHex,
        )
    }
    OfflineSandboxedWebView(
        html = html,
        initialHeightDp = 34f,
        minHeightDp = 24f,
        maxHeightDp = 520f,
        modifier = modifier,
    )
}

@Composable
internal fun RichMermaidBlockCard(
    diagram: String,
    isClosed: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    val isDark = GsTheme.isDark
    val clipboard = LocalClipboardManager.current
    var showSource by remember(diagram) { mutableStateOf(false) }
    var copied by remember(diagram) { mutableStateOf(false) }
    var renderError by remember(diagram) { mutableStateOf<String?>(null) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_600L)
            copied = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleClip(GsTheme.shapes.cardInner)
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .squircleBorder(1.dp, colorScheme.outline.copy(alpha = 0.35f), GsTheme.shapes.cardInner),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "MERMAID",
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                ),
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
            if (isClosed) {
                RichHeaderChip(
                    label = if (showSource) "图表" else "源码",
                    onClick = { showSource = !showSource },
                )
            }
            RichBlockCopyButton(
                copied = copied,
                onClick = {
                    clipboard.setText(AnnotatedString(diagram))
                    copied = true
                },
            )
        }

        when {
            !isClosed -> {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "正在生成 Mermaid 图表…",
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(6.dp))
                    InfiniteProgressIndicator(Modifier.fillMaxWidth())
                }
            }

            showSource -> {
                Text(
                    text = diagram,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                    color = colorScheme.onSurface,
                )
            }

            else -> {
                val textHex = colorScheme.onSurface.toCssHex()
                val primaryHex = colorScheme.primary.toCssHex()
                val html = remember(diagram, isDark, textHex, primaryHex) {
                    buildMermaidHtml(
                        diagram = diagram,
                        isDark = isDark,
                        textColor = textHex,
                        primaryColor = primaryHex,
                    )
                }
                if (renderError != null) {
                    Text(
                        text = "Mermaid 渲染失败：$renderError",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = MiuixTheme.textStyles.footnote2,
                        color = colorScheme.error,
                    )
                }
                OfflineSandboxedWebView(
                    html = html,
                    initialHeightDp = 160f,
                    minHeightDp = 80f,
                    maxHeightDp = 640f,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    onRenderError = { renderError = it },
                )
            }
        }
    }
}

@Composable
internal fun RichSvgBlockCard(
    svgMarkup: String,
    isClosed: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showSource by remember(svgMarkup) { mutableStateOf(false) }
    var showZoomDialog by remember(svgMarkup) { mutableStateOf(false) }
    var copied by remember(svgMarkup) { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_600L)
            copied = false
        }
    }

    val normalizedSvg = remember(svgMarkup) { normalizeSvgMarkup(svgMarkup) }
    val svgRequest = remember(normalizedSvg, context) {
        ImageRequest.Builder(context)
            .data(normalizedSvg.toByteArray(Charsets.UTF_8))
            .decoderFactory(SvgDecoder.Factory())
            .build()
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .squircleClip(GsTheme.shapes.cardInner)
            .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .squircleBorder(1.dp, colorScheme.outline.copy(alpha = 0.35f), GsTheme.shapes.cardInner),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "SVG",
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.footnote2.copy(
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                ),
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
            if (isClosed) {
                RichHeaderChip(
                    label = if (showSource) "预览" else "源码",
                    onClick = { showSource = !showSource },
                )
            }
            RichBlockCopyButton(
                copied = copied,
                onClick = {
                    clipboard.setText(AnnotatedString(svgMarkup))
                    copied = true
                },
            )
        }
        when {
            !isClosed -> {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "正在生成 SVG 矢量图…",
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(6.dp))
                    InfiniteProgressIndicator(Modifier.fillMaxWidth())
                }
            }

            showSource -> {
                Text(
                    text = svgMarkup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    style = MiuixTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                    color = colorScheme.onSurface,
                )
            }

            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp, max = 320.dp)
                        .squircleClip(GsTheme.shapes.cardInner)
                        .clickable { showZoomDialog = true }
                        .padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = svgRequest,
                        contentDescription = "SVG 矢量图",
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 80.dp, max = 296.dp),
                        contentScale = ContentScale.Fit,
                    )
                }
            }
        }
    }

    OverlayDialog(
        show = showZoomDialog,
        title = "SVG 预览",
        onDismissRequest = { showZoomDialog = false },
        surface = gsDialogSurface(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AsyncImage(
                model = svgRequest,
                contentDescription = "SVG 大图预览",
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 420.dp),
                contentScale = ContentScale.Fit,
            )
            Spacer(Modifier.height(12.dp))
            TextButton(
                text = "关闭",
                onClick = { showZoomDialog = false },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Composable
internal fun RichImageBlockCard(
    url: String,
    alt: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MiuixTheme.colorScheme
    var showLightbox by remember(url) { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 90.dp, max = 280.dp)
                .squircleClip(GsTheme.shapes.cardInner)
                .squircleBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
                .clickable { showLightbox = true },
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = url,
                contentDescription = alt.ifBlank { "图片" },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 90.dp, max = 280.dp),
                contentScale = ContentScale.Fit,
            )
        }
        if (alt.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = alt,
                style = MiuixTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
            )
        }
    }

    OverlayDialog(
        show = showLightbox,
        title = alt.ifBlank { "图片预览" },
        onDismissRequest = { showLightbox = false },
        surface = gsDialogSurface(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = url,
                contentDescription = alt.ifBlank { "图片大图" },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 440.dp)
                    .squircleClip(GsTheme.shapes.cardInner),
                contentScale = ContentScale.Fit,
            )
            Spacer(Modifier.height(12.dp))
            TextButton(
                text = "关闭",
                onClick = { showLightbox = false },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

private fun normalizeSvgMarkup(raw: String): String {
    val trimmed = raw.trim()
    return if (trimmed.contains("xmlns=", ignoreCase = true)) {
        trimmed
    } else {
        trimmed.replaceFirst(
            Regex("""<svg\b""", RegexOption.IGNORE_CASE),
            """<svg xmlns="http://www.w3.org/2000/svg"""",
        )
    }
}

private fun buildKatexDisplayHtml(
    latex: String,
    textColor: String,
    errorColor: String,
): String {
    val quotedExpr = JSONObject.quote(latex)
    return """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8"/>
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1"/>
          <link rel="stylesheet" href="katex/katex.min.css"/>
          <script src="katex/katex.min.js"></script>
          <style>
            html, body {
              margin: 0; padding: 0; background: transparent; color: $textColor;
              font-family: -apple-system, sans-serif;
            }
            #math {
              padding: 8px 6px;
              overflow-x: auto;
              text-align: center;
              font-size: 15px;
            }
            .katex-display { margin: 0.2em 0; }
            .err { color: $errorColor; font-family: monospace; font-size: 12px; text-align: left; white-space: pre-wrap; }
          </style>
        </head>
        <body>
          <div id="math"></div>
          <script>
            (function() {
              const el = document.getElementById('math');
              function report() {
                const h = Math.ceil(document.documentElement.scrollHeight || el.getBoundingClientRect().height);
                if (window.GsRichBridge && h > 0) window.GsRichBridge.postHeight(h + 4);
              }
              try {
                katex.render($quotedExpr, el, { displayMode: true, throwOnError: false, strict: false });
              } catch (e) {
                el.className = 'err';
                el.textContent = String(e) + '\n' + $quotedExpr;
              }
              report();
              if (document.fonts && document.fonts.ready) {
                document.fonts.ready.then(report);
              }
              setTimeout(report, 120);
            })();
          </script>
        </body>
        </html>
    """.trimIndent()
}

private fun buildKatexInlineParagraphHtml(
    inlines: List<RichInline>,
    textColor: String,
    linkColor: String,
    codeBgColor: String,
    errorColor: String,
): String {
    val bodyHtml = buildString {
        fun renderNode(node: RichInline) {
            when (node) {
                is RichInline.Text -> append(escapeHtml(node.text).replace("\n", "<br/>"))
                is RichInline.Bold -> {
                    append("<strong>"); node.children.forEach(::renderNode); append("</strong>")
                }
                is RichInline.Italic -> {
                    append("<em>"); node.children.forEach(::renderNode); append("</em>")
                }
                is RichInline.Strikethrough -> {
                    append("<del>"); node.children.forEach(::renderNode); append("</del>")
                }
                is RichInline.Underline -> {
                    append("<u>"); node.children.forEach(::renderNode); append("</u>")
                }
                is RichInline.Mark -> {
                    append("<mark>"); node.children.forEach(::renderNode); append("</mark>")
                }
                is RichInline.Superscript -> append("<sup>${escapeHtml(node.text)}</sup>")
                is RichInline.Subscript -> append("<sub>${escapeHtml(node.text)}</sub>")
                is RichInline.InlineCode -> append("<code>${escapeHtml(node.code)}</code>")
                is RichInline.InlineMath -> {
                    append("""<span class="gs-math" data-tex="${escapeHtmlAttr(node.latex)}"></span>""")
                }
                is RichInline.Link -> append("""<span class="gs-link">${escapeHtml(node.label)}</span>""")
                RichInline.LineBreak -> append("<br/>")
            }
        }
        inlines.forEach(::renderNode)
    }

    return """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8"/>
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1"/>
          <link rel="stylesheet" href="katex/katex.min.css"/>
          <script src="katex/katex.min.js"></script>
          <style>
            html, body {
              margin: 0; padding: 0; background: transparent; color: $textColor;
              font-family: -apple-system, sans-serif;
              font-size: 14px; line-height: 1.55; word-wrap: break-word;
            }
            code {
              background: $codeBgColor; padding: 1px 5px; border-radius: 5px;
              font-family: monospace; font-size: 12.5px;
            }
            .gs-link { color: $linkColor; text-decoration: underline; }
            .katex { font-size: 1.04em; }
            .err { color: $errorColor; }
          </style>
        </head>
        <body>
          <div id="para">$bodyHtml</div>
          <script>
            (function() {
              const nodes = document.querySelectorAll('.gs-math');
              nodes.forEach(function(el) {
                const tex = el.getAttribute('data-tex') || '';
                try {
                  katex.render(tex, el, { displayMode: false, throwOnError: false, strict: false });
                } catch (e) {
                  el.className = 'err';
                  el.textContent = tex;
                }
              });
              function report() {
                const h = Math.ceil(document.getElementById('para').getBoundingClientRect().height);
                if (window.GsRichBridge && h > 0) window.GsRichBridge.postHeight(h + 4);
              }
              report();
              if (document.fonts && document.fonts.ready) {
                document.fonts.ready.then(report);
              }
              setTimeout(report, 120);
            })();
          </script>
        </body>
        </html>
    """.trimIndent()
}

private fun buildMermaidHtml(
    diagram: String,
    isDark: Boolean,
    textColor: String,
    primaryColor: String,
): String {
    val quotedDiagram = JSONObject.quote(diagram)
    val theme = if (isDark) "dark" else "default"
    return """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8"/>
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=2"/>
          <script src="mermaid/mermaid.min.js"></script>
          <style>
            html, body {
              margin: 0; padding: 0; background: transparent; color: $textColor;
              font-family: -apple-system, sans-serif;
            }
            #container {
              padding: 6px;
              overflow-x: auto;
              text-align: center;
            }
            #container svg {
              max-width: 100%;
              height: auto;
            }
          </style>
        </head>
        <body>
          <div id="container"></div>
          <script>
            (async function() {
              const container = document.getElementById('container');
              function report() {
                const rect = container.getBoundingClientRect();
                const h = Math.ceil(Math.max(rect.height, document.documentElement.scrollHeight));
                if (window.GsRichBridge && h > 0) window.GsRichBridge.postHeight(h + 8);
              }
              try {
                mermaid.initialize({
                  startOnLoad: false,
                  securityLevel: 'strict',
                  theme: '$theme',
                  themeVariables: { primaryColor: '$primaryColor' }
                });
                const rendered = await mermaid.render('gs_mermaid_svg', $quotedDiagram);
                container.innerHTML = rendered.svg;
                report();
                setTimeout(report, 150);
              } catch (e) {
                if (window.GsRichBridge) window.GsRichBridge.postError(String(e && e.message ? e.message : e));
                report();
              }
            })();
          </script>
        </body>
        </html>
    """.trimIndent()
}

private fun escapeHtml(raw: String): String = raw
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")

private fun escapeHtmlAttr(raw: String): String = escapeHtml(raw)
    .replace("\"", "&quot;")
    .replace("'", "&#39;")
