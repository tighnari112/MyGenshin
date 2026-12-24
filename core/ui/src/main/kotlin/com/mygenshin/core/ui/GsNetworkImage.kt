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

@Composable
fun GsNetworkImage(
    icon: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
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
        contentScale = contentScale,
        onError = { failed = true },
    )
}
