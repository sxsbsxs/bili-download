package com.example.bilidl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliApiErrorsTest {
    @Test
    fun explainsBilibiliLoginCodeWithoutBlockingAnonymousBrowsing() {
        val message = BiliApiErrors.messageFor(-101, "账号未登录")
        assertTrue(message.contains("-101"))
        assertTrue(message.contains("普通公开视频仍可免登录浏览"))
        assertTrue(BiliApiErrors.requiresLogin(message))
    }

    @Test
    fun cdnForbiddenIsNotMistakenForExpiredAccountLogin() {
        assertFalse(BiliApiErrors.requiresLogin("下载失败（HTTP 403）：CDN 拒绝了本次请求"))
    }

    @Test
    fun identifiesLegacyLoginErrors() {
        assertTrue(BiliApiErrors.requiresLogin("接口返回：账号未登录"))
    }

    @Test
    fun csrfFailureIsNotReportedAsMissingAccountPermission() {
        val message = BiliApiErrors.messageFor(-111, "csrf 校验失败")
        assertTrue(message.contains("CSRF"))
        assertFalse(BiliApiErrors.requiresLogin(message))
    }

    @Test
    fun riskControlIsKeptSeparateFromAuthenticationFailure() {
        val message = BiliApiErrors.messageFor(-352, "风控校验失败")
        assertTrue(message.contains("风控"))
        assertFalse(BiliApiErrors.requiresLogin(message))
    }

    @Test
    fun forbiddenAndRateLimitedResponsesHaveActionableMessages() {
        assertTrue(BiliApiErrors.messageFor(-403, "forbidden").contains("权限"))
        assertTrue(BiliApiErrors.messageFor(-509, "too many requests").contains("过于频繁"))
    }
}
