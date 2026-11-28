package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliSpaceAppSignerTest {
    @Test
    fun includesBiliMiaoAndroidHdDefaultsAndCustomParameters() {
        val query = BiliSpaceAppSigner.signedQuery(
            mapOf(
                "vmid" to "123456",
                "aid" to "",
                "ps" to "20",
                "keyword" to "",
                "order" to "pubdate"
            ),
            timestampSeconds = 1_700_000_000L
        )

        assertTrue(query.contains("appkey=dfca71928277209b"))
        assertTrue(query.contains("mobi_app=android_hd"))
        assertTrue(query.contains("build=1450000"))
        assertTrue(query.contains("vmid=123456"))
        assertFalse(query.contains(Regex("""(?:^|&)aid=""")))
        assertFalse(query.contains(Regex("""(?:^|&)keyword=""")))
        assertTrue(query.contains("ts=1700000000"))
        assertTrue(query.endsWith("sign=beff56a00cc9eb9a5000dc70d701acbe"))
        assertTrue(Regex("""(?:^|&)sign=[0-9a-f]{32}$""").containsMatchIn(query))
    }

    @Test
    fun signatureIsStableForSameTimestampAndParametersRegardlessOfInsertionOrder() {
        val first = BiliSpaceAppSigner.signedQuery(
            linkedMapOf("vmid" to "99", "ps" to "20", "order" to "pubdate"),
            timestampSeconds = 1_700_000_000L
        )
        val second = BiliSpaceAppSigner.signedQuery(
            linkedMapOf("order" to "pubdate", "ps" to "20", "vmid" to "99"),
            timestampSeconds = 1_700_000_000L
        )

        assertEquals(first, second)
    }

    @Test
    fun customParametersAreUrlEncodedBeforeSigning() {
        val query = BiliSpaceAppSigner.signedQuery(
            mapOf("keyword" to "测试 空格"),
            timestampSeconds = 1_700_000_000L
        )

        assertTrue(query.contains("keyword=%E6%B5%8B%E8%AF%95+%E7%A9%BA%E6%A0%BC"))
        assertTrue(Regex("""(?:^|&)sign=[0-9a-f]{32}$""").containsMatchIn(query))
    }
}
