package com.example.bilidl

import java.net.URI

/**
 * Narrow policy for handing credentials from Bilibili's official WebView login
 * back to the app. Only first-party HTTPS completion navigations are eligible.
 */
internal object BiliWebLoginPolicy {
    const val LOGIN_URL = "https://passport.bilibili.com/h5-app/passport/login"

    private val completionHosts = setOf(
        "bilibili.com",
        "www.bilibili.com",
        "m.bilibili.com"
    )
    private val acceptedCookieNames = setOf(
        "SESSDATA",
        "bili_jct",
        "DedeUserID",
        "DedeUserID__ckMd5",
        "buvid3",
        "buvid4",
        "sid",
        "b_nut",
        "buvid_fp",
        "buvid_fp_plain"
    )

    fun isTrustedCompletionUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host?.lowercase() in completionHosts
    }

    fun mergeCookieHeaders(headers: List<String?>): String {
        val cookies = linkedMapOf<String, String>()
        headers.filterNotNull().forEach { header ->
            header.replace('\r', ';').replace('\n', ';')
                .split(';')
                .map(String::trim)
                .filter { it.isNotBlank() && it.contains('=') }
                .forEach { token ->
                    val name = token.substringBefore('=').trim()
                    val value = token.substringAfter('=', "").trim()
                    if (name in acceptedCookieNames && value.isNotBlank()) {
                        cookies[name] = value
                    }
                }
        }
        return cookies.entries.joinToString("; ") { (name, value) -> "$name=$value" }
    }

    fun hasRequiredLoginCookies(cookieHeader: String): Boolean {
        val values = cookieHeader.split(';').mapNotNull { token ->
            val trimmed = token.trim()
            val separator = trimmed.indexOf('=')
            if (separator <= 0) null
            else trimmed.substring(0, separator).trim() to trimmed.substring(separator + 1).trim()
        }.toMap()
        return !values["SESSDATA"].isNullOrBlank() && !values["bili_jct"].isNullOrBlank()
    }
}
