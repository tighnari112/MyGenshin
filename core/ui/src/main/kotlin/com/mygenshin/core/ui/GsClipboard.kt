package com.mygenshin.core.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Copies plain text to the Android system clipboard without relying on Compose's
 * deprecated `LocalClipboardManager`.
 */
fun gsCopyPlainText(context: Context, text: String, label: String = "MyGenshin") {
    val manager = context.getSystemService(ClipboardManager::class.java) ?: return
    manager.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
fun rememberGsCopyText(label: String = "MyGenshin"): (String) -> Unit {
    val context = LocalContext.current.applicationContext
    return remember(context, label) {
        { text: String -> gsCopyPlainText(context, text, label) }
    }
}
