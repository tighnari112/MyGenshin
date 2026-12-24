package com.mygenshin.feature.profile

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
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
import androidx.compose.runtime.remember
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
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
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
            navigationIcon = {
                GsActionIcon(
                    symbol = GsIcons.Back,
                    contentDescription = "返回",
                    onClick = onBack,
                )
            },
            contentPadding = innerPadding,
        ) {
            item(key = "login_tabs") {
                Box(modifier = Modifier.padding(horizontal = spacing.pageHorizontal)) {
                    TabRow(
                        tabs = LoginMode.entries.map { it.label },
                        selectedTabIndex = state.mode.ordinal,
                        onTabSelected = { index ->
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
                            style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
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
                                text = "请在下方登录米游社通行证，登录完成后点击「提取凭证并绑定」。",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(spacing.xs))
                            Text(
                                text = "登录过程完全由米游社官方页面处理，本应用不会自动绕过任何人机验证或安全验证。",
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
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
                                MiuixWebLoginView()
                            }
                        }
                    }
                    item(key = "web_extract") {
                        GsCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Button(
                                    onClick = {
                                        val cookie = readMiyousheCookies()
                                        onAction(
                                            AccountLoginAction.SubmitCookie(
                                                rawCookie = cookie,
                                                source = LoginSource.WEB,
                                            ),
                                        )
                                    },
                                    enabled = !state.isSubmittingWeb,
                                ) {
                                    Text("提取凭证并绑定")
                                }
                            }
                        }
                    }
                }
                LoginMode.MANUAL -> {
                    item(key = "manual_card") {
                        GsCard {
                            TextField(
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Button(
                                    onClick = {
                                        onAction(
                                            AccountLoginAction.SubmitCookie(
                                                rawCookie = state.manualCookie,
                                                source = LoginSource.MANUAL,
                                            ),
                                        )
                                    },
                                    enabled = state.manualCookie.isNotBlank() && !state.isSubmittingManual,
                                ) {
                                    Text("验证并绑定")
                                }
                            }
                        }
                    }
                }
            }
            item(key = "login_tips") {
                GsCard {
                    Text(
                        text = "支持的登录方式",
                        style = MiuixTheme.textStyles.footnote1.copy(fontWeight = FontWeight.Medium),
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(spacing.xs))
                    Text(
                        text = "扫码登录最安全便捷；网页登录适合扫码不便时使用；手动 Cookie 适合从浏览器导出的 SToken 或完整 Cookie。",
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
                        style = MiuixTheme.textStyles.main.copy(fontWeight = FontWeight.Medium),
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
            Spacer(Modifier.height(spacing.sm))
            TextButton(
                text = "刷新二维码",
                onClick = { onAction(AccountLoginAction.RefreshQr) },
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
            Text(
                text = "打开米游社 App，点击右上角扫一扫即可登录。二维码有效期较短，过期后请刷新。",
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun MiuixWebLoginView() {
    val webViewHolder = remember { arrayOfNulls<WebView>(1) }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                settings.userAgentString = settings.userAgentString.replace("; wv", "")
                val cookieManager = CookieManager.getInstance()
                cookieManager.setAcceptCookie(true)
                cookieManager.setAcceptThirdPartyCookies(this, true)
                setOnTouchListener { v, _ ->
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    false
                }
                webChromeClient = WebChromeClient()
                webViewClient = WebViewClient()
                loadUrl("https://m.miyoushe.com/ys/")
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

private fun readMiyousheCookies(): String {
    val cookieManager = CookieManager.getInstance()
    val userCookie = cookieManager.getCookie("https://user.mihoyo.com").orEmpty()
    val miyousheCookie = cookieManager.getCookie("https://m.miyoushe.com").orEmpty()
    val bbsCookie = cookieManager.getCookie("https://bbs.miyoushe.com").orEmpty()
    val takumiCookie = cookieManager.getCookie("https://api-takumi.mihoyo.com").orEmpty()
    return mergeCookieStrings(
        mergeCookieStrings(userCookie, miyousheCookie),
        mergeCookieStrings(bbsCookie, takumiCookie),
    )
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
