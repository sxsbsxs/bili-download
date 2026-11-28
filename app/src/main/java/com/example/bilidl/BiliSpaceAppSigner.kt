package com.example.bilidl

import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

/**
 * Reproduces Bilimiao ApiHelper.createParams() for Android HD app APIs.
 *
 * The signature canonicalizes sorted, URL-encoded key/value pairs. The outgoing
 * query keeps the original insertion order and appends the MD5 signature last,
 * matching BiliMiao's createUrl()/urlencode() implementation.
 */
internal object BiliSpaceAppSigner {
    private const val APP_KEY_HD = "dfca71928277209b"
    private const val APP_SECRET_HD = "b5475a8825547a4fc26c7d518eaaa02e"
    private const val BUILD_VERSION = "1450000"
    private const val STATISTICS_HD =
        """{"appId":5,"platform":3,"version":"1.45.0","abtest":""}"""

    fun signedQuery(
        parameters: List<Pair<String, String>>,
        timestampSeconds: Long
    ): String {
        val values = linkedMapOf(
            "appkey" to APP_KEY_HD,
            "platform" to "android",
            "channel" to "bili",
            "mobi_app" to "android_hd",
            "statistics" to STATISTICS_HD,
            "build" to BUILD_VERSION,
            "c_locale" to "zh_CN",
            "s_locale" to "zh_CN",
            "ts" to timestampSeconds.toString()
        )
        parameters.forEach { (key, value) -> values[key] = value }

        val canonical = encodePairs(values, sort = true)
        val signature = MessageDigest.getInstance("MD5")
            .digest((canonical + APP_SECRET_HD).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xff) }

        values["sign"] = signature
        return encodePairs(values, sort = false)
    }

    private fun encodePairs(values: Map<String, String>, sort: Boolean): String {
        val encoded = values.entries
            .filter { (key, value) -> key.isNotBlank() && value.isNotBlank() }
            .map { (key, value) ->
                "$key=${URLEncoder.encode(value, "UTF-8")}"
            }
        return (if (sort) encoded.sorted() else encoded).joinToString("&")
    }
}
