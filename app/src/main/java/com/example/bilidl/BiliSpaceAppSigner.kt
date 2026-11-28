package com.example.bilidl

import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale

/**
 * BiliMiao-compatible Android HD app query signing for the public space APIs.
 *
 * These client parameters/signing scheme are embedded in BiliMiao's open source
 * ApiHelper. This does not grant account privileges; normal cookie/permission
 * checks and server-side risk control still apply.
 */
internal object BiliSpaceAppSigner {
    private const val APP_KEY_HD = "dfca71928277209b"
    private const val APP_SECRET_HD = "b5475a8825547a4fc26c7d518eaaa02e"
    private const val BUILD_VERSION = "1450000"
    private const val STATISTICS =
        """{"appId":5,"platform":3,"version":"1.45.0","abtest":""}"""

    fun signedQuery(
        parameters: Map<String, String>,
        timestampSeconds: Long
    ): String {
        val all = linkedMapOf(
            "appkey" to APP_KEY_HD,
            "platform" to "android",
            "channel" to "bili",
            "mobi_app" to "android_hd",
            "statistics" to STATISTICS,
            "build" to BUILD_VERSION,
            "c_locale" to "zh_CN",
            "s_locale" to "zh_CN",
            "ts" to timestampSeconds.toString()
        )
        all.putAll(parameters)

        val canonical = all.entries
            .filter { (_, value) -> value.isNotBlank() }
            .map { (key, value) ->
                "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
            }
            .sorted()
            .joinToString("&")

        val digest = MessageDigest.getInstance("MD5")
            .digest((canonical + APP_SECRET_HD).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xff) }

        return "$canonical&sign=$digest"
    }
}
