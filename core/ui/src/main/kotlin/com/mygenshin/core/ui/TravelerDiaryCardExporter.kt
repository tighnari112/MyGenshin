package com.mygenshin.core.ui

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import com.mygenshin.core.designsystem.theme.DarkGsColors
import com.mygenshin.core.designsystem.theme.LightGsColors
import com.mygenshin.core.model.TravelerDiarySource
import com.mygenshin.core.model.TravelerDiarySummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Offscreen 1080px Traveler's Diary (旅行者札记) monthly primogem & mora ledger card generator.
 * Features an atmospheric obsidian-gold / pearl-ivory aesthetic, crisp Canvas donut chart,
 * ranked source breakdown bars, MoM comparison, UID masking, Gallery save, and system share.
 */
object TravelerDiaryCardExporter {

    private const val CARD_WIDTH = 1080
    private const val PAD = 44f
    private const val SHARED_CACHE_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    suspend fun render(
        summary: TravelerDiarySummary,
        darkTheme: Boolean,
        hideUid: Boolean,
    ): Bitmap = withContext(Dispatchers.Default) {
        renderSync(summary, darkTheme, hideUid)
    }

    fun renderSync(
        summary: TravelerDiarySummary,
        darkTheme: Boolean,
        hideUid: Boolean,
    ): Bitmap {
        val tokens = if (darkTheme) DarkGsColors else LightGsColors
        val goldArgb = tokens.geo.primary.toArgb()
        val goldDeepArgb = tokens.rarity5.start.toArgb()
        val hydroArgb = tokens.hydro.primary.toArgb()
        val anemoArgb = tokens.anemo.primary.toArgb()
        val pyroArgb = tokens.pyro.primary.toArgb()
        val electroArgb = tokens.electro.primary.toArgb()
        val dendroArgb = tokens.dendro.primary.toArgb()
        val cryoArgb = tokens.cryo.primary.toArgb()

        val palette = listOf(pyroArgb, goldArgb, anemoArgb, hydroArgb, electroArgb, dendroArgb, cryoArgb)
        val sources = summary.nonZeroSources.take(7)

        val headerH = 344f
        val statsRowH = 148f
        val donutCardH = maxOf(460f, 130f + sources.size * 66f)
        val compareCardH = 228f
        val totalHeight = (PAD + headerH + 24f + statsRowH + 24f + donutCardH + 24f + compareCardH + 74f).toInt()

        val bitmap = Bitmap.createBitmap(CARD_WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgTop = if (darkTheme) 0xFF0E1119.toInt() else 0xFFF5F3EE.toInt()
        val bgBottom = if (darkTheme) 0xFF090B10.toInt() else 0xFFECEAE3.toInt()
        val cardBg = if (darkTheme) 0xFF171B26.toInt() else 0xFFFFFFFF.toInt()
        val innerBg = if (darkTheme) 0xFF212636.toInt() else 0xFFF5F6FA.toInt()
        val borderArgb = if (darkTheme) 0x22FFFFFF else 0x14151B28
        val textPrimary = if (darkTheme) 0xFFF4F6FA.toInt() else 0xFF141824.toInt()
        val textSecondary = if (darkTheme) 0xFF9EA6B8.toInt() else 0xFF666E7F.toInt()

        // Canvas backdrop
        canvas.drawRect(
            0f,
            0f,
            CARD_WIDTH.toFloat(),
            totalHeight.toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, 0f, totalHeight.toFloat(), bgTop, bgBottom, Shader.TileMode.CLAMP)
            },
        )
        // Subtle top-right golden ambient glow
        canvas.drawRect(
            0f,
            0f,
            CARD_WIDTH.toFloat(),
            520f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    CARD_WIDTH - 160f,
                    120f,
                    480f,
                    withAlpha(goldArgb, if (darkTheme) 56 else 42),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP,
                )
            },
        )

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = innerBg }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderArgb
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }

        // ======================== 1. Hero Banner ========================
        val headerRect = RectF(PAD, PAD, CARD_WIDTH - PAD, PAD + headerH)
        drawHeroBanner(
            canvas = canvas,
            rect = headerRect,
            summary = summary,
            hideUid = hideUid,
            darkTheme = darkTheme,
            goldArgb = goldArgb,
            goldDeepArgb = goldDeepArgb,
            anemoArgb = anemoArgb,
            pyroArgb = pyroArgb,
        )

        // ======================== 2. 3-Metric Glass Strip ========================
        var y = headerRect.bottom + 24f
        val gap = 20f
        val tileW = (CARD_WIDTH - PAD * 2 - gap * 2) / 3f
        val tiles = listOf(
            Triple("本月摩拉", formatCompactMora(summary.monthMora), "较上月 ${formatSignedRate(summary.moraRate)}"),
            Triple("今日收获", "${formatNumber(summary.todayPrimogems)} 原石", "昨日 ${formatNumber(summary.yesterdayPrimogems)} 原石"),
            Triple("日均原石", "${formatNumber(summary.dailyAveragePrimogems)} / 天", "摩拉今日 ${formatCompactMora(summary.todayMora)}"),
        )
        val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 24f
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 22f
        }
        tiles.forEachIndexed { idx, (label, value, sub) ->
            val left = PAD + idx * (tileW + gap)
            val rect = RectF(left, y, left + tileW, y + statsRowH)
            canvas.drawRoundRect(rect, 28f, 28f, cardPaint)
            canvas.drawRoundRect(rect, 28f, 28f, borderPaint)
            canvas.drawText(label, rect.left + 26f, rect.top + 46f, lblPaint)
            canvas.drawText(ellipsize(value, valPaint, rect.width() - 52f), rect.left + 26f, rect.top + 96f, valPaint)
            canvas.drawText(ellipsize(sub, subPaint, rect.width() - 52f), rect.left + 26f, rect.top + 130f, subPaint)
        }

        // ======================== 3. Donut & Source Breakdown Card ========================
        y += statsRowH + 24f
        val donutRect = RectF(PAD, y, CARD_WIDTH - PAD, y + donutCardH)
        canvas.drawRoundRect(donutRect, 34f, 34f, cardPaint)
        canvas.drawRoundRect(donutRect, 34f, 34f, borderPaint)

        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("原石来源构成", donutRect.left + 34f, donutRect.top + 58f, sectionPaint)
        val monthTag = "${summary.dataMonth} 月统计"
        val mtW = lblPaint.measureText(monthTag)
        canvas.drawText(monthTag, donutRect.right - 34f - mtW, donutRect.top + 56f, lblPaint)

        // Left Donut Chart
        val donutCx = donutRect.left + 218f
        val donutCy = donutRect.top + 84f + (donutCardH - 104f) / 2f
        val donutRadius = 148f
        val donutStroke = 34f
        drawDonutChart(
            canvas = canvas,
            cx = donutCx,
            cy = donutCy,
            radius = donutRadius,
            strokeWidth = donutStroke,
            sources = sources,
            palette = palette,
            totalPrimogems = summary.monthPrimogems,
            equivalentPulls = summary.equivalentPulls,
            trackColor = innerBg,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
            goldArgb = goldArgb,
        )

        // Right ranked source breakdown bars
        val listLeft = donutRect.left + 422f
        val listRight = donutRect.right - 34f
        val listWidth = listRight - listLeft
        if (sources.isEmpty()) {
            canvas.drawText("本月暂无原石收入记录", listLeft, donutCy + 8f, lblPaint)
        } else {
            val totalBlockH = sources.size * 62f
            var rowY = donutCy - totalBlockH / 2f + 16f
            val rowNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 24f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val rowNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 23f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val rowPctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 21f
            }
            val totalAmount = sources.sumOf { it.amount }.coerceAtLeast(1)
            sources.forEachIndexed { idx, src ->
                val sliceColor = sourceColor(src, idx, palette)
                canvas.drawCircle(listLeft + 9f, rowY - 7f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sliceColor })
                val numText = formatNumber(src.amount)
                val pctText = "${src.percent}%"
                val pctW = rowPctPaint.measureText(pctText)
                val numW = rowNumPaint.measureText(numText)
                val maxNameW = (listWidth - 28f - pctW - numW - 28f).coerceAtLeast(120f)
                canvas.drawText(ellipsize(src.actionName, rowNamePaint, maxNameW), listLeft + 26f, rowY, rowNamePaint)
                canvas.drawText(pctText, listRight - pctW, rowY, rowPctPaint)
                canvas.drawText(numText, listRight - pctW - 14f - numW, rowY, rowNumPaint)

                // Slim rounded bar
                val barTop = rowY + 12f
                val barRect = RectF(listLeft + 26f, barTop, listRight, barTop + 10f)
                canvas.drawRoundRect(barRect, 5f, 5f, innerPaint)
                val ratio = (src.amount.toFloat() / totalAmount.toFloat()).coerceIn(0.03f, 1f)
                val fillRect = RectF(barRect.left, barRect.top, barRect.left + barRect.width() * ratio, barRect.bottom)
                canvas.drawRoundRect(
                    fillRect,
                    5f,
                    5f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(
                            fillRect.left,
                            0f,
                            fillRect.right,
                            0f,
                            sliceColor,
                            withAlpha(sliceColor, 185),
                            Shader.TileMode.CLAMP,
                        )
                    },
                )
                rowY += 62f
            }
        }

        // ======================== 4. Month-over-Month Comparison Card ========================
        y = donutRect.bottom + 24f
        val cmpRect = RectF(PAD, y, CARD_WIDTH - PAD, y + compareCardH)
        canvas.drawRoundRect(cmpRect, 34f, 34f, cardPaint)
        canvas.drawRoundRect(cmpRect, 34f, 34f, borderPaint)

        canvas.drawText("月度收支对比", cmpRect.left + 34f, cmpRect.top + 56f, sectionPaint)
        val deltaText = buildString {
            val d = summary.primogemsDelta
            append("原石环比 ")
            if (d >= 0) append("+")
            append(formatNumber(d))
            append("（${formatSignedRate(summary.primogemsRate)}）")
        }
        val deltaColor = if (summary.primogemsDelta >= 0) anemoArgb else pyroArgb
        val deltaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = deltaColor
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val dw = deltaPaint.measureText(deltaText)
        canvas.drawText(deltaText, cmpRect.right - 34f - dw, cmpRect.top + 54f, deltaPaint)

        val maxPrimo = maxOf(summary.monthPrimogems, summary.lastMonthPrimogems, 1)
        drawCompareBar(
            canvas = canvas,
            left = cmpRect.left + 34f,
            top = cmpRect.top + 88f,
            width = cmpRect.width() - 68f,
            label = "${summary.dataMonth} 月原石",
            valueText = "${formatNumber(summary.monthPrimogems)}（约 ${String.format(Locale.US, "%.1f", summary.equivalentPulls)} 抽）",
            ratio = summary.monthPrimogems.toFloat() / maxPrimo,
            barStart = goldDeepArgb,
            barEnd = goldArgb,
            trackPaint = innerPaint,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
        )
        drawCompareBar(
            canvas = canvas,
            left = cmpRect.left + 34f,
            top = cmpRect.top + 154f,
            width = cmpRect.width() - 68f,
            label = "${summary.dataLastMonth.takeIf { it in 1..12 } ?: "上"} 月原石",
            valueText = "${formatNumber(summary.lastMonthPrimogems)}（约 ${String.format(Locale.US, "%.1f", summary.lastMonthPrimogems / 160.0)} 抽）",
            ratio = summary.lastMonthPrimogems.toFloat() / maxPrimo,
            barStart = withAlpha(hydroArgb, 210),
            barEnd = withAlpha(hydroArgb, 130),
            trackPaint = innerPaint,
            textPrimary = textPrimary,
            textSecondary = textSecondary,
        )

        // ======================== 5. Footer ========================
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 23f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "Generated by MyGenshin · 旅行者札记月报",
            CARD_WIDTH / 2f,
            totalHeight - 26f,
            footerPaint,
        )

        return bitmap
    }

    private fun drawHeroBanner(
        canvas: Canvas,
        rect: RectF,
        summary: TravelerDiarySummary,
        hideUid: Boolean,
        darkTheme: Boolean,
        goldArgb: Int,
        goldDeepArgb: Int,
        anemoArgb: Int,
        pyroArgb: Int,
    ) {
        val heroStart = if (darkTheme) 0xFF191D2D.toInt() else 0xFF1E263D.toInt()
        val heroMid = if (darkTheme) 0xFF232539.toInt() else 0xFF2A324D.toInt()
        val heroEnd = mixArgb(heroMid, goldDeepArgb, 0.42f)
        canvas.drawRoundRect(
            rect,
            38f,
            38f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    rect.left,
                    rect.top,
                    rect.right,
                    rect.bottom,
                    intArrayOf(heroStart, heroMid, heroEnd),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        // Soft gold highlight orb
        canvas.drawRoundRect(
            rect,
            38f,
            38f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    rect.right - 140f,
                    rect.top + 80f,
                    320f,
                    withAlpha(goldArgb, 95),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP,
                )
            },
        )
        canvas.drawRoundRect(
            rect,
            38f,
            38f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x33FFFFFF
                style = Paint.Style.STROKE
                strokeWidth = 2f
            },
        )

        val left = rect.left + 40f
        val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x48000000 }
        val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x38FFFFFF
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
        val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xF2FFFFFF.toInt()
            textSize = 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // Top-left tag
        val tag = "旅行者札记 · ${summary.dataMonth} 月报"
        val tagW = pillText.measureText(tag)
        val tagRect = RectF(left, rect.top + 32f, left + tagW + 32f, rect.top + 74f)
        canvas.drawRoundRect(tagRect, 21f, 21f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(goldDeepArgb, 215) })
        canvas.drawText(tag, tagRect.left + 16f, tagRect.bottom - 13f, pillText)

        // Top-right UID pill
        val uidText = if (hideUid || summary.uid.isBlank()) "UID 已隐藏" else "UID ${summary.uid}"
        val uidW = pillText.measureText(uidText)
        val uidRect = RectF(rect.right - 36f - uidW - 32f, rect.top + 32f, rect.right - 36f, rect.top + 74f)
        canvas.drawRoundRect(uidRect, 21f, 21f, pillBg)
        canvas.drawRoundRect(uidRect, 21f, 21f, pillBorder)
        canvas.drawText(uidText, uidRect.left + 16f, uidRect.bottom - 13f, pillText)

        // Hero Primogems count
        val subLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xC8FFFFFF.toInt()
            textSize = 26f
        }
        canvas.drawText("${summary.dataMonth} 月累计获取原石", left, rect.top + 132f, subLabel)

        val bigNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 86f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val primoText = formatNumber(summary.monthPrimogems)
        canvas.drawText(primoText, left, rect.top + 226f, bigNumPaint)

        // Equivalent pulls & rate pill row
        val pullsLabel = "折合 ${String.format(Locale.US, "%.1f", summary.equivalentPulls)} 抽"
        val pullsW = pillText.measureText(pullsLabel)
        val pullsRect = RectF(left, rect.top + 258f, left + pullsW + 34f, rect.top + 304f)
        canvas.drawRoundRect(pullsRect, 23f, 23f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(goldArgb, 58) })
        canvas.drawRoundRect(pullsRect, 23f, 23f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(goldArgb, 180)
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        })
        val goldTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mixArgb(goldArgb, Color.WHITE, 0.35f)
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(pullsLabel, pullsRect.left + 17f, pullsRect.bottom - 14f, goldTextPaint)

        val rateColor = if (summary.primogemsRate >= 0) anemoArgb else pyroArgb
        val rateLabel = "较上月 ${formatSignedRate(summary.primogemsRate)}"
        val rateW = pillText.measureText(rateLabel)
        val rateRect = RectF(pullsRect.right + 16f, rect.top + 258f, pullsRect.right + 16f + rateW + 34f, rect.top + 304f)
        canvas.drawRoundRect(rateRect, 23f, 23f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(rateColor, 54) })
        val rateTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mixArgb(rateColor, Color.WHITE, 0.35f)
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(rateLabel, rateRect.left + 17f, rateRect.bottom - 14f, rateTextPaint)

        // Right-side decorative date/nickname meta
        val metaRight = rect.right - 38f
        val rightSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xB8FFFFFF.toInt()
            textSize = 24f
            textAlign = Paint.Align.RIGHT
        }
        if (summary.nickname.isNotBlank() && !hideUid) {
            canvas.drawText(summary.nickname, metaRight, rect.top + 256f, rightSubPaint)
        }
        if (summary.date.isNotBlank()) {
            canvas.drawText("统计截至 ${summary.date}", metaRight, rect.top + 294f, rightSubPaint)
        }
    }

    private fun drawDonutChart(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        strokeWidth: Float,
        sources: List<TravelerDiarySource>,
        palette: List<Int>,
        totalPrimogems: Int,
        equivalentPulls: Double,
        trackColor: Int,
        textPrimary: Int,
        textSecondary: Int,
        goldArgb: Int,
    ) {
        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            strokeCap = Paint.Cap.BUTT
        }

        // Base track
        ringPaint.color = trackColor
        canvas.drawOval(oval, ringPaint)

        val sum = sources.sumOf { it.amount }.coerceAtLeast(0)
        if (sum > 0) {
            val gapDeg = if (sources.size > 1) 2.4f else 0f
            var startAngle = -90f
            sources.forEachIndexed { idx, src ->
                val rawSweep = 360f * src.amount.toFloat() / sum.toFloat()
                val drawSweep = (rawSweep - gapDeg).coerceAtLeast(1.2f)
                ringPaint.color = sourceColor(src, idx, palette)
                canvas.drawArc(oval, startAngle + gapDeg / 2f, drawSweep, false, ringPaint)
                startAngle += rawSweep
            }
        }

        // Inner hairline accent ring
        canvas.drawCircle(
            cx,
            cy,
            radius - strokeWidth / 2f - 10f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(goldArgb, 54)
                style = Paint.Style.STROKE
                this.strokeWidth = 2f
            },
        )

        // Center typography
        val centerNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val centerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 22f
            textAlign = Paint.Align.CENTER
        }
        val centerGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = goldArgb
            textSize = 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("总原石", cx, cy - 30f, centerSubPaint)
        canvas.drawText(formatNumber(totalPrimogems), cx, cy + 18f, centerNumPaint)
        canvas.drawText("≈ ${String.format(Locale.US, "%.1f", equivalentPulls)} 抽", cx, cy + 52f, centerGoldPaint)
    }

    private fun drawCompareBar(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        label: String,
        valueText: String,
        ratio: Float,
        barStart: Int,
        barEnd: Int,
        trackPaint: Paint,
        textPrimary: Int,
        textSecondary: Int,
    ) {
        val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 24f
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(label, left, top + 22f, lblPaint)
        canvas.drawText(valueText, left + width, top + 22f, valPaint)

        val barTop = top + 34f
        val track = RectF(left, barTop, left + width, barTop + 16f)
        canvas.drawRoundRect(track, 8f, 8f, trackPaint)
        val clamped = ratio.coerceIn(0.02f, 1f)
        val fill = RectF(left, barTop, left + width * clamped, barTop + 16f)
        canvas.drawRoundRect(
            fill,
            8f,
            8f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(fill.left, 0f, fill.right, 0f, barStart, barEnd, Shader.TileMode.CLAMP)
            },
        )
    }

    private fun sourceColor(source: TravelerDiarySource, index: Int, palette: List<Int>): Int = when {
        source.actionName.contains("活动") -> palette[0]
        source.actionName.contains("每日") -> palette[1]
        source.actionName.contains("冒险") -> palette[2]
        source.actionName.contains("任务") -> palette[3]
        source.actionName.contains("深境") || source.actionName.contains("剧诗") -> palette[4]
        source.actionName.contains("邮件") -> palette[5]
        else -> palette[index % palette.size]
    }

    private fun formatNumber(value: Int): String = String.format(Locale.US, "%,d", value)

    private fun formatCompactMora(mora: Int): String = when {
        mora >= 100_000_000 -> String.format(Locale.US, "%.2f 亿", mora / 100_000_000.0)
        mora >= 10_000 -> String.format(Locale.US, "%.1f 万", mora / 10_000.0)
        else -> formatNumber(mora)
    }

    private fun formatSignedRate(rate: Int): String = if (rate >= 0) "+$rate%" else "$rate%"

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (text.isEmpty() || paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        val target = (maxWidth - paint.measureText(ellipsis)).coerceAtLeast(0f)
        var end = text.length
        while (end > 0 && paint.measureText(text, 0, end) > target) end--
        return text.substring(0, end) + ellipsis
    }

    private fun withAlpha(argb: Int, alpha: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or (argb and 0x00FFFFFF)

    private fun mixArgb(base: Int, overlay: Int, ratio: Float): Int {
        val r = ratio.coerceIn(0f, 1f)
        val inv = 1f - r
        val red = (Color.red(base) * inv + Color.red(overlay) * r).toInt().coerceIn(0, 255)
        val green = (Color.green(base) * inv + Color.green(overlay) * r).toInt().coerceIn(0, 255)
        val blue = (Color.blue(base) * inv + Color.blue(overlay) * r).toInt().coerceIn(0, 255)
        return Color.rgb(red, green, blue)
    }

    suspend fun saveToGallery(
        context: Context,
        bitmap: Bitmap,
        month: Int,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = "MyGenshin_Diary_${month}M_${System.currentTimeMillis()}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MyGenshin")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("无法创建相册图片文件")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        error("图片编码失败")
                    }
                } ?: error("无法写入相册输出流")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (error: Exception) {
                resolver.delete(uri, null, null)
                throw error
            }
            fileName
        }
    }

    suspend fun createShareIntent(
        context: Context,
        bitmap: Bitmap,
        month: Int,
    ): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
            cleanupStaleCacheFiles(dir)
            val file = File(dir, "MyGenshin_Diary_${month}M_${System.currentTimeMillis()}.png")
            try {
                FileOutputStream(file).use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        error("图片编码失败")
                    }
                }
                val authority = "${context.packageName}.fileprovider"
                val uri = FileProvider.getUriForFile(context, authority, file)
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("旅行者札记月报", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            } catch (error: Exception) {
                file.delete()
                throw error
            }
        }
    }

    private fun cleanupStaleCacheFiles(dir: File) {
        val cutoff = System.currentTimeMillis() - SHARED_CACHE_MAX_AGE_MS
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                try {
                    file.delete()
                } catch (_: SecurityException) {
                }
            }
        }
    }
}
