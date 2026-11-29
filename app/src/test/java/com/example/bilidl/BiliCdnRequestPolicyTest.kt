package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class BiliCdnRequestPolicyTest {
    @Test
    fun requestProfileMatchesBvdBrowserDownloadHeaders() {
        assertEquals("https://m.bilibili.com", BiliCdnRequestPolicy.MOBILE_ORIGIN)
        assertEquals("https://m.bilibili.com/", BiliCdnRequestPolicy.MOBILE_REFERER)
        assertTrue(BiliCdnRequestPolicy.USER_AGENT.contains("Edg/124.0.0.0"))
    }

    @Test
    fun appliesTheSameCookieAndBrowserProfileToMediaTransfers() {
        val connection = RecordingHttpConnection()
        val sessionCookie = "SESSDATA=session-value; bili_jct=csrf-value; buvid3=visitor-value"

        BiliCdnRequestPolicy.configure(connection, sessionCookie)

        assertEquals(BiliCdnRequestPolicy.USER_AGENT, connection.getRequestProperty("User-Agent"))
        assertEquals(BiliCdnRequestPolicy.MOBILE_REFERER, connection.getRequestProperty("Referer"))
        assertEquals(BiliCdnRequestPolicy.MOBILE_ORIGIN, connection.getRequestProperty("Origin"))
        assertEquals(
            SecureCookieStore.normalizeCookieHeader(sessionCookie),
            connection.getRequestProperty("Cookie")
        )
        assertEquals("identity", connection.getRequestProperty("Accept-Encoding"))
    }

    private class RecordingHttpConnection : HttpURLConnection(URL("https://cdn.example.test/video")) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy(): Boolean = false
    }
}
