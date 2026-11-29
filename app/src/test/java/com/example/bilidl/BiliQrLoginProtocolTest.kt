package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class BiliQrLoginProtocolTest {
    @Test
    fun onlyCurrentFirstPartyQrScanLinksAreAllowedToOpen() {
        val valid = "https://passport.bilibili.com/h5-app/passport/login/scan?navhide=1&qrcode_key=abc123&from="
        assertTrue(BiliQrLoginProtocol.isTrustedQrLoginUrl(valid))
        assertTrue(BiliQrLoginProtocol.isTrustedQrLoginUrl(valid, "abc123"))
        assertFalse(BiliQrLoginProtocol.isTrustedQrLoginUrl(valid, "another-session"))

        val encodedKey = "https://passport.bilibili.com/h5-app/passport/login/scan?%71rcode_key=abc%31%32%33"
        assertTrue(BiliQrLoginProtocol.isTrustedQrLoginUrl(encodedKey, "abc123"))

        assertFalse(BiliQrLoginProtocol.isTrustedQrLoginUrl("http://passport.bilibili.com/h5-app/passport/login/scan?qrcode_key=abc123"))
        assertFalse(BiliQrLoginProtocol.isTrustedQrLoginUrl("https://passport.bilibili.com.evil.example/h5-app/passport/login/scan?qrcode_key=abc123"))
        assertFalse(BiliQrLoginProtocol.isTrustedQrLoginUrl("https://www.bilibili.com/video/BV1xx411c7mD?qrcode_key=abc123"))
        assertFalse(BiliQrLoginProtocol.isTrustedQrLoginUrl("https://user@passport.bilibili.com/h5-app/passport/login/scan?qrcode_key=abc123"))
        assertFalse(BiliQrLoginProtocol.isTrustedQrLoginUrl("https://passport.bilibili.com:444/h5-app/passport/login/scan?qrcode_key=abc123"))
        assertFalse(BiliQrLoginProtocol.isTrustedQrLoginUrl("https://passport.bilibili.com/h5-app/passport/login/scan"))
        assertFalse(BiliQrLoginProtocol.isTrustedQrLoginUrl("https:/h5-app/passport/login/scan?qrcode_key=abc123"))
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
