package com.mygenshin.core.genui.artifact

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.GenUiArtifactSpec
import com.mygenshin.core.model.GenUiBudgetConfig
import com.mygenshin.core.ui.gsBottomSheetSurface
import kotlinx.serialization.json.JsonObject
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayBottomSheet
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.ByteArrayInputStream
import java.util.Locale

private fun Color.toCssHex(): String {
    val rgb = toArgb() and 0x00FFFFFF
    return String.format(Locale.US, "#%06X", rgb)
}

internal fun isAllowedArtifactMainFrame(
    isForMainFrame: Boolean,
    scheme: String?,
    host: String?,
    path: String?,
    fullUrl: String?,
): Boolean {
    if (!isForMainFrame) return false
    if (scheme.equals("data", ignoreCase = true)) return true
    if (fullUrl.equals("about:blank", ignoreCase = true)) return true
    return GenUiArtifactValidator.ARTIFACT_VIRTUAL_HOST.equals(host, ignoreCase = true) &&
        path.orEmpty().trimStart('/').isEmpty()
}

/**
 * Strictly offline WebViewClient for L4 artifacts.
 *
 * - Navigation away from the inline document is unconditionally rejected.
 * - Only the inline `loadDataWithBaseURL` main-frame document (`data:`, `about:blank`, or root
 *   virtual origin) is allowed to load directly; every subresource request and every external host
 *   receives an empty `403 Forbidden` response.
 */
internal class OfflineArtifactWebViewClient : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

    override fun onRenderProcessGone(
        view: WebView?,
        detail: android.webkit.RenderProcessGoneDetail?,
    ): Boolean = true

    @Deprecated("Deprecated in Java")
    override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = true

    override fun shouldInterceptRequest(
        view: WebView?,
        request: WebResourceRequest?,
    ): WebResourceResponse? {
        val uri = request?.url ?: return forbiddenResponse()
        if (
            isAllowedArtifactMainFrame(
                isForMainFrame = request.isForMainFrame,
                scheme = uri.scheme,
                host = uri.host,
                path = uri.path,
                fullUrl = uri.toString(),
            )
        ) {
            return null
        }
        // Artifact markup is delivered inline; never serve network or virtual-host subresources.
        return forbiddenResponse()
    }

    private fun forbiddenResponse(): WebResourceResponse =
        WebResourceResponse(
            "text/plain",
            "UTF-8",
            403,
            "Forbidden",
            emptyMap(),
            ByteArrayInputStream(ByteArray(0)),
        )
}

/**
 * On-demand isolated L4 WebView artifact sheet.
 *
 * The WebView is instantiated ONLY while [artifact] is non-null and passes
 * [GenUiArtifactValidator.validate]. Leaving composition immediately stops loading and destroys
 * the WebView. No `@JavascriptInterface` bridge is ever attached; the only data channel is the
 * frozen, read-only `window.__GS_DATA__` snapshot baked into the sandboxed document.
 */
@Composable
fun GenUiArtifactSheet(
    artifact: GenUiArtifactSpec?,
    dataSnapshot: JsonObject,
    budget: GenUiBudgetConfig = GenUiBudgetConfig.DEFAULT,
    onDismiss: () -> Unit,
) {
    val colorScheme = MiuixTheme.colorScheme
    val spacing = GsTheme.spacing
    val isDark = GsTheme.isDark

    val themeTokens = remember(
        isDark,
        colorScheme.surface,
        colorScheme.surfaceContainer,
        colorScheme.onSurface,
        colorScheme.onSurfaceVariantSummary,
        colorScheme.primary,
        colorScheme.outline,
        colorScheme.error,
    ) {
        ArtifactThemeTokens(
            isDark = isDark,
            surfaceHex = colorScheme.surface.toCssHex(),
            surfaceContainerHex = colorScheme.surfaceContainer.toCssHex(),
            onSurfaceHex = colorScheme.onSurface.toCssHex(),
            onSurfaceMutedHex = colorScheme.onSurfaceVariantSummary.toCssHex(),
            primaryHex = colorScheme.primary.toCssHex(),
            outlineHex = colorScheme.outline.toCssHex(),
            errorHex = colorScheme.error.toCssHex(),
        )
    }

    val validation = remember(artifact, budget) {
        artifact?.let { GenUiArtifactValidator.validate(it, budget) }
    }
    val sandboxedHtml = remember(artifact?.html, dataSnapshot, themeTokens, validation?.ok) {
        if (artifact != null && validation?.ok == true) {
            GenUiArtifactValidator.buildSandboxedDocument(artifact, dataSnapshot, themeTokens)
        } else {
            null
        }
    }
    var warningsExpanded by remember(artifact?.artifactId) { mutableStateOf(false) }

    OverlayBottomSheet(
        show = artifact != null,
        title = artifact?.title.orEmpty().ifBlank { "交互视图" },
        onDismissRequest = onDismiss,
        surface = gsBottomSheetSurface(),
    ) {
        val current = artifact
        if (current != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                // Security sandbox banner
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
                        .squircleBorder(
                            width = 0.75.dp,
                            color = colorScheme.outline.copy(alpha = 0.4f),
                            cornerRadius = GsTheme.shapes.cardInner,
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "离线沙盒 · 零网络访问 · 只读数据快照",
                        style = MiuixTheme.textStyles.footnote1,
                        color = colorScheme.onSurfaceVariantSummary,
                    )
                }

                if (current.summary.isNotBlank()) {
                    Text(
                        text = current.summary,
                        style = MiuixTheme.textStyles.body2,
                        color = colorScheme.onSurface,
                    )
                }

                // Auxiliary static warnings (collapsible)
                val warnings = validation?.warnings.orEmpty()
                if (warnings.isNotEmpty()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (warningsExpanded) {
                                "收起安全提示 (${warnings.size})"
                            } else {
                                "查看安全提示 (${warnings.size})"
                            },
                            modifier = Modifier
                                .squircleClip(GsTheme.shapes.chip)
                                .clickable { warningsExpanded = !warningsExpanded }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MiuixTheme.textStyles.footnote2,
                            color = colorScheme.primary,
                        )
                        if (warningsExpanded) {
                            Spacer(Modifier.height(4.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
                                    .squircleBorder(
                                        width = 0.75.dp,
                                        color = colorScheme.outline.copy(alpha = 0.4f),
                                        cornerRadius = GsTheme.shapes.cardInner,
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                warnings.forEach { warning ->
                                    Text(
                                        text = "• $warning",
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }

                if (validation == null || !validation.ok || sandboxedHtml == null) {
                    // Blocking validation failure: never instantiate a WebView.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .squircleClip(GsTheme.shapes.cardInner)
                            .squircleBackground(colorScheme.errorContainer, GsTheme.shapes.cardInner)
                            .squircleBorder(
                                width = 1.dp,
                                color = colorScheme.error.copy(alpha = 0.45f),
                                cornerRadius = GsTheme.shapes.cardInner,
                            )
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "交互视图未通过安全与预算校验",
                            style = GsTheme.emphasized(MiuixTheme.textStyles.body2, FontWeight.Medium),
                            color = colorScheme.error,
                        )
                        Text(
                            text = validation?.blockingError ?: "Artifact 校验失败，已阻止加载",
                            style = MiuixTheme.textStyles.footnote1,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(440.dp)
                            .squircleClip(GsTheme.shapes.cardInner)
                            .squircleBackground(colorScheme.surfaceContainer, GsTheme.shapes.cardInner)
                            .squircleBorder(
                                width = 0.75.dp,
                                color = colorScheme.outline.copy(alpha = 0.35f),
                                cornerRadius = GsTheme.shapes.cardInner,
                            ),
                    ) {
                        if (LocalInspectionMode.current) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "交互视图离线沙盒（预览）",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        } else {
                            key(current.artifactId, sandboxedHtml) {
                                IsolatedArtifactWebView(
                                    html = sandboxedHtml,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(spacing.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        text = "关闭",
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Suppress("DEPRECATION")
@Composable
private fun IsolatedArtifactWebView(
    html: String,
    modifier: Modifier = Modifier,
) {
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }
    var loadedHtml by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            val webView = webViewHolder[0]
            webViewHolder[0] = null
            if (webView != null) {
                try {
                    webView.stopLoading()
                    webView.loadUrl("about:blank")
                    webView.removeAllViews()
                    webView.destroy()
                } catch (_: Throwable) {
                    // Best-effort teardown of an already-detached WebView.
                }
            }
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                setBackgroundColor(AndroidColor.TRANSPARENT)
                overScrollMode = WebView.OVER_SCROLL_IF_CONTENT_SCROLLS
                settings.apply {
                    javaScriptEnabled = true
                    allowFileAccess = false
                    allowContentAccess = false
                    domStorageEnabled = false
                    databaseEnabled = false
                    cacheMode = WebSettings.LOAD_NO_CACHE
                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    javaScriptCanOpenWindowsAutomatically = false
                    setSupportMultipleWindows(false)
                    blockNetworkLoads = true
                    builtInZoomControls = false
                    displayZoomControls = false
                    setSupportZoom(false)
                }
                // Zero @JavascriptInterface bridges: data flows one-way via window.__GS_DATA__.
                webViewClient = OfflineArtifactWebViewClient()
                webViewHolder[0] = this
            }
        },
        update = { webView ->
            if (loadedHtml != html) {
                loadedHtml = html
                webView.loadDataWithBaseURL(
                    GenUiArtifactValidator.ARTIFACT_BASE_URL,
                    html,
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        },
    )
}
