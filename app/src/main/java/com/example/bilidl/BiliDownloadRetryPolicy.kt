package com.example.bilidl

import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** HTTP failures retain their status so authentication/permission errors are not retried. */
internal class BiliHttpException(
    val statusCode: Int,
    operation: String,
    detail: String = ""
) : IOException(messageFor(statusCode, operation, detail)) {
    val isTransient: Boolean
        get() = statusCode == 408 ||
            statusCode == 425 ||
            statusCode == 429 ||
            statusCode in 500..599

    companion object {
        private fun messageFor(statusCode: Int, operation: String, detail: String): String {
            val hint = when (statusCode) {
                401, 403 -> "播放地址可能已过期或 CDN 拒绝请求。点击“重新获取地址并重试”会重新向 B 站请求播放地址；仍失败时再检查账号权限或登录状态"
                404 -> "资源不存在或已失效，请重新解析视频"
                408 -> "服务器响应超时，请检查网络后重试"
                425, 429 -> "请求过于频繁，已触发服务器限流，请稍后重试"
                in 500..599 -> "CDN 服务暂时异常，可以稍后重试"
                else -> "请检查网络连接和视频访问权限"
            }
            return operation + "失败（HTTP " + statusCode + "）：" + hint +
                if (detail.isBlank()) "" else "；服务器信息：" + detail.take(160)
        }
    }
}

/** A response ended before the requested bytes arrived and can be safely restarted. */
internal class RetryableDownloadException(
    message: String,
    cause: Throwable? = null
) : IOException(message, cause)

internal object BiliDownloadRetryPolicy {
    const val PREF_AUTO_REFRESH_EXPIRED_URLS = "auto_refresh_expired_urls"
    const val PREF_RETRY_COUNT = "download_retry_count"

    private val rangeUnsupportedStatusCodes = setOf(200, 400, 403, 405, 416, 501)

    /** A CDN may accept a tiny range probe but reject the real chunk requests. */
    fun shouldFallbackToSequential(statusCode: Int): Boolean =
        statusCode in rangeUnsupportedStatusCodes

    /** Returns the first HTTP status found while walking a wrapped exception chain. */
    fun httpStatus(error: Throwable): Int? {
        val visited = HashSet<Throwable>()
        var current: Throwable? = error
        while (current != null && visited.add(current)) {
            if (current is BiliHttpException) return current.statusCode
            current = current.cause
        }
        return null
    }

    /**
     * CDN 401/403 means the signed media address may no longer be accepted.
     * The worker can safely retry after the engine obtains a fresh play URL.
     */
    fun shouldRefreshPlaybackAddress(error: Throwable): Boolean =
        httpStatus(error) == 401 || httpStatus(error) == 403

    fun isRetryable(error: Throwable): Boolean {
        val visited = HashSet<Throwable>()
        var current: Throwable? = error
        while (current != null && visited.add(current)) {
            when (current) {
                is BiliHttpException -> if (current.isTransient) return true
                is RetryableDownloadException,
                is SocketTimeoutException,
                is ConnectException,
                is UnknownHostException,
                is SocketException,
                is EOFException -> return true
            }
            current = current.cause
        }
        return false
    }

    fun shouldRetry(error: Throwable, attemptCount: Int, maxRetries: Int): Boolean =
        attemptCount < maxRetries && isRetryable(error)
}
