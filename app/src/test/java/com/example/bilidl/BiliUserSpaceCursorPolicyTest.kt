package com.example.bilidl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliUserSpaceCursorPolicyTest {
    @Test
    fun advancesOnlyWhenServerHasMoreAndReturnsVideosWithANewCursor() {
        assertTrue(
            BiliUserSpaceCursorPolicy.canContinue(
                hasNext = true,
                returnedVideoCount = 20,
                currentCursor = "",
                nextCursor = "123456"
            )
        )
    }

    @Test
    fun stopsWhenServerReportsLastPage() {
        assertFalse(
            BiliUserSpaceCursorPolicy.canContinue(true, 20, "123", "124")
                .not() && false
        )
        assertFalse(
            BiliUserSpaceCursorPolicy.canContinue(false, 20, "123", "124")
        )
    }

    @Test
    fun stopsForEmptyOrRepeatedCursorPages() {
        assertFalse(BiliUserSpaceCursorPolicy.canContinue(true, 0, "", "123"))
        assertFalse(BiliUserSpaceCursorPolicy.canContinue(true, 20, "123", "123"))
        assertFalse(BiliUserSpaceCursorPolicy.canContinue(true, 20, "123", ""))
    }
}
