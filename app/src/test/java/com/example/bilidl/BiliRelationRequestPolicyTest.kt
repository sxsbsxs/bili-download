package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliRelationRequestPolicyTest {
    @Test
    fun followAndUnfollowUseBilibiliRelationActionCodes() {
        assertEquals(
            listOf("fid" to "12345", "act" to "1", "csrf" to "csrf-value", "csrf_token" to "csrf-value"),
            BiliRelationRequestPolicy.modifyParameters(12345L, true, "csrf-value")
        )
        assertEquals("2", BiliRelationRequestPolicy.modifyParameters(12345L, false, "csrf-value")[1].second)
    }

    @Test
    fun deleteCommentCarriesVideoCommentIdentityAndCsrf() {
        assertEquals(
            listOf("type" to "1", "oid" to "9876", "rpid" to "54321", "csrf" to "csrf-value", "csrf_token" to "csrf-value"),
            BiliRelationRequestPolicy.deleteCommentParameters(9876L, 54321L, "csrf-value")
        )
    }
}
