package com.example.bilidl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class BiliWebLoginPolicyTest {
    @Test
    fun onlyFirstPartyHttpsNavigationCanCompleteWebLogin() {
        assertTrue(BiliWebLoginPolicy.isTrustedCompletionUrl("https://m.bilibili.com/"))
        assertTrue(BiliWebLoginPolicy.isTrustedCompletionUrl("https://www.bilibili.com/video/BV1xx411c7mD"))
        assertFalse(BiliWebLoginPolicy.isTrustedCompletionUrl("http://m.bilibili.com/"))
        assertFalse(BiliWebLoginPolicy.isTrustedCompletionUrl("https://example.com/"))
        assertFalse(BiliWebLoginPolicy.isTrustedCompletionUrl("https://bilibili.com.example.net/"))
    }

    @Test
    fun mergesOnlyKnownCookieFieldsFromBilibiliHosts() {
        val merged = BiliWebLoginPolicy.mergeCookieHeaders(
            listOf(
                "SESSDATA=session-value; bili_jct=csrf-value; unknown=discard",
                "DedeUserID=12345; buvid3=device-value"
            )
        )

        assertTrue(merged.contains("SESSDATA=session-value"))
        assertTrue(merged.contains("bili_jct=csrf-value"))
        assertTrue(merged.contains("DedeUserID=12345"))
        assertFalse(merged.contains("unknown="))
    }

    @Test
    fun loginIsNotCompleteWithSessdataAlone() {
        assertFalse(BiliWebLoginPolicy.hasRequiredLoginCookies("SESSDATA=session-value"))
        assertTrue(
            BiliWebLoginPolicy.hasRequiredLoginCookies(
                "SESSDATA=session-value; bili_jct=csrf-value"
            )
        )
        assertFalse(BiliWebLoginPolicy.hasRequiredLoginCookies(""))
    }

    @Test
    fun laterCookieValueReplacesDuplicateName() {
        assertEquals(
            "SESSDATA=new-session; bili_jct=csrf-value",
            BiliWebLoginPolicy.mergeCookieHeaders(
                listOf("SESSDATA=old-session", "SESSDATA=new-session; bili_jct=csrf-value")
            )
        )
    }
}
