package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliCommentEndpointsTest {
    @Test
    fun mainSortMapsTimeAndHotToCurrentWbiModes() {
        assertEquals(2, BiliCommentEndpoints.modeForSort(0))
        assertEquals(3, BiliCommentEndpoints.modeForSort(2))
    }

    @Test
    fun mainCommentsUsePageNumberEndpoint() {
        assertEquals(
            "https://api.bilibili.com/x/v2/reply?type=1&oid=123456&pn=2&ps=20&sort=2",
            BiliCommentEndpoints.main(
                aid = 123456L,
                page = 2,
                pageSize = 20,
                sort = 2
            )
        )
    }

    @Test
    fun mainCommentsClampPageAndPageSize() {
        assertEquals(
            "https://api.bilibili.com/x/v2/reply?type=1&oid=123456&pn=1&ps=20&sort=0",
            BiliCommentEndpoints.main(
                aid = 123456L,
                page = 0,
                pageSize = 50,
                sort = -1
            )
        )
    }

    @Test
    fun nestedRepliesUseDedicatedEndpoint() {
        assertEquals(
            "https://api.bilibili.com/x/v2/reply/reply?type=1&oid=123456&root=987654&pn=3&ps=20",
            BiliCommentEndpoints.replies(
                aid = 123456L,
                rootId = 987654L,
                page = 3,
                pageSize = 20
            )
        )
    }

    @Test
    fun nestedRepliesClampPageSizeToActualResponseLimit() {
        assertEquals(
            "https://api.bilibili.com/x/v2/reply/reply?type=1&oid=123456&root=987654&pn=1&ps=20",
            BiliCommentEndpoints.replies(
                aid = 123456L,
                rootId = 987654L,
                page = 1,
                pageSize = 49
            )
        )
    }
}
