package com.example.bilidl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliUserSpaceCursorPolicyTest {
    @Test
    fun advancesWhenServerHasMoreAndReturnsVideosWithANewCursor() {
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
            BiliUserSpaceCursorPolicy.canContinue(
                hasNext = false,
                returnedVideoCount = 20,
                currentCursor = "123",
                nextCursor = "124"
            )
        )
    }

    @Test
    fun stopsForEmptyOrRepeatedCursorPages() {
        assertFalse(BiliUserSpaceCursorPolicy.canContinue(true, 0, "", "123"))
        assertFalse(BiliUserSpaceCursorPolicy.canContinue(true, 20, "123", "123"))
        assertFalse(BiliUserSpaceCursorPolicy.canContinue(true, 20, "123", ""))
    }
}
