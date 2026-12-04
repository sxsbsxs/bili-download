package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliMutationCookiePolicyTest {
    @Test
    fun missingBuvid3IsDetectedOnAValidLoginCookie() {
        assertTrue(BiliMutationCookiePolicy.needsBuvid3("SESSDATA=session; bili_jct=csrf"))
        assertFalse(BiliMutationCookiePolicy.needsBuvid3(
            "SESSDATA=session; bili_jct=csrf; buvid3=visitor"
        ))
    }

    @Test
    fun visitorBootstrapPreservesSessionAndCsrfAndAddsBothIdentifiers() {
        val merged = BiliMutationCookiePolicy.mergeVisitorCookies(
            "SESSDATA=session; bili_jct=csrf; DedeUserID=123",
            buvid3 = "new-buvid3",
            buvid4 = "new-buvid4"
        )

        assertEquals("session", SecureCookieStore.cookieValue(merged, "SESSDATA"))
        assertEquals("csrf", SecureCookieStore.cookieValue(merged, "bili_jct"))
        assertEquals("123", SecureCookieStore.cookieValue(merged, "DedeUserID"))
        assertEquals("new-buvid3", SecureCookieStore.cookieValue(merged, "buvid3"))
        assertEquals("new-buvid4", SecureCookieStore.cookieValue(merged, "buvid4"))
    }

    @Test
    fun existingVisitorIdentifiersAreNeverReplaced() {
        val merged = BiliMutationCookiePolicy.mergeVisitorCookies(
            "SESSDATA=session; bili_jct=csrf; buvid3=existing3; buvid4=existing4",
            buvid3 = "new3",
            buvid4 = "new4"
        )

        assertEquals("existing3", SecureCookieStore.cookieValue(merged, "buvid3"))
        assertEquals("existing4", SecureCookieStore.cookieValue(merged, "buvid4"))
    }
}
