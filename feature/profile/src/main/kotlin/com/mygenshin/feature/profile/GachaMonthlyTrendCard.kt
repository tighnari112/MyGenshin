package com.mygenshin.feature.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.model.GachaMonthlyBucket
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsText

@Composable
internal fun GachaMonthlyTrendCard(months: List<GachaMonthlyBucket>) {
    val peak = months.maxByOrNull { it.totalPulls } ?: return
    val muted = GsTheme.colorScheme.onSurfaceVariantSummary
    val spacing = GsTheme.spacing
    GsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GsText(
                "月度抽卡趋势", Modifier.weight(1f),
                style = GsTheme.textStyles.subtitle, fontWeight = FontWeight.Medium,
            )
            GsText("共 ${months.size} 个月", style = GsTheme.textStyles.footnote1, color = muted)
        }
        GsText(
            "峰值 ${peak.month} · ${peak.totalPulls} 抽   /   金色为出金月",
            style = GsTheme.textStyles.footnote2, color = muted,
        )
        // Newest on the right. Labels measure independently of the plot, even with large system fonts.
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = spacing.md)) {
            val minWidth = maxOf(52.dp, (peak.totalPulls.toString().length * 9 + 12).dp) * LocalDensity.current.fontScale
            val slots = (maxWidth / minWidth).toInt().coerceIn(1, months.size)
            val listState = rememberLazyListState()
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                state = listState,
                reverseLayout = true,
                flingBehavior = rememberSnapFlingBehavior(listState, SnapPosition.Start),
            ) {
                items(months.asReversed(), key = { it.month }) { bucket ->
                    val color = if (bucket.fiveStars > 0) GsTheme.colors.geo.primary else GsTheme.colorScheme.primary
                    Column(
                        modifier = Modifier.width(maxWidth / slots),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        GsText("${bucket.totalPulls}", style = GsTheme.typography.numberCaption)
                        Canvas(
                            Modifier.size(26.dp, 104.dp).semantics {
                                contentDescription = "${bucket.month}，${bucket.totalPulls} 抽，${bucket.fiveStars} 金，${bucket.fourStars} 紫"
                            },
                        ) {
                            val height = (size.height * bucket.totalPulls / peak.totalPulls).coerceAtLeast(3.dp.toPx())
                            val top = size.height - height
                            val radius = CornerRadius(6.dp.toPx())
                            drawRoundRect(color.copy(alpha = 0.07f), cornerRadius = radius)
                            drawRoundRect(
                                Brush.verticalGradient(listOf(color, color.copy(alpha = 0.55f)), startY = top),
                                topLeft = Offset(0f, top), size = Size(size.width, height), cornerRadius = radius,
                            )
                        }
                        GsText(bucket.month.takeLast(5).replace('-', '/'), style = GsTheme.textStyles.footnote2, color = muted)
                    }
                }
            }
        }
    }
}
