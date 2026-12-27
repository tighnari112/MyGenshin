package com.mygenshin.core.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme

@Composable
fun GsSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colorScheme = GsTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = GsTheme.spacing.pageHorizontal + 4.dp,
                end = if (actionText != null && onAction != null) 12.dp else GsTheme.spacing.pageHorizontal + 4.dp,
                top = 12.dp,
                bottom = 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GsText(
            text = title,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() },
            style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.Medium),
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (actionText != null && onAction != null) {
            GsButton(
                onClick = onAction,
                transparent = true,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp),
            ) {
                GsText(
                    text = actionText,
                    style = GsTheme.textStyles.footnote1,
                    color = colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Preview(name = "GsSectionHeader Light", showBackground = true)
@Composable
private fun GsSectionHeaderLightPreview() {
    GsPreviewSurface(dark = false) {
        androidx.compose.foundation.layout.Column {
            GsSectionHeader(title = "实时便笺")
            GsSectionHeader(title = "今日可刷材料", actionText = "查看全部", onAction = {})
        }
    }
}

@Preview(name = "GsSectionHeader Dark", showBackground = true)
@Composable
private fun GsSectionHeaderDarkPreview() {
    GsPreviewSurface(dark = true) {
        androidx.compose.foundation.layout.Column {
            GsSectionHeader(title = "实时便笺")
            GsSectionHeader(title = "今日可刷材料", actionText = "查看全部", onAction = {})
        }
    }
}
