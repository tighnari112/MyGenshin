package com.mygenshin.feature.assistant.rich

import android.annotation.SuppressLint
import android.content.Context
import android.util.LruCache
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.svg.SvgDecoder
import com.mygenshin.core.designsystem.effect.gsClickable
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsBorder
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.ui.GsDialog
import com.mygenshin.core.ui.GsInfiniteProgressIndicator
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.rememberGsCopyText
import java.io.ByteArrayInputStream
import java.util.Locale
import kotlinx.coroutines.delay
import org.json.JSONObject

private const val RICH_VIRTUAL_HOST = "rich.local"
private const val RICH_BASE_URL = "https://$RICH_VIRTUAL_HOST/"

private fun Color.toCssHex(): String {
    val rgb = toArgb() and 0x00FFFFFF
    return String.format(Locale.US, "#%06X", rgb)
}

private fun Color.toCssRgba(): String {
    val argb = toArgb()
    val r = (argb ushr 16) and 0xFF
    val g = (argb ushr 8) and 0xFF
    val b = argb and 0xFF
    val a = ((argb ushr 24) and 0xFF) / 255f
    return String.format(Locale.US, "rgba(%d,%d,%d,%.3f)", r, g, b, a)
}

internal fun isAllowedOfflineRichMainFrame(
    isForMainFrame: Boolean,
    scheme: String?,
    host: String?,
    path: String?,
    fullUrl: String?,
): Boolean {
    if (!isForMainFrame) return false
    if (scheme.equals("data", ignoreCase = true)) return true
    if (fullUrl.equals("about:blank", ignoreCase = true)) return true
    return scheme.equals("https", ignoreCase = true) &&
        host.equals(RICH_VIRTUAL_HOST, ignoreCase = true) &&
        path.orEmpty().trimStart('/').isEmpty()
}

/**
 * Strictly offline asset-only WebViewClient: serves bundled KaTeX & Mermaid assets from
 * `assets/rich_render/` under virtual HTTPS origin `https://rich.local/` (zero CORS issues
 * for `.woff2` fonts, zero network access, zero external navigation).
 */
private class OfflineRichAssetWebViewClient(
    private val appContext: Context,
    private val onProcessGone: () -> Unit = {},
) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

    override fun onRenderProcessGone(
        view: WebView?,
        detail: android.webkit.RenderProcessGoneDetail?,
    ): Boolean {
        onProcessGone()
        return true
    }

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?,
    ): WebResourceResponse? {
        val uri = request?.url ?: return emptyForbidden()
        // Allow Chromium's inline loadDataWithBaseURL() main document (`data:text/html;...`,
        // `about:blank`, or base virtual origin `https://rich.local/`) to render directly.
        if (
            isAllowedOfflineRichMainFrame(
                isForMainFrame = request.isForMainFrame,
                scheme = uri.scheme,
                host = uri.host,
                path = uri.path,
                fullUrl = uri.toString(),
            )
        ) {
            return null
        }
        if (!uri.host.equals(RICH_VIRTUAL_HOST, ignoreCase = true)) {
            return emptyForbidden()
        }
        val relPath = uri.path?.trimStart('/').orEmpty()
        if (relPath.isEmpty() || relPath.contains("..")) {
            return emptyForbidden()
        }
        val (mime, encoding) = when {
            relPath.endsWith(".js", ignoreCase = true) -> "application/javascript" to "UTF-8"
            relPath.endsWith(".css", ignoreCase = true) -> "text/css" to "UTF-8"
            relPath.endsWith(".woff2", ignoreCase = true) -> "font/woff2" to null
            relPath.endsWith(".woff", ignoreCase = true) -> "font/woff" to null
            relPath.endsWith(".ttf", ignoreCase = true) -> "font/ttf" to null
            relPath.endsWith(".svg", ignoreCase = true) -> "image/svg+xml" to "UTF-8"
            else -> "application/octet-stream" to null
        }
        val headers = mapOf(
            "Access-Control-Allow-Origin" to "*",
            "Cache-Control" to "no-store",
        )
        return runCatching {
            val stream = appContext.assets.open("rich_render/$relPath")
            WebResourceResponse(mime, encoding, 200, "OK", headers, stream)
        }.getOrElse { emptyForbidden() }
    }

    private fun emptyForbidden(): WebResourceResponse =
        WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
}

private class RichHeightBridge(
    private val onHeightDp: (Float) -> Unit,
    private val onRenderError: ((String) -> Unit)? = null,
) {
    @Volatile
    private var lastHeightPostMs: Long = 0L

    @JavascriptInterface
    fun postHeight(heightCssPx: Float) {
        if (!heightCssPx.isFinite() || heightCssPx <= 0f) return
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastHeightPostMs < 32L) return
        lastHeightPostMs = now
        onHeightDp(heightCssPx)
    }

    @JavascriptInterface
    fun postError(message: String) {
        val safeMsg = message.trim().take(240)
        if (safeMsg.isNotEmpty()) {
            onRenderError?.invoke(safeMsg)
        }
    }
}

private val MeasuredRichWebHeightCache = LruCache<String, Float>(128)
private const val RICH_OFFLINE_CSP =
    "default-src 'none'; script-src 'unsafe-inline' https://rich.local; style-src 'unsafe-inline' https://rich.local; font-src https://rich.local; img-src data:;"

private val TRUSTED_RICH_IMAGE_HOSTS = setOf(
    "mihoyo.com",
    "miyoushe.com",
    "hoyoverse.com",
    "hoyolab.com",
    "enka.network",
    "yatta.top",
    "ambr.top",
    "snapgenshin.com",
    "biligame.com",
    "hdslb.com",
    "hakush.in",
    "honeyhunterworld.com",
)

private fun parseHttpsHost(rawUrl: String): String? {
    val uri = runCatching { android.net.Uri.parse(rawUrl.trim()) }.getOrNull() ?: return null
    if (!uri.scheme.equals("https", ignoreCase = true)) return null
    return uri.host?.lowercase()?.trimEnd('.')?.takeIf { it.isNotBlank() }
}

private fun isTrustedRichImageHost(host: String): Boolean =
    TRUSTED_RICH_IMAGE_HOSTS.any { allowed -> host == allowed || host.endsWith(".$allowed") }

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OfflineSandboxedWebView(
    html: String,
    initialHeightDp: Float,
    minHeightDp: Float,
    maxHeightDp: Float,
    modifier: Modifier = Modifier,
    allowPinchZoom: Boolean = false,
    onRenderError: ((String) -> Unit)? = null,
) {
    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val cacheKey = remember(html, screenWidthDp) { "$screenWidthDp|$html" }
    val heightState = remember {
        mutableFloatStateOf(
            MeasuredRichWebHeightCache.get(cacheKey)?.coerceIn(minHeightDp, maxHeightDp) ?: initialHeightDp,
        )
    }
    var recreateGeneration by remember { mutableIntStateOf(0) }
    val currentMinHeight by rememberUpdatedState(minHeightDp)
    val currentMaxHeight by rememberUpdatedState(maxHeightDp)
    val currentCacheKey by rememberUpdatedState(cacheKey)
    val currentOnRenderError by rememberUpdatedState(onRenderError)

    LaunchedEffect(cacheKey, minHeightDp, maxHeightDp) {
        val cached = MeasuredRichWebHeightCache.get(cacheKey)?.coerceIn(minHeightDp, maxHeightDp)
        if (cached != null && kotlin.math.abs(cached - heightState.floatValue) >= 1.5f) {
            heightState.floatValue = cached
        }
    }

    androidx.compose.runtime.key(recreateGeneration) {
        var lastLoadedHtml by remember { mutableStateOf("") }
        val webViewHolder = remember { arrayOfNulls<WebView>(1) }

        DisposableEffect(Unit) {
            onDispose {
                val wv = webViewHolder[0]
                webViewHolder[0] = null
                if (wv != null) {
                    try {
                        wv.stopLoading()
                        wv.removeJavascriptInterface("GsRichBridge")
                        wv.loadUrl("about:blank")
                        wv.removeAllViews()
                        wv.destroy()
                    } catch (_: Throwable) {
                        // Best-effort teardown when leaving LazyColumn composition.
                    }
                }
            }
        }

        AndroidView(
            factory = { ctx ->
                val appCtx = ctx.applicationContext
                WebView(ctx).apply {
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    isVerticalScrollBarEnabled = allowPinchZoom
                    isHorizontalScrollBarEnabled = true
                    overScrollMode = WebView.OVER_SCROLL_NEVER
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = false
                        allowFileAccess = false
                        allowContentAccess = false
                        blockNetworkLoads = true
                        javaScriptCanOpenWindowsAutomatically = false
                        setSupportMultipleWindows(false)
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        setSupportZoom(allowPinchZoom)
                        builtInZoomControls = allowPinchZoom
                        displayZoomControls = false
                    }
                    webViewClient = OfflineRichAssetWebViewClient(
                        appContext = appCtx,
                        onProcessGone = {
                            post {
                                currentOnRenderError?.invoke("离线渲染进程已重启")
                                if (recreateGeneration < 2) {
                                    recreateGeneration++
                                }
                            }
                        },
                    )
                    addJavascriptInterface(
                        RichHeightBridge(
                            onHeightDp = { h ->
                                post {
                                    val next = h.coerceIn(currentMinHeight, currentMaxHeight)
                                    if (kotlin.math.abs(next - heightState.floatValue) >= 1.5f) {
                                        MeasuredRichWebHeightCache.put(currentCacheKey, next)
                                        heightState.floatValue = next
                                    }
                                }
                            },
                            onRenderError = { err ->
                                post { currentOnRenderError?.invoke(err) }
                            },
                        ),
                        "GsRichBridge",
                    )
                    webViewHolder[0] = this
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
                .height(heightState.floatValue.dp),
        )
    }
}

@Composable
internal fun RichMathBlockCard(
    latex: String,
    isClosed: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    val copyText = rememberGsCopyText("RichBlock")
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
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .gsBorder(1.dp, colorScheme.outline.copy(alpha = 0.35f), GsTheme.shapes.cardInner),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GsText(
                text = "LaTeX",
                modifier = Modifier.weight(1f),
                style = GsTheme.textStyles.footnote2.copy(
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
                    copyText(latex)
                    copied = true
                },
            )
        }
        if (showSource) {
            GsText(
                text = latex,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                style = GsTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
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
    val colorScheme = GsTheme.colorScheme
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

/**
 * Renders a GFM Markdown table containing inline LaTeX (`$...$`, `\(...\)`, `$$...$$`) inside a
 * single offline KaTeX WebView styled to match the native COUI table card.
 */
@Composable
internal fun RichKatexTableBody(
    table: RichBlock.Table,
    colCount: Int,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    val syntax = GsTheme.colors.syntax
    val textHex = colorScheme.onSurface.toCssHex()
    val linkHex = colorScheme.primary.toCssHex()
    val headerBgRgba = colorScheme.surfaceContainer.copy(alpha = 0.85f).toCssRgba()
    val zebraBgRgba = colorScheme.surfaceContainer.copy(alpha = 0.45f).toCssRgba()
    val dividerRgba = colorScheme.dividerLine.toCssRgba()
    val subtleDividerRgba = colorScheme.dividerLine.copy(alpha = 0.65f).toCssRgba()
    val codeBgRgba = syntax.inlineCodeBackground.toCssRgba()
    val markBgRgba = syntax.markBackground.toCssRgba()
    val errHex = colorScheme.error.toCssHex()
    val html = remember(
        table,
        colCount,
        textHex,
        linkHex,
        headerBgRgba,
        zebraBgRgba,
        dividerRgba,
        subtleDividerRgba,
        codeBgRgba,
        markBgRgba,
        errHex,
    ) {
        buildKatexTableHtml(
            table = table,
            colCount = colCount,
            textColor = textHex,
            linkColor = linkHex,
            headerBg = headerBgRgba,
            zebraBg = zebraBgRgba,
            dividerColor = dividerRgba,
            subtleDividerColor = subtleDividerRgba,
            codeBg = codeBgRgba,
            markBg = markBgRgba,
            errorColor = errHex,
        )
    }
    val estimatedHeight = (44f + table.rows.size * 44f).coerceIn(72f, 520f)
    OfflineSandboxedWebView(
        html = html,
        initialHeightDp = estimatedHeight,
        minHeightDp = 56f,
        maxHeightDp = 1400f,
        modifier = modifier,
    )
}

@Composable
internal fun RichMermaidBlockCard(
    diagram: String,
    isClosed: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    val isDark = GsTheme.isDark
    val copyText = rememberGsCopyText("RichBlock")
    var showSource by remember(diagram) { mutableStateOf(false) }
    var showZoomDialog by remember(diagram) { mutableStateOf(false) }
    var copied by remember(diagram) { mutableStateOf(false) }
    var renderError by remember(diagram) { mutableStateOf<String?>(null) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1_600L)
            copied = false
        }
    }

    val textHex = colorScheme.onSurface.toCssHex()
    val primaryHex = colorScheme.primary.toCssHex()
    val surfaceHex = colorScheme.surfaceContainer.toCssHex()
    val outlineHex = colorScheme.outline.toCssHex()
    val html = remember(diagram, isClosed, isDark, textHex, primaryHex, surfaceHex, outlineHex) {
        if (!isClosed) {
            ""
        } else {
            buildMermaidHtml(
                diagram = diagram,
                isDark = isDark,
                textColor = textHex,
                primaryColor = primaryHex,
                surfaceColor = surfaceHex,
                outlineColor = outlineHex,
            )
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .gsBorder(1.dp, colorScheme.outline.copy(alpha = 0.35f), GsTheme.shapes.cardInner),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GsText(
                text = "MERMAID",
                modifier = Modifier.weight(1f),
                style = GsTheme.textStyles.footnote2.copy(
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace,
                ),
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
            )
            if (isClosed && !showSource) {
                RichHeaderChip(
                    label = "大图",
                    onClick = { showZoomDialog = true },
                )
            }
            if (isClosed) {
                RichHeaderChip(
                    label = if (showSource) "图表" else "源码",
                    onClick = { showSource = !showSource },
                )
            }
            RichBlockCopyButton(
                copied = copied,
                onClick = {
                    copyText(diagram)
                    copied = true
                },
            )
        }

        when {
            !isClosed -> {
                Column(modifier = Modifier.padding(12.dp)) {
                    GsText(
                        text = "正在生成 Mermaid 图表…",
                        style = GsTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(6.dp))
                    GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
                }
            }

            showSource -> {
                GsText(
                    text = diagram,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    style = GsTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                    color = colorScheme.onSurface,
                )
            }

            else -> {
                if (renderError != null) {
                    GsText(
                        text = "Mermaid 渲染失败：$renderError",
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        style = GsTheme.textStyles.footnote2,
                        color = colorScheme.error,
                    )
                }
                OfflineSandboxedWebView(
                    html = html,
                    initialHeightDp = 180f,
                    minHeightDp = 80f,
                    maxHeightDp = 720f,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    onRenderError = { renderError = it },
                )
            }
        }
    }

    GsDialog(
        show = showZoomDialog,
        title = "Mermaid 图表预览",
        onDismissRequest = { showZoomDialog = false },
        dismissText = "关闭",
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OfflineSandboxedWebView(
                html = html,
                initialHeightDp = 360f,
                minHeightDp = 240f,
                maxHeightDp = 460f,
                allowPinchZoom = true,
            )
        }
    }
}

@Composable
internal fun RichSvgBlockCard(
    svgMarkup: String,
    isClosed: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    val context = LocalContext.current
    val copyText = rememberGsCopyText("RichBlock")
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
            .gsClip(GsTheme.shapes.cardInner)
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .gsBorder(1.dp, colorScheme.outline.copy(alpha = 0.35f), GsTheme.shapes.cardInner),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colorScheme.surfaceContainer)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GsText(
                text = "SVG",
                modifier = Modifier.weight(1f),
                style = GsTheme.textStyles.footnote2.copy(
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
                    copyText(svgMarkup)
                    copied = true
                },
            )
        }
        when {
            !isClosed -> {
                Column(modifier = Modifier.padding(12.dp)) {
                    GsText(
                        text = "正在生成 SVG 矢量图…",
                        style = GsTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(6.dp))
                    GsInfiniteProgressIndicator(Modifier.fillMaxWidth())
                }
            }

            showSource -> {
                GsText(
                    text = svgMarkup,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    style = GsTheme.textStyles.footnote1.copy(fontFamily = FontFamily.Monospace),
                    color = colorScheme.onSurface,
                )
            }

            else -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 100.dp, max = 320.dp)
                        .gsSpringPress()
                        .gsClip(GsTheme.shapes.cardInner)
                        .gsClickable { showZoomDialog = true }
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

    GsDialog(
        show = showZoomDialog,
        title = "SVG 预览",
        onDismissRequest = { showZoomDialog = false },
        dismissText = "关闭",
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
        }
    }
}

@Composable
internal fun RichImageBlockCard(
    url: String,
    alt: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    val host = remember(url) { parseHttpsHost(url) }
    val trusted = remember(host) { host != null && isTrustedRichImageHost(host) }
    var userApprovedExternal by remember(url) { mutableStateOf(false) }
    var showLightbox by remember(url) { mutableStateOf(false) }

    if (host == null) return

    if (!trusted && !userApprovedExternal) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .gsClip(GsTheme.shapes.cardInner)
                .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
                .gsBorder(0.75.dp, colorScheme.outline.copy(alpha = 0.35f), GsTheme.shapes.cardInner)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                GsText(
                    text = alt.ifBlank { "外部图片" },
                    style = GsTheme.textStyles.footnote1,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                )
                GsText(
                    text = "来源：$host（默认不自动加载外部图片）",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
            GsTextButton(
                text = "加载图片",
                onClick = { userApprovedExternal = true },
                minHeight = 32.dp,
                insideMargin = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 90.dp, max = 280.dp)
                .gsSpringPress()
                .gsClip(GsTheme.shapes.cardInner)
                .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
                .gsClickable { showLightbox = true },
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
            GsText(
                text = alt,
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
            )
        }
    }

    GsDialog(
        show = showLightbox,
        title = alt.ifBlank { "图片预览" },
        onDismissRequest = { showLightbox = false },
        dismissText = "关闭",
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = url,
                contentDescription = alt.ifBlank { "图片大图" },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 440.dp)
                    .gsClip(GsTheme.shapes.cardInner),
                contentScale = ContentScale.Fit,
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
          <meta http-equiv="Content-Security-Policy" content="$RICH_OFFLINE_CSP"/>
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1"/>
          <link rel="stylesheet" href="katex/katex.min.css"/>
          <script src="katex/katex.min.js"></script>
          <style>
            html, body {
              margin: 0; padding: 0; background: transparent; color: $textColor;
              font-family: -apple-system, sans-serif;
              overflow-y: hidden;
            }
            #math {
              padding: 8px 6px;
              overflow-x: auto;
              overflow-y: hidden;
              -webkit-overflow-scrolling: touch;
              text-align: center;
              font-size: 15px;
            }
            .katex-display {
              margin: 0.2em 0;
              overflow-x: auto;
              overflow-y: hidden;
              padding: 2px 0;
            }
            .err { color: $errorColor; font-family: monospace; font-size: 12px; text-align: left; white-space: pre-wrap; }
          </style>
        </head>
        <body>
          <div id="math"></div>
          <script>
            (function() {
              const el = document.getElementById('math');
              function report() {
                const rectH = el.getBoundingClientRect().height || 0;
                const scrollH = el.scrollHeight || 0;
                const h = Math.ceil(Math.max(rectH, scrollH));
                if (window.GsRichBridge && h > 0) window.GsRichBridge.postHeight(h + 4);
              }
              try {
                if (typeof katex === 'undefined') throw new Error('KaTeX engine unavailable');
                katex.render($quotedExpr, el, { displayMode: true, throwOnError: false, strict: false });
              } catch (e) {
                el.className = 'err';
                el.textContent = String(e) + '\n' + $quotedExpr;
              }
              report();
              if (typeof ResizeObserver !== 'undefined') {
                new ResizeObserver(report).observe(el);
              }
              if (document.fonts && document.fonts.ready) {
                document.fonts.ready.then(report);
              }
              setTimeout(report, 120);
              setTimeout(report, 360);
            })();
          </script>
        </body>
        </html>
    """.trimIndent()
}

private fun renderRichInlinesToHtml(inlines: List<RichInline>): String = buildString {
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

private fun buildKatexInlineParagraphHtml(
    inlines: List<RichInline>,
    textColor: String,
    linkColor: String,
    codeBgColor: String,
    errorColor: String,
): String {
    val bodyHtml = renderRichInlinesToHtml(inlines)

    return """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8"/>
          <meta http-equiv="Content-Security-Policy" content="$RICH_OFFLINE_CSP"/>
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

private fun buildKatexTableHtml(
    table: RichBlock.Table,
    colCount: Int,
    textColor: String,
    linkColor: String,
    headerBg: String,
    zebraBg: String,
    dividerColor: String,
    subtleDividerColor: String,
    codeBg: String,
    markBg: String,
    errorColor: String,
): String {
    fun alignCss(col: Int): String = when (table.alignments.getOrNull(col) ?: TableAlignment.Left) {
        TableAlignment.Left -> "left"
        TableAlignment.Center -> "center"
        TableAlignment.Right -> "right"
    }

    val headerHtml = buildString {
        append("<thead><tr>")
        for (c in 0 until colCount) {
            val cellHtml = renderRichInlinesToHtml(table.headers.getOrNull(c).orEmpty())
            append("""<th style="text-align:${alignCss(c)}">$cellHtml</th>""")
        }
        append("</tr></thead>")
    }

    val bodyHtml = buildString {
        append("<tbody>")
        table.rows.forEachIndexed { rowIdx, row ->
            val cls = if (rowIdx % 2 == 1) """ class="zebra"""" else ""
            append("<tr$cls>")
            for (c in 0 until colCount) {
                val cellHtml = renderRichInlinesToHtml(row.getOrNull(c).orEmpty())
                append("""<td style="text-align:${alignCss(c)}">$cellHtml</td>""")
            }
            append("</tr>")
        }
        append("</tbody>")
    }

    val colStyles = buildString {
        for (c in 0 until colCount) {
            val idx = c + 1
            if (c == 0) {
                append("th:nth-child($idx), td:nth-child($idx) { min-width: 72px; max-width: 116px; white-space: nowrap; }\n")
            } else {
                append("th:nth-child($idx), td:nth-child($idx) { min-width: 118px; max-width: 224px; }\n")
            }
        }
    }

    return """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8"/>
          <meta http-equiv="Content-Security-Policy" content="$RICH_OFFLINE_CSP"/>
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1"/>
          <link rel="stylesheet" href="katex/katex.min.css"/>
          <script src="katex/katex.min.js"></script>
          <style>
            * { box-sizing: border-box; }
            html, body {
              margin: 0; padding: 0; background: transparent; color: $textColor;
              font-family: -apple-system, 'Noto Sans CJK SC', sans-serif;
              font-size: 13px; line-height: 1.44;
              font-variant-numeric: tabular-nums;
              overflow-y: hidden;
            }
            #wrap {
              width: 100%;
              overflow-x: auto;
              -webkit-overflow-scrolling: touch;
            }
            table {
              width: max-content;
              min-width: 100%;
              border-collapse: collapse;
              table-layout: auto;
            }
            thead tr {
              background: $headerBg;
            }
            tbody tr.zebra {
              background: $zebraBg;
            }
            th, td {
              padding: 7px 9px;
              vertical-align: middle;
              word-break: break-word;
            }
            th {
              font-weight: 600;
              border-bottom: 1px solid $dividerColor;
              border-right: 0.5px solid $dividerColor;
              white-space: nowrap;
            }
            td {
              border-bottom: 0.5px solid $subtleDividerColor;
              border-right: 0.5px solid $subtleDividerColor;
            }
            th:last-child, td:last-child {
              border-right: none;
            }
            tbody tr:last-child td {
              border-bottom: none;
            }
            $colStyles
            code {
              background: $codeBg;
              padding: 1px 4px;
              border-radius: 4px;
              font-family: monospace;
              font-size: 12px;
            }
            mark {
              background: $markBg;
              color: inherit;
              padding: 0 2px;
              border-radius: 3px;
            }
            .gs-link { color: $linkColor; text-decoration: underline; }
            .katex { font-size: 1.0em; }
            .katex .mfrac { white-space: nowrap; }
            .err { color: $errorColor; font-family: monospace; font-size: 12px; }
          </style>
        </head>
        <body>
          <div id="wrap">
            <table>$headerHtml$bodyHtml</table>
          </div>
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
              const wrap = document.getElementById('wrap');
              function report() {
                const tableEl = wrap.querySelector('table');
                const th = tableEl ? tableEl.getBoundingClientRect().height : 0;
                const wh = wrap.getBoundingClientRect().height || 0;
                const h = Math.ceil(Math.max(th, wh));
                if (window.GsRichBridge && h > 0) window.GsRichBridge.postHeight(h + 2);
              }
              report();
              if (typeof ResizeObserver !== 'undefined') {
                new ResizeObserver(report).observe(wrap);
              }
              if (document.fonts && document.fonts.ready) {
                document.fonts.ready.then(report);
              }
              setTimeout(report, 120);
              setTimeout(report, 360);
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
    surfaceColor: String,
    outlineColor: String,
): String {
    val quotedDiagram = JSONObject.quote(diagram)
    val theme = if (isDark) "dark" else "default"
    return """
        <!doctype html>
        <html>
        <head>
          <meta charset="utf-8"/>
          <meta http-equiv="Content-Security-Policy" content="$RICH_OFFLINE_CSP"/>
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=3"/>
          <script src="mermaid/mermaid.min.js"></script>
          <style>
            html, body {
              margin: 0; padding: 0; background: transparent; color: $textColor;
              font-family: -apple-system, 'Noto Sans CJK SC', sans-serif;
              overflow-y: hidden;
            }
            #container {
              padding: 6px 4px;
              overflow-x: auto;
              -webkit-overflow-scrolling: touch;
              text-align: center;
            }
            #container svg {
              max-width: 100%;
              height: auto !important;
              display: block;
              margin: 0 auto;
            }
          </style>
        </head>
        <body>
          <div id="container"></div>
          <script>
            (async function() {
              const container = document.getElementById('container');
              function report() {
                const svg = container.querySelector('svg');
                const svgH = svg ? svg.getBoundingClientRect().height : 0;
                const boxH = container.getBoundingClientRect().height || 0;
                const h = Math.ceil(Math.max(svgH + 16, boxH));
                if (window.GsRichBridge && h > 0) window.GsRichBridge.postHeight(h + 8);
              }
              try {
                if (typeof mermaid === 'undefined') throw new Error('Mermaid engine unavailable');
                mermaid.initialize({
                  startOnLoad: false,
                  securityLevel: 'strict',
                  theme: '$theme',
                  fontFamily: "-apple-system, 'Noto Sans CJK SC', sans-serif",
                  flowchart: { useMaxWidth: true, htmlLabels: true },
                  sequence: { useMaxWidth: true, wrap: true },
                  themeVariables: {
                    primaryColor: '$surfaceColor',
                    primaryTextColor: '$textColor',
                    primaryBorderColor: '$primaryColor',
                    lineColor: '$outlineColor',
                    textColor: '$textColor',
                    actorBkg: '$surfaceColor',
                    actorBorder: '$primaryColor',
                    actorTextColor: '$textColor',
                    signalColor: '$textColor',
                    signalTextColor: '$textColor',
                    noteBkgColor: '$surfaceColor',
                    noteBorderColor: '$outlineColor',
                    noteTextColor: '$textColor'
                  }
                });
                const rendered = await mermaid.render('gs_mermaid_svg', $quotedDiagram);
                container.innerHTML = rendered.svg;
                if (typeof ResizeObserver !== 'undefined') {
                  new ResizeObserver(report).observe(container);
                }
                report();
                setTimeout(report, 150);
                setTimeout(report, 400);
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
