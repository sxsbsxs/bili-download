package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliPlayUrlParametersTest {
    @Test
    fun anonymousRequestsAskForPreviewQualityBeforeWbiSigning() {
        val parameters = BiliPlayUrlParameters.build(
            bvid = "BV1xx411c7mD",
            aid = 123L,
            cid = 456L,
            quality = 80,
            hasCookie = false
        )

        assertEquals("1", parameters["try_look"])
        assertEquals("BV1xx411c7mD", parameters["bvid"])
        assertEquals("456", parameters["cid"])
        assertEquals("80", parameters["qn"])
        assertEquals("4048", parameters["fnval"])
        assertEquals("1", parameters["fourk"])
    }

    @Test
    fun authenticatedRequestsDoNotAddAnonymousPreviewFlag() {
        val parameters = BiliPlayUrlParameters.build(
            bvid = null,
            aid = 123L,
            cid = 456L,
            quality = 64,
            hasCookie = true
        )

        assertFalse(parameters.containsKey("try_look"))
        assertEquals("123", parameters["avid"])
        assertEquals("456", parameters["cid"])
    }
}
