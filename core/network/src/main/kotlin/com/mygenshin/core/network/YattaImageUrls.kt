package com.mygenshin.core.network

object YattaImageUrls {
    private const val UI_BASE = "https://gi.yatta.moe/assets/UI/"

    fun iconUrl(icon: String): String {
        if (icon.isBlank()) return ""
        val clean = icon.removeSuffix(".png")
        return "$UI_BASE$clean.png"
    }
}
