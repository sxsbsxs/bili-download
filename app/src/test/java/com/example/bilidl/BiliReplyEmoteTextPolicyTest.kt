package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliReplyEmoteTextPolicyTest {
    @Test
    fun insertsEmoteAtCursorWithoutDroppingFollowingText() {
        val result = BiliReplyEmoteTextPolicy.insert("你好世界", 2, 2, "[微笑]")
        assertEquals("你好[微笑]世界", result.text)
        assertEquals(6, result.cursor)
    }

    @Test
    fun replacesSelectedTextAndMovesCursorAfterEmote() {
        val result = BiliReplyEmoteTextPolicy.insert("你好世界", 1, 3, "[大笑]")
        assertEquals("你[大笑]界", result.text)
        assertEquals(5, result.cursor)
    }

    @Test
    fun clampsSelectionAndHandlesEmptyToken() {
        val inserted = BiliReplyEmoteTextPolicy.insert("abc", -5, 20, "[哈]")
        assertEquals("[哈]", inserted.text)
        val unchanged = BiliReplyEmoteTextPolicy.insert("abc", 99, 99, "")
        assertEquals("abc", unchanged.text)
        assertEquals(3, unchanged.cursor)
    }
}
