package com.sxsbsxs.bilivdl.ui

import android.content.Context
import coil.request.ImageRequest
import okhttp3.Headers

internal fun biliImageRequest(context: Context, rawUrl: String?): ImageRequest? {
    val source = rawUrl?.trim().orEmpty()
    if (source.isBlank()) return null
    val secureUrl = when {
        source.startsWith("//") -> "https:$source"
        source.startsWith("http://", ignoreCase = true) -> "https://" + source.substringAfter("://")
        source.startsWith("https://", ignoreCase = true) -> source
        else -> return null
    }
    val headers = Headers.Builder()
        .add("Referer", "https://www.bilibili.com/")
        .add("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
        .build()
    return ImageRequest.Builder(context)
        .data(secureUrl)
        .headers(headers)
        .crossfade(true)
        .build()
}
