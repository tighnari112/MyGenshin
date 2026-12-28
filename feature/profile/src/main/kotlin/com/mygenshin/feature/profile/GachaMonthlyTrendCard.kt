package com.mygenshin.feature.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.effect.gsClickable
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.model.GachaMonthlyBucket
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsText

@Composable
internal fun GachaMonthlyTrendCard(months: List<GachaMonthlyBucket>) {
    val peak = remember(months) { months.maxByOrNull { it.totalPulls } } ?: return
    val colorScheme = GsTheme.colorScheme
    val colors = GsTheme.colors
    val spacing = GsTheme.spacing
    val gold = colors.geo.primary
    val goldDeep = colors.rarity5.start
    val muted = colorScheme.onSurfaceVariantSummary

    var selectedMonth by remember(months) { mutableStateOf<String?>(null) }
    val focused = remember(months, selectedMonth, peak) {
        months.firstOrNull { it.month == selectedMonth } ?: peak
    }
    val isExplicitSelection = selectedMonth != null

    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            GsText(
                text = "月度抽卡趋势",
                style = GsTheme.emphasized(GsTheme.textStyles.subtitle, FontWeight.SemiBold),
                color = colorScheme.onSurface,
            )
            GsText(
                text = "共 ${months.size} 个月 · 点柱查看",
                style = GsTheme.textStyles.footnote2,
                color = muted,
            )
        }

        Spacer(Modifier.height(spacing.sm))

        // Interactive detail pill (peak by default, updates on tap)
        val badgeColor = if (focused.fiveStars > 0) goldDeep else colorScheme.primary
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .gsBackground(badgeColor.copy(alpha = 0.10f), GsTheme.shapes.cardInner)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                GsText(
                    text = (if (isExplicitSelection) "已选 " else "峰值 ") + focused.month,
                    style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
                    color = badgeColor,
                )
                GsText(
                    text = "${focused.totalPulls} 抽 · ${focused.fiveStars} 金 · ${focused.fourStars} 紫",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurface,
                )
            }
            GsText(
                text = "${formatPrimogems(focused.primogems)} 原石",
                style = GsTheme.typography.numberCaption,
                color = badgeColor,
            )
        }

        Spacer(Modifier.height(spacing.md))

        // Chart area with subtle horizontal reference lines + horizontal scrollable bars
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(166.dp),
        ) {
            val gridColor = colorScheme.outline.copy(alpha = 0.35f)
            val baseColor = colorScheme.outline.copy(alpha = 0.55f)
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 24.dp, bottom = 26.dp),
            ) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
                drawLine(gridColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx(), pathEffect = dash)
                drawLine(gridColor, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), strokeWidth = 1.dp.toPx(), pathEffect = dash)
                drawLine(baseColor, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            }

            val visibleSlots = (maxWidth / 52.dp).toInt().coerceIn(4, 8).coerceAtMost(months.size)
            val slotWidth = maxWidth / visibleSlots
            val listState = rememberLazyListState()

            LazyRow(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                reverseLayout = true,
                flingBehavior = rememberSnapFlingBehavior(listState, SnapPosition.Start),
            ) {
                items(months.asReversed(), key = { it.month }) { bucket ->
                    val isSelected = focused.month == bucket.month
                    val hasGold = bucket.fiveStars > 0
                    val barColor = if (hasGold) gold else colorScheme.primary
                    val barEndColor = if (hasGold) goldDeep.copy(alpha = 0.62f) else colorScheme.primary.copy(alpha = 0.48f)

                    Column(
                        modifier = Modifier
                            .width(slotWidth)
                            .gsClip(GsTheme.shapes.tag)
                            .gsClickable(spotlight = false) {
                                selectedMonth = if (selectedMonth == bucket.month) null else bucket.month
                            }
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GsText(
                            text = bucket.totalPulls.toString(),
                            style = GsTheme.typography.numberCaption,
                            color = if (isSelected) barColor else muted,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .width(24.dp)
                                    .fillMaxSize()
                                    .semantics {
                                        contentDescription = "${bucket.month}，${bucket.totalPulls} 抽，${bucket.fiveStars} 金，${bucket.fourStars} 紫"
                                    },
                            ) {
                                val topPad = 10.dp.toPx()
                                val usableH = (size.height - topPad).coerceAtLeast(8f)
                                val ratio = bucket.totalPulls.toFloat() / peak.totalPulls.coerceAtLeast(1)
                                val barH = (usableH * ratio).coerceAtLeast(5.dp.toPx())
                                val topY = size.height - barH
                                val radius = CornerRadius(7.dp.toPx())

                                if (isSelected) {
                                    drawRoundRect(
                                        color = barColor.copy(alpha = 0.14f),
                                        topLeft = Offset(-4.dp.toPx(), topY - 4.dp.toPx()),
                                        size = Size(size.width + 8.dp.toPx(), barH + 4.dp.toPx()),
                                        cornerRadius = CornerRadius(10.dp.toPx()),
                                    )
                                }
                                drawRoundRect(
                                    brush = Brush.verticalGradient(
                                        listOf(barColor, barEndColor),
                                        startY = topY,
                                        endY = size.height,
                                    ),
                                    topLeft = Offset(0f, topY),
                                    size = Size(size.width, barH),
                                    cornerRadius = radius,
                                )
                                if (hasGold) {
                                    drawCircle(
                                        color = gold,
                                        radius = 2.5.dp.toPx(),
                                        center = Offset(size.width / 2f, (topY - 5.dp.toPx()).coerceAtLeast(3.dp.toPx())),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        GsText(
                            text = bucket.month.takeLast(5).replace('-', '/'),
                            style = GsTheme.textStyles.footnote2,
                            color = if (isSelected) colorScheme.onSurface else muted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
