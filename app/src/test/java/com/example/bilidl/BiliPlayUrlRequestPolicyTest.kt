package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliPlayUrlRequestPolicyTest {
    @Test
    fun anonymousPlayurlRequestsIncludeTryLookAndRequest1080pBeforeWbiSigning() {
        val parameters = BiliPlayUrlRequestPolicy.createParameters(
            bvid = "BV1xx411c7mD",
            aid = 1L,
            cid = 100L,
            quality = 80,
            hasSessionCookie = false
        )

        assertEquals("1", parameters["try_look"])
        assertEquals("80", parameters["qn"])
        assertEquals("4048", parameters["fnval"])
        assertEquals("0", parameters["fnver"])
        assertEquals("pc", parameters["platform"])
        assertEquals("BV1xx411c7mD", parameters["bvid"])
        assertFalse(parameters.containsKey("aid"))
    }

    @Test
    fun anonymousQualityDiscoveryOmitsQnAndRequestsPreviewStreams() {
        val parameters = BiliPlayUrlRequestPolicy.createParameters(
            bvid = "BV1xx411c7mD",
            aid = 1L,
            cid = 100L,
            quality = 0,
            hasSessionCookie = false
        )

        assertFalse(parameters.containsKey("qn"))
        assertEquals("1", parameters["try_look"])
        assertEquals("4048", parameters["fnval"])
    }

    @Test
    fun anonymousRequestedQualityIsClampedAt1080p() {
        val parameters = BiliPlayUrlRequestPolicy.createParameters(
            bvid = "BV1xx411c7mD",
            aid = 1L,
            cid = 100L,
            quality = 120,
            hasSessionCookie = false
        )

        assertEquals("80", parameters["qn"])
    }

    @Test
    fun authenticatedPlayurlRequestsDoNotUseAnonymousPreviewFlag() {
        val parameters = BiliPlayUrlRequestPolicy.createParameters(
            bvid = null,
            aid = 123L,
            cid = 456L,
            quality = 80,
            hasSessionCookie = true
        )

        assertFalse(parameters.containsKey("try_look"))
        assertEquals("123", parameters["avid"])
        assertEquals("80", parameters["qn"])
    }

    @Test
    fun legacyFallbackCanRequestDirectFlvWithoutLosingAnonymousPreviewFlag() {
        val parameters = BiliPlayUrlRequestPolicy.createParameters(
            bvid = "BV1xx411c7mD",
            aid = 1L,
            cid = 100L,
            quality = 80,
            hasSessionCookie = false,
            fnval = "0"
        )

        assertEquals("0", parameters["fnval"])
        assertEquals("pc", parameters["platform"])
        assertEquals("80", parameters["qn"])
        assertEquals("1", parameters["try_look"])
    }

    @Test
    fun expiredSessionCanRetryPlayurlWithoutCookie() {
        assertTrue(BiliPlayUrlRequestPolicy.shouldRetryWithoutSession(-101, true))
        assertFalse(BiliPlayUrlRequestPolicy.shouldRetryWithoutSession(-101, false))
        assertFalse(BiliPlayUrlRequestPolicy.shouldRetryWithoutSession(0, true))
        assertFalse(BiliPlayUrlRequestPolicy.shouldRetryWithoutSession(-352, true))
    }

    @Test
    fun loginGatedQualityFallsBackThroughLowerSupportedTiers() {
        assertEquals(listOf(80, 74, 64, 32, 16, 6), BiliPlayUrlRequestPolicy.qualityFallbacks(80))
        assertEquals(listOf(32, 16, 6), BiliPlayUrlRequestPolicy.qualityFallbacks(32))
        assertEquals(listOf(80, 74, 64, 32, 16, 6), BiliPlayUrlRequestPolicy.qualityFallbacks(0))
    }

    @Test
    fun anonymousAndAuthenticatedRequestsKeepSameDashNegotiation() {
        val anonymous = BiliPlayUrlRequestPolicy.createParameters(
            "BV1xx411c7mD", 1L, 100L, 64, false
        )
        val authenticated = BiliPlayUrlRequestPolicy.createParameters(
            "BV1xx411c7mD", 1L, 100L, 64, true
        )

        assertEquals("4048", anonymous["fnval"])
        assertEquals("4048", authenticated["fnval"])
        assertEquals("1", anonymous["fourk"])
        assertEquals("1", authenticated["fourk"])
        assertTrue(anonymous.containsKey("try_look"))
    }

    @Test
    fun authenticatedDiscoveryDoesNotSendAZeroQualityParameter() {
        val parameters = BiliPlayUrlRequestPolicy.createParameters(
            "BV1xx411c7mD", 1L, 100L, 0, true
        )

        assertFalse(parameters.containsKey("qn"))
        assertFalse(parameters.containsKey("try_look"))
    }
}
