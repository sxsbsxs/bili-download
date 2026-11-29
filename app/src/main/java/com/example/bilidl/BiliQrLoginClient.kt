package com.example.bilidl

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.nio.charset.StandardCharsets
import java.net.URLDecoder
import java.net.URL
import java.net.URLEncoder

internal data class BiliQrSession(
    val url: String,
    val key: String
)

internal data class BiliQrPollResult(
    val state: BiliQrLoginState,
    val sessdata: String? = null,
    val cookieHeader: String? = null
)

internal enum class BiliQrLoginState {
    WAITING,
    SCANNED,
    EXPIRED,
    SUCCESS
}

/** Direct Bilibili web QR-login client. No application backend is involved. */
internal object BiliQrLoginClient {
    private const val BASE = "https://passport.bilibili.com/x/passport-login/web/qrcode"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36"

    fun generate(): BiliQrSession {
        val (root, _) = requestJson("$BASE/generate")
        if (root.optInt("code", -1) != 0) {
            throw IOException("B站二维码申请失败：" + root.optString("message", "未知错误"))
        }
        val data = root.optJSONObject("data") ?: throw IOException("B站未返回二维码")
        val url = data.optString("url")
        val key = data.optString("qrcode_key")
        if (url.isBlank() || key.isBlank()) throw IOException("B站二维码数据不完整")
        return BiliQrSession(url, key)
    }

    fun renderQr(content: String, size: Int = 640): Bitmap {
        val hints = mapOf(EncodeHintType.MARGIN to 1)
        val matrix = try {
            QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
        } catch (error: Exception) {
            throw IOException("二维码生成失败：" + (error.message ?: "无效的二维码内容"))
        }
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                pixels[y * size + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, size, 0, 0, size, size)
        }
    }

    fun poll(session: BiliQrSession): BiliQrPollResult {
        val query = URLEncoder.encode(session.key, "UTF-8")
        val (root, responseCookies) = requestJson("$BASE/poll?qrcode_key=$query")
        if (root.optInt("code", -1) != 0) {
            throw IOException("B站扫码状态请求失败：" + root.optString("message", "未知错误"))
        }
        val data = root.optJSONObject("data") ?: throw IOException("B站未返回扫码状态")
        val code = data.optInt("code", Int.MIN_VALUE)
        return when (BiliQrLoginProtocol.stateFor(code)) {
            BiliQrLoginState.WAITING -> BiliQrPollResult(BiliQrLoginState.WAITING)
            BiliQrLoginState.SCANNED -> BiliQrPollResult(BiliQrLoginState.SCANNED)
            BiliQrLoginState.EXPIRED -> BiliQrPollResult(BiliQrLoginState.EXPIRED)
            BiliQrLoginState.SUCCESS -> {
                val callbackUrl = data.optString("url").trim().takeIf { it.isNotBlank() }
                val crossDomainUrl = callbackUrl?.takeIf(BiliQrLoginProtocol::isAllowedCrossDomainUrl)
                var cookieHeader = BiliQrLoginProtocol.extractCookieHeader(responseCookies, crossDomainUrl)
                if (!BiliQrLoginProtocol.hasInteractiveCredentials(cookieHeader)) {
                    if (callbackUrl != null && crossDomainUrl == null) {
                        throw IOException("B站跨域授权地址不安全，已阻止转发登录 Cookie")
                    }
                    if (crossDomainUrl != null) {
                        val redirectedCookies = fetchCrossDomainCookie(crossDomainUrl)
                        cookieHeader = BiliQrLoginProtocol.mergeCookieHeaders(cookieHeader, redirectedCookies)
                    }
                }
                val sessdata = SecureCookieStore.cookieValue(cookieHeader, "SESSDATA")
                    .takeIf { it.isNotBlank() }
                    ?: throw IOException("B站已确认扫码，但没有返回 SESSDATA；请刷新二维码重试")
                BiliQrPollResult(BiliQrLoginState.SUCCESS, sessdata, cookieHeader)
            }
        }
    }

    private fun fetchCrossDomainCookie(startUrl: String): String {
        var current = URL(startUrl)
        if (!BiliQrLoginProtocol.isAllowedCrossDomainUrl(current.toString())) {
            throw IOException("B站跨域授权地址必须是 HTTPS 的 bilibili.com 地址")
        }
        val collectedCookies = ArrayList<String>()

        // The QR poll can return a one-time ticket and a multi-host redirect chain.
        // Forward only the allow-listed Bilibili cookie names between Bilibili hosts.
        repeat(6) {
            val outboundCookies = BiliQrLoginProtocol.extractCookieHeader(collectedCookies)
            val connection = (current.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Referer", "https://www.bilibili.com/")
                setRequestProperty("Accept", "text/html,application/xhtml+xml,*/*")
                if (outboundCookies.isNotBlank()) setRequestProperty("Cookie", outboundCookies)
            }
            try {
                val status = connection.responseCode
                collectedCookies += setCookieHeaders(connection)
                val cookieHeader = BiliQrLoginProtocol.extractCookieHeader(collectedCookies)
                if (BiliQrLoginProtocol.hasInteractiveCredentials(cookieHeader)) return cookieHeader

                if (status in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("B站跨域授权跳转缺少目标地址")
                    val next = URL(current, location)
                    if (!BiliQrLoginProtocol.isAllowedCrossDomainUrl(next.toString())) {
                        throw IOException("B站跨域授权跳转不安全，已阻止转发登录 Cookie")
                    }
                    current = next
                } else {
                    val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                    stream?.use { it.readBytes() }
                    if (status !in 200..299) {
                        throw IOException("B站跨域授权失败（HTTP $status）")
                    }
                    return BiliQrLoginProtocol.extractCookieHeader(collectedCookies)
                }
            } finally {
                connection.disconnect()
            }
        }
        return BiliQrLoginProtocol.extractCookieHeader(collectedCookies)
    }

    private fun requestJson(url: String): Pair<JSONObject, List<String>> {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Referer", "https://www.bilibili.com/")
            setRequestProperty("Origin", "https://www.bilibili.com")
            setRequestProperty("Accept", "application/json, text/plain, */*")
            setRequestProperty("Accept-Encoding", "identity")
            // A refresh must always obtain a fresh QR session, never a cached
            // generate/poll response from an intermediary.
            setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0")
            setRequestProperty("Pragma", "no-cache")
        }
        try {
            val status = connection.responseCode
            val cookies = setCookieHeaders(connection)
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                ?: throw IOException("B站登录请求失败（HTTP $status）")
            val body = stream.use {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText()
            }
            if (status !in 200..299) throw IOException("B站登录请求失败（HTTP $status）")
            return JSONObject(body) to cookies
        } finally {
            connection.disconnect()
        }
    }

    private fun setCookieHeaders(connection: HttpURLConnection): List<String> {
        return connection.headerFields.entries
            .filter { it.key?.equals("Set-Cookie", ignoreCase = true) == true }
            .flatMap { it.value.orEmpty() }
    }
}

internal object BiliQrLoginProtocol {
    /**
     * The small login link below the QR image must open only the exact
     * first-party QR scan URL returned by Bilibili's QR generate endpoint.
     */
    fun normalizeQrLoginUrl(value: String, expectedKey: String): String? {
        if (expectedKey.isBlank()) return null
        val raw = value.trim()
        val queryStart = raw.indexOf('?')
        if (queryStart <= 0) return null

        val parsed = runCatching { URL(raw.substring(0, queryStart)) }.getOrNull()
            ?: return null
        if (!parsed.protocol.equals("https", ignoreCase = true)) return null
        if (!parsed.host.equals("passport.bilibili.com", ignoreCase = true)) return null
        if (parsed.path != "/h5-app/passport/login/scan") return null
        if (parsed.userInfo != null || (parsed.port != -1 && parsed.port != 443)) return null

        val rawQuery = raw.substring(queryStart + 1).substringBefore('#')
        val parameters = rawQuery.split('&').mapNotNull { parameter ->
            val equals = parameter.indexOf('=')
            if (equals <= 0) return@mapNotNull null
            val name = runCatching {
                URLDecoder.decode(parameter.substring(0, equals).trim(), StandardCharsets.UTF_8).trim()
            }.getOrNull().orEmpty()
            val content = runCatching {
                URLDecoder.decode(parameter.substring(equals + 1).trim(), StandardCharsets.UTF_8).trim()
            }.getOrNull().orEmpty()
            if (name.isBlank()) null else name to content
        }
        val keys = parameters.filter { it.first == "qrcode_key" }
        if (keys.size != 1 || keys.single().second != expectedKey.trim()) return null

        val normalizedQuery = parameters.joinToString("&") { (name, content) ->
            "${URLEncoder.encode(name, StandardCharsets.UTF_8)}=${URLEncoder.encode(content, StandardCharsets.UTF_8)}"
        }
        return "https://passport.bilibili.com/h5-app/passport/login/scan?$normalizedQuery"
    }

    fun stateFor(code: Int): BiliQrLoginState = when (code) {
        0 -> BiliQrLoginState.SUCCESS
        86101 -> BiliQrLoginState.WAITING
        86090 -> BiliQrLoginState.SCANNED
        86038, 86039 -> BiliQrLoginState.EXPIRED
        else -> throw IOException("无法识别 B站扫码状态：$code")
    }

    fun hasInteractiveCredentials(cookieHeader: String): Boolean =
        SecureCookieStore.cookieValue(cookieHeader, "SESSDATA").isNotBlank() &&
            SecureCookieStore.cookieValue(cookieHeader, "bili_jct").isNotBlank()

    fun isAllowedCrossDomainUrl(value: String): Boolean {
        val url = runCatching { URL(value.trim()) }.getOrNull() ?: return false
        return url.protocol.equals("https", ignoreCase = true) &&
            url.userInfo == null &&
            (url.port == -1 || url.port == 443) &&
            isAllowedCrossDomainHost(url.host)
    }

    fun isAllowedCrossDomainHost(host: String): Boolean {
        val normalized = host.trim().lowercase().trimEnd('.')
        return normalized == "bilibili.com" || normalized.endsWith(".bilibili.com")
    }

    fun mergeCookieHeaders(vararg headers: String): String =
        extractCookieHeader(headers.flatMap { header ->
            header.split(';').map(String::trim).filter { it.isNotBlank() }
        })

    /** Extract cookie name/value pairs from Set-Cookie headers without persisting attributes. */
    fun extractCookieHeader(
        setCookieHeaders: Iterable<String>,
        fallbackUrl: String? = null
    ): String {
        val allowed = setOf(
            "SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5",
            "buvid3", "buvid4", "sid", "b_nut", "buvid_fp", "buvid_fp_plain"
        )
        val values = linkedMapOf<String, String>()
        val pairPattern = Regex("""(?i)^([^=;\s]+)=([^;]*)""")
        setCookieHeaders.forEach { header ->
            val match = pairPattern.find(header.trim()) ?: return@forEach
            val name = match.groupValues[1]
            val value = match.groupValues[2].trim()
            if (name in allowed && value.isNotBlank()) values[name] = value
        }
        if (fallbackUrl != null && !values.containsKey("SESSDATA")) {
            Regex("""(?i)[?&#]SESSDATA=([^&#]+)""")
                .find(fallbackUrl)?.groupValues?.getOrNull(1)?.let { values["SESSDATA"] = it }
        }
        return values.entries.joinToString("; ") { it.key + "=" + it.value }
    }

    fun extractSessdata(
        setCookieHeaders: Iterable<String>,
        fallbackUrl: String? = null
    ): String? {
        val header = extractCookieHeader(setCookieHeaders, fallbackUrl)
        return SecureCookieStore.cookieValue(header, "SESSDATA").takeIf { it.isNotBlank() }
    }
}
