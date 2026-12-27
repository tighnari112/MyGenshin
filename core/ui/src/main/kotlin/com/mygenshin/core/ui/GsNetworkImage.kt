package com.mygenshin.core.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

const val GS_ICON_CDN_BASE = "https://gi.yatta.moe/assets/UI/"

fun gsIconUrl(icon: String): String {
    if (icon.isBlank()) return ""
    if (icon.startsWith("http://") || icon.startsWith("https://")) return icon
    val clean = icon.removeSuffix(".png")
    if (clean.startsWith("UI_RelicIcon_")) {
        return "${GS_ICON_CDN_BASE}reliquary/$clean.png"
    }
    return "$GS_ICON_CDN_BASE$clean.png"
}

/**
 * Tier-1 immediate warm preload into both RAM and Disk cache for immediately visible high-frequency icons.
 */
fun gsPreloadIcons(context: Context, icons: Collection<String>) {
    val imageLoader = SingletonImageLoader.get(context)
    icons.asSequence()
        .map { gsIconUrl(it) }
        .filter { it.isNotBlank() }
        .distinct()
        .forEach { url ->
            val request = ImageRequest.Builder(context)
                .data(url)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .build()
            imageLoader.enqueue(request)
        }
}

/**
 * Tier-2 full-catalog persistent disk preload.
 * Skips any URL already present in Coil's disk cache with zero network traffic, and fetches
 * uncached URLs with bounded concurrency directly to disk without thrashing the RAM cache.
 */
suspend fun gsPreloadAllIconsToDisk(
    context: Context,
    icons: Collection<String>,
    concurrency: Int = 8,
) = withContext(Dispatchers.IO) {
    val imageLoader = SingletonImageLoader.get(context)
    val diskCache = imageLoader.diskCache
    val urls = icons.asSequence()
        .map { gsIconUrl(it) }
        .filter { it.isNotBlank() }
        .distinct()
        .toList()
    if (urls.isEmpty()) return@withContext

    val semaphore = Semaphore(concurrency.coerceIn(1, 12))
    coroutineScope {
        for (url in urls) {
            val alreadyCached = runCatching {
                diskCache?.openSnapshot(url)?.use { true } ?: false
            }.getOrDefault(false)
            if (alreadyCached) continue

            launch {
                semaphore.withPermit {
                    try {
                        val request = ImageRequest.Builder(context)
                            .data(url)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .memoryCachePolicy(CachePolicy.DISABLED)
                            .build()
                        imageLoader.execute(request)
                    } catch (_: Throwable) {
                        // Best-effort prefetch
                    }
                }
            }
        }
    }
}

@Composable
fun GsNetworkImage(
    icon: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    fallback: (@Composable () -> Unit)? = null,
) {
    val url = remember(icon) { gsIconUrl(icon) }
    val isPreview = LocalInspectionMode.current
    var failed by remember(url) { mutableStateOf(false) }

    if (isPreview || url.isBlank() || failed) {
        if (fallback != null) {
            Box(modifier = modifier, contentAlignment = Alignment.Center) {
                fallback()
            }
        }
        return
    }

    val context = LocalContext.current
    val request = remember(url, context) {
        ImageRequest.Builder(context)
            .data(url)
            .diskCachePolicy(CachePolicy.ENABLED)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .crossfade(160)
            .build()
    }

    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        modifier = modifier.fillMaxSize(),
        alignment = alignment,
        contentScale = contentScale,
        onError = { failed = true },
    )
}
