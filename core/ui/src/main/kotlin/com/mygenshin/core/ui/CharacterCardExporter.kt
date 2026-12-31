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
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.mygenshin.core.designsystem.theme.DarkGsColors
import com.mygenshin.core.designsystem.theme.LightGsColors
import com.mygenshin.core.model.CharacterShareCardData
import com.mygenshin.core.model.Rarity
import com.mygenshin.core.model.ShareCardArtifactItem
import com.mygenshin.core.model.ShareCardTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

data class CharacterCardAssets(
    val portraitBitmap: Bitmap? = null,
    val isSplashArt: Boolean = false,
    val weaponBitmap: Bitmap? = null,
    val artifactBitmaps: List<Bitmap?> = emptyList(),
)

/**
 * Offscreen 1080px Genshin-style character showcase card generator supporting Compact & Detailed
 * templates, async Coil artwork loading (gacha splash / avatar / weapon / artifacts), grade &
 * effective-roll badges, optional UID masking, MediaStore Gallery saving (API 31+), and sharing.
 */
object CharacterCardExporter {

    private const val CARD_WIDTH = 1080
    private const val OUTER_PAD = 44f
    private const val IMAGE_LOAD_TIMEOUT_MS = 4_500L
    private const val SHARED_CACHE_MAX_AGE_MS = 24L * 60L * 60L * 1000L

    /** Derives the official Yatta gacha splash icon key from a standard avatar icon key. */
    internal fun deriveSplashIconKey(portraitIcon: String): String {
        val clean = portraitIcon.trim().removeSuffix(".png")
        if (!clean.startsWith("UI_AvatarIcon_")) return ""
        val suffix = clean.removePrefix("UI_AvatarIcon_")
        if (suffix.isBlank() || suffix.startsWith("Player")) return ""
        return "UI_Gacha_AvatarImg_$suffix"
    }

    suspend fun renderCardBitmapAsync(
        context: Context,
        data: CharacterShareCardData,
        template: ShareCardTemplate,
        hideUid: Boolean,
        darkTheme: Boolean,
    ): Bitmap {
        val assets = loadAssets(context, data, includeArtifacts = template == ShareCardTemplate.DETAILED)
        return withContext(Dispatchers.Default) {
            renderCardBitmap(
                data = data,
                template = template,
                hideUid = hideUid,
                darkTheme = darkTheme,
                assets = assets,
            )
        }
    }

    private suspend fun loadAssets(
        context: Context,
        data: CharacterShareCardData,
        includeArtifacts: Boolean,
    ): CharacterCardAssets = withContext(Dispatchers.IO) {
        coroutineScope {
            val portraitDeferred = async {
                val splashKey = deriveSplashIconKey(data.portraitIcon)
                if (splashKey.isNotBlank()) {
                    val splash = loadBitmap(context, gsIconUrl(splashKey), maxSizePx = 640)
                    if (splash != null) return@async splash to true
                }
                val avatarUrl = gsIconUrl(data.portraitIcon)
                if (avatarUrl.isNotBlank()) {
                    val avatar = loadBitmap(context, avatarUrl, maxSizePx = 384)
                    if (avatar != null) return@async avatar to false
                }
                null to false
            }
            val weaponDeferred = async {
                val url = gsIconUrl(data.weaponIcon)
                if (url.isNotBlank()) loadBitmap(context, url, maxSizePx = 256) else null
            }
            val artifactDeferreds = if (includeArtifacts && data.artifactCards.isNotEmpty()) {
                data.artifactCards.take(5).map { item ->
                    async {
                        val url = gsIconUrl(item.icon)
                        if (url.isNotBlank()) loadBitmap(context, url, maxSizePx = 256) else null
                    }
                }
            } else {
                emptyList()
            }

            val (portrait, isSplash) = portraitDeferred.await()
            val weapon = weaponDeferred.await()
            val artifacts = artifactDeferreds.awaitAll()
            CharacterCardAssets(
                portraitBitmap = portrait,
                isSplashArt = isSplash,
                weaponBitmap = weapon,
                artifactBitmaps = artifacts,
            )
        }
    }

    private suspend fun loadBitmap(context: Context, url: String, maxSizePx: Int): Bitmap? =
        withTimeoutOrNull(IMAGE_LOAD_TIMEOUT_MS) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(url)
                    .size(maxSizePx)
                    .allowHardware(false)
                    .diskCachePolicy(CachePolicy.ENABLED)
                    .memoryCachePolicy(CachePolicy.ENABLED)
                    .build()
                val result = SingletonImageLoader.get(context).execute(request)
                (result as? SuccessResult)?.image?.toBitmap()
            }.getOrNull()
        }

    fun renderCardBitmap(
        data: CharacterShareCardData,
        template: ShareCardTemplate,
        hideUid: Boolean,
        darkTheme: Boolean,
        assets: CharacterCardAssets = CharacterCardAssets(),
    ): Bitmap {
        val gsColors = if (darkTheme) DarkGsColors else LightGsColors
        val accentArgb = data.element?.let { gsColors.element(it).primary.toArgb() }
            ?: gsColors.resinNormal.toArgb()
        val accentContainerArgb = data.element?.let { gsColors.element(it).container.toArgb() }
            ?: gsColors.resinNormal.toArgb()
        val rarityGrad = gsColors.rarity(data.rarity)
        val fiveStarArgb = gsColors.rarity(Rarity.FIVE).start.toArgb()

        val hasWeapon = data.weaponName.isNotBlank()
        val statsToShow = data.primaryStats.take(if (template == ShareCardTemplate.COMPACT) 6 else 8)
        val statRows = (statsToShow.size + 1) / 2
        val richArtifacts = if (template == ShareCardTemplate.DETAILED) data.artifactCards.take(5) else emptyList()
        val fallbackArtifacts = if (template == ShareCardTemplate.DETAILED && richArtifacts.isEmpty()) {
            data.artifactSummaries.take(5)
        } else {
            emptyList()
        }

        val headerHeight = 360f
        val weaponHeight = if (hasWeapon) 144f else 0f
        val weaponGap = if (hasWeapon) 24f else 0f
        val statsHeight = if (statsToShow.isNotEmpty()) 88f + statRows * 94f + 16f else 0f
        val statsGap = if (statsToShow.isNotEmpty()) 24f else 0f
        val artifactsHeight = when {
            richArtifacts.isNotEmpty() -> 92f + richArtifacts.size * 150f + 12f
            fallbackArtifacts.isNotEmpty() -> 88f + fallbackArtifacts.size * 104f + 12f
            else -> 0f
        }
        val artifactsGap = if (artifactsHeight > 0f) 24f else 0f
        val totalHeight = (OUTER_PAD + headerHeight + 24f + weaponHeight + weaponGap +
            statsHeight + statsGap + artifactsHeight + artifactsGap + 56f).toInt()

        val bitmap = Bitmap.createBitmap(CARD_WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgTop = mixArgb(if (darkTheme) 0xFF101218.toInt() else 0xFFF3F5FA.toInt(), accentArgb, if (darkTheme) 0.12f else 0.06f)
        val bgBottom = if (darkTheme) 0xFF0C0D11.toInt() else 0xFFECEFF6.toInt()
        val cardBg = if (darkTheme) 0xFF1B1D24.toInt() else 0xFFFFFFFF.toInt()
        val cardBorder = if (darkTheme) 0x24FFFFFF else 0x140E1320
        val innerBg = if (darkTheme) 0xFF242731.toInt() else 0xFFF4F6FB.toInt()
        val textPrimary = if (darkTheme) 0xFFF4F6FA.toInt() else 0xFF13161E.toInt()
        val textSecondary = if (darkTheme) 0xFFA2A8B6.toInt() else 0xFF636B7A.toInt()

        // Atmospheric canvas backdrop
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, totalHeight.toFloat(), bgTop, bgBottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, CARD_WIDTH.toFloat(), totalHeight.toFloat(), bgPaint)

        // ======================== 1. Hero Showcase Header ========================
        val headerRect = RectF(OUTER_PAD, OUTER_PAD, CARD_WIDTH - OUTER_PAD, OUTER_PAD + headerHeight)
        drawHeroHeader(
            canvas = canvas,
            rect = headerRect,
            data = data,
            assets = assets,
            hideUid = hideUid,
            accentArgb = accentArgb,
            rarityStart = rarityGrad.start.toArgb(),
            rarityEnd = rarityGrad.end.toArgb(),
            fiveStarArgb = fiveStarArgb,
        )

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cardBorder
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = innerBg }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 25f
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        var cursorY = headerRect.bottom + 24f

        // ======================== 2. Weapon Showcase Card ========================
        if (hasWeapon) {
            val weaponRect = RectF(OUTER_PAD, cursorY, CARD_WIDTH - OUTER_PAD, cursorY + weaponHeight)
            drawElevatedCard(canvas, weaponRect, 32f, cardPaint, borderPaint)

            val wGrad = gsColors.rarity(data.weaponRarity)
            val iconRect = RectF(weaponRect.left + 26f, weaponRect.top + 24f, weaponRect.left + 122f, weaponRect.top + 120f)
            drawIconTile(
                canvas = canvas,
                rect = iconRect,
                bitmap = assets.weaponBitmap,
                gradStart = wGrad.start.toArgb(),
                gradEnd = wGrad.end.toArgb(),
                fallbackLabel = "武",
                cornerRadius = 22f,
            )

            val textLeft = iconRect.right + 24f
            val subStatRightLimit = weaponRect.right - 28f
            val maxNameWidth = subStatRightLimit - textLeft - 210f
            canvas.drawText("装备武器", textLeft, weaponRect.top + 46f, labelPaint)
            canvas.drawText(ellipsize(data.weaponName, valuePaint, maxNameWidth.coerceAtLeast(240f)), textLeft, weaponRect.top + 90f, valuePaint)
            if (data.weaponDetail.isNotBlank()) {
                canvas.drawText(ellipsize(data.weaponDetail, labelPaint, subStatRightLimit - textLeft), textLeft, weaponRect.top + 124f, labelPaint)
            }
            if (data.weaponSubStat.isNotBlank()) {
                val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accentArgb
                    textSize = 24f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(accentArgb, if (darkTheme) 44 else 28)
                }
                val tw = pillTextPaint.measureText(data.weaponSubStat)
                val pillRect = RectF(subStatRightLimit - tw - 32f, weaponRect.top + 30f, subStatRightLimit, weaponRect.top + 74f)
                canvas.drawRoundRect(pillRect, 18f, 18f, pillBg)
                canvas.drawText(data.weaponSubStat, pillRect.left + 16f, pillRect.bottom - 13f, pillTextPaint)
            }
            cursorY = weaponRect.bottom + 24f
        }

        // ======================== 3. Core Stats Grid ========================
        if (statsToShow.isNotEmpty()) {
            val statsRect = RectF(OUTER_PAD, cursorY, CARD_WIDTH - OUTER_PAD, cursorY + statsHeight)
            drawElevatedCard(canvas, statsRect, 32f, cardPaint, borderPaint)
            canvas.drawText("核心面板", statsRect.left + 32f, statsRect.top + 54f, sectionPaint)

            val badgeSummary = when {
                data.effectiveRollsSummary.isNotBlank() && (data.totalCritValue ?: 0.0) > 0.0 ->
                    String.format(Locale.US, "%s · CV %.1f", data.effectiveRollsSummary, data.totalCritValue)
                data.effectiveRollsSummary.isNotBlank() -> data.effectiveRollsSummary
                (data.totalCritValue ?: 0.0) > 0.0 ->
                    String.format(Locale.US, "圣遗物双暴分 %.1f", data.totalCritValue)
                else -> ""
            }
            if (badgeSummary.isNotBlank()) {
                val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accentArgb
                    textSize = 24f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                }
                val maxBadgeW = statsRect.width() - 230f
                val fitted = ellipsize(badgeSummary, badgePaint, maxBadgeW)
                val bw = badgePaint.measureText(fitted)
                canvas.drawText(fitted, statsRect.right - 32f - bw, statsRect.top + 53f, badgePaint)
            }

            val colGap = 22f
            val colWidth = (statsRect.width() - 64f - colGap) / 2f
            val accentBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentArgb }
            val highlightTilePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = mixArgb(innerBg, accentContainerArgb, if (darkTheme) 0.22f else 0.16f)
            }

            statsToShow.forEachIndexed { idx, (label, value) ->
                val row = idx / 2
                val col = idx % 2
                val left = statsRect.left + 32f + col * (colWidth + colGap)
                val top = statsRect.top + 82f + row * 94f
                val cell = RectF(left, top, left + colWidth, top + 78f)
                val isKeyStat = label.contains("暴击") || label.contains("加成") || label.contains("精通")
                canvas.drawRoundRect(cell, 20f, 20f, if (isKeyStat) highlightTilePaint else innerPaint)
                if (isKeyStat) {
                    val bar = RectF(cell.left + 10f, cell.top + 20f, cell.left + 16f, cell.bottom - 20f)
                    canvas.drawRoundRect(bar, 3f, 3f, accentBarPaint)
                }
                val textStart = if (isKeyStat) cell.left + 28f else cell.left + 22f
                val valW = valuePaint.measureText(value)
                val maxLabelW = (cell.right - 22f - valW - textStart - 12f).coerceAtLeast(80f)
                canvas.drawText(ellipsize(label, labelPaint, maxLabelW), textStart, top + 49f, labelPaint)
                canvas.drawText(value, cell.right - 22f - valW, top + 51f, valuePaint)
            }
            cursorY = statsRect.bottom + 24f
        }

        // ======================== 4. Detailed Artifact Cards ========================
        if (richArtifacts.isNotEmpty()) {
            val artRect = RectF(OUTER_PAD, cursorY, CARD_WIDTH - OUTER_PAD, cursorY + artifactsHeight)
            drawElevatedCard(canvas, artRect, 32f, cardPaint, borderPaint)
            canvas.drawText("圣遗物构筑", artRect.left + 32f, artRect.top + 54f, sectionPaint)

            if (data.buildArchetype.isNotBlank()) {
                val archPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = textSecondary
                    textSize = 24f
                }
                val archText = "评分方案：${data.buildArchetype}"
                val aw = archPaint.measureText(archText)
                canvas.drawText(archText, artRect.right - 32f - aw, artRect.top + 53f, archPaint)
            }

            richArtifacts.forEachIndexed { idx, item ->
                val top = artRect.top + 82f + idx * 150f
                val rowRect = RectF(artRect.left + 28f, top, artRect.right - 28f, top + 134f)
                drawRichArtifactRow(
                    canvas = canvas,
                    rect = rowRect,
                    item = item,
                    iconBitmap = assets.artifactBitmaps.getOrNull(idx),
                    accentArgb = accentArgb,
                    rarityStart = fiveStarArgb,
                    rarityEnd = gsColors.rarity(Rarity.FIVE).end.toArgb(),
                    innerBg = innerBg,
                    textPrimary = textPrimary,
                    textSecondary = textSecondary,
                    darkTheme = darkTheme,
                )
            }
        } else if (fallbackArtifacts.isNotEmpty()) {
            val artRect = RectF(OUTER_PAD, cursorY, CARD_WIDTH - OUTER_PAD, cursorY + artifactsHeight)
            drawElevatedCard(canvas, artRect, 32f, cardPaint, borderPaint)
            canvas.drawText("圣遗物详情", artRect.left + 32f, artRect.top + 54f, sectionPaint)
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 23f
            }
            val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textPrimary
                textSize = 27f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            fallbackArtifacts.forEachIndexed { idx, (slot, main, subs) ->
                val top = artRect.top + 78f + idx * 104f
                val rowRect = RectF(artRect.left + 28f, top, artRect.right - 28f, top + 88f)
                canvas.drawRoundRect(rowRect, 20f, 20f, innerPaint)
                canvas.drawText(ellipsize("$slot · $main", mainPaint, rowRect.width() - 44f), rowRect.left + 22f, top + 38f, mainPaint)
                canvas.drawText(ellipsize(subs, subPaint, rowRect.width() - 44f), rowRect.left + 22f, top + 72f, subPaint)
            }
        }

        // ======================== 5. Footer Watermark ========================
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 23f
        }
        val footer = "Generated by MyGenshin · 角色面板练度卡"
        val fw = footerPaint.measureText(footer)
        canvas.drawText(footer, (CARD_WIDTH - fw) / 2f, totalHeight - 24f, footerPaint)

        return bitmap
    }

    private fun drawHeroHeader(
        canvas: Canvas,
        rect: RectF,
        data: CharacterShareCardData,
        assets: CharacterCardAssets,
        hideUid: Boolean,
        accentArgb: Int,
        rarityStart: Int,
        rarityEnd: Int,
        fiveStarArgb: Int,
    ) {
        val clipPath = Path().apply { addRoundRect(rect, 40f, 40f, Path.Direction.CW) }
        val save = canvas.save()
        canvas.clipPath(clipPath)

        val deepBase = mixArgb(0xFF111521.toInt(), accentArgb, 0.34f)
        val midBase = mixArgb(0xFF1A2030.toInt(), rarityStart, 0.42f)
        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                intArrayOf(deepBase, midBase, mixArgb(rarityEnd, accentArgb, 0.55f)),
                floatArrayOf(0f, 0.58f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(rect, headerBgPaint)

        // Luminous radial orb behind artwork
        val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                rect.right - 220f,
                rect.centerY() - 20f,
                340f,
                withAlpha(accentArgb, 130),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(rect, orbPaint)

        // Character Artwork (gacha splash on right, or circular avatar frame fallback)
        val portrait = assets.portraitBitmap
        if (portrait != null && !portrait.isRecycled) {
            if (assets.isSplashArt) {
                val targetHeight = rect.height() * 1.18f
                val scale = targetHeight / portrait.height.coerceAtLeast(1)
                val drawW = portrait.width * scale
                val drawH = portrait.height * scale
                val drawLeft = rect.right - drawW * 0.72f
                val drawTop = rect.top - rect.height() * 0.08f
                val dst = RectF(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
                val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(portrait, null, dst, imgPaint)

                // Smooth left-to-right readability veil
                val veilPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        rect.left,
                        0f,
                        rect.left + rect.width() * 0.68f,
                        0f,
                        intArrayOf(withAlpha(deepBase, 242), withAlpha(deepBase, 195), Color.TRANSPARENT),
                        floatArrayOf(0f, 0.52f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(rect, veilPaint)
            } else {
                val size = 216f
                val avatarRect = RectF(
                    rect.right - size - 44f,
                    rect.bottom - size - 32f,
                    rect.right - 44f,
                    rect.bottom - 32f,
                )
                drawIconTile(
                    canvas = canvas,
                    rect = avatarRect,
                    bitmap = portrait,
                    gradStart = withAlpha(rarityStart, 180),
                    gradEnd = withAlpha(accentArgb, 180),
                    fallbackLabel = data.characterName.take(1),
                    cornerRadius = 42f,
                )
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0x55FFFFFF
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                }
                canvas.drawRoundRect(avatarRect, 42f, 42f, ringPaint)
            }
        }

        // Top-right UID glass pill
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xF0FFFFFF.toInt()
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val uidText = if (hideUid || data.uid.isBlank()) "UID 已隐藏" else "UID ${data.uid}"
        val uidW = pillTextPaint.measureText(uidText)
        val uidRect = RectF(rect.right - 34f - uidW - 32f, rect.top + 28f, rect.right - 34f, rect.top + 74f)
        val glassPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x52000000 }
        val glassBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x38FFFFFF
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
        canvas.drawRoundRect(uidRect, 23f, 23f, glassPillPaint)
        canvas.drawRoundRect(uidRect, 23f, 23f, glassBorderPaint)
        canvas.drawText(uidText, uidRect.left + 16f, uidRect.bottom - 14f, pillTextPaint)

        // Left hero typography
        val contentLeft = rect.left + 40f
        val maxTextW = rect.width() * 0.58f

        // Element badge + rarity stars
        val stars = "★".repeat(if (data.rarity == Rarity.FIVE) 5 else 4)
        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (data.rarity == Rarity.FIVE) mixArgb(fiveStarArgb, Color.WHITE, 0.28f) else 0xFFD9C2FF.toInt()
            textSize = 26f
            letterSpacing = 0.08f
        }
        var topBadgeX = contentLeft
        val elementName = data.element?.displayName
        if (!elementName.isNullOrBlank()) {
            val elLabel = "${elementName}元素"
            val elW = pillTextPaint.measureText(elLabel)
            val elRect = RectF(topBadgeX, rect.top + 30f, topBadgeX + elW + 28f, rect.top + 70f)
            val elBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(accentArgb, 215) }
            canvas.drawRoundRect(elRect, 20f, 20f, elBg)
            canvas.drawText(elLabel, elRect.left + 14f, elRect.bottom - 12f, pillTextPaint)
            topBadgeX = elRect.right + 16f
        }
        canvas.drawText(stars, topBadgeX, rect.top + 59f, starPaint)

        // Character name
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 62f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText(ellipsize(data.characterName, titlePaint, maxTextW), contentLeft, rect.top + 146f, titlePaint)

        // Level / Constellation / Friendship line
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE6FFFFFF.toInt()
            textSize = 28f
        }
        val metaLine = "Lv.${data.level}  ·  ${data.constellation} 命  ·  好感 ${data.friendship}"
        canvas.drawText(metaLine, contentLeft, rect.top + 196f, subPaint)

        // 6-dot constellation track
        val dotY = rect.top + 230f
        val litDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val dimDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x4DFFFFFF }
        val clampedConstellation = data.constellation.coerceIn(0, 6)
        for (i in 0 until 6) {
            val cx = contentLeft + 9f + i * 26f
            canvas.drawCircle(cx, dotY, if (i < clampedConstellation) 7.5f else 6f, if (i < clampedConstellation) litDot else dimDot)
        }

        // Talent pills (A / E / Q)
        val talentY = rect.top + 272f
        val talentParts = data.skillSummary.split("/").map { it.trim() }.filter { it.isNotBlank() }
        var talentX = contentLeft
        talentParts.take(3).forEach { part ->
            val tw = pillTextPaint.measureText(part)
            val tRect = RectF(talentX, talentY, talentX + tw + 30f, talentY + 46f)
            canvas.drawRoundRect(tRect, 18f, 18f, glassPillPaint)
            canvas.drawRoundRect(tRect, 18f, 18f, glassBorderPaint)
            canvas.drawText(part, tRect.left + 15f, tRect.bottom - 14f, pillTextPaint)
            talentX = tRect.right + 12f
        }

        // Build grade stamp on bottom-left/right when available
        if (data.buildGradeCode.isNotBlank()) {
            val gradeText = buildString {
                append(data.buildGradeCode)
                if (data.buildGradeLabel.isNotBlank()) append(" ").append(data.buildGradeLabel)
            }
            val gradePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 28f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val gw = gradePaint.measureText(gradeText)
            val stampLeft = max(talentX + 12f, rect.left + 40f)
            if (stampLeft + gw + 36f <= rect.right - 270f || portrait == null || assets.isSplashArt) {
                val stampRight = min(stampLeft + gw + 34f, rect.right - 34f)
                val stampRect = RectF(stampRight - gw - 34f, talentY, stampRight, talentY + 46f)
                val stampBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        stampRect.left,
                        stampRect.top,
                        stampRect.right,
                        stampRect.bottom,
                        gradeColor(data.buildGradeCode, accentArgb, fiveStarArgb),
                        mixArgb(gradeColor(data.buildGradeCode, accentArgb, fiveStarArgb), 0xFF1A1A24.toInt(), 0.28f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRoundRect(stampRect, 18f, 18f, stampBg)
                canvas.drawText(gradeText, stampRect.left + 17f, stampRect.bottom - 13f, gradePaint)
            }
        }

        canvas.restoreToCount(save)

        // Subtle crisp outer highlight border
        val headerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x2EFFFFFF
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRoundRect(rect, 40f, 40f, headerBorder)
    }

    private fun drawRichArtifactRow(
        canvas: Canvas,
        rect: RectF,
        item: ShareCardArtifactItem,
        iconBitmap: Bitmap?,
        accentArgb: Int,
        rarityStart: Int,
        rarityEnd: Int,
        innerBg: Int,
        textPrimary: Int,
        textSecondary: Int,
        darkTheme: Boolean,
    ) {
        val rowBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = innerBg }
        canvas.drawRoundRect(rect, 22f, 22f, rowBgPaint)

        // Relic icon tile
        val iconRect = RectF(rect.left + 18f, rect.top + 21f, rect.left + 110f, rect.top + 113f)
        drawIconTile(
            canvas = canvas,
            rect = iconRect,
            bitmap = iconBitmap,
            gradStart = withAlpha(rarityStart, if (darkTheme) 150 else 190),
            gradEnd = withAlpha(rarityEnd, if (darkTheme) 120 else 160),
            fallbackLabel = item.slotName.take(1).ifBlank { "遗" },
            cornerRadius = 20f,
        )

        // +20 badge at bottom-right of icon
        val lvText = "+${item.level}"
        val lvPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val lvW = lvPaint.measureText(lvText)
        val lvRect = RectF(iconRect.right - lvW - 14f, iconRect.bottom - 26f, iconRect.right, iconRect.bottom)
        canvas.drawRoundRect(lvRect, 8f, 8f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB8000000.toInt() })
        canvas.drawText(lvText, lvRect.left + 7f, lvRect.bottom - 6f, lvPaint)

        // Middle column: slot/set, main stat, grade + CV/rolls
        val midLeft = iconRect.right + 18f
        val subGridLeft = rect.right - 468f
        val midMaxW = (subGridLeft - midLeft - 16f).coerceAtLeast(180f)

        val slotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 21f
        }
        val slotHeader = buildString {
            append(item.slotName.ifBlank { "圣遗物" })
            if (item.setName.isNotBlank()) append(" · ").append(item.setName)
        }
        canvas.drawText(ellipsize(slotHeader, slotPaint, midMaxW), midLeft, rect.top + 38f, slotPaint)

        val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 27f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mainText = "${item.mainStatName} ${item.mainStatValue}".trim()
        canvas.drawText(ellipsize(mainText, mainPaint, midMaxW), midLeft, rect.top + 74f, mainPaint)

        // Grade pill + CV / rolls
        var metaX = midLeft
        val metaTop = rect.top + 88f
        if (item.gradeCode.isNotBlank()) {
            val gColor = gradeColor(item.gradeCode, accentArgb, rarityStart)
            val gBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = withAlpha(gColor, if (darkTheme) 56 else 36) }
            val gText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = gColor
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val gw = gText.measureText(item.gradeCode)
            val gRect = RectF(metaX, metaTop, metaX + gw + 20f, metaTop + 30f)
            canvas.drawRoundRect(gRect, 10f, 10f, gBg)
            canvas.drawText(item.gradeCode, gRect.left + 10f, gRect.bottom - 8f, gText)
            metaX = gRect.right + 10f
        }
        val scoreLine = buildList {
            item.effectiveRolls?.takeIf { it > 0.0 }?.let { add(String.format(Locale.US, "%.1f词条", it)) }
            item.critValue?.takeIf { it > 0.0 }?.let { add(String.format(Locale.US, "CV %.1f", it)) }
        }.joinToString(" · ")
        if (scoreLine.isNotBlank()) {
            val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = textSecondary
                textSize = 20f
            }
            canvas.drawText(
                ellipsize(scoreLine, scorePaint, (subGridLeft - metaX - 10f).coerceAtLeast(80f)),
                metaX,
                metaTop + 22f,
                scorePaint,
            )
        }

        // Right 2×2 substat pills
        val subColGap = 10f
        val subRowGap = 10f
        val subW = (rect.right - 18f - subGridLeft - subColGap) / 2f
        val subH = 44f
        val normalPillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkTheme) 0x16FFFFFF else 0x0C111624
        }
        val highlightPillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(accentArgb, if (darkTheme) 48 else 28)
        }
        val normalSubLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textSecondary
            textSize = 20f
        }
        val highlightSubLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkTheme) mixArgb(accentArgb, Color.WHITE, 0.35f) else mixArgb(accentArgb, 0xFF10131C.toInt(), 0.2f)
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val normalSubVal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textPrimary
            textSize = 21f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val highlightSubVal = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (darkTheme) Color.WHITE else mixArgb(accentArgb, 0xFF0E1118.toInt(), 0.25f)
            textSize = 21f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        item.subStats.take(4).forEachIndexed { sIdx, sub ->
            val r = sIdx / 2
            val c = sIdx % 2
            val left = subGridLeft + c * (subW + subColGap)
            val top = rect.top + 18f + r * (subH + subRowGap)
            val pill = RectF(left, top, left + subW, top + subH)
            canvas.drawRoundRect(pill, 12f, 12f, if (sub.isHighlighted) highlightPillBg else normalPillBg)

            val valPaint = if (sub.isHighlighted) highlightSubVal else normalSubVal
            val lblPaint = if (sub.isHighlighted) highlightSubLabel else normalSubLabel
            val vw = valPaint.measureText(sub.value)
            val maxLblW = (pill.width() - vw - 28f).coerceAtLeast(48f)
            canvas.drawText(ellipsize(compactStatLabel(sub.label), lblPaint, maxLblW), pill.left + 12f, pill.top + 29f, lblPaint)
            canvas.drawText(sub.value, pill.right - 12f - vw, pill.top + 29f, valPaint)
        }
    }

    private fun drawElevatedCard(
        canvas: Canvas,
        rect: RectF,
        radius: Float,
        fillPaint: Paint,
        borderPaint: Paint,
    ) {
        canvas.drawRoundRect(rect, radius, radius, fillPaint)
        canvas.drawRoundRect(rect, radius, radius, borderPaint)
    }

    private fun drawIconTile(
        canvas: Canvas,
        rect: RectF,
        bitmap: Bitmap?,
        gradStart: Int,
        gradEnd: Int,
        fallbackLabel: String,
        cornerRadius: Float,
    ) {
        val path = Path().apply { addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW) }
        val save = canvas.save()
        canvas.clipPath(path)

        val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom, gradStart, gradEnd, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(rect, gradPaint)

        if (bitmap != null && !bitmap.isRecycled) {
            val src = centerCropSrcRect(bitmap.width, bitmap.height, rect.width() / rect.height())
            canvas.drawBitmap(bitmap, src, rect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            val fbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xD9FFFFFF.toInt()
                textSize = rect.height() * 0.42f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val fm = fbPaint.fontMetrics
            val baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(fallbackLabel, rect.centerX(), baseline, fbPaint)
        }
        canvas.restoreToCount(save)
    }

    private fun centerCropSrcRect(srcW: Int, srcH: Int, dstAspect: Float): Rect {
        val safeW = srcW.coerceAtLeast(1)
        val safeH = srcH.coerceAtLeast(1)
        val srcAspect = safeW.toFloat() / safeH.toFloat()
        return if (srcAspect > dstAspect) {
            val cropW = (safeH * dstAspect).toInt().coerceIn(1, safeW)
            val left = (safeW - cropW) / 2
            Rect(left, 0, left + cropW, safeH)
        } else {
            val cropH = (safeW / dstAspect).toInt().coerceIn(1, safeH)
            val top = (safeH - cropH) / 2
            Rect(0, top, safeW, top + cropH)
        }
    }

    private fun compactStatLabel(raw: String): String = when {
        raw.contains("元素充能") -> "充能"
        raw.contains("元素精通") -> "精通"
        raw.contains("暴击伤害") -> "暴伤"
        raw.contains("暴击率") -> "暴击"
        raw.contains("生命值") -> "生命"
        raw.contains("攻击力") -> "攻击"
        raw.contains("防御力") -> "防御"
        else -> raw
    }

    private fun gradeColor(code: String, accentArgb: Int, goldArgb: Int): Int = when (code.uppercase()) {
        "ACE", "S+" -> goldArgb
        "S" -> accentArgb
        "A" -> 0xFF39A96B.toInt()
        "B" -> 0xFF4F8FF7.toInt()
        else -> 0xFF8B93A3.toInt()
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (text.isEmpty() || paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        val target = (maxWidth - paint.measureText(ellipsis)).coerceAtLeast(0f)
        var end = text.length
        while (end > 0 && paint.measureText(text, 0, end) > target) {
            end--
        }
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
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        error("图片编码失败")
                    }
                } ?: error("无法写入相册输出流")
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                if (resolver.update(uri, values, null, null) <= 0) {
                    error("无法完成相册图片写入")
                }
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
        fileNamePrefix: String,
    ): Result<Intent> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "shared_cards").apply { mkdirs() }
            cleanupStaleCacheFiles(dir)
            val safeName = fileNamePrefix.replace(Regex("[^\\w\\u4e00-\\u9fa5-]"), "_")
            val file = File(dir, "MyGenshin_${safeName}_${System.currentTimeMillis()}.png")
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
                    clipData = ClipData.newRawUri("角色练度卡", uri)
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
