package com.mygenshin.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun GsSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    if (actionText != null && onAction != null) {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallTitle(
                text = title,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .padding(end = 12.dp)
                    .squircleClip(GsTheme.shapes.tag)
                    .clickable(onClick = onAction)
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionText,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    } else {
        SmallTitle(text = title, modifier = modifier)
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
