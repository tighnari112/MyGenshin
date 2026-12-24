package com.mygenshin.core.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
fun GsCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    insideMargin: PaddingValues = PaddingValues(GsTheme.spacing.cardInner),
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = GsTheme.spacing
    val outerModifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = spacing.pageHorizontal)
        .padding(bottom = spacing.cardGap)
        .then(modifier)
    if (onClick == null) {
        Card(
            modifier = outerModifier,
            cornerRadius = GsTheme.shapes.card,
            insideMargin = insideMargin,
            content = content,
        )
    } else {
        Card(
            modifier = outerModifier,
            cornerRadius = GsTheme.shapes.card,
            insideMargin = insideMargin,
            pressFeedbackType = PressFeedbackType.Sink,
            onClick = onClick,
            content = content,
        )
    }
}

@Composable
private fun GsCardPreviewContent(onClick: (() -> Unit)? = null) {
    GsCard(onClick = onClick) {
        Text(
            text = "卡片标题",
            style = MiuixTheme.textStyles.main.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = "摘要文字使用 onSurfaceVariantSummary。",
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Preview(name = "GsCard Light", showBackground = true)
@Composable
private fun GsCardLightPreview() {
    GsPreviewSurface(dark = false) { GsCardPreviewContent(onClick = {}) }
}

@Preview(name = "GsCard Dark", showBackground = true)
@Composable
private fun GsCardDarkPreview() {
    GsPreviewSurface(dark = true) { GsCardPreviewContent(onClick = {}) }
}
