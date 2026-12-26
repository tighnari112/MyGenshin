package com.mygenshin.feature.profile

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.AccountRepository
import com.mygenshin.core.model.QrLoginSession
import com.mygenshin.core.ui.GsActionIcon
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsPage
import com.mygenshin.core.ui.GsPreviewSurface
import com.mygenshin.core.ui.GsQrCodeImage
import com.mygenshin.core.ui.GsSegmentedTabs
import com.mygenshin.core.ui.GsTextField
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AccountLoginRoute(
    accountRepository: AccountRepository,
    onBack: () -> Unit,
    onLoginSuccess: () -> Unit,
) {
    val viewModel: AccountLoginViewModel = viewModel(
        factory = AccountLoginViewModel.factory(accountRepository),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.loginSucceeded) {
        if (state.loginSucceeded) {
            onLoginSuccess()
        }
    }
    AccountLoginScreen(
        state = state,
        onAction = viewModel::onAction,
        onBack = onBack,
    )
}

@Composable
fun AccountLoginScreen(
    state: AccountLoginUiState,
    onAction: (AccountLoginAction) -> Unit,
    onBack: () -> Unit,
) {
    val spacing = GsTheme.spacing
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }
    var webPortalUrl by remember { mutableStateOf(WEB_URL_MIYOUSHE) }
    var webAuthDetected by remember { mutableStateOf(false) }

    LaunchedEffect(state.mode, state.qrSession?.ticket, state.qrStatus) {
        val shouldPoll = state.mode == LoginMode.QR &&
            state.qrSession != null &&
            (state.qrStatus == QrUiStatus.Waiting || state.qrStatus == QrUiStatus.Scanned)
        if (shouldPoll) {
            while (true) {
                delay(2_500L)
                onAction(AccountLoginAction.PollQr)
            }
        }
    }
    Scaffold(containerColor = MiuixTheme.colorScheme.surface) { innerPadding ->
        GsPage(
            title = "米游社登录",
            contentPadding = innerPadding,
        ) {
            item(key = "login_tabs") {
                Box(
                    modifier = Modifier
                        .padding(horizontal = spacing.pageHorizontal)
                        .padding(bottom = spacing.cardGap),
                ) {
                    GsSegmentedTabs(
                        tabs = LoginMode.entries.map { it.label },
                        selectedIndex = state.mode.ordinal,
                        onSelect = { index ->
                            onAction(AccountLoginAction.SelectMode(LoginMode.entries[index]))
                        },
                    )
                }
            }
            if (state.errorMessage != null) {
                item(key = "login_error") {
                    GsCard {
                        Text(
                            text = "操作未完成",
                            style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                            color = MiuixTheme.colorScheme.error,
                        )
                        Spacer(Modifier.height(spacing.xs))
                        Text(
                            text = state.errorMessage,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            if (state.isSubmittingWeb || state.isSubmittingManual) {
                item(key = "login_binding") {
                    GsCard {
                        Text(
                            text = "正在验证凭证并绑定米游社账号…",
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                }
            }
            when (state.mode) {
                LoginMode.QR -> {
                    item(key = "qr_card") {
                        QrLoginCard(
                            state = state,
                            onAction = onAction,
                        )
                    }
                }
                LoginMode.WEB -> {
                    item(key = "web_hint") {
                        GsCard {
                            Text(
                                text = if (webAuthDetected) {
                                    "已检测到登录凭证，点击下方「提取凭证并绑定」即可完成。"
                                } else {
                                    "请在下方网页完成登录；若当前页面无法登录，可切换至「通行证页」。"
                                },
                                style = MiuixTheme.textStyles.body2,
                                color = if (webAuthDetected) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                            Spacer(Modifier.height(spacing.sm))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                TextButton(
                                    text = "米游社网页",
                                    onClick = {
                                        webPortalUrl = WEB_URL_MIYOUSHE
                                        webViewHolder[0]?.loadUrl(WEB_URL_MIYOUSHE)
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = if (webPortalUrl == WEB_URL_MIYOUSHE) {
                                        ButtonDefaults.textButtonColorsPrimary()
                                    } else {
                                        ButtonDefaults.textButtonColors()
                                    },
                                )
                                TextButton(
                                    text = "通行证页",
                                    onClick = {
                                        webPortalUrl = WEB_URL_PASSPORT
                                        webViewHolder[0]?.loadUrl(WEB_URL_PASSPORT)
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = if (webPortalUrl == WEB_URL_PASSPORT) {
                                        ButtonDefaults.textButtonColorsPrimary()
                                    } else {
                                        ButtonDefaults.textButtonColors()
                                    },
                                )
                                TextButton(
                                    text = "刷新",
                                    onClick = { webViewHolder[0]?.reload() },
                                    colors = ButtonDefaults.textButtonColors(),
                                )
                            }
                        }
                    }
                    item(key = "web_view") {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = spacing.pageHorizontal)
                                .padding(bottom = spacing.cardGap)
                                .fillMaxWidth()
                                .height(540.dp)
                                .squircleClip(cornerRadius = GsTheme.shapes.card)
                                .background(MiuixTheme.colorScheme.surfaceContainer),
                        ) {
                            if (LocalInspectionMode.current) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "米游社通行证网页登录（预览）",
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            } else {
                                MiuixWebLoginView(
                                    initialUrl = webPortalUrl,
                                    webViewHolder = webViewHolder,
                                    onAuthCookieDetected = { detected -> webAuthDetected = detected },
                                )
                            }
                        }
                    }
                    item(key = "web_extract") {
                        GsCard {
                            TextButton(
                                text = if (state.isSubmittingWeb) "绑定中…" else "提取凭证并绑定",
                                onClick = {
                                    extractMiyousheCookies(webViewHolder[0]) { cookie ->
                                        onAction(
                                            AccountLoginAction.SubmitCookie(
                                                rawCookie = cookie,
                                                source = LoginSource.WEB,
                                            ),
                                        )
                                    }
                                },
                                enabled = !state.isSubmittingWeb,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
                LoginMode.MANUAL -> {
                    item(key = "manual_card") {
                        GsCard {
                            GsTextField(
                                value = state.manualCookie,
                                onValueChange = {
                                    onAction(AccountLoginAction.UpdateManualCookie(it))
                                },
                                modifier = Modifier.fillMaxWidth(),
                                label = "粘贴米游社 Cookie 或 SToken",
                                useLabelAsPlaceholder = true,
                                singleLine = false,
                                minLines = 4,
                                maxLines = 6,
                            )
                            Spacer(Modifier.height(spacing.md))
                            Text(
                                text = "凭证仅通过 Android Keystore AES-256-GCM 加密保存在本机，直连米游社官方接口，不经过任何第三方服务器。",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(spacing.md))
                            TextButton(
                                text = if (state.isSubmittingManual) "验证中…" else "验证并绑定",
                                onClick = {
                                    onAction(
                                        AccountLoginAction.SubmitCookie(
                                            rawCookie = state.manualCookie,
                                            source = LoginSource.MANUAL,
                                        ),
                                    )
                                },
                                enabled = state.manualCookie.isNotBlank() && !state.isSubmittingManual,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
            }
            item(key = "login_tips") {
                GsCard {
                    Text(
                        text = "凭证仅经 Android Keystore 加密存储于本机，直连米游社官方接口。",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

@Composable
private fun QrLoginCard(
    state: AccountLoginUiState,
    onAction: (AccountLoginAction) -> Unit,
) {
    val spacing = GsTheme.spacing
    GsCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val session = state.qrSession
            when {
                state.isSubmittingWeb || state.isSubmittingManual -> {
                    Spacer(Modifier.height(spacing.lg))
                    Text(
                        text = "正在绑定账号…",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(spacing.lg))
                }
                state.qrStatus == QrUiStatus.Loading || state.qrStatus == QrUiStatus.Confirming -> {
                    Spacer(Modifier.height(spacing.xl))
                    Text(
                        text = if (state.qrStatus == QrUiStatus.Confirming) {
                            "正在完成登录…"
                        } else {
                            "正在获取二维码…"
                        },
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(spacing.xl))
                }
                session != null -> {
                    Box(contentAlignment = Alignment.Center) {
                        GsQrCodeImage(
                            content = session.url,
                            size = 200.dp,
                        )
                        if (state.qrStatus == QrUiStatus.Expired) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .squircleClip(GsTheme.shapes.cardInner)
                                    .squircleBackground(
                                        color = MiuixTheme.colorScheme.surface.copy(alpha = 0.86f),
                                        cornerRadius = GsTheme.shapes.cardInner,
                                    )
                                    .clickable { onAction(AccountLoginAction.RefreshQr) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "二维码已过期\n点击刷新",
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(spacing.md))
                    Text(
                        text = when (state.qrStatus) {
                            QrUiStatus.Waiting -> "请使用「米游社 App」扫码"
                            QrUiStatus.Scanned -> "已扫码，请在米游社确认登录"
                            QrUiStatus.Expired -> "二维码已过期（点击刷新）"
                            QrUiStatus.Failed -> "二维码登录失败，请刷新重试"
                            QrUiStatus.Loading, QrUiStatus.Confirming -> "正在获取二维码…"
                        },
                        style = GsTheme.emphasized(MiuixTheme.textStyles.main, FontWeight.Medium),
                        color = if (state.qrStatus == QrUiStatus.Scanned) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurface
                        },
                        textAlign = TextAlign.Center,
                    )
                }
                else -> {
                    Spacer(Modifier.height(spacing.xl))
                    Text(
                        text = "二维码加载失败",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(spacing.xl))
                }
            }
            Spacer(Modifier.height(spacing.md))
            TextButton(
                text = "刷新二维码",
                onClick = { onAction(AccountLoginAction.RefreshQr) },
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = "请使用米游社 App 扫一扫确认登录",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private const val WEB_URL_MIYOUSHE = "https://m.miyoushe.com/ys/"
private const val WEB_URL_PASSPORT = "https://user.mihoyo.com/"

private val MIYOUSHE_COOKIE_URLS = listOf(
    "https://m.miyoushe.com/",
    "https://www.miyoushe.com/",
    "https://bbs.miyoushe.com/",
    "https://miyoushe.com/",
    "https://passport.miyoushe.com/",
    "https://passport-api.miyoushe.com/",
    "https://bbs-api.miyoushe.com/",
    "https://user.mihoyo.com/",
    "https://mihoyo.com/",
    "https://passport-api.mihoyo.com/",
    "https://api-takumi.mihoyo.com/",
    "https://api-takumi-record.mihoyo.com/",
    "https://webstatic.mihoyo.com/",
    "https://act.mihoyo.com/",
)

private val ALLOWED_LOGIN_HOST_SUFFIXES = listOf(
    "mihoyo.com",
    "miyoushe.com",
    "geetest.com",
    "geevisit.com",
)

internal fun isAllowedMiyousheLoginUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = runCatching { java.net.URI(url.trim()) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    val host = uri.host?.lowercase()?.trimEnd('.').orEmpty()
    if (host.isEmpty()) return false
    return ALLOWED_LOGIN_HOST_SUFFIXES.any { suffix ->
        host == suffix || host.endsWith(".$suffix")
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun MiuixWebLoginView(
    initialUrl: String,
    webViewHolder: Array<WebView?>,
    onAuthCookieDetected: (Boolean) -> Unit,
) {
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
                settings.userAgentString = settings.userAgentString.replace("; wv", "")
                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(this, true)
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
                        val urlStr = request?.url?.toString()
                        val isMainFrame = request?.isForMainFrame != false
                        if (isMainFrame) {
                            // Strictly confine top-level login navigation to official HTTPS MiHoYo/Miyoushe/Geetest origins
                            return !isAllowedMiyousheLoginUrl(urlStr)
                        }
                        val scheme = request.url?.scheme?.lowercase().orEmpty()
                        return scheme != "https"
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        try {
                            CookieManager.getInstance().flush()
                        } catch (_: Throwable) {
                        }
                        val safeUrl = url?.takeIf { isAllowedMiyousheLoginUrl(it) }
                        val cmCookies = readMiyousheCookies(safeUrl)
                        if (hasMiyousheAuthCookie(cmCookies)) {
                            onAuthCookieDetected(true)
                        } else if (view != null && safeUrl != null) {
                            view.evaluateJavascript("document.cookie") { jsRaw ->
                                val jsCookie = decodeJsCookieString(jsRaw)
                                val combined = mergeCookieStrings(cmCookies, jsCookie)
                                onAuthCookieDetected(hasMiyousheAuthCookie(combined))
                            }
                        }
                    }
                }
                loadUrl(initialUrl)
                webViewHolder[0] = this
            }
        },
    )
    DisposableEffect(Unit) {
        onDispose {
            webViewHolder[0]?.stopLoading()
            webViewHolder[0]?.destroy()
            webViewHolder[0] = null
        }
    }
}

private fun readMiyousheCookies(currentUrl: String? = null): String {
    val cookieManager = CookieManager.getInstance()
    try {
        cookieManager.flush()
    } catch (_: Throwable) {
    }
    val collected = mutableListOf<String>()
    if (!currentUrl.isNullOrBlank() && isAllowedMiyousheLoginUrl(currentUrl)) {
        cookieManager.getCookie(currentUrl)?.takeIf { it.isNotBlank() }?.let { collected += it }
    }
    for (url in MIYOUSHE_COOKIE_URLS) {
        cookieManager.getCookie(url)?.takeIf { it.isNotBlank() }?.let { collected += it }
    }
    return mergeCookieStrings(*collected.toTypedArray())
}

private fun extractMiyousheCookies(
    webView: WebView?,
    onResult: (String) -> Unit,
) {
    val currentUrl = webView?.url?.takeIf { isAllowedMiyousheLoginUrl(it) }
    val cmCookies = readMiyousheCookies(currentUrl)
    if (webView == null || currentUrl == null) {
        onResult(cmCookies)
        return
    }
    webView.evaluateJavascript("document.cookie") { jsRaw ->
        val jsCookie = decodeJsCookieString(jsRaw)
        val merged = mergeCookieStrings(cmCookies, jsCookie)
        onResult(merged)
    }
}

private val previewQrState = AccountLoginUiState(
    mode = LoginMode.QR,
    qrStatus = QrUiStatus.Waiting,
    qrSession = QrLoginSession(
        ticket = "preview-ticket",
        url = "https://user.mihoyo.com/qr_login/?ticket=preview-ticket",
        deviceId = "preview-device",
    ),
)

@Preview(name = "Account Login QR Light", showBackground = true)
@Composable
private fun AccountLoginQrLightPreview() {
    GsPreviewSurface(dark = false) {
        AccountLoginScreen(
            state = previewQrState,
            onAction = {},
            onBack = {},
        )
    }
}

@Preview(name = "Account Login Manual Dark", showBackground = true)
@Composable
private fun AccountLoginManualDarkPreview() {
    GsPreviewSurface(dark = true) {
        AccountLoginScreen(
            state = AccountLoginUiState(
                mode = LoginMode.MANUAL,
                manualCookie = "ltoken=preview; ltuid=10001",
            ),
            onAction = {},
            onBack = {},
        )
    }
}

@Preview(name = "Account Login Web Light", showBackground = true)
@Composable
private fun AccountLoginWebLightPreview() {
    GsPreviewSurface(dark = false) {
        AccountLoginScreen(
            state = AccountLoginUiState(mode = LoginMode.WEB),
            onAction = {},
            onBack = {},
        )
    }
}
