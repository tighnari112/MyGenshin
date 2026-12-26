package com.mygenshin.core.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import com.mygenshin.core.designsystem.theme.DarkGsColors
import com.mygenshin.core.designsystem.theme.LightGsColors
import com.mygenshin.core.model.CharacterShareCardData
import com.mygenshin.core.model.ShareCardTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Offscreen 1080px character build card generator supporting Compact and Detailed templates,
 * optional UID masking, MediaStore Gallery saving (API 31+ permission-free), and system share.
 */
object CharacterCardExporter {

    fun renderCardBitmap(
        data: CharacterShareCardData,
        template: ShareCardTemplate,
        hideUid: Boolean,
        darkTheme: Boolean,
    ): Bitmap {
        val width = 1080
        val hasArtifacts = template == ShareCardTemplate.DETAILED && data.artifactSummaries.isNotEmpty()
        val height = when (template) {
            ShareCardTemplate.COMPACT -> 760
            ShareCardTemplate.DETAILED -> 880 + (data.artifactSummaries.size * 112).coerceAtMost(560)
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val gsColors = if (darkTheme) DarkGsColors else LightGsColors
        val accentArgb = data.element?.let { gsColors.element(it).primary.toArgb() }
            ?: gsColors.resinNormal.toArgb()
        val rarityGrad = gsColors.rarity(data.rarity)
        val surfaceBg = if (darkTheme) 0xFF141416.toInt() else 0xFFF5F6F8.toInt()
        val cardBg = if (darkTheme) 0xFF222327.toInt() else 0xFFFFFFFF.toInt()
        val innerBg = if (darkTheme) 0xFF2B2D33.toInt() else 0xFFF2F4F8.toInt()
        val textPrimary = if (darkTheme) 0xFFF3F4F6.toInt() else 0xFF111318.toInt()
        val textSecondary = if (darkTheme) 0xFFA1A7B3.toInt() else 0xFF666D7A.toInt()

        canvas.drawColor(surfaceBg)

        // Header banner with subtle rarity + element gradient
        val headerRect = RectF(44f, 44f, width - 44f, 274f)
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                headerRect.left,
                headerRect.top,
                headerRect.right,
                headerRect.bottom,
                rarityGrad.start.toArgb(),
                accentArgb,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(headerRect, 40f, 40f, headerPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 62f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE6FFFFFF.toInt()
            textSize = 32f
        }
        val chipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x33000000
        }

        canvas.drawText(data.characterName, 88f, 134f, titlePaint)
        val elementText = data.element?.displayName?.let { "${it}元素 · " }.orEmpty()
        val metaLine = "${elementText}Lv.${data.level} · ${data.constellation} 命 · 好感 ${data.friendship}"
        canvas.drawText(metaLine, 88f, 190f, subtitlePaint)

        val uidText = if (hideUid || data.uid.isBlank()) "UID 已隐藏" else "UID ${data.uid}"
        val uidWidth = subtitlePaint.measureText(uidText)
        val uidRect = RectF(width - 88f - uidWidth - 40f, 92f, width - 88f, 146f)
        canvas.drawRoundRect(uidRect, 24f, 24f, chipPaint)
        canvas.drawText(uidText, uidRect.left + 20f, uidRect.bottom - 14f, subtitlePaint)

        if (data.skillSummary.isNotBlank()) {
            canvas.drawText("天赋 ${data.skillSummary}", 88f, 242f, subtitlePaint)
        }

        // Main stats & weapon card
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = innerBg }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 26f
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        var cursorY = 306f

        if (data.weaponName.isNotBlank()) {
            val weaponRect = RectF(44f, cursorY, width - 44f, cursorY + 124f)
            canvas.drawRoundRect(weaponRect, 32f, 32f, cardPaint)
            canvas.drawText("装备武器", 84f, cursorY + 46f, labelPaint)
            canvas.drawText(data.weaponName, 84f, cursorY + 94f, valuePaint)
            if (data.weaponDetail.isNotBlank()) {
                val detailWidth = labelPaint.measureText(data.weaponDetail)
                canvas.drawText(data.weaponDetail, width - 84f - detailWidth, cursorY + 90f, labelPaint)
            }
            cursorY += 152f
        }

        // Stats grid (2 columns)
        val statsToShow = data.primaryStats.take(if (template == ShareCardTemplate.COMPACT) 6 else 8)
        if (statsToShow.isNotEmpty()) {
            val rows = (statsToShow.size + 1) / 2
            val statsCardHeight = 76f + rows * 92f
            val statsRect = RectF(44f, cursorY, width - 44f, cursorY + statsCardHeight)
            canvas.drawRoundRect(statsRect, 32f, 32f, cardPaint)
            canvas.drawText("核心面板", 84f, cursorY + 50f, sectionPaint)

            val badgeSummary = when {
                data.effectiveRollsSummary.isNotBlank() && (data.totalCritValue ?: 0.0) > 0.0 ->
                    String.format(Locale.US, "%s · CV %.1f", data.effectiveRollsSummary, data.totalCritValue)
                data.effectiveRollsSummary.isNotBlank() -> data.effectiveRollsSummary
                (data.totalCritValue ?: 0.0) > 0.0 ->
                    String.format(Locale.US, "圣遗物双暴分 %.1f", data.totalCritValue)
                else -> ""
            }
            if (badgeSummary.isNotBlank()) {
                val cvPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accentArgb
                    textSize = 26f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val w = cvPaint.measureText(badgeSummary)
                canvas.drawText(badgeSummary, width - 84f - w, cursorY + 50f, cvPaint)
            }

            val colWidth = (width - 168f - 24f) / 2f
            statsToShow.forEachIndexed { idx, (label, value) ->
                val row = idx / 2
                val col = idx % 2
                val left = 84f + col * (colWidth + 24f)
                val top = cursorY + 72f + row * 92f
                val cell = RectF(left, top, left + colWidth, top + 76f)
                canvas.drawRoundRect(cell, 20f, 20f, innerPaint)
                canvas.drawText(label, left + 22f, top + 48f, labelPaint)
                val valW = valuePaint.measureText(value)
                canvas.drawText(value, cell.right - 22f - valW, top + 50f, valuePaint)
            }
            cursorY += statsCardHeight + 28f
        }

        // Detailed template: artifact rows
        if (hasArtifacts) {
            val artHeight = 84f + data.artifactSummaries.take(5).size * 102f
            val artRect = RectF(44f, cursorY, width - 44f, cursorY + artHeight)
            canvas.drawRoundRect(artRect, 32f, 32f, cardPaint)
            canvas.drawText("圣遗物详情", 84f, cursorY + 52f, sectionPaint)

            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 24f
            }
            val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 28f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }

            data.artifactSummaries.take(5).forEachIndexed { idx, (slot, main, subs) ->
                val top = cursorY + 74f + idx * 102f
                val rowRect = RectF(76f, top, width - 76f, top + 88f)
                canvas.drawRoundRect(rowRect, 20f, 20f, innerPaint)
                canvas.drawText("$slot · $main", rowRect.left + 22f, top + 38f, mainPaint)
                canvas.drawText(subs.take(58), rowRect.left + 22f, top + 72f, subPaint)
            }
        }

        // Watermark footer
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 24f
        }
        val footer = "Generated by MyGenshin"
        val fw = footerPaint.measureText(footer)
        canvas.drawText(footer, (width - fw) / 2f, height - 24f, footerPaint)

        return bitmap
    }

    suspend fun saveToGallery(
        context: Context,
        bitmap: Bitmap,
        fileNamePrefix: String,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = fileNamePrefix.replace(Regex("[^\\w\\u4e00-\\u9fa5-]"), "_")
            val fileName = "MyGenshin_${safeName}_${System.currentTimeMillis()}.png"
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MyGenshin")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("无法创建相册图片文件")
            resolver.openOutputStream(uri)?.use { out ->
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    error("图片编码失败")
                }
            } ?: error("无法写入相册输出流")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            fileName
        }
    }

    suspend fun createShareIntent(
        context: Context,
        bitmap: Bitmap,
        fileNamePrefix: String,
    ): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
            val safeName = fileNamePrefix.replace(Regex("[^\\w\\u4e00-\\u9fa5-]"), "_")
            val file = File(dir, "MyGenshin_${safeName}_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, file)
            Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}
