package com.mygenshin.feature.profile

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mygenshin.core.designsystem.effect.gsClickable
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.model.GachaPoolStats
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsText

/**
 * Native 120Hz Compose Canvas bar chart showing recent 5★ pity counts for a gacha pool.
 * Features smooth luck-graded vertical gradients, a dashed soft-pity reference threshold,
 * standard-loss markers, and tap-to-inspect pull details.
 */
@Composable
internal fun GachaPityCanvasCard(
    stats: GachaPoolStats,
    modifier: Modifier = Modifier,
) {
    val historyChrono = remember(stats.fiveStarHistory) {
        stats.fiveStarHistory.take(12).reversed()
    }
    if (historyChrono.size < 2) return

    val softPity = if (stats.pool.hardPity <= 80) 63 else 74
    val maxPity = stats.pool.hardPity.coerceAtLeast(80)
    val colorScheme = GsTheme.colorScheme
    val colors = GsTheme.colors
    val spacing = GsTheme.spacing

    val emerald = colors.anemo.primary
    val gold = colors.geo.primary
    val coral = colors.pyro.primary
    val muted = colorScheme.onSurfaceVariantSummary

    var selectedIndex by remember(stats.pool, historyChrono) { mutableStateOf(historyChrono.lastIndex) }
    val selectedPull = historyChrono.getOrNull(selectedIndex) ?: historyChrono.last()
    val selectedColor = when {
        selectedPull.pityUsed <= 40 -> emerald
        selectedPull.pityUsed >= softPity -> coral
        else -> gold
    }

    GsCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                GsText(
                    text = "${stats.pool.displayName} · 近期 5★ 走势",
                    style = GsTheme.emphasized(GsTheme.textStyles.subtitle, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GsText(
                    text = "虚线为软保底 $softPity 抽 · 点柱查看出货详情",
                    style = GsTheme.textStyles.footnote2,
                    color = muted,
                )
            }
        }

        Spacer(Modifier.height(spacing.sm))

        // Active pull readout banner
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .gsBackground(selectedColor.copy(alpha = 0.11f), GsTheme.shapes.cardInner)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                GsText(
                    text = selectedPull.record.name,
                    style = GsTheme.emphasized(GsTheme.textStyles.body2, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (selectedPull.isStandardLoss) {
                    Box(
                        modifier = Modifier
                            .gsBackground(colorScheme.errorContainer, GsTheme.shapes.tag)
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    ) {
                        GsText(
                            text = "歪",
                            style = GsTheme.textStyles.footnote2,
                            color = colorScheme.onErrorContainer,
                        )
                    }
                }
            }
            GsText(
                text = "${selectedPull.pityUsed} 抽",
                style = GsTheme.typography.numberBody,
                color = selectedColor,
            )
        }

        Spacer(Modifier.height(spacing.md))

        // Native Canvas plot with soft-pity dashed guide
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(162.dp),
        ) {
            val softFraction = 1f - (softPity.toFloat() / maxPity.toFloat()).coerceIn(0.1f, 0.95f)
            val outlineColor = colorScheme.outline.copy(alpha = 0.35f)
            val baseColor = colorScheme.outline.copy(alpha = 0.55f)

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 20.dp, bottom = 26.dp),
            ) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                // Mid reference line
                drawLine(outlineColor, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), strokeWidth = 1.dp.toPx(), pathEffect = dash)
                // Baseline
                drawLine(baseColor, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
                // Soft-pity threshold line
                val softY = size.height * softFraction
                drawLine(gold.copy(alpha = 0.8f), Offset(0f, softY), Offset(size.width, softY), strokeWidth = 1.4.dp.toPx(), pathEffect = dash)
            }

            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                historyChrono.forEachIndexed { idx, pull ->
                    val isSelected = idx == selectedIndex
                    val pity = pull.pityUsed.coerceIn(1, maxPity)
                    val ratio = pity.toFloat() / maxPity.toFloat()
                    val barColor = when {
                        pity <= 40 -> emerald
                        pity >= softPity -> coral
                        else -> gold
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .gsClip(GsTheme.shapes.tag)
                            .gsClickable(spotlight = false) { selectedIndex = idx }
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        GsText(
                            text = pity.toString(),
                            style = GsTheme.typography.numberCaption,
                            color = if (isSelected) barColor else muted,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            val barW = if (historyChrono.size <= 6) 22.dp else 16.dp
                            Canvas(
                                modifier = Modifier
                                    .width(barW)
                                    .fillMaxSize(),
                            ) {
                                val barH = (size.height * ratio).coerceAtLeast(6.dp.toPx())
                                val topY = size.height - barH
                                val r = CornerRadius(6.dp.toPx())
                                if (isSelected) {
                                    drawRoundRect(
                                        color = barColor.copy(alpha = 0.16f),
                                        topLeft = Offset(-3.dp.toPx(), topY - 3.dp.toPx()),
                                        size = Size(size.width + 6.dp.toPx(), barH + 3.dp.toPx()),
                                        cornerRadius = CornerRadius(8.dp.toPx()),
                                    )
                                }
                                drawRoundRect(
                                    brush = Brush.verticalGradient(
                                        listOf(barColor, barColor.copy(alpha = 0.56f)),
                                        startY = topY,
                                        endY = size.height,
                                    ),
                                    topLeft = Offset(0f, topY),
                                    size = Size(size.width, barH),
                                    cornerRadius = r,
                                )
                            }
                        }
                        Spacer(Modifier.height(5.dp))
                        GsText(
                            text = pull.record.name.take(2),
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
