package com.example.bilidl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliUploaderApiPolicyTest {
    @Test
    fun fallsBackForKnownWbiAntiRiskResponses() {
        assertTrue(BiliUploaderApiPolicy.shouldFallbackFromWbi("B站接口错误 -352：请求被风控"))
        assertTrue(BiliUploaderApiPolicy.shouldFallbackFromWbi("B站接口请求 HTTP 412"))
        assertTrue(BiliUploaderApiPolicy.shouldFallbackFromWbi("HTTP 429 Too Many Requests"))
        assertTrue(BiliUploaderApiPolicy.shouldFallbackFromWbi("voucher validation failed"))
    }

    @Test
    fun doesNotHideLoginOrPermissionErrorsBehindPublicFallback() {
        assertFalse(BiliUploaderApiPolicy.shouldFallbackFromWbi("B站要求账号登录（-101）"))
        assertFalse(BiliUploaderApiPolicy.shouldFallbackFromWbi("账号权限不足（-111）"))
        assertFalse(BiliUploaderApiPolicy.shouldFallbackFromWbi("视频不存在"))
    }
}
