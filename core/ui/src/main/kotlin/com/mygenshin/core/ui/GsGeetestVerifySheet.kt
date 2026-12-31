package com.mygenshin.core.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.model.GeetestChallenge
import com.mygenshin.core.model.GeetestValidation
import kotlinx.coroutines.launch

/**
 * Interactive user-driven Geetest v3 verification sheet for Miyoushe retcode 1034.
 *
 * The user completes the official Geetest challenge directly inside a visible WebView;
 * no automated solving or bypassing is performed.
 */
@Composable
fun GsGeetestVerifySheet(
    show: Boolean,
    onDismiss: () -> Unit,
    onCreateChallenge: suspend () -> Result<GeetestChallenge>,
    onSubmitValidation: suspend (GeetestValidation, Boolean) -> Result<String>,
    onVerified: () -> Unit,
) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    val scope = rememberCoroutineScope()

    var reloadNonce by remember { mutableIntStateOf(0) }
    var isCreating by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var useOfficialWebFallback by remember { mutableStateOf(false) }
    var challenge by remember { mutableStateOf<GeetestChallenge?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(show, reloadNonce) {
        if (!show) {
            challenge = null
            errorMessage = null
            isCreating = false
            isSubmitting = false
            useOfficialWebFallback = false
            return@LaunchedEffect
        }
        isCreating = true
        isSubmitting = false
        useOfficialWebFallback = false
        errorMessage = null
        challenge = null
        onCreateChallenge()
            .onSuccess { created ->
                challenge = created
                isCreating = false
            }
            .onFailure { err ->
                errorMessage = err.message ?: "无法获取安全验证参数，请稍后重试"
                isCreating = false
            }
    }

    GsBottomSheet(
        show = show,
        title = "米游社安全验证",
        onDismissRequest = onDismiss,
        scrollableContent = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(),
        ) {
            GsText(
                text = if (useOfficialWebFallback) {
                    "请在下方米游社官方战绩页完成安全验证（若弹出滑块/点选请完成），看到实时便笺后点击「已完成，刷新数据」。"
                } else {
                    "请在下方手动完成米游社极验安全验证，通过后将自动继续刷新数据。"
                },
                style = GsTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(spacing.md))

            when {
                useOfficialWebFallback -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(440.dp)
                            .gsClip(GsTheme.shapes.cardInner),
                    ) {
                        if (LocalInspectionMode.current) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                GsText(
                                    text = "米游社官方战绩页验证（预览）",
                                    style = GsTheme.textStyles.body2,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        } else {
                            OfficialRecordFallbackWebView(
                                cookieHeader = challenge?.webCookieHeader.orEmpty(),
                                userAgent = challenge?.userAgent.orEmpty(),
                            )
                        }
                    }
                }

                isCreating -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GsInfiniteProgressIndicator(Modifier.fillMaxWidth(0.6f))
                        Spacer(Modifier.height(spacing.md))
                        GsText(
                            text = "正在请求米游社安全验证…",
                            style = GsTheme.textStyles.body2,
                            color = colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }

                isSubmitting -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GsInfiniteProgressIndicator(Modifier.fillMaxWidth(0.6f))
                        Spacer(Modifier.height(spacing.md))
                        GsText(
                            text = "正在提交验证结果…",
                            style = GsTheme.textStyles.body2,
                            color = colorScheme.primary,
                        )
                    }
                }

                errorMessage != null -> {
                    val copyText = rememberGsCopyText("GeetestError")
                    var copied by remember(errorMessage) { mutableStateOf(false) }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = spacing.md),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        SelectionContainer {
                            GsText(
                                text = errorMessage.orEmpty(),
                                style = GsTheme.textStyles.body2,
                                color = colorScheme.error,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        ) {
                            GsTextButton(
                                text = if (copied) "已复制" else "复制错误信息",
                                onClick = {
                                    copyText(errorMessage.orEmpty())
                                    copied = true
                                },
                            )
                            GsTextButton(
                                text = "改用官方网页验证",
                                onClick = {
                                    errorMessage = null
                                    useOfficialWebFallback = true
                                },
                                primary = true,
                            )
                        }
                    }
                }

                challenge != null -> {
                    val activeChallenge = challenge!!
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(420.dp)
                            .gsClip(GsTheme.shapes.cardInner),
                    ) {
                        if (LocalInspectionMode.current) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                GsText(
                                    text = "极验安全验证区域（预览）",
                                    style = GsTheme.textStyles.body2,
                                    color = colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        } else {
                            GeetestInteractiveWebView(
                                challenge = activeChallenge,
                                onSuccess = { validation ->
                                    if (!isSubmitting) {
                                        isSubmitting = true
                                        errorMessage = null
                                        scope.launch {
                                            onSubmitValidation(validation, activeChallenge.useBbsEndpoint)
                                                .onSuccess {
                                                    isSubmitting = false
                                                    onDismiss()
                                                    onVerified()
                                                }
                                                .onFailure { err ->
                                                    isSubmitting = false
                                                    errorMessage = err.message ?: "验证提交失败，请重试"
                                                }
                                        }
                                    }
                                },
                                onError = { msg ->
                                    errorMessage = msg
                                },
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(spacing.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsTextButton(
                    text = "关闭",
                    onClick = onDismiss,
                )
                if (useOfficialWebFallback) {
                    GsTextButton(
                        text = "已完成，刷新数据",
                        onClick = {
                            onDismiss()
                            onVerified()
                        },
                        primary = true,
                    )
                } else {
                    GsTextButton(
                        text = "官方网页验证",
                        onClick = {
                            errorMessage = null
                            useOfficialWebFallback = true
                        },
                    )
                    GsTextButton(
                        text = "重新获取验证",
                        onClick = { reloadNonce += 1 },
                        primary = true,
                    )
                }
            }
            Spacer(Modifier.height(spacing.md))
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun GeetestInteractiveWebView(
    challenge: GeetestChallenge,
    onSuccess: (GeetestValidation) -> Unit,
    onError: (String) -> Unit,
) {
    val isDark = GsTheme.isDark
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }
    val latestOnSuccess by rememberUpdatedState(onSuccess)
    val latestOnError by rememberUpdatedState(onError)

    val html = remember(challenge.gt, challenge.challenge, challenge.newCaptcha, isDark) {
        buildGeetestHtml(
            gt = challenge.gt,
            challenge = challenge.challenge,
            newCaptcha = challenge.newCaptcha,
            isDark = isDark,
        )
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.setSupportMultipleWindows(false)
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                // Geetest binds its validation proof to the browser User-Agent; keep it identical
                // to the User-Agent used by createVerification and verifyVerification.
                settings.userAgentString = challenge.userAgent.ifBlank {
                    settings.userAgentString
                        .replace("; wv", "")
                        .ifBlank { MOBILE_CHROME_UA }
                }

                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(this, false)

                // Prevent parent sheet/scroll container from stealing Geetest slider drag events
                setOnTouchListener { v, _ ->
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    false
                }

                webChromeClient = object : WebChromeClient() {
                    override fun onJsPrompt(
                        view: WebView?,
                        url: String?,
                        message: String?,
                        defaultValue: String?,
                        result: android.webkit.JsPromptResult?,
                    ): Boolean {
                        if (result == null) return false
                        val isTrustedOrigin = url != null && url.startsWith(GEETEST_BASE_URL)
                        if (isTrustedOrigin && message == GEETEST_PROMPT_SUCCESS && !defaultValue.isNullOrBlank()) {
                            val parts = defaultValue.split('\u001F')
                            if (parts.size >= 3) {
                                mainHandler.post {
                                    latestOnSuccess(
                                        GeetestValidation(
                                            challenge = parts[0],
                                            validate = parts[1],
                                            seccode = parts[2],
                                        ),
                                    )
                                }
                            }
                            result.confirm("")
                            return true
                        }
                        if (isTrustedOrigin && message == GEETEST_PROMPT_ERROR) {
                            val errMsg = defaultValue.orEmpty().ifBlank { "极验组件加载失败，请点击重新获取验证" }
                            mainHandler.post { latestOnError(errMsg) }
                            result.confirm("")
                            return true
                        }
                        result.cancel()
                        return true
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean = true
                }
                // Tag and initial load happen once inside `update` so Geetest's single-use
                // challenge is never initialized twice on mount.
                webViewHolder[0] = this
            }
        },
        update = { webView ->
            if (challenge.userAgent.isNotBlank() && webView.settings.userAgentString != challenge.userAgent) {
                webView.settings.userAgentString = challenge.userAgent
            }
            if (webView.tag != challenge.challenge) {
                webView.tag = challenge.challenge
                webView.loadDataWithBaseURL(
                    GEETEST_BASE_URL,
                    html,
                    "text/html",
                    "UTF-8",
                    null,
                )
            }
        },
    )

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            webViewHolder[0]?.apply {
                stopLoading()
                destroy()
            }
            webViewHolder[0] = null
        }
    }
}

private fun escapeJsStringLiteral(raw: String): String = buildString(raw.length + 8) {
    for (ch in raw) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\'' -> append("\\'")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '<' -> append("\\u003C")
            '>' -> append("\\u003E")
            '&' -> append("\\u0026")
            else -> if (ch.code < 0x20) append(String.format("\\u%04x", ch.code)) else append(ch)
        }
    }
}

private fun buildGeetestHtml(
    gt: String,
    challenge: String,
    newCaptcha: Boolean,
    isDark: Boolean,
): String {
    val safeGt = escapeJsStringLiteral(gt.trim())
    val safeChallenge = escapeJsStringLiteral(challenge.trim())
    val statusColor = if (isDark) "#B8C0CC" else "#666666"
    return """
        <!DOCTYPE html>
        <html lang="zh-CN">
        <head>
          <meta charset="UTF-8" />
          <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline' https://*.geetest.com https://*.geevisit.com; style-src 'unsafe-inline' https://*.geetest.com https://*.geevisit.com; img-src data: https://*.geetest.com https://*.geevisit.com; connect-src https://*.geetest.com https://*.geevisit.com; font-src data: https://*.geetest.com https://*.geevisit.com; frame-src https://*.geetest.com https://*.geevisit.com;" />
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
          <style>
            html, body {
              margin: 0;
              padding: 0;
              width: 100%;
              min-height: 100%;
              background: transparent;
              font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
              display: flex;
              flex-direction: column;
              align-items: center;
              justify-content: flex-start;
              box-sizing: border-box;
            }
            #status {
              margin: 18px 16px 12px 16px;
              font-size: 14px;
              color: $statusColor;
              text-align: center;
            }
            #captcha {
              width: calc(100% - 24px);
              max-width: 340px;
              min-height: 52px;
              margin: 0 auto;
            }
          </style>
        </head>
        <body>
          <div id="status">正在加载极验安全验证…</div>
          <div id="captcha"></div>
          <script>
            (function() {
              var scripts = [
                "https://static.geetest.com/static/js/gt.0.5.2.js",
                "https://static.geevisit.com/static/js/gt.0.5.2.js",
                "https://static.geetest.com/static/js/gt.0.5.0.js",
                "https://static.geevisit.com/static/js/gt.0.5.0.js",
                "https://static.geetest.com/static/tools/gt.js",
                "https://static.geevisit.com/static/tools/gt.js"
              ];
              var idx = 0;
              var submitted = false;

              function setStatus(text) {
                var el = document.getElementById("status");
                if (el) el.textContent = text;
              }

              function startGeetest() {
                if (typeof window.initGeetest !== "function") {
                  loadNextScript();
                  return;
                }
                setStatus("正在初始化安全验证…");
                window.initGeetest({
                  protocol: "https://",
                  gt: "$safeGt",
                  challenge: "$safeChallenge",
                  new_captcha: ${if (newCaptcha) "true" else "false"},
                  offline: false,
                  api_server: "api.geetest.com",
                  product: "bind",
                  width: "100%",
                  https: true,
                  lang: "zh-cn"
                }, function(captchaObj) {
                  captchaObj.onReady(function() {
                    setStatus("请完成安全验证");
                    try {
                      captchaObj.verify();
                    } catch (e) {
                      captchaObj.appendTo("#captcha");
                    }
                  });
                  captchaObj.onSuccess(function() {
                    if (submitted) return;
                    var result = captchaObj.getValidate();
                    if (result && result.geetest_validate) {
                      submitted = true;
                      var ch = (result.geetest_challenge || "$safeChallenge").trim();
                      var vl = String(result.geetest_validate).trim();
                      var sc = (result.geetest_seccode ? String(result.geetest_seccode).trim() : (vl + "|jordan"));
                      setStatus("验证通过，正在提交…");
                      window.prompt("$GEETEST_PROMPT_SUCCESS", ch + "\u001F" + vl + "\u001F" + sc);
                    }
                  });
                  captchaObj.onClose(function() {
                    if (!submitted) {
                      setStatus("验证已取消，可点击下方「重新获取验证」重试");
                    }
                  });
                  captchaObj.onError(function(err) {
                    var msg = (err && err.msg) ? ("极验验证出错：" + err.msg) : "极验验证出错，请重试";
                    setStatus(msg);
                    window.prompt("$GEETEST_PROMPT_ERROR", msg);
                  });
                });
              }

              function loadNextScript() {
                if (idx >= scripts.length) {
                  setStatus("无法加载极验验证脚本，请检查网络后重试");
                  window.prompt("$GEETEST_PROMPT_ERROR", "无法加载极验验证脚本，请检查网络后重试");
                  return;
                }
                var s = document.createElement("script");
                s.src = scripts[idx++];
                s.async = true;
                s.onload = startGeetest;
                s.onerror = loadNextScript;
                document.head.appendChild(s);
              }

              loadNextScript();
            })();
          </script>
        </body>
        </html>
    """.trimIndent()
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun OfficialRecordFallbackWebView(
    cookieHeader: String,
    userAgent: String,
) {
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                @Suppress("DEPRECATION")
                settings.databaseEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.setSupportMultipleWindows(false)
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                settings.userAgentString = userAgent.ifBlank {
                    settings.userAgentString.replace("; wv", "").ifBlank { MOBILE_CHROME_UA }
                }

                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(this, true)
                if (cookieHeader.isNotBlank()) {
                    val domainUrlPairs = listOf(
                        ".mihoyo.com" to "https://webstatic.mihoyo.com/",
                        ".mihoyo.com" to "https://api-takumi-record.mihoyo.com/",
                        ".miyoushe.com" to "https://m.miyoushe.com/",
                    )
                    cookieHeader.split(';').forEach { part ->
                        val trimmed = part.trim()
                        val eqIdx = trimmed.indexOf('=')
                        if (eqIdx > 0) {
                            val name = trimmed.substring(0, eqIdx).trim()
                            val value = trimmed.substring(eqIdx + 1).trim()
                            if (name.isNotEmpty() && value.isNotEmpty()) {
                                for ((domain, u) in domainUrlPairs) {
                                    cookieManager.setCookie(u, "$name=$value; Domain=$domain; Path=/; Secure")
                                }
                            }
                        }
                    }
                    try {
                        cookieManager.flush()
                    } catch (_: Throwable) {
                        // Best-effort cookie flush
                    }
                }

                setOnTouchListener { v, _ ->
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    false
                }
                webChromeClient = WebChromeClient()
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean {
                        val uri = request?.url ?: return true
                        if (!uri.scheme.equals("https", ignoreCase = true)) return true
                        if (request.isForMainFrame) {
                            val host = uri.host?.lowercase()?.trimEnd('.').orEmpty()
                            val allowed = listOf("mihoyo.com", "miyoushe.com", "geetest.com", "geevisit.com")
                            return allowed.none { s -> host == s || host.endsWith(".$s") }
                        }
                        return false
                    }
                }
                loadUrl(OFFICIAL_DAILY_NOTE_WEB_URL)
                webViewHolder[0] = this
            }
        },
    )
    DisposableEffect(Unit) {
        onDispose {
            webViewHolder[0]?.stopLoading()
            webViewHolder[0]?.clearCache(true)
            webViewHolder[0]?.destroy()
            webViewHolder[0] = null
            try {
                val cm = CookieManager.getInstance()
                cm.removeAllCookies(null)
                cm.flush()
                android.webkit.WebStorage.getInstance().deleteAllData()
            } catch (_: Throwable) {
                // Best-effort cleanup of injected Miyoushe session cookies
            }
        }
    }
}

private const val GEETEST_BASE_URL = "https://verify.mygenshin.invalid/"
private const val GEETEST_PROMPT_SUCCESS = "mygenshin_geetest_success"
private const val GEETEST_PROMPT_ERROR = "mygenshin_geetest_error"
private const val OFFICIAL_DAILY_NOTE_WEB_URL =
    "https://webstatic.mihoyo.com/app/community-game-records/index.html?bbs_presentation_style=fullscreen&v=101&gid=2#/ys/daily"
private const val MOBILE_CHROME_UA =
    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
