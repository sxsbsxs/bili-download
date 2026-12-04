package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliDanmakuRequestPolicyTest {
    @Test
    fun csrfAndWebLocationBelongToTheWbiUrlQuery() {
        val parameters = BiliDanmakuRequestPolicy.urlParameters("csrf-token")

        assertEquals("csrf-token", parameters["csrf"])
        assertEquals("1315873", parameters["web_location"])
        assertFalse(parameters.containsKey("rnd"))
        assertTrue(parameters.keys.containsAll(listOf("csrf", "web_location")))
    }

    @Test
    fun danmakuBodyContainsOnlyTheDocumentedPostFields() {
        val form = BiliDanmakuRequestPolicy.formParameters(
            aid = 123L,
            cid = 456L,
            message = "hello",
            progressMs = 7_500L,
            color = 0xFFFFFF,
            fontSize = 25,
            mode = 1,
            rnd = "1234567890123456"
        )

        assertEquals(
            listOf("type", "oid", "aid", "msg", "progress", "color", "fontsize", "pool", "mode", "rnd"),
            form.keys.toList()
        )
        assertEquals("0", form["pool"])
        assertEquals("7500", form["progress"])
        assertEquals("1234567890123456", form["rnd"])
        assertFalse(form.containsKey("csrf"))
        assertFalse(form.containsKey("csrf_token"))
    }

    @Test
    fun postFieldsClampProgressAndFontSize() {
        val form = BiliDanmakuRequestPolicy.formParameters(
            aid = 1L,
            cid = 2L,
            message = "test",
            progressMs = -20L,
            color = 0xFFFFFF,
            fontSize = 99,
            mode = 5,
            rnd = "0000000000000001"
        )

        assertEquals("0", form["progress"])
        assertEquals("36", form["fontsize"])
        assertEquals("5", form["mode"])
    }
}
