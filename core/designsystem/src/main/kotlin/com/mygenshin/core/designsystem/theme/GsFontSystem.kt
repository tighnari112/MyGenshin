package com.mygenshin.core.designsystem.theme

import android.content.Context
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily as AndroidFontFamily
import android.graphics.fonts.FontVariationAxis
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.mygenshin.core.model.suspendRunCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

enum class GsFontPreset(
    val displayName: String,
    val summary: String,
) {
    SystemDefault(
        displayName = "系统默认",
        summary = "跟随设备系统字体",
    ),
    GoogleSansFlex(
        displayName = "Google Sans Flex",
        summary = "",
    ),
    MiSans(
        displayName = "MiSans",
        summary = "小米无衬线中英文一体化可变字体",
    ),
}

sealed interface GsFontDownloadState {
    data object Idle : GsFontDownloadState
    data class Downloading(
        val preset: GsFontPreset,
        val progress: Float,
        val detail: String,
    ) : GsFontDownloadState

    data class Error(
        val preset: GsFontPreset,
        val message: String,
    ) : GsFontDownloadState
}

@Immutable
data class GsFontPack(
    val regular: FontFamily,
    val medium: FontFamily,
    val semiBold: FontFamily,
    val bold: FontFamily,
    val baseWeight: Int,
) {
    fun forWeight(weight: FontWeight?): FontFamily = when {
        weight == null -> regular
        weight.weight >= FontWeight.Bold.weight -> bold
        weight.weight >= FontWeight.SemiBold.weight -> semiBold
        weight.weight >= FontWeight.Medium.weight -> medium
        else -> regular
    }
}

private data class FontFileSpec(
    val fileName: String,
    val urls: List<String>,
    val supportsWghtAxis: Boolean,
)

fun gsClampFontWeight(weight: Int): Int =
    ((weight.coerceIn(300, 700) + 25) / 50) * 50

fun gsFontWeightLabel(weight: Int): String = when (gsClampFontWeight(weight)) {
    300 -> "300 · 细体"
    350 -> "350 · 偏细"
    400 -> "400 · 标准"
    450 -> "450 · 偏中"
    500 -> "500 · 中等"
    550 -> "550 · 偏粗"
    600 -> "600 · 半粗"
    650 -> "650 · 较粗"
    else -> "700 · 粗体"
}

object GsFontManager {
    private const val MIN_VALID_FONT_BYTES = 50_000L
    private const val MAX_VALID_FONT_BYTES = 35L * 1024L * 1024L

    private val downloadMutex = Mutex()
    private val packCache = ConcurrentHashMap<String, GsFontPack>()

    private val _downloadState = MutableStateFlow<GsFontDownloadState>(GsFontDownloadState.Idle)
    val downloadState: StateFlow<GsFontDownloadState> = _downloadState.asStateFlow()

    private val _loadedRevision = MutableStateFlow(0)
    val loadedRevision: StateFlow<Int> = _loadedRevision.asStateFlow()

    private fun specsFor(preset: GsFontPreset): List<FontFileSpec> = when (preset) {
        GsFontPreset.SystemDefault -> emptyList()
        GsFontPreset.GoogleSansFlex -> listOf(
            // Primary family: Google Sans Flex covers Latin letters, digits, and punctuation.
            FontFileSpec(
                fileName = "google_sans_flex_vf.ttf",
                urls = listOf(
                    "https://cdn.jsdelivr.net/gh/google/fonts@main/ofl/googlesansflex/GoogleSansFlex%5BROND%2Copsz%2Cslnt%2Cwdth%2Cwght%5D.ttf",
                    "https://raw.githubusercontent.com/google/fonts/main/ofl/googlesansflex/GoogleSansFlex%5BROND%2Copsz%2Cslnt%2Cwdth%2Cwght%5D.ttf",
                ),
                supportsWghtAxis = true,
            ),
            // Fallback family: Noto Sans CJK SC covers Simplified Chinese glyphs seamlessly.
            FontFileSpec(
                fileName = "noto_sans_sc_vf.ttf",
                urls = listOf(
                    "https://cdn.jsdelivr.net/gh/google/fonts@main/ofl/notosanssc/NotoSansSC%5Bwght%5D.ttf",
                    "https://raw.githubusercontent.com/google/fonts/main/ofl/notosanssc/NotoSansSC%5Bwght%5D.ttf",
                ),
                supportsWghtAxis = true,
            ),
        )

        GsFontPreset.MiSans -> listOf(
            FontFileSpec(
                fileName = "misans_vf.ttf",
                urls = listOf(
                    "https://cdn.jsdelivr.net/npm/@fontpkg/mi-sans-vf@latest/MiSans%20VF.ttf",
                    "https://cdn.jsdelivr.net/gh/dsrkafuu/misans@main/raw/Normal/MiSansVF.ttf",
                ),
                supportsWghtAxis = true,
            ),
        )
    }

    private fun presetDir(context: Context, preset: GsFontPreset): File =
        File(File(context.filesDir, "fonts"), preset.name.lowercase())

    fun cleanupRemovedPresets(context: Context) {
        val legacyDir = File(File(context.filesDir, "fonts"), "firacodesarasa")
        if (legacyDir.exists()) {
            try {
                legacyDir.deleteRecursively()
            } catch (_: SecurityException) {
            }
        }
    }

    fun isPresetDownloaded(context: Context, preset: GsFontPreset): Boolean {
        val specs = specsFor(preset)
        if (specs.isEmpty()) return true
        val dir = presetDir(context, preset)
        return specs.all { spec ->
            val file = File(dir, spec.fileName)
            file.isFile && file.length() >= MIN_VALID_FONT_BYTES
        }
    }

    suspend fun ensurePresetDownloaded(context: Context, preset: GsFontPreset): Result<Unit> {
        val specs = specsFor(preset)
        if (specs.isEmpty()) {
            _downloadState.value = GsFontDownloadState.Idle
            return Result.success(Unit)
        }
        if (isPresetDownloaded(context, preset)) {
            _downloadState.value = GsFontDownloadState.Idle
            return Result.success(Unit)
        }
        return downloadMutex.withLock {
            if (isPresetDownloaded(context, preset)) {
                _downloadState.value = GsFontDownloadState.Idle
                return@withLock Result.success(Unit)
            }
            withContext(Dispatchers.IO) {
                suspendRunCatching {
                    val dir = presetDir(context, preset).apply { mkdirs() }
                    val totalFiles = specs.size
                    specs.forEachIndexed { index, spec ->
                        currentCoroutineContext().ensureActive()
                        val target = File(dir, spec.fileName)
                        if (target.isFile && target.length() >= MIN_VALID_FONT_BYTES) {
                            return@forEachIndexed
                        }
                        downloadFontSpec(
                            preset = preset,
                            spec = spec,
                            target = target,
                            fileIndex = index,
                            totalFiles = totalFiles,
                        )
                    }
                    packCache.keys.removeIf { it.startsWith("${preset.name}:") }
                    _downloadState.value = GsFontDownloadState.Idle
                    _loadedRevision.value = _loadedRevision.value + 1
                }.onFailure { err ->
                    _downloadState.value = GsFontDownloadState.Error(
                        preset = preset,
                        message = err.message ?: "字体下载失败，请检查网络",
                    )
                }
            }
        }
    }

    private suspend fun downloadFontSpec(
        preset: GsFontPreset,
        spec: FontFileSpec,
        target: File,
        fileIndex: Int,
        totalFiles: Int,
    ) {
        var lastError: Throwable? = null
        for (urlStr in spec.urls) {
            currentCoroutineContext().ensureActive()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            try {
                _downloadState.value = GsFontDownloadState.Downloading(
                    preset = preset,
                    progress = fileIndex.toFloat() / totalFiles.toFloat(),
                    detail = "正在下载 ${spec.fileName} (${fileIndex + 1}/$totalFiles)…",
                )
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 45_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "MyGenshin-Android/1.0")
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        throw IOException("HTTP $code")
                    }
                    val totalBytes = conn.contentLengthLong
                    if (totalBytes > MAX_VALID_FONT_BYTES) {
                        throw IOException("字体文件超出大小限制")
                    }
                    var downloaded = 0L
                    var lastReportedPct = -1
                    conn.inputStream.use { input ->
                        FileOutputStream(tmp).use { output ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buf)
                                if (read <= 0) break
                                downloaded += read
                                if (downloaded > MAX_VALID_FONT_BYTES) {
                                    throw IOException("字体文件超出大小限制")
                                }
                                output.write(buf, 0, read)
                                if (totalBytes > 0L) {
                                    val fileFrac = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                    val overall = (fileIndex + fileFrac) / totalFiles.toFloat()
                                    val pct = (overall * 100f).toInt()
                                    if (pct != lastReportedPct && pct % 2 == 0) {
                                        lastReportedPct = pct
                                        _downloadState.value = GsFontDownloadState.Downloading(
                                            preset = preset,
                                            progress = overall,
                                            detail = "正在下载字体 ${pct}%",
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (tmp.length() < MIN_VALID_FONT_BYTES) {
                        throw IOException("下载文件不完整 (${tmp.length()} bytes)")
                    }
                    if (target.exists()) target.delete()
                    if (!tmp.renameTo(target)) {
                        tmp.copyTo(target, overwrite = true)
                        tmp.delete()
                    }
                    return
                } finally {
                    conn.disconnect()
                }
            } catch (t: Throwable) {
                tmp.delete()
                lastError = t
            }
        }
        throw lastError ?: IOException("无法下载字体 ${spec.fileName}")
    }

    fun resolveFontPack(
        context: Context?,
        preset: GsFontPreset,
        baseWeight: Int,
        revision: Int,
    ): GsFontPack {
        val clamped = gsClampFontWeight(baseWeight)
        val cacheKey = "${preset.name}:$clamped:$revision"
        packCache[cacheKey]?.let { return it }

        val wRegular = clamped
        val wMedium = (clamped + 100).coerceAtMost(900)
        val wSemiBold = (clamped + 200).coerceAtMost(900)
        val wBold = (clamped + 300).coerceAtMost(900)

        val pack = if (context != null && preset != GsFontPreset.SystemDefault && isPresetDownloaded(context, preset)) {
            val specs = specsFor(preset)
            val dir = presetDir(context, preset)
            val files = specs.map { File(dir, it.fileName) to it.supportsWghtAxis }
            GsFontPack(
                regular = buildCombinedFontFamily(files, wRegular),
                medium = buildCombinedFontFamily(files, wMedium),
                semiBold = buildCombinedFontFamily(files, wSemiBold),
                bold = buildCombinedFontFamily(files, wBold),
                baseWeight = clamped,
            )
        } else {
            GsFontPack(
                regular = buildSystemWeightedFontFamily(wRegular),
                medium = buildSystemWeightedFontFamily(wMedium),
                semiBold = buildSystemWeightedFontFamily(wSemiBold),
                bold = buildSystemWeightedFontFamily(wBold),
                baseWeight = clamped,
            )
        }
        packCache[cacheKey] = pack
        return pack
    }

    private fun buildSystemWeightedFontFamily(weight: Int): FontFamily = runCatching {
        FontFamily(Typeface.create(Typeface.DEFAULT, weight.coerceIn(100, 900), false))
    }.getOrDefault(FontFamily.Default)

    private fun buildCombinedFontFamily(
        files: List<Pair<File, Boolean>>,
        weight: Int,
    ): FontFamily {
        val targetWeight = weight.coerceIn(100, 900)
        return runCatching {
            val families = files.mapNotNull { (file, supportsWght) ->
                if (!file.isFile) return@mapNotNull null
                val fontBuilder = Font.Builder(file).setWeight(targetWeight)
                if (supportsWght) {
                    fontBuilder.setFontVariationSettings(
                        arrayOf(FontVariationAxis("wght", targetWeight.toFloat())),
                    )
                }
                AndroidFontFamily.Builder(fontBuilder.build()).build()
            }
            if (families.isEmpty()) return FontFamily.Default
            val builder = Typeface.CustomFallbackBuilder(families.first())
            families.drop(1).forEach { fallback ->
                builder.addCustomFallback(fallback)
            }
            builder.setSystemFallback("sans-serif")
            val combined = builder.build()
            val weighted = if (files.any { !it.second }) {
                Typeface.create(combined, targetWeight, false)
            } else {
                combined
            }
            FontFamily(weighted)
        }.getOrElse {
            buildSystemWeightedFontFamily(targetWeight)
        }
    }

    fun shiftedWeight(defaultWeight: FontWeight?, baseWeight: Int): FontWeight {
        val original = defaultWeight?.weight ?: 400
        val delta = gsClampFontWeight(baseWeight) - 400
        return FontWeight((original + delta).coerceIn(100, 900))
    }
}
