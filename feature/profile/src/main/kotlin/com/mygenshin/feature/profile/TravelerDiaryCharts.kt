package com.mygenshin.feature.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mygenshin.core.designsystem.effect.gsClickable
import com.mygenshin.core.designsystem.effect.gsSpringPress
import com.mygenshin.core.designsystem.theme.GsColors
import com.mygenshin.core.designsystem.theme.GsTheme
import com.mygenshin.core.designsystem.theme.gsBackground
import com.mygenshin.core.designsystem.theme.gsClip
import com.mygenshin.core.model.TravelerDiarySource
import com.mygenshin.core.model.TravelerDiarySummary
import com.mygenshin.core.ui.GsCard
import com.mygenshin.core.ui.GsText
import kotlin.math.atan2
import kotlin.math.hypot

@Composable
internal fun diarySourceColor(source: TravelerDiarySource, index: Int, colors: GsColors): Color {
    val palette = listOf(
        colors.pyro.primary,
        colors.geo.primary,
        colors.anemo.primary,
        colors.hydro.primary,
        colors.electro.primary,
        colors.dendro.primary,
        colors.cryo.primary,
    )
    return when {
        source.actionName.contains("活动") -> palette[0]
        source.actionName.contains("每日") -> palette[1]
        source.actionName.contains("冒险") -> palette[2]
        source.actionName.contains("任务") -> palette[3]
        source.actionName.contains("深境") || source.actionName.contains("剧诗") -> palette[4]
        source.actionName.contains("邮件") -> palette[5]
        else -> palette[index % palette.size]
    }
}

@Composable
internal fun TravelerDiaryHeroCard(summary: TravelerDiarySummary) {
    val spacing = GsTheme.spacing
    val colorScheme = GsTheme.colorScheme
    val colors = GsTheme.colors
    val goldColor = colors.geo.primary
    val positive = summary.primogemsRate >= 0
    val rateAccent = if (positive) colors.anemo.primary else colors.pyro.primary

    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = "${summary.dataMonth} 月原石总览",
                style = GsTheme.emphasized(GsTheme.textStyles.subtitle, FontWeight.SemiBold),
                color = colorScheme.onSurface,
            )
            if (summary.date.isNotBlank()) {
                GsText(
                    text = "截至 ${summary.date}",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
        }

        Spacer(Modifier.height(spacing.md))

        // Big Primogems Hero Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                GsText(
                    text = formatDiaryInt(summary.monthPrimogems),
                    style = GsTheme.typography.numberTitle.copy(fontSize = 36.sp, lineHeight = 42.sp),
                    color = colorScheme.onSurface,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .gsBackground(goldColor.copy(alpha = 0.14f), GsTheme.shapes.tag)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        GsText(
                            text = "≈ ${formatDiaryPulls(summary.monthPrimogems)}",
                            style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
                            color = goldColor,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .gsBackground(rateAccent.copy(alpha = 0.14f), GsTheme.shapes.tag)
                            .padding(horizontal = 9.dp, vertical = 3.dp),
                    ) {
                        GsText(
                            text = "较上月 ${formatDiaryRate(summary.primogemsRate)}",
                            style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
                            color = rateAccent,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(spacing.md))

        // Secondary 2-column metric tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            DiaryMiniMetricTile(
                label = "本月摩拉",
                value = formatDiaryMora(summary.monthMora),
                sub = "较上月 ${formatDiaryRate(summary.moraRate)}",
                modifier = Modifier.weight(1f),
            )
            DiaryMiniMetricTile(
                label = "日均原石",
                value = "${formatDiaryInt(summary.dailyAveragePrimogems)} / 天",
                sub = "今日 +${formatDiaryInt(summary.todayPrimogems)}",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DiaryMiniMetricTile(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = GsTheme.colorScheme
    Column(
        modifier = modifier
            .gsBackground(colorScheme.surfaceContainerHigh, GsTheme.shapes.cardInner)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        GsText(
            text = label,
            style = GsTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
        GsText(
            text = value,
            style = GsTheme.typography.numberBody,
            color = colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        GsText(
            text = sub,
            style = GsTheme.textStyles.footnote2,
            color = colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun TravelerDiaryDonutChartCard(summary: TravelerDiarySummary) {
    val sources = remember(summary.sources) { summary.nonZeroSources }
    val colorScheme = GsTheme.colorScheme
    val colors = GsTheme.colors
    val spacing = GsTheme.spacing
    val goldColor = colors.geo.primary
    var selectedIdx by remember(summary.dataMonth, summary.monthPrimogems) { mutableStateOf<Int?>(null) }
    val sliceColors = sources.mapIndexed { idx, src -> diarySourceColor(src, idx, colors) }
    val totalAmount = remember(sources) { sources.sumOf { it.amount }.coerceAtLeast(1) }

    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                GsText(
                    text = "原石来源占比",
                    style = GsTheme.emphasized(GsTheme.textStyles.subtitle, FontWeight.SemiBold),
                    color = colorScheme.onSurface,
                )
                GsText(
                    text = "点击扇区或条目聚焦对应来源",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                )
            }
            if (selectedIdx != null) {
                GsText(
                    text = "查看全部",
                    style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
                    color = colorScheme.primary,
                    modifier = Modifier
                        .gsClip(GsTheme.shapes.tag)
                        .gsClickable(spotlight = false) { selectedIdx = null }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        if (sources.isEmpty()) {
            Spacer(Modifier.height(spacing.md))
            GsText(
                text = "本月暂无原石收入分布数据",
                style = GsTheme.textStyles.body2,
                color = colorScheme.onSurfaceVariantSummary,
            )
            return@GsCard
        }

        Spacer(Modifier.height(spacing.md))

        // Interactive 120Hz Donut Ring
        val animationsEnabled = GsTheme.effects.animationsEnabled
        val animatedStrokes = sources.indices.map { idx ->
            val target = if (selectedIdx == idx) 26f else 20f
            if (animationsEnabled) {
                animateFloatAsState(
                    targetValue = target,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                    label = "sliceStroke_$idx",
                ).value
            } else {
                target
            }
        }
        val trackColor = colorScheme.surfaceContainerHigh
        val innerRingColor = goldColor.copy(alpha = 0.22f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .size(216.dp)
                    .pointerInput(sources, totalAmount) {
                        detectTapGestures { tap ->
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val dx = tap.x - cx
                            val dy = tap.y - cy
                            val dist = hypot(dx, dy)
                            val outerR = minOf(size.width, size.height) / 2f
                            val innerR = outerR * 0.48f
                            if (dist < innerR) {
                                selectedIdx = null
                                return@detectTapGestures
                            }
                            if (dist > outerR) return@detectTapGestures
                            var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                            if (angle < 0f) angle += 360f
                            var acc = 0f
                            val hit = sources.indexOfFirst { src ->
                                val sweep = 360f * src.amount.toFloat() / totalAmount.toFloat()
                                val inside = angle >= acc && angle < acc + sweep
                                acc += sweep
                                inside
                            }
                            if (hit >= 0) {
                                selectedIdx = if (selectedIdx == hit) null else hit
                            }
                        }
                    },
            ) {
                val diameter = size.minDimension - 36.dp.toPx()
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val arcSize = Size(diameter, diameter)

                // Soft track
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = 20.dp.toPx(), cap = StrokeCap.Butt),
                )

                val gapDeg = if (sources.size > 1) 2.6f else 0f
                var startAngle = -90f
                sources.forEachIndexed { idx, src ->
                    val rawSweep = 360f * src.amount.toFloat() / totalAmount.toFloat()
                    val drawSweep = (rawSweep - gapDeg).coerceAtLeast(1.2f)
                    val isSelected = selectedIdx == idx
                    val alpha = if (selectedIdx == null || isSelected) 1f else 0.36f
                    val strokePx = animatedStrokes[idx].dp.toPx()
                    val baseColor = sliceColors[idx]

                    if (isSelected) {
                        drawArc(
                            color = baseColor.copy(alpha = 0.18f),
                            startAngle = startAngle + gapDeg / 2f,
                            sweepAngle = drawSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx + 10.dp.toPx(), cap = StrokeCap.Butt),
                        )
                    }
                    drawArc(
                        color = baseColor.copy(alpha = alpha),
                        startAngle = startAngle + gapDeg / 2f,
                        sweepAngle = drawSweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt),
                    )
                    startAngle += rawSweep
                }

                // Delicate inner accent ring
                drawCircle(
                    color = innerRingColor,
                    radius = (diameter / 2f) - 18.dp.toPx(),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }

            // Center Readout
            val focused = selectedIdx?.let { sources.getOrNull(it) }
            val focusedColor = selectedIdx?.let { sliceColors.getOrNull(it) } ?: goldColor
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                GsText(
                    text = focused?.actionName ?: "本月总原石",
                    style = GsTheme.textStyles.footnote2,
                    color = colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
                GsText(
                    text = formatDiaryInt(focused?.amount ?: summary.monthPrimogems),
                    style = GsTheme.typography.numberTitle,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                )
                GsText(
                    text = if (focused != null) {
                        "占比 ${focused.percent}%"
                    } else {
                        "≈ ${formatDiaryPulls(summary.monthPrimogems)}"
                    },
                    style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
                    color = focusedColor,
                    maxLines = 1,
                )
            }
        }

        Spacer(Modifier.height(spacing.md))

        // Ranked Source Breakdown Rows
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            sources.forEachIndexed { idx, src ->
                val sliceColor = sliceColors[idx]
                val isFocused = selectedIdx == idx
                val ratio = (src.amount.toFloat() / totalAmount.toFloat()).coerceIn(0.02f, 1f)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .gsSpringPress(enabled = true, inScrollable = true)
                        .gsClip(GsTheme.shapes.cardInner)
                        .gsBackground(
                            color = if (isFocused) sliceColor.copy(alpha = 0.12f) else colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                            cornerRadius = GsTheme.shapes.cardInner,
                        )
                        .gsClickable { selectedIdx = if (isFocused) null else idx }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Canvas(Modifier.size(9.dp)) {
                            drawCircle(color = sliceColor)
                        }
                        GsText(
                            text = src.actionName,
                            modifier = Modifier.weight(1f),
                            style = GsTheme.emphasized(GsTheme.textStyles.body2, if (isFocused) FontWeight.SemiBold else FontWeight.Medium),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        GsText(
                            text = formatDiaryInt(src.amount),
                            style = GsTheme.typography.numberBody,
                            color = colorScheme.onSurface,
                        )
                        GsText(
                            text = "${src.percent}%",
                            style = GsTheme.textStyles.footnote1,
                            color = sliceColor,
                        )
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                    ) {
                        val r = CornerRadius(3.dp.toPx())
                        drawRoundRect(
                            color = colorScheme.surfaceContainerHigh,
                            cornerRadius = r,
                        )
                        drawRoundRect(
                            brush = Brush.horizontalGradient(listOf(sliceColor, sliceColor.copy(alpha = 0.65f))),
                            size = Size(size.width * ratio, size.height),
                            cornerRadius = r,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun TravelerDiaryDailyCompareCard(summary: TravelerDiarySummary) {
    val colorScheme = GsTheme.colorScheme
    val colors = GsTheme.colors
    val spacing = GsTheme.spacing
    GsCard {
        GsText(
            text = "今日 vs 昨日收获",
            style = GsTheme.emphasized(GsTheme.textStyles.subtitle, FontWeight.SemiBold),
            color = colorScheme.onSurface,
        )
        Spacer(Modifier.height(spacing.md))

        val maxPrimo = maxOf(summary.todayPrimogems, summary.yesterdayPrimogems, 1)
        DiaryComparePairBlock(
            title = "原石",
            firstLabel = "今日",
            firstValueText = formatDiaryInt(summary.todayPrimogems),
            firstRatio = summary.todayPrimogems.toFloat() / maxPrimo,
            secondLabel = "昨日",
            secondValueText = formatDiaryInt(summary.yesterdayPrimogems),
            secondRatio = summary.yesterdayPrimogems.toFloat() / maxPrimo,
            primaryColor = colors.geo.primary,
            secondaryColor = colors.hydro.primary,
        )

        Spacer(Modifier.height(spacing.md))

        val maxMora = maxOf(summary.todayMora, summary.yesterdayMora, 1)
        DiaryComparePairBlock(
            title = "摩拉",
            firstLabel = "今日",
            firstValueText = formatDiaryMora(summary.todayMora),
            firstRatio = summary.todayMora.toFloat() / maxMora,
            secondLabel = "昨日",
            secondValueText = formatDiaryMora(summary.yesterdayMora),
            secondRatio = summary.yesterdayMora.toFloat() / maxMora,
            primaryColor = colors.anemo.primary,
            secondaryColor = colors.cryo.primary,
        )
    }
}

@Composable
internal fun TravelerDiaryMonthCompareCard(summary: TravelerDiarySummary) {
    val colorScheme = GsTheme.colorScheme
    val colors = GsTheme.colors
    val spacing = GsTheme.spacing
    val lastMonthTitle = summary.dataLastMonth.takeIf { it in 1..12 }?.let { "${it} 月" } ?: "上月"
    val maxPrimo = maxOf(summary.monthPrimogems, summary.lastMonthPrimogems, 1)
    val deltaText = buildString {
        val d = summary.primogemsDelta
        if (d >= 0) append("+")
        append(formatDiaryInt(d))
    }

    GsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = "月度环比走势",
                style = GsTheme.emphasized(GsTheme.textStyles.subtitle, FontWeight.SemiBold),
                color = colorScheme.onSurface,
            )
            GsText(
                text = "原石 $deltaText（${formatDiaryRate(summary.primogemsRate)}）",
                style = GsTheme.emphasized(GsTheme.textStyles.footnote1, FontWeight.SemiBold),
                color = if (summary.primogemsDelta >= 0) colors.anemo.primary else colors.pyro.primary,
            )
        }
        Spacer(Modifier.height(spacing.md))
        DiaryComparePairBlock(
            title = "月度原石对比",
            firstLabel = "${summary.dataMonth} 月",
            firstValueText = "${formatDiaryInt(summary.monthPrimogems)}（${formatDiaryPulls(summary.monthPrimogems)}）",
            firstRatio = summary.monthPrimogems.toFloat() / maxPrimo,
            secondLabel = lastMonthTitle,
            secondValueText = "${formatDiaryInt(summary.lastMonthPrimogems)}（${formatDiaryPulls(summary.lastMonthPrimogems)}）",
            secondRatio = summary.lastMonthPrimogems.toFloat() / maxPrimo,
            primaryColor = colors.rarity5.start,
            secondaryColor = colors.hydro.primary,
        )
    }
}

@Composable
private fun DiaryComparePairBlock(
    title: String,
    firstLabel: String,
    firstValueText: String,
    firstRatio: Float,
    secondLabel: String,
    secondValueText: String,
    secondRatio: Float,
    primaryColor: Color,
    secondaryColor: Color,
) {
    val colorScheme = GsTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GsText(
            text = title,
            style = GsTheme.textStyles.footnote1,
            color = colorScheme.onSurfaceVariantSummary,
        )
        DiaryProgressRow(
            label = firstLabel,
            valueText = firstValueText,
            ratio = firstRatio,
            accent = primaryColor,
        )
        DiaryProgressRow(
            label = secondLabel,
            valueText = secondValueText,
            ratio = secondRatio,
            accent = secondaryColor.copy(alpha = 0.72f),
        )
    }
}

@Composable
private fun DiaryProgressRow(
    label: String,
    valueText: String,
    ratio: Float,
    accent: Color,
) {
    val colorScheme = GsTheme.colorScheme
    val clamped = ratio.coerceIn(0.02f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GsText(
                text = label,
                style = GsTheme.textStyles.footnote2,
                color = colorScheme.onSurfaceVariantSummary,
            )
            GsText(
                text = valueText,
                style = GsTheme.typography.numberCaption,
                color = colorScheme.onSurface,
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp),
        ) {
            val r = CornerRadius(4.dp.toPx())
            drawRoundRect(
                color = colorScheme.surfaceContainerHigh,
                cornerRadius = r,
            )
            drawRoundRect(
                brush = Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.62f))),
                size = Size(size.width * clamped, size.height),
                cornerRadius = r,
            )
        }
    }
}
