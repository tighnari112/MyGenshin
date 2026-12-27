package com.mygenshin.feature.profile

import android.annotation.SuppressLint
import android.webkit.JsPromptResult
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.PassportChallenge
import com.mygenshin.core.model.PassportOperation
import com.mygenshin.core.ui.GsBottomSheet
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsText
import com.mygenshin.core.ui.GsTextButton
import com.mygenshin.core.ui.GsTextField
import com.mygenshin.core.ui.gsDigitsOnlyTransformation

@Composable
internal fun PassportLoginCard(state: AccountLoginUiState, onAction: (AccountLoginAction) -> Unit) {
    val sms = state.mode == LoginMode.SMS
    GsCard {
        Column(verticalArrangement = Arrangement.spacedBy(GsTheme.spacing.md)) {
            GsText(
                text = "登录并绑定国服角色后，可在抽卡分析页复制链接或同步记录。密码和验证码不会保存。",
                style = GsTheme.textStyles.body2,
                color = GsTheme.colorScheme.onSurfaceVariantSummary,
            )
            GsTextField(
                value = state.account,
                onValueChange = { onAction(AccountLoginAction.EnterAccount(it)) },
                modifier = Modifier.fillMaxWidth(),
                label = if (sms) "+86 手机号" else "米哈游通行证账号",
                singleLine = true,
                sensitive = true,
                enabled = !state.busy,
                keyboardOptions = KeyboardOptions(keyboardType = if (sms) KeyboardType.Phone else KeyboardType.Text),
                inputTransformation = if (sms) gsDigitsOnlyTransformation(11) else null,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(GsTheme.spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GsTextField(
                    value = state.secret,
                    onValueChange = { onAction(AccountLoginAction.EnterSecret(it)) },
                    modifier = Modifier.weight(1f),
                    label = if (sms) "6 位验证码" else "密码",
                    singleLine = true,
                    sensitive = true,
                    enabled = !state.busy,
                    passwordMasked = !sms,
                    keyboardOptions = KeyboardOptions(keyboardType = if (sms) KeyboardType.NumberPassword else KeyboardType.Password),
                    inputTransformation = if (sms) gsDigitsOnlyTransformation(6) else null,
                )
                if (sms) {
                    GsTextButton(
                        text = if (state.smsSeconds > 0) "${state.smsSeconds} 秒后重发" else "获取验证码",
                        enabled = !state.busy && state.smsSeconds == 0 && state.account.length == 11,
                        onClick = { onAction(AccountLoginAction.SubmitPassport(PassportOperation.SEND_SMS)) },
                    )
                }
            }
            GsTextButton(
                text = if (state.submittingPassport) "请求中…" else "登录并绑定",
                modifier = Modifier.fillMaxWidth(),
                primary = true,
                enabled = !state.busy && state.account.isNotBlank() && state.secret.isNotEmpty(),
                onClick = {
                    val operation = if (sms) PassportOperation.SMS_LOGIN else PassportOperation.PASSWORD_LOGIN
                    onAction(AccountLoginAction.SubmitPassport(operation))
                },
            )
        }
    }
}

private const val VERIFY_ORIGIN = "https://verify.mygenshin.invalid/"

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
internal fun PassportVerificationSheet(challenge: PassportChallenge?, onAction: (AccountLoginAction) -> Unit) {
    GsBottomSheet(
        show = challenge != null,
        title = "米游社安全验证",
        onDismissRequest = { challenge?.let { onAction(AccountLoginAction.CompleteVerification(it, null)) } },
        scrollableContent = false,
    ) {
        val background = GsTheme.colorScheme.surface.toArgb()
        if (challenge != null) key(challenge, background) {
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(430.dp),
                factory = { context ->
                    WebView(context).apply {
                        setBackgroundColor(background)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowContentAccess = false
                        settings.allowFileAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        setOnTouchListener { view, _ ->
                            view.parent?.requestDisallowInterceptTouchEvent(true)
                            false
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                        }
                        // Only the local main document may return a result. No native JS interface.
                        webChromeClient = object : WebChromeClient() {
                            override fun onJsPrompt(
                                view: WebView, url: String?, message: String?, defaultValue: String?, result: JsPromptResult,
                            ): Boolean {
                                result.confirm("")
                                if (url == VERIFY_ORIGIN && message == "verification") {
                                    onAction(AccountLoginAction.CompleteVerification(challenge, defaultValue))
                                }
                                return true
                            }
                        }
                        loadDataWithBaseURL(VERIFY_ORIGIN, verificationHtml(challenge), "text/html", "UTF-8", null)
                    }
                },
                onRelease = {
                    it.stopLoading()
                    it.webChromeClient = null
                    it.destroy()
                },
            )
        }
    }
}

// Identifiers are restricted to ASCII by PassportProtocol. The page receives no login credentials.
private fun verificationHtml(challenge: PassportChallenge): String = """
    <!doctype html><html lang="zh-CN"><head>
    <meta name="viewport" content="width=device-width,initial-scale=1">
    <meta http-equiv="Content-Security-Policy" content="default-src 'none';
        script-src 'unsafe-inline' 'wasm-unsafe-eval' https://*.geetest.com https://*.geevisit.com https://*.gsensebot.com;
        style-src 'unsafe-inline' https://*.geetest.com https://*.geevisit.com https://*.gsensebot.com;
        font-src data: https://*.geetest.com https://*.geevisit.com https://*.gsensebot.com;
        connect-src https://*.geetest.com https://*.geevisit.com https://*.gsensebot.com;
        img-src data: blob: https://*.geetest.com https://*.geevisit.com https://*.gsensebot.com;
        media-src blob: https://*.geetest.com https://*.geevisit.com">
    <style>body{color:GrayText;text-align:center;background:transparent}</style></head>
    <body><p id="status">正在加载极验，请手动完成验证…</p>
    <script src="https://static.geetest.com/v4/gt4.js"></script>
    <script>
    function finish(data){window.prompt("verification",data || "")}
    function failed(){document.getElementById("status").textContent="验证加载失败，请关闭后重试"}
    try {
      initGeetest4({captchaId:"${challenge.captchaId}",riskType:"${challenge.riskType}",
        protocol:"https://",product:"bind",userInfo:JSON.stringify({session_id:"${challenge.sessionId}"})},
        function(widget){
          widget.onReady(function(){widget.showCaptcha()})
            .onSuccess(function(){finish(JSON.stringify(widget.getValidate()))})
            .onError(failed).onClose(function(){finish("")})
        })
    } catch(e){failed()}
    </script></body></html>
""".trimIndent()
