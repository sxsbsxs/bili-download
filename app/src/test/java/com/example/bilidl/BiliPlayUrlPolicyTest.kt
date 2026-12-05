package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BiliPlayUrlPolicyTest {
    @Test
    fun publicPlayUrlMatchesBvdBvidDashContract() {
        val params = BiliPlayUrlPolicy.publicPlayUrlParameters(
            aid = 123456L,
            cid = 654321L,
            quality = 64,
            bvid = "BV1xx411c7mD",
            hasSessionCookie = false
        )

        assertEquals("BV1xx411c7mD", params["bvid"])
        assertFalse(params.containsKey("avid"))
        assertEquals("654321", params["cid"])
        assertEquals("64", params["qn"])
        assertEquals("4048", params["fnval"])
        assertEquals("0", params["fnver"])
        assertEquals("1", params["fourk"])
        assertEquals("1", params["try_look"])
        assertFalse(params.containsKey("force_host"))
        assertFalse(params.containsKey("type"))
        assertFalse(params.containsKey("otype"))
        assertFalse(params.containsKey("platform"))
    }

    @Test
    fun bvdStyleDASHEnumerationOmitsQnAndUsesBvid() {
        val params = BiliPlayUrlPolicy.publicPlayUrlParameters(
            aid = 123456L,
            cid = 654321L,
            quality = null,
            bvid = "BV1xx411c7mD",
            hasSessionCookie = false
        )

        assertEquals("BV1xx411c7mD", params["bvid"])
        assertFalse(params.containsKey("qn"))
        assertEquals("4048", params["fnval"])
        assertEquals("1", params["try_look"])
    }

    @Test
    fun legacyAvidAddressingAndAnonymousQualityCapRemainSupported() {
        val params = BiliPlayUrlPolicy.publicPlayUrlParameters(
            aid = 123456L,
            cid = 654321L,
            quality = 120,
            hasSessionCookie = false
        )
        assertEquals("123456", params["avid"])
        assertFalse(params.containsKey("bvid"))
        assertEquals("80", params["qn"])
    }

    @Test
    fun authenticatedPublicPlayUrlDoesNotIncludeTryLook() {
        val params = BiliPlayUrlPolicy.publicPlayUrlParameters(
            aid = 123456L,
            cid = 654321L,
            quality = 80,
            hasSessionCookie = true
        )
        assertFalse(params.containsKey("try_look"))
    }

    @Test
    fun playbackHeadersMatchBvdBrowserProfile() {
        assertEquals(
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36 Edg/124.0.0.0",
            BiliPlayUrlPolicy.PLAYER_USER_AGENT
        )
        assertEquals("https://m.bilibili.com", BiliPlayUrlPolicy.PLAYBACK_ORIGIN)
        assertEquals("https://m.bilibili.com", BiliPlayUrlPolicy.PLAYBACK_REFERER)
    }

    @Test
    fun playerHeadersUseTheVideoSpecificRefererForMedia() {
        assertEquals("https://www.bilibili.com/av123456", BiliPlayUrlPolicy.videoReferer(123456L))
    }

    @Test
    fun mediaCdnHeadersNeverContainAccountCredentials() {
        val headers = BiliPlayUrlPolicy.mediaRequestHeaders(123456L)
        assertEquals("https://www.bilibili.com/av123456", headers["Referer"])
        assertEquals(BiliPlayUrlPolicy.PLAYER_USER_AGENT, headers["User-Agent"])
        assertFalse(headers.containsKey("Cookie"))
        assertFalse(headers.containsKey("Origin"))
        assertFalse(headers.keys.any { it.equals("Authorization", ignoreCase = true) })
    }

    @Test
    fun dashVideoDoesNotRequireSeparateAudioToBeAccepted() {
        assertEquals(true, BiliPlayUrlPolicy.hasPlayableStream(1, 0))
    }

    @Test
    fun progressiveResponseIsPlayable() {
        assertEquals(true, BiliPlayUrlPolicy.hasPlayableStream(0, 1))
    }

    @Test
    fun emptyResponseIsNotPlayable() {
        assertEquals(false, BiliPlayUrlPolicy.hasPlayableStream(0, 0))
    }

    @Test
    fun anonymousWbiPlaybackRequestsIncludeTryLook() {
        val params = mutableMapOf("bvid" to "BV1xx", "qn" to "80")
        BiliPlayUrlPolicy.applyTryLook(params, hasSessionCookie = false)
        assertEquals("1", params["try_look"])
        assertEquals("80", params["qn"])
    }

    @Test
    fun authenticatedWbiPlaybackDoesNotIncludeTryLook() {
        val params = mutableMapOf(
            "bvid" to "BV1xx",
            "qn" to "80",
            "try_look" to "1"
        )
        BiliPlayUrlPolicy.applyTryLook(params, hasSessionCookie = true)
        assertFalse(params.containsKey("try_look"))
    }

    @Test
    fun guestSetCookieHeadersBecomeAValidCookieHeader() {
        assertEquals(
            "buvid3=visitor-3; buvid4=visitor-4",
            BiliGuestCookiePolicy.fromSetCookieHeaders(
                listOf(
                    "buvid3=visitor-3; Path=/; HttpOnly",
                    "buvid4=visitor-4; Path=/"
                )
            )
        )
    }

    @Test
    fun currentCookieValuesOverrideGuestDuplicatesAndKeepOtherGuestCookies() {
        assertEquals(
            "buvid3=guest-3; buvid4=account-4; SESSDATA=session",
            BiliGuestCookiePolicy.merge(
                guestCookie = "buvid3=guest-3; buvid4=guest-4",
                currentCookie = "buvid4=account-4; SESSDATA=session"
            )
        )
    }

    @Test
    fun emptyGuestCookieResponseDoesNotInventAVisitorCookie() {
        assertNull(BiliGuestCookiePolicy.fromSetCookieHeaders(emptyList()))
        assertNull(BiliGuestCookiePolicy.merge(null, null))
    }
}
