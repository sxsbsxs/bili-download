package com.example.bilidl

import java.net.URI

/**
 * Mirrors BVD's endpoint-specific UA rule:
 * - view/archive metadata endpoints use okhttp/4.12.0;
 * - player/playurl and other browser-facing endpoints use the desktop browser UA.
 */
internal object BiliApiRequestPolicy {
    const val OKHTTP_USER_AGENT = "okhttp/4.12.0"

    private const val API_HOST = "api.bilibili.com"
    private val okhttpUserAgentPaths = setOf(
        "/x/web-interface/view",
        "/x/web-interface/archive",
        "/x/v2/view"
    )

    fun userAgent(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull()
        val isTrustedApiUrl = uri != null &&
            uri.isAbsolute &&
            uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals(API_HOST, ignoreCase = true) &&
            uri.userInfo == null

        val path = if (isTrustedApiUrl) uri?.path.orEmpty() else ""
        return if (path in okhttpUserAgentPaths) {
            OKHTTP_USER_AGENT
        } else {
            BiliCdnRequestPolicy.USER_AGENT
        }
    }
}
