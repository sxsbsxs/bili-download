package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliMiaoAppQueryTest {
    @Test
    fun omitsEmptyArchiveCursorAndKeywordParameters() {
        assertEquals(
            "vmid=123456&ps=20&order=pubdate",
            BiliMiaoAppQuery.encode(
                listOf(
                    "vmid" to "123456",
                    "aid" to "",
                    "ps" to "20",
                    "keyword" to "",
                    "order" to "pubdate"
                )
            )
        )
    }

    @Test
    fun preservesParameterInsertionOrderLikeBiliApiService() {
        assertEquals(
            "vmid=42&ps=10&order=click",
            BiliMiaoAppQuery.encode(
                listOf("vmid" to "42", "ps" to "10", "order" to "click")
            )
        )
    }

    @Test
    fun urlEncodesKeysAndValues() {
        assertEquals(
            "keyword=%E6%B5%8B%E8%AF%95+%E7%A9%BA%E6%A0%BC",
            BiliMiaoAppQuery.encode(listOf("keyword" to "测试 空格"))
        )
    }
}
