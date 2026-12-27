package com.mygenshin.core.ui

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import com.mygenshin.core.designsystem.theme.DarkGsColors
import com.mygenshin.core.designsystem.theme.LightGsColors
import com.mygenshin.core.model.GachaAccountSummary
import com.mygenshin.core.model.GachaAnalytics
import com.mygenshin.core.model.GachaMonthlyBucket
import com.mygenshin.core.model.GachaPoolStats
import com.mygenshin.core.model.GachaPoolType
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object GachaReportCardExporter {
    suspend fun render(
        summary: GachaAccountSummary,
        months: List<GachaMonthlyBucket>,
        detailed: Boolean,
        dark: Boolean,
        hideUid: Boolean,
    ): Bitmap = withContext(Dispatchers.Default) {
        val active = summary.pools.filter { it.totalPulls > 0 }
        val pools = if (detailed) active else active.filter {
            it.pool == GachaPoolType.CHARACTER_EVENT || it.pool == GachaPoolType.WEAPON_EVENT ||
                it.pool == GachaPoolType.PERMANENT
        }.ifEmpty { active.take(2) }
        ReportPainter(Palette(dark)).draw(summary, months.takeLast(if (detailed) 12 else 6), pools, hideUid)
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
        val file = File.createTempFile("MyGenshin_Wish_", ".png", dir)
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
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
}

// Independent of the current app mode so the preview and the exported PNG share the exact same palette.
private class Palette(dark: Boolean) {
    private val tokens = if (dark) DarkGsColors else LightGsColors
    private val white = tokens.onRarity
    private val navy = lerp(DarkGsColors.hydro.container, tokens.avatarScrim.copy(alpha = 1f), 0.54f)
    private val panel = if (dark) lerp(navy, tokens.skillIconContainer, 0.55f) else white
    private val ink = if (dark) white else navy
    val background = if (dark) navy.toArgb() else lerp(white, tokens.hydro.container, 0.50f).toArgb()
    val glow = if (dark) tokens.electro.container.toArgb() else tokens.geo.container.toArgb()
    val card = panel.toArgb()
    val text = ink.toArgb()
    val muted = lerp(ink, panel, 0.35f).toArgb()
    val track = lerp(panel, ink, 0.10f).toArgb()
    val gold = (if (dark) tokens.geo.primary else tokens.rarity5.start).toArgb()
    val blue = tokens.hydro.primary.toArgb()
    val green = (if (dark) tokens.anemo.primary else tokens.anemo.onContainer).toArgb()
    val red = (if (dark) tokens.resinFull else tokens.pyro.onContainer).toArgb()
}

private class ReportPainter(private val colors: Palette) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val type = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private lateinit var canvas: Canvas

    // All section heights include a 24 px gutter. The same calculation drives allocation and drawing.
    private fun poolHeight(pool: GachaPoolStats) = if (pool.fiveStarHistory.isEmpty()) 236 else 380

    fun draw(
        summary: GachaAccountSummary,
        months: List<GachaMonthlyBucket>,
        pools: List<GachaPoolStats>,
        hideUid: Boolean,
    ): Bitmap {
        val chartHeight = if (months.isEmpty()) 0 else 348
        val height = 768 + chartHeight + pools.sumOf(::poolHeight) + 112
        val bitmap = Bitmap.createBitmap(1080, height, Bitmap.Config.ARGB_8888)
        canvas = Canvas(bitmap)
        canvas.drawColor(colors.background)
        paint.shader = LinearGradient(0f, 0f, 480f, 790f, colors.glow, colors.background, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 1080f, 800f, paint)
        paint.shader = null
        header(summary, hideUid)
        var top = 768f
        if (months.isNotEmpty()) {
            chart(top, months)
            top += chartHeight
        }
        pools.forEach {
            pool(top, it)
            top += poolHeight(it)
        }
        star(280f, top + 42f, 12f)
        star(800f, top + 42f, 12f)
        text("Generated by MyGenshin", 540f, top + 52f, 440f, 29f, colors.muted, center = true)
        return bitmap
    }

    private fun header(summary: GachaAccountSummary, hideUid: Boolean) {
        val rating = GachaAnalytics.rate(summary)
        text("原神祈愿战报", 64f, 112f, 590f, 68f, colors.text, bold = true)
        pill(if (hideUid) "UID 已隐藏" else "UID ${summary.uid}", 682f, 55f, 340f, colors.muted)
        star(618f, 181f, 14f)
        star(659f, 312f, 8f)
        star(993f, 210f, 18f)
        star(960f, 373f, 9f)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        paint.color = colors.gold
        canvas.drawCircle(826f, 270f, 111f, paint)
        paint.alpha = 96
        canvas.drawCircle(826f, 270f, 122f, paint)
        paint.style = Paint.Style.FILL
        star(826f, 159f, 16f)
        val score = if (summary.totalFiveStars == 0) "—" else rating.score.toString()
        text(score, 826f, 286f, 183f, 90f, colors.gold, bold = true, center = true)
        text("综合评分", 826f, 330f, 160f, 26f, colors.muted, center = true)
        pill("祈愿评级", 64f, 172f, 182f, colors.gold)
        text(rating.title, 64f, 303f, 554f, 62f, colors.gold, bold = true)
        text(rating.comment, 64f, 367f, 628f, 30f, colors.text)
        metric(48f, 420f, "总抽数", "%,d".format(Locale.US, summary.totalPulls))
        metric(552f, 420f, "消耗原石（折算）", "%,d".format(Locale.US, summary.totalPulls * 160L))
        metric(48f, 594f, "5★ 总数", summary.totalFiveStars.toString())
        val average = rating.limitedAverage?.let { "%.1f 抽".format(Locale.US, it) } ?: "—"
        val win = rating.winRate?.let { "%.1f%%".format(Locale.US, it * 100) } ?: "—"
        metric(552f, 594f, "限定平均出金  /  小保底不歪率", "$average  /  $win")
    }

    private fun metric(x: Float, y: Float, label: String, value: String) {
        box(x, y, 480f, 150f, 28f, colors.card)
        text(label, x + 32f, y + 51f, 416f, 27f, colors.muted)
        text(value, x + 32f, y + 116f, 416f, 47f, colors.text, bold = true)
    }

    private fun chart(y: Float, months: List<GachaMonthlyBucket>) {
        val peak = months.maxBy { it.totalPulls }
        box(48f, y, 984f, 324f, 32f, colors.card)
        text("月度抽数", 84f, y + 62f, 270f, 36f, colors.text, bold = true)
        text("金色为出金月   ·   峰值 ${peak.month}   ${peak.totalPulls} 抽", 371f, y + 60f, 624f, 27f, colors.muted)
        val slot = 912f / months.size
        val width = minOf(62f, slot * 0.56f)
        months.forEachIndexed { index, month ->
            val x = 84f + slot * (index + 0.5f)
            val height = (124f * month.totalPulls / peak.totalPulls.coerceAtLeast(1)).coerceAtLeast(6f)
            val color = if (month.fiveStars > 0) colors.gold else colors.blue
            box(x - width / 2, y + 254f - height, width, height, 10f, color)
            text(month.totalPulls.toString(), x, y + 116f + 124f - height, slot - 4, 25f, colors.text, center = true)
            text(month.month.takeLast(5).replace('-', '/'), x, y + 295f, slot - 4, 24f, colors.muted, center = true)
        }
    }

    private fun pool(y: Float, stats: GachaPoolStats) {
        box(48f, y, 984f, poolHeight(stats) - 24f, 32f, colors.card)
        text(stats.pool.displayName, 84f, y + 64f, 430f, 39f, colors.text, bold = true)
        val totals = "${stats.totalPulls} 抽   ·   ${stats.fiveStarCount} 金   ·   ${stats.fourStarCount} 紫"
        text(totals, 528f, y + 62f, 468f, 30f, colors.muted)
        val pity = stats.currentFiveStarPity
        val max = stats.pool.hardPity
        val average = if (stats.fiveStarCount > 0) "%.1f 抽".format(Locale.US, stats.averageFiveStarPity) else "—"
        text("已垫 $pity / $max", 84f, y + 127f, 430f, 30f, colors.text)
        text("平均出金   $average", 528f, y + 127f, 468f, 30f, colors.gold)
        box(84f, y + 154f, 912f, 16f, 8f, colors.track)
        box(84f, y + 154f, 912f * (pity.toFloat() / max).coerceIn(0f, 1f), 16f, 8f, colors.gold)
        if (stats.fiveStarHistory.isEmpty()) return
        text("近期 5★   ·   最新在左", 84f, y + 227f, 700f, 26f, colors.muted)
        stats.fiveStarHistory.take(5).forEachIndexed { index, pull ->
            val color = when (pull.pityUsed) {
                in 0..40 -> colors.green
                in 41..73 -> colors.gold
                else -> colors.red
            }
            val x = 84f + index * 184f
            val label = "${pull.pityUsed} 抽" + if (pull.isStandardLoss) " · 歪" else ""
            pill(label, x, y + 246f, 172f, color)
            text(pull.record.name, x + 86f, y + 333f, 168f, 25f, colors.muted, center = true)
        }
    }

    private fun pill(label: String, x: Float, y: Float, width: Float, color: Int) {
        box(x, y, width, 56f, 28f, color, alpha = 32)
        text(label, x + width / 2, y + 38f, width - 24, 28f, color, bold = true, center = true)
    }

    private fun box(x: Float, y: Float, w: Float, h: Float, radius: Float, color: Int, alpha: Int = 255) {
        paint.color = color
        paint.alpha = alpha
        canvas.drawRoundRect(x, y, x + w, y + h, radius, radius, paint)
    }

    private fun star(x: Float, y: Float, r: Float) {
        val path = Path().apply {
            moveTo(x, y - r)
            quadTo(x, y, x + r, y)
            quadTo(x, y, x, y + r)
            quadTo(x, y, x - r, y)
            quadTo(x, y, x, y - r)
        }
        paint.color = colors.gold
        canvas.drawPath(path, paint)
    }

    private fun text(
        value: String, x: Float, baseline: Float, width: Float, size: Float, color: Int,
        bold: Boolean = false, center: Boolean = false,
    ) {
        val line = value.take(128).replace('\n', ' ').replace('\r', ' ')
        type.color = color
        type.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        type.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
        type.textSize = size
        val measured = type.measureText(line)
        if (measured > width) type.textSize = maxOf(size * width / measured, size * 0.75f)
        val fitted = TextUtils.ellipsize(line, type, width, TextUtils.TruncateAt.END)
        canvas.drawText(fitted, 0, fitted.length, x, baseline, type)
    }
}
