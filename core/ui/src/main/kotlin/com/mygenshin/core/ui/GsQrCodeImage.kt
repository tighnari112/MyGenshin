package com.mygenshin.core.ui

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.mygenshin.core.designsystem.theme.GsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.squircle.squircleClip

@Composable
fun GsQrCodeImage(
    content: String,
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
) {
    val bitmap: ImageBitmap? by produceState<ImageBitmap?>(initialValue = null, key1 = content) {
        value = if (content.isBlank()) {
            null
        } else {
            withContext(Dispatchers.Default) {
                encodeQrBitmap(content, 512)
            }
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .squircleClip(GsTheme.shapes.cardInner)
            .background(Color.White)
            .padding(GsTheme.spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        val qrBitmap = bitmap
        if (qrBitmap != null) {
            Image(
                bitmap = qrBitmap,
                contentDescription = "米游社登录二维码",
                modifier = Modifier.size(size - GsTheme.spacing.sm * 2),
                contentScale = ContentScale.Fit,
            )
        }
    }
}

private fun encodeQrBitmap(text: String, pixelSize: Int): ImageBitmap? = runCatching {
    val hints = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.MARGIN to 1,
    )
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, pixelSize, pixelSize, hints)
    val pixels = IntArray(pixelSize * pixelSize)
    for (y in 0 until pixelSize) {
        val offset = y * pixelSize
        for (x in 0 until pixelSize) {
            pixels[offset + x] = if (matrix[x, y]) AndroidColor.BLACK else AndroidColor.WHITE
        }
    }
    Bitmap.createBitmap(pixelSize, pixelSize, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, pixelSize, 0, 0, pixelSize, pixelSize)
    }.asImageBitmap()
}.getOrNull()
