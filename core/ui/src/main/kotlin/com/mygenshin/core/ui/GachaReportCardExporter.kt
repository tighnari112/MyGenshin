package com.mygenshin.core.ui

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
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
import com.mygenshin.core.model.GachaAccountSummary
import com.mygenshin.core.model.GachaAnalytics
import com.mygenshin.core.model.GachaMonthlyBucket
import com.mygenshin.core.model.GachaPoolStats
import com.mygenshin.core.model.GachaPoolType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Offscreen 1080px flagship Genshin wish analysis report card generator.
 * Designed in unified Starlit Obsidian-Gold (Dark) and Pearl Champagne-Frost (Light) aesthetics
 * with an arc luck gauge, 2×2 KPI strip, reference-grid monthly bar chart, soft-pity threshold
 * pool meters, and mini 5★ luck tiles.
 */
object GachaReportCardExporter {

    private const val CARD_WIDTH = 1080
    private const val PAD = 44f
    private const val SHARED_CACHE_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    suspend fun render(
        summary: GachaAccountSummary,
        months: List<GachaMonthlyBucket>,
        detailed: Boolean,
        dark: Boolean,
        hideUid: Boolean,
    ): Bitmap = withContext(Dispatchers.Default) {
        val active = summary.pools.filter { it.totalPulls > 0 }
        val pools = if (detailed) {
            active
        } else {
            active.filter {
                it.pool == GachaPoolType.CHARACTER_EVENT ||
                    it.pool == GachaPoolType.WEAPON_EVENT ||
                    it.pool == GachaPoolType.PERMANENT
            }.ifEmpty { active.take(2) }
        }
        renderSync(
            summary = summary,
            months = months.takeLast(if (detailed) 12 else 6),
            pools = pools,
            darkTheme = dark,
            hideUid = hideUid,
        )
    }

    fun renderSync(
        summary: GachaAccountSummary,
        months: List<GachaMonthlyBucket>,
        pools: List<GachaPoolStats>,
        darkTheme: Boolean,
        hideUid: Boolean,
    ): Bitmap {
        val tokens = if (darkTheme) DarkGsColors else LightGsColors
        val goldBright = tokens.geo.primary.toArgb()
        val goldDeep = tokens.rarity5.start.toArgb()
        val blueAccent = tokens.hydro.primary.toArgb()
        val emeraldAccent = tokens.anemo.primary.toArgb()
        val coralAccent = tokens.pyro.primary.toArgb()
        val violetAccent = tokens.electro.primary.toArgb()

        val bgTop = if (darkTheme) 0xFF0E111A.toInt() else 0xFFF6F4EF.toInt()
        val bgBottom = if (darkTheme) 0xFF090B11.toInt() else 0xFFEDEAE2.toInt()
        val cardBg = if (darkTheme) 0xFF171B26.toInt() else 0xFFFFFFFF.toInt()
        val innerBg = if (darkTheme) 0xFF212636.toInt() else 0xFFF4F5FA.toInt()
        val borderArgb = if (darkTheme) 0x22FFFFFF else 0x14151B28
        val textPrimary = if (darkTheme) 0xFFF4F6FA.toInt() else 0xFF141824.toInt()
        val textSecondary = if (darkTheme) 0xFF9EA6B8.toInt() else 0xFF666E7F.toInt()

        val heroH = 376f
        val kpiGridH = 294f
        val chartH = if (months.isEmpty()) 0f else 366f
        val chartGap = if (months.isEmpty()) 0f else 24f
        val poolHeights = pools.map { poolCardHeight(it) }
        val poolsTotalH = poolHeights.sum() + (pools.size * 24f)
        val totalHeight = (PAD + heroH + 24f + kpiGridH + 24f + chartH + chartGap + poolsTotalH + 64f).toInt()

        val bitmap = Bitmap.createBitmap(CARD_WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Atmospheric canvas backdrop
        canvas.drawRect(
            0f,
            0f,
            CARD_WIDTH.toFloat(),
            totalHeight.toFloat(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 0f, 0f, totalHeight.toFloat(), bgTop, bgBottom, Shader.TileMode.CLAMP)
            },
        )
        canvas.drawRect(
            0f,
            0f,
            CARD_WIDTH.toFloat(),
            520f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    CARD_WIDTH - 180f,
                    160f,
                    500f,
                    withAlpha(goldBright, if (darkTheme) 56 else 38),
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

        // ======================== 1. Hero Celestial Banner ========================
        val rating = GachaAnalytics.rate(summary)
        val heroRect = RectF(PAD, PAD, CARD_WIDTH - PAD, PAD + heroH)
        drawHeroBanner(
            canvas = canvas,
            rect = heroRect,
            summary = summary,
            rating = rating,
            hideUid = hideUid,
            darkTheme = darkTheme,
            goldBright = goldBright,
            goldDeep = goldDeep,
            emeraldAccent = emeraldAccent,
        )

        // ======================== 2. 2×2 KPI Grid ========================
        var y = heroRect.bottom + 24f
        val fiveStarRateText = if (summary.totalPulls > 0) {
            String.format(Locale.US, "%.2f%%", summary.totalFiveStars * 100.0 / summary.totalPulls)
        } else {
            "—"
        }
        val kpis = listOf(
            KpiSpec("总计祈愿", String.format(Locale.US, "%,d 抽", summary.totalPulls), "全卡池累计记录", blueAccent),
            KpiSpec("折算原石", String.format(Locale.US, "%,d", summary.totalPulls.toLong() * 160L), "按 160 原石 / 抽折算", goldDeep),
            KpiSpec("5★ 总出货", "${summary.totalFiveStars} 金", "综合出金率 $fiveStarRateText", goldBright),
            KpiSpec(
                "限定小保底",
                rating.winRate?.let { String.format(Locale.US, "%.1f%%", it * 100.0) } ?: "—",
                rating.limitedAverage?.let { String.format(Locale.US, "限定均抽 %.1f 抽", it) } ?: "暂无限定出金",
                emeraldAccent,
            ),
        )
        val kpiGap = 20f
        val kpiW = (CARD_WIDTH - PAD * 2 - kpiGap) / 2f
        val kpiH = 137f
        kpis.forEachIndexed { idx, spec ->
            val col = idx % 2
            val row = idx / 2
            val left = PAD + col * (kpiW + kpiGap)
            val top = y + row * (kpiH + kpiGap)
            val rect = RectF(left, top, left + kpiW, top + kpiH)
            drawKpiTile(canvas, rect, spec, cardPaint, borderPaint, textPrimary, textSecondary)
        }
        y += kpiGridH + 24f

        // ======================== 3. Monthly Pulls Bar Chart ========================
        if (months.isNotEmpty()) {
            val chartRect = RectF(PAD, y, CARD_WIDTH - PAD, y + chartH)
            drawMonthlyChartCard(
                canvas = canvas,
                rect = chartRect,
                months = months,
                cardPaint = cardPaint,
                borderPaint = borderPaint,
                goldBright = goldBright,
                goldDeep = goldDeep,
                blueAccent = blueAccent,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                darkTheme = darkTheme,
            )
            y = chartRect.bottom + 24f
        }

        // ======================== 4. Per-Pool Cards ========================
        pools.forEachIndexed { idx, stats ->
            val h = poolHeights[idx]
            val poolRect = RectF(PAD, y, CARD_WIDTH - PAD, y + h)
            val poolAccent = when (stats.pool) {
                GachaPoolType.CHARACTER_EVENT -> goldDeep
                GachaPoolType.WEAPON_EVENT -> blueAccent
                GachaPoolType.PERMANENT -> violetAccent
                GachaPoolType.CHRONICLED -> coralAccent
                GachaPoolType.NOVICE -> emeraldAccent
            }
            drawPoolCard(
                canvas = canvas,
                rect = poolRect,
                stats = stats,
                poolAccent = poolAccent,
                cardPaint = cardPaint,
                innerPaint = innerPaint,
                borderPaint = borderPaint,
                goldBright = goldBright,
                goldDeep = goldDeep,
                emeraldAccent = emeraldAccent,
                coralAccent = coralAccent,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                darkTheme = darkTheme,
            )
            y = poolRect.bottom + 24f
        }

        // ======================== 5. Footer ========================
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 23f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            "Generated by MyGenshin · 祈愿分析战报",
            CARD_WIDTH / 2f,
            totalHeight - 24f,
            footerPaint,
        )
        return bitmap
    }

    private fun poolCardHeight(stats: GachaPoolStats): Float =
        if (stats.fiveStarHistory.isEmpty()) 224f else 404f

    private data class KpiSpec(
        val label: String,
        val value: String,
        val sub: String,
        val accent: Int,
    )

    private fun drawHeroBanner(
        canvas: Canvas,
        rect: RectF,
        summary: GachaAccountSummary,
        rating: com.mygenshin.core.model.GachaLuckRating,
        hideUid: Boolean,
        darkTheme: Boolean,
        goldBright: Int,
        goldDeep: Int,
        emeraldAccent: Int,
    ) {
        val heroStart = if (darkTheme) 0xFF171C2D.toInt() else 0xFF1D243B.toInt()
        val heroMid = if (darkTheme) 0xFF21243B.toInt() else 0xFF282F4B.toInt()
        val heroEnd = mixArgb(heroMid, goldDeep, 0.45f)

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
                    floatArrayOf(0f, 0.56f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        // Luminous radial aura behind score gauge
        val gaugeCx = rect.right - 168f
        val gaugeCy = rect.centerY() + 18f
        canvas.drawRoundRect(
            rect,
            38f,
            38f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    gaugeCx,
                    gaugeCy,
                    220f,
                    withAlpha(goldBright, 95),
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
        val pillText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xF5FFFFFF.toInt()
            textSize = 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        // Top-left gilded tag
        val badgeText = "原神祈愿战报"
        val badgeW = pillText.measureText(badgeText)
        val badgeRect = RectF(left, rect.top + 32f, left + badgeW + 32f, rect.top + 74f)
        canvas.drawRoundRect(
            badgeRect,
            21f,
            21f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(badgeRect.left, 0f, badgeRect.right, 0f, goldDeep, goldBright, Shader.TileMode.CLAMP)
            },
        )
        canvas.drawText(badgeText, badgeRect.left + 16f, badgeRect.bottom - 13f, pillText)

        // Top-right UID pill
        val uidText = if (hideUid || summary.uid.isBlank()) "UID 已隐藏" else "UID ${summary.uid}"
        val uidW = pillText.measureText(uidText)
        val uidRect = RectF(rect.right - 36f - uidW - 32f, rect.top + 32f, rect.right - 36f, rect.top + 74f)
        canvas.drawRoundRect(uidRect, 21f, 21f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x48000000 })
        canvas.drawRoundRect(
            uidRect,
            21f,
            21f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x36FFFFFF
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
            },
        )
        canvas.drawText(uidText, uidRect.left + 16f, uidRect.bottom - 13f, pillText)

        // Left: Luck tier title + comment + sub-pills
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 66f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(ellipsize(rating.title, titlePaint, 560f), left, rect.top + 168f, titlePaint)

        val commentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xD2FFFFFF.toInt()
            textSize = 27f
        }
        canvas.drawText(ellipsize(rating.comment, commentPaint, 580f), left, rect.top + 220f, commentPaint)

        // Bottom-left highlight chips
        var chipX = left
        val chipTop = rect.top + 266f
        val avgLabel = rating.limitedAverage?.let { String.format(Locale.US, "限定均抽 %.1f", it) } ?: "蓄力祈愿中"
        chipX = drawHeroGlassChip(canvas, chipX, chipTop, avgLabel, goldBright)
        val winRate = rating.winRate
        if (winRate != null) {
            val winLabel = String.format(Locale.US, "不歪率 %.1f%%", winRate * 100.0)
            drawHeroGlassChip(canvas, chipX + 14f, chipTop, winLabel, emeraldAccent)
        }

        // Right: 270° Luminous Arc Gauge
        val gaugeR = 104f
        val gaugeOval = RectF(gaugeCx - gaugeR, gaugeCy - gaugeR, gaugeCx + gaugeR, gaugeCy + gaugeR)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x26FFFFFF
            style = Paint.Style.STROKE
            strokeWidth = 18f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawArc(gaugeOval, 135f, 270f, false, trackPaint)

        val sweep = if (summary.totalFiveStars > 0) 270f * (rating.score.coerceIn(0, 100) / 100f) else 0f
        if (sweep > 0f) {
            val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 18f
                strokeCap = Paint.Cap.ROUND
                shader = LinearGradient(
                    gaugeOval.left,
                    gaugeOval.bottom,
                    gaugeOval.right,
                    gaugeOval.top,
                    goldDeep,
                    mixArgb(goldBright, Color.WHITE, 0.3f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawArc(gaugeOval, 135f, sweep, false, progressPaint)
        }

        // Inner subtle decorative ring
        canvas.drawCircle(
            gaugeCx,
            gaugeCy,
            gaugeR - 20f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x24FFFFFF
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
            },
        )

        val scoreText = if (summary.totalFiveStars == 0) "—" else rating.score.toString()
        val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 72f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val scoreLblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xB8FFFFFF.toInt()
            textSize = 22f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(scoreText, gaugeCx, gaugeCy + 20f, scorePaint)
        canvas.drawText("欧气指数", gaugeCx, gaugeCy + 56f, scoreLblPaint)
    }

    private fun drawHeroGlassChip(
        canvas: Canvas,
        left: Float,
        top: Float,
        label: String,
        accent: Int,
    ): Float {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mixArgb(accent, Color.WHITE, 0.42f)
            textSize = 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val w = textPaint.measureText(label)
        val rect = RectF(left, top, left + w + 34f, top + 46f)
        canvas.drawRoundRect(rect, 23f, 23f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accent, 48) })
        canvas.drawRoundRect(
            rect,
            23f,
            23f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(accent, 145)
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
            },
        )
        canvas.drawText(label, rect.left + 17f, rect.bottom - 14f, textPaint)
        return rect.right
    }

    private fun drawKpiTile(
        canvas: Canvas,
        rect: RectF,
        spec: KpiSpec,
        cardPaint: Paint,
        borderPaint: Paint,
        textPrimary: Int,
        textSecondary: Int,
    ) {
        canvas.drawRoundRect(rect, 28f, 28f, cardPaint)
        canvas.drawRoundRect(rect, 28f, 28f, borderPaint)

        // Subtle left accent bar
        val barRect = RectF(rect.left + 18f, rect.top + 30f, rect.left + 25f, rect.bottom - 30f)
        canvas.drawRoundRect(barRect, 3.5f, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = spec.accent })

        val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 24f
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 21f
        }
        val textLeft = rect.left + 40f
        val maxW = rect.width() - 62f
        canvas.drawText(spec.label, textLeft, rect.top + 42f, lblPaint)
        canvas.drawText(ellipsize(spec.value, valPaint, maxW), textLeft, rect.top + 92f, valPaint)
        canvas.drawText(ellipsize(spec.sub, subPaint, maxW), textLeft, rect.top + 122f, subPaint)
    }

    private fun drawMonthlyChartCard(
        canvas: Canvas,
        rect: RectF,
        months: List<GachaMonthlyBucket>,
        cardPaint: Paint,
        borderPaint: Paint,
        goldBright: Int,
        goldDeep: Int,
        blueAccent: Int,
        textPrimary: Int,
        textSecondary: Int,
        darkTheme: Boolean,
    ) {
        canvas.drawRoundRect(rect, 34f, 34f, cardPaint)
        canvas.drawRoundRect(rect, 34f, 34f, borderPaint)

        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 33f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("月度抽数分布", rect.left + 34f, rect.top + 56f, sectionPaint)

        val peak = months.maxBy { it.totalPulls }
        val peakText = "峰值 ${peak.month} · ${peak.totalPulls} 抽"
        val peakPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = goldDeep
            textSize = 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val pw = peakPaint.measureText(peakText)
        val peakRect = RectF(rect.right - 34f - pw - 28f, rect.top + 28f, rect.right - 34f, rect.top + 66f)
        canvas.drawRoundRect(peakRect, 19f, 19f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(goldBright, if (darkTheme) 44 else 28) })
        canvas.drawText(peakText, peakRect.left + 14f, peakRect.bottom - 11f, peakPaint)

        // Subtle horizontal dashed gridlines
        val plotLeft = rect.left + 38f
        val plotRight = rect.right - 38f
        val plotTop = rect.top + 124f
        val plotBottom = rect.bottom - 66f
        val plotH = plotBottom - plotTop

        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(textSecondary, if (darkTheme) 42 else 36)
            strokeWidth = 1.5f
            pathEffect = DashPathEffect(floatArrayOf(8f, 8f), 0f)
        }
        canvas.drawLine(plotLeft, plotTop, plotRight, plotTop, gridPaint)
        canvas.drawLine(plotLeft, plotTop + plotH * 0.5f, plotRight, plotTop + plotH * 0.5f, gridPaint)
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(textSecondary, if (darkTheme) 72 else 64)
            strokeWidth = 2f
        }
        canvas.drawLine(plotLeft, plotBottom, plotRight, plotBottom, basePaint)

        val count = months.size.coerceAtLeast(1)
        val slotW = (plotRight - plotLeft) / count
        val barW = minOf(52f, slotW * 0.52f).coerceAtLeast(18f)
        val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = if (count > 9) 20f else 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = if (count > 9) 19f else 22f
            textAlign = Paint.Align.CENTER
        }

        months.forEachIndexed { idx, bucket ->
            val cx = plotLeft + slotW * (idx + 0.5f)
            val ratio = bucket.totalPulls.toFloat() / peak.totalPulls.coerceAtLeast(1)
            val barH = (plotH * ratio).coerceAtLeast(10f)
            val top = plotBottom - barH
            val barRect = RectF(cx - barW / 2f, top, cx + barW / 2f, plotBottom)
            val hasGold = bucket.fiveStars > 0
            val barStart = if (hasGold) goldBright else blueAccent
            val barEnd = if (hasGold) withAlpha(goldDeep, 175) else withAlpha(blueAccent, 125)

            canvas.drawRoundRect(
                barRect,
                10f,
                10f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(0f, barRect.top, 0f, barRect.bottom, barStart, barEnd, Shader.TileMode.CLAMP)
                },
            )
            if (hasGold) {
                canvas.drawCircle(cx, top - 34f, 5.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = goldBright })
            }
            canvas.drawText(bucket.totalPulls.toString(), cx, top - 11f, numPaint)
            val label = bucket.month.takeLast(5).replace('-', '/')
            canvas.drawText(label, cx, plotBottom + 36f, axisPaint)
        }
    }

    private fun drawPoolCard(
        canvas: Canvas,
        rect: RectF,
        stats: GachaPoolStats,
        poolAccent: Int,
        cardPaint: Paint,
        innerPaint: Paint,
        borderPaint: Paint,
        goldBright: Int,
        goldDeep: Int,
        emeraldAccent: Int,
        coralAccent: Int,
        textPrimary: Int,
        textSecondary: Int,
        darkTheme: Boolean,
    ) {
        canvas.drawRoundRect(rect, 34f, 34f, cardPaint)
        canvas.drawRoundRect(rect, 34f, 34f, borderPaint)

        val padX = 34f
        val left = rect.left + padX
        val right = rect.right - padX

        // Accent dot + Pool title + right summary
        canvas.drawCircle(left + 8f, rect.top + 48f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = poolAccent })
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(stats.pool.displayName, left + 26f, rect.top + 59f, titlePaint)

        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 25f
            textAlign = Paint.Align.RIGHT
        }
        val metaText = "${stats.totalPulls} 抽 · ${stats.fiveStarCount} 金 · ${stats.fourStarCount} 紫"
        canvas.drawText(metaText, right, rect.top + 56f, metaPaint)

        // Pity info line
        val pity = stats.currentFiveStarPity
        val maxPity = stats.pool.hardPity.coerceAtLeast(1)
        val softPity = if (maxPity <= 80) 63 else 74
        val pityPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("已垫 $pity / $maxPity 抽", left, rect.top + 118f, pityPaint)

        val avgText = buildString {
            append("平均 ")
            append(if (stats.fiveStarCount > 0) String.format(Locale.US, "%.1f 抽", stats.averageFiveStarPity) else "—")
            stats.fiftyFiftyWinRate?.let { append(String.format(Locale.US, " · 不歪 %.1f%%", it * 100.0)) }
        }
        val avgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = goldDeep
            textSize = 25f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(avgText, right, rect.top + 118f, avgPaint)

        // Gradient pity meter + soft-pity tick mark
        val barTop = rect.top + 140f
        val barH = 18f
        val barW = right - left
        val trackRect = RectF(left, barTop, right, barTop + barH)
        canvas.drawRoundRect(trackRect, 9f, 9f, innerPaint)
        val progress = (pity.toFloat() / maxPity).coerceIn(0f, 1f)
        if (progress > 0f) {
            val fillEnd = left + (barW * progress).coerceAtLeast(barH)
            val fillRect = RectF(left, barTop, fillEnd, barTop + barH)
            val startC = if (pity >= softPity) coralAccent else poolAccent
            val endC = if (pity >= softPity) goldBright else goldBright
            canvas.drawRoundRect(
                fillRect,
                9f,
                9f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(fillRect.left, 0f, fillRect.right, 0f, startC, endC, Shader.TileMode.CLAMP)
                },
            )
        }
        if (maxPity >= 80) {
            val softX = left + barW * (softPity.toFloat() / maxPity)
            canvas.drawLine(
                softX,
                barTop - 4f,
                softX,
                barTop + barH + 4f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (darkTheme) 0xBBFFFFFF.toInt() else 0x88141824.toInt()
                    strokeWidth = 2.5f
                },
            )
            val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 18f
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText("软保底 $softPity", softX, barTop + barH + 26f, tickPaint)
        }

        if (stats.fiveStarHistory.isEmpty()) return

        // Recent 5★ mini tiles (up to 5)
        val recentLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 23f
        }
        canvas.drawText("近期 5★ 出货（最新在左）", left, rect.top + 236f, recentLabelPaint)

        val tileGap = 14f
        val tileW = (barW - tileGap * 4) / 5f
        val tileTop = rect.top + 256f
        val tileH = 116f

        stats.fiveStarHistory.take(5).forEachIndexed { idx, pull ->
            val tl = left + idx * (tileW + tileGap)
            val tileRect = RectF(tl, tileTop, tl + tileW, tileTop + tileH)
            val luckColor = when {
                pull.pityUsed <= 40 -> emeraldAccent
                pull.pityUsed < softPity -> goldDeep
                else -> coralAccent
            }

            canvas.drawRoundRect(tileRect, 20f, 20f, innerPaint)
            canvas.drawRoundRect(
                tileRect,
                20f,
                20f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(luckColor, if (darkTheme) 90 else 65)
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                },
            )

            // Top colored accent strip
            val capRect = RectF(tileRect.left + 22f, tileRect.top + 10f, tileRect.right - 22f, tileRect.top + 16f)
            canvas.drawRoundRect(capRect, 3f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = luckColor })

            val pityNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = luckColor
                textSize = 34f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val pityLabel = "${pull.pityUsed} 抽"
            canvas.drawText(pityLabel, tileRect.centerX(), tileRect.top + 58f, pityNumPaint)

            val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 22f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val displayName = if (pull.isStandardLoss) "${pull.record.name}·歪" else pull.record.name
            canvas.drawText(ellipsize(displayName, namePaint, tileW - 18f), tileRect.centerX(), tileRect.bottom - 18f, namePaint)
        }
    }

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

    suspend fun saveToGallery(context: Context, bitmap: Bitmap) = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "MyGenshin_Wish_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MyGenshin")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) > 0)
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
    }

    suspend fun createShareIntent(context: Context, bitmap: Bitmap): Intent = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
        cleanupStaleCacheFiles(dir)
        val file = File(dir, "MyGenshin_Wish_${System.currentTimeMillis()}.png")
        try {
            FileOutputStream(file).use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("原神祈愿战报", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (error: Exception) {
            file.delete()
            throw error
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
