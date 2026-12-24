package com.mygenshin.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsResinStateOf
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun GsResinRing(
    current: Int,
    modifier: Modifier = Modifier,
    max: Int = 200,
    size: Dp = 96.dp,
    strokeWidth: Dp = 8.dp,
    caption: String? = null,
) {
    val colors = GsTheme.colors
    val typography = GsTheme.typography
    val spacing = GsTheme.spacing
    val effects = GsTheme.effects
    val targetFraction = if (max > 0) {
        (current.toFloat() / max.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = if (effects.animationsEnabled) tween(durationMillis = 500) else snap(),
        label = "resinProgress",
    )
    val progressColor = colors.resin(gsResinStateOf(current, max))
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(size),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val stroke = strokeWidth.toPx()
                val inset = stroke / 2f
                val arcSize = Size(
                    width = this.size.width - stroke,
                    height = this.size.height - stroke,
                )
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = colors.resinTrack,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                drawArc(
                    color = progressColor,
                    startAngle = -90f,
                    sweepAngle = 360f * animatedFraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = current.toString(),
                    style = if (size >= 88.dp) typography.numberDisplay else typography.numberTitle,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    text = "/$max",
                    style = typography.numberCaption,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
        }
        if (caption != null) {
            Spacer(Modifier.height(spacing.xs))
            Text(
                text = caption,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Preview(name = "GsResinRing Light", showBackground = true)
@Composable
private fun GsResinRingLightPreview() {
    GsPreviewSurface(dark = false) {
        GsResinRing(current = 172, caption = "即将回满")
    }
}

@Preview(name = "GsResinRing Dark", showBackground = true)
@Composable
private fun GsResinRingDarkPreview() {
    GsPreviewSurface(dark = true) {
        GsResinRing(current = 172, caption = "即将回满")
    }
}
