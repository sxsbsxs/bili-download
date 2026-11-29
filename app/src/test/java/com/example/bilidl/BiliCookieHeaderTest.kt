package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BiliCookieHeaderTest {
    @Test
    fun blankCookiesStayAbsent() {
        assertNull(normalizeBiliCookieHeader(null))
        assertNull(normalizeBiliCookieHeader(""))
        assertNull(normalizeBiliCookieHeader("   "))
    }

    @Test
    fun bareSessdataTokenGetsTheCookieName() {
        assertEquals("SESSDATA=token-value", normalizeBiliCookieHeader("token-value"))
    }

    @Test
    fun completeLoginCookieHeaderIsPreserved() {
        val cookie = "SESSDATA=secret; DedeUserID=123; buvid3=visitor"
        assertEquals(cookie, normalizeBiliCookieHeader(cookie))
    }

    @Test
    fun anonymousVisitorCookieIsNotMislabelledAsSessdata() {
        assertEquals("buvid3=visitor", normalizeBiliCookieHeader("buvid3=visitor"))
    }

    @Test
    fun unrelatedCompleteCookiePairsRemainComplete() {
        assertEquals(
            "DedeUserID=123; buvid3=visitor",
            normalizeBiliCookieHeader("DedeUserID=123; buvid3=visitor")
        )
    }
}
