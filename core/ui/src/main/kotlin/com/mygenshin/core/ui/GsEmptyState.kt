package com.mygenshin.core.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.icon.GsIcons
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme

// Preserve positional calls with a sixth-argument callback as well as trailing lambdas.
@Composable
fun GsEmptyState(
    title: String,
    modifier: Modifier,
    description: String?,
    icon: VariableSymbol,
    actionText: String?,
    onAction: (() -> Unit)?,
) = GsEmptyState(title, modifier, description, icon, actionText, compact = false, onAction = onAction)

@Composable
fun GsEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    icon: VariableSymbol = GsIcons.Info,
    actionText: String? = null,
    compact: Boolean = false,
    onAction: (() -> Unit)? = null,
) {
    val spacing = GsTheme.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = if (compact) spacing.sm else spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painter = rememberSymbolPainter(icon, weight = SymbolWeights.Light),
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(if (compact) 32.dp else 48.dp),
        )
        Spacer(Modifier.height(if (compact) spacing.sm else spacing.md))
        Text(
            text = title,
            style = MiuixTheme.textStyles.title4,
            color = MiuixTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (description != null) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = description,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        }
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(if (compact) spacing.md else 20.dp))
            TextButton(
                text = actionText,
                onClick = onAction,
                minWidth = 148.dp,
                insideMargin = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

@Preview(name = "GsEmptyState Light", showBackground = true)
@Composable
private fun GsEmptyStateLightPreview() {
    GsPreviewSurface(dark = false) {
        GsEmptyState(
            title = "尚未绑定米游社账号",
            description = "登录后查看树脂、委托与派遣",
            icon = GsIcons.ResinTimer,
            actionText = "去登录",
            onAction = {},
        )
    }
}

@Preview(name = "GsEmptyState Dark", showBackground = true)
@Composable
private fun GsEmptyStateDarkPreview() {
    GsPreviewSurface(dark = true) {
        GsEmptyState(
            title = "尚未绑定米游社账号",
            description = "登录后查看树脂、委托与派遣",
            icon = GsIcons.ResinTimer,
            actionText = "去登录",
            onAction = {},
        )
    }
}
