package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliCommentReplyMessagePolicyTest {
    @Test
    fun rootLevelReplyDoesNotAddAnUnnecessaryMention() {
        assertEquals(
            "这条视频讲得很清楚",
            BiliCommentReplyMessagePolicy.compose(" 这条视频讲得很清楚 ", 100L, 100L, "作者")
        )
    }

    @Test
    fun nestedReplyMentionsTheTargetUserLikeBiliMiao() {
        assertEquals(
            "回复 @小明 :同意你的看法",
            BiliCommentReplyMessagePolicy.compose("同意你的看法", 100L, 200L, "小明")
        )
    }

    @Test
    fun invalidIdentityDoesNotCreateMalformedMention() {
        assertEquals("你好", BiliCommentReplyMessagePolicy.compose("你好", 0L, 2L, "用户"))
        assertEquals("你好", BiliCommentReplyMessagePolicy.compose("你好", 1L, 0L, "用户"))
    }
}
