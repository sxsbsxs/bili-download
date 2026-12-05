package com.example.bilidl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

class BiliDownloadRetryPolicyTest {
    @Test
    fun fallsBackToSequentialWhenCdnRejectsRangeRequests() {
        assertTrue(BiliDownloadRetryPolicy.shouldFallbackToSequential(200))
        assertTrue(BiliDownloadRetryPolicy.shouldFallbackToSequential(400))
        assertTrue(BiliDownloadRetryPolicy.shouldFallbackToSequential(403))
        assertTrue(BiliDownloadRetryPolicy.shouldFallbackToSequential(405))
        assertTrue(BiliDownloadRetryPolicy.shouldFallbackToSequential(416))
        assertTrue(BiliDownloadRetryPolicy.shouldFallbackToSequential(501))
        assertFalse(BiliDownloadRetryPolicy.shouldFallbackToSequential(404))
        assertFalse(BiliDownloadRetryPolicy.shouldFallbackToSequential(429))
    }

    @Test
    fun retriesTransientHttpResponses() {
        assertTrue(BiliDownloadRetryPolicy.isRetryable(BiliHttpException(429, "CDN")))
        assertTrue(BiliDownloadRetryPolicy.isRetryable(BiliHttpException(503, "CDN")))
        assertFalse(BiliDownloadRetryPolicy.isRetryable(BiliHttpException(403, "CDN")))
        assertFalse(BiliDownloadRetryPolicy.isRetryable(BiliHttpException(404, "CDN")))
    }

    @Test
    fun explainsAuthenticationAndRateLimitFailures() {
        assertTrue(BiliHttpException(403, "CDN").message.orEmpty().contains("重新获取地址并重试"))
        assertTrue(BiliHttpException(429, "CDN").message.orEmpty().contains("限流"))
        assertTrue(BiliHttpException(503, "CDN").message.orEmpty().contains("稍后重试"))
    }

    @Test
    fun refreshesExpiredCdnPlaybackAddressesOnly() {
        assertTrue(
            BiliDownloadRetryPolicy.shouldRefreshPlaybackAddress(
                BiliHttpException(401, "CDN 分段请求")
            )
        )
        assertTrue(
            BiliDownloadRetryPolicy.shouldRefreshPlaybackAddress(
                java.io.IOException("wrapped", BiliHttpException(403, "完整文件下载请求"))
            )
        )
        assertFalse(
            BiliDownloadRetryPolicy.shouldRefreshPlaybackAddress(
                BiliHttpException(404, "CDN 分段请求")
            )
        )
        assertFalse(
            BiliDownloadRetryPolicy.shouldRefreshPlaybackAddress(
                BiliHttpException(429, "CDN 分段请求")
            )
        )
    }

    @Test
    fun retriesNetworkInterruptions() {
        assertTrue(BiliDownloadRetryPolicy.isRetryable(SocketTimeoutException("read timed out")))
        assertTrue(BiliDownloadRetryPolicy.isRetryable(RetryableDownloadException("partial response")))
    }

    @Test
    fun extractsHttpStatusFromWrappedFailuresWithoutRetryingPermanentErrors() {
        val wrapped = java.io.IOException(
            "worker failed",
            java.io.IOException("request failed", BiliHttpException(503, "CDN"))
        )
        assertEquals(503, BiliDownloadRetryPolicy.httpStatus(wrapped))
        assertTrue(BiliDownloadRetryPolicy.isRetryable(wrapped))
        assertFalse(BiliDownloadRetryPolicy.isRetryable(BiliHttpException(401, "CDN")))
        assertFalse(BiliDownloadRetryPolicy.isRetryable(BiliHttpException(403, "CDN")))
    }

    @Test
    fun retryCountIsBounded() {
        val timeout = SocketTimeoutException("read timed out")
        assertTrue(BiliDownloadRetryPolicy.shouldRetry(timeout, 0, 3))
        assertTrue(BiliDownloadRetryPolicy.shouldRetry(timeout, 2, 3))
        assertFalse(BiliDownloadRetryPolicy.shouldRetry(timeout, 3, 3))
        assertFalse(BiliDownloadRetryPolicy.shouldRetry(IllegalArgumentException("bad input"), 0, 3))
    }
}
