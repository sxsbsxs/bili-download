package com.sxsbsxs.bilivdl.ui

import android.content.Context
import coil.request.ImageRequest
import okhttp3.Headers

/** 头像 CDN 的缩放参数：列表里只有十几 dp，没必要拉原图。 */
private const val BILI_AVATAR_RESIZE = "@96w_96h_1c.webp"

private val biliAvatarHosts = setOf("i0.hdslb.com", "i1.hdslb.com", "i2.hdslb.com")

/**
 * UP 主头像 URL 规范化：补上 https，并给 B 站头像 CDN 追加缩放参数。
 * 返回 null 表示这条数据根本没有头像，调用方应退化成文字头像，而不是留一个空白圆。
 */
internal fun normalizeBiliAvatarUrl(rawUrl: String?, resize: String? = BILI_AVATAR_RESIZE): String? {
    val source = rawUrl?.trim().orEmpty()
    if (source.isBlank()) return null
    val secureUrl = when {
        source.startsWith("//") -> "https:$source"
        source.startsWith("http://", ignoreCase = true) -> "https://" + source.substringAfter("://")
        source.startsWith("https://", ignoreCase = true) -> source
        else -> return null
    }
    // 接口有时已经带了 @ 缩放参数，重复拼会让 CDN 直接 404。
    if (secureUrl.contains('@')) return secureUrl
    if (resize.isNullOrBlank()) return secureUrl
    val host = secureUrl.substringAfter("://", "")
        .substringBefore('/')
        .substringBefore(':')
        .lowercase()
    return if (host in biliAvatarHosts) secureUrl + resize else secureUrl
}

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
