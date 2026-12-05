package com.example.bilidl

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okio.Buffer

/**
 * Shared pooled HTTP transport for Bilibili API and metadata requests.
 * Range transfers keep their specialized segmented transport.
 */
internal data class BiliHttpResponse(
    val statusCode: Int,
    val body: ByteArray,
    val contentEncoding: String?
) {
    fun bodyText(): String = String(body, Charsets.UTF_8)
}

internal class BiliHttpTransport(
    private val client: OkHttpClient = createClient()
) {
    fun execute(
        url: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
        maxBytes: Long = DEFAULT_MAX_RESPONSE_BYTES
    ): BiliHttpResponse {
        require(maxBytes > 0L) { "HTTP 响应上限必须大于 0" }
        val request = Request.Builder().url(url).apply {
            headers.forEach { (name, value) -> header(name, value) }
            when (method.uppercase()) {
                "GET" -> get()
                "POST" -> post(
                    (body ?: ByteArray(0)).toRequestBody(
                        headers.entries.firstOrNull { it.key.equals("Content-Type", true) }
                            ?.value
                            ?.toMediaTypeOrNull()
                    )
                )
                else -> throw IllegalArgumentException("不支持的 HTTP 方法：$method")
            }
        }.build()

        // A mutation POST must not be transparently replayed after an ambiguous
        // connection failure; the server may already have applied the action.
        val callClient = if (method.equals("POST", ignoreCase = true)) {
            client.newBuilder().retryOnConnectionFailure(false).build()
        } else {
            client
        }
        callClient.newCall(request).execute().use { response ->
            val responseBody = response.body
            val bytes = if (responseBody == null) {
                ByteArray(0)
            } else {
                responseBody.readBounded(maxBytes)
            }
            return BiliHttpResponse(
                statusCode = response.code,
                body = bytes,
                contentEncoding = response.header("Content-Encoding")
            )
        }
    }

    private fun ResponseBody.readBounded(maxBytes: Long): ByteArray {
        val source = source()
        val sink = Buffer()
        var total = 0L
        while (true) {
            val remainingWithSentinel = maxBytes - total + 1L
            if (remainingWithSentinel <= 0L) {
                throw IOException("HTTP 响应超过 " + maxBytes + " 字节安全上限")
            }
            val read = source.read(sink, minOf(64L * 1024L, remainingWithSentinel))
            if (read < 0L) break
            total += read
            if (total > maxBytes) {
                throw IOException("HTTP 响应超过 " + maxBytes + " 字节安全上限")
            }
        }
        return sink.readByteArray()
    }

    companion object {
        const val DEFAULT_MAX_RESPONSE_BYTES = 16L * 1024L * 1024L
        const val DANMAKU_MAX_RESPONSE_BYTES = 12L * 1024L * 1024L

        val shared: BiliHttpTransport by lazy { BiliHttpTransport() }

        private fun createClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}
