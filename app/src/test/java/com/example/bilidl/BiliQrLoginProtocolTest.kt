package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class BiliQrLoginProtocolTest {
    @Test
    fun normalizesBilibiliQrUrlWithWhitespaceAroundQueryParameters() {
        val raw = "https://passport.bilibili.com/h5-app/passport/login/scan?navhide=1& qrcode_key=abc123& from="
        assertEquals(
            "https://passport.bilibili.com/h5-app/passport/login/scan?navhide=1&qrcode_key=abc123&from=",
            BiliQrLoginProtocol.normalizeQrLoginUrl(raw, "abc123")
        )
    }

    @Test
    fun onlyAllowsTheTrustedScanUrlForTheDisplayedQrSession() {
        assertNull(
            BiliQrLoginProtocol.normalizeQrLoginUrl(
                "http://passport.bilibili.com/h5-app/passport/login/scan?qrcode_key=abc123",
                "abc123"
            )
        )
        assertNull(
            BiliQrLoginProtocol.normalizeQrLoginUrl(
                "https://passport.bilibili.com.evil.example/h5-app/passport/login/scan?qrcode_key=abc123",
                "abc123"
            )
        )
        assertNull(
            BiliQrLoginProtocol.normalizeQrLoginUrl(
                "https://www.bilibili.com/video/BV1xx411c7mD?qrcode_key=abc123",
                "abc123"
            )
        )
        assertNull(
            BiliQrLoginProtocol.normalizeQrLoginUrl(
                "https://passport.bilibili.com/h5-app/passport/login/scan?qrcode_key=other",
                "abc123"
            )
        )
        assertNull(
            BiliQrLoginProtocol.normalizeQrLoginUrl(
                "https://passport.bilibili.com/h5-app/passport/login/scan",
                "abc123"
            )
        )
    }

    @Test
    fun rejectsDuplicateAndMismatchedQrKeys() {
        assertNull(
            BiliQrLoginProtocol.normalizeQrLoginUrl(
                "https://passport.bilibili.com/h5-app/passport/login/scan?qrcode_key=abc123&qrcode_key=abc123",
                "abc123"
            )
        )
        assertNull(
            BiliQrLoginProtocol.normalizeQrLoginUrl(
                "https://passport.bilibili.com/h5-app/passport/login/scan?qrcode_key=abc123",
                "other-session"
            )
        )
    }

    @Test
    fun decodesEncodedQrKeyAndRequiresExactFirstPartyHost() {
        assertEquals(
            "https://passport.bilibili.com/h5-app/passport/login/scan?qrcode_key=abc123",
            BiliQrLoginProtocol.normalizeQrLoginUrl(
                "https://passport.bilibili.com/h5-app/passport/login/scan?%71rcode_key=abc%31%32%33",
                "abc123"
            )
        )
        assertNull(
            BiliQrLoginProtocol.normalizeQrLoginUrl(
                "https://passport.bilibili.com.evil.example/h5-app/passport/login/scan?qrcode_key=abc123",
                "abc123"
            )
        )
    }

    @Test
    fun mapsBilibiliQrStates() {
        assertEquals(BiliQrLoginState.WAITING, BiliQrLoginProtocol.stateFor(86101))
        assertEquals(BiliQrLoginState.SCANNED, BiliQrLoginProtocol.stateFor(86090))
        assertEquals(BiliQrLoginState.EXPIRED, BiliQrLoginProtocol.stateFor(86038))
        assertEquals(BiliQrLoginState.SUCCESS, BiliQrLoginProtocol.stateFor(0))
    }

    @Test
    fun extractsSessdataFromSetCookieWithoutDecoding() {
        val value = BiliQrLoginProtocol.extractSessdata(
            listOf("DedeUserID=123; Path=/", "SESSDATA=abc%2Cdef%2Aghi; Path=/; Secure")
        )
        assertEquals("abc%2Cdef%2Aghi", value)
    }

    @Test
    fun extractsLegacySessdataFromCallbackUrl() {
        assertEquals(
            "abc%2Cdef",
            BiliQrLoginProtocol.extractSessdata(emptyList(), "https://passport.example/login?SESSDATA=abc%2Cdef")
        )
        assertNull(BiliQrLoginProtocol.extractSessdata(emptyList()))
    }
}
