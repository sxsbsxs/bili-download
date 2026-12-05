package com.sxsbsxs.bilivdl.ui

import android.content.Context
import coil.request.ImageRequest
internal fun biliImageRequest(context: Context, rawUrl: String?): ImageRequest? {
    val source = rawUrl?.trim().orEmpty()
    if (source.isBlank()) return null
    val secureUrl = when {
        source.startsWith("//") -> "https:$source"
        source.startsWith("http://", ignoreCase = true) -> "https://" + source.substringAfter("://")
        source.startsWith("https://", ignoreCase = true) -> source
        else -> return null
    }
    return ImageRequest.Builder(context)
        .data(secureUrl)
        .setHeader("Referer", "https://www.bilibili.com/")
        .setHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
        .crossfade(true)
        .build()
}
