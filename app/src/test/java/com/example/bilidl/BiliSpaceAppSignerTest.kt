package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliSpaceAppSignerTest {
    @Test
    fun matchesBiliMiaoAndroidHdKnownSignatureVectorAndUrlOrder() {
        val query = BiliSpaceAppSigner.signedQuery(
            listOf(
                "vmid" to "123456",
                "aid" to "",
                "ps" to "20",
                "keyword" to "",
                "order" to "pubdate"
            ),
            timestampSeconds = 1_700_000_000L
        )

        assertTrue(query.startsWith("appkey=dfca71928277209b&platform=android&channel=bili"))
        assertTrue(query.contains("mobi_app=android_hd"))
        assertTrue(query.contains("build=1450000"))
        assertTrue(query.contains("vmid=123456"))
        assertTrue(query.contains("ps=20"))
        assertFalse(query.contains(Regex("""(?:^|&)aid=""")))
        assertFalse(query.contains(Regex("""(?:^|&)keyword=""")))
        assertTrue(query.endsWith("sign=beff56a00cc9eb9a5000dc70d701acbe"))
    }

    @Test
    fun signatureDoesNotDependOnCustomParameterInsertionOrder() {
        val first = BiliSpaceAppSigner.signedQuery(
            listOf("vmid" to "99", "ps" to "20", "order" to "pubdate"),
            timestampSeconds = 1_700_000_000L
        )
        val second = BiliSpaceAppSigner.signedQuery(
            listOf("order" to "pubdate", "ps" to "20", "vmid" to "99"),
            timestampSeconds = 1_700_000_000L
        )

        val firstSign = first.substringAfterLast("sign=")
        val secondSign = second.substringAfterLast("sign=")
        assertEquals(firstSign, secondSign)
        assertFalse(first == second)
    }

    @Test
    fun signsTheSameCommentReadParametersUsedByBiliMiao() {
        val query = BiliSpaceAppSigner.signedQuery(
            listOf(
                "oid" to "123456789",
                "plat" to "2",
                "sort" to "2",
                "pn" to "1",
                "ps" to "20",
                "type" to "1"
            ),
            timestampSeconds = 1_700_000_000L
        )

        assertTrue(query.contains("oid=123456789"))
        assertTrue(query.contains("plat=2"))
        assertTrue(query.contains("sort=2"))
        assertTrue(query.contains("pn=1"))
        assertTrue(query.contains("ps=20"))
        assertTrue(query.contains("type=1"))
        assertTrue(Regex("""(?:^|&)sign=[0-9a-f]{32}$""").containsMatchIn(query))
    }

    @Test
    fun signsCommentInteractionFormFieldsAndPreservesMessageEncoding() {
        val body = BiliSpaceAppSigner.signedQuery(
            listOf(
                "type" to "1",
                "oid" to "123456789",
                "message" to "评论测试",
                "plat" to "2",
                "root" to "98765",
                "parent" to "98766",
                "csrf" to "csrf-value"
            ),
            timestampSeconds = 1_700_000_000L
        )

        assertTrue(body.contains("message=%E8%AF%84%E8%AE%BA%E6%B5%8B%E8%AF%95"))
        assertTrue(body.contains("root=98765"))
        assertTrue(body.contains("parent=98766"))
        assertTrue(body.contains("csrf=csrf-value"))
        assertTrue(Regex("""(?:^|&)sign=[0-9a-f]{32}$""").containsMatchIn(body))
    }

    @Test
    fun customValuesAreUrlEncodedAndSignatureIsLast() {
        val query = BiliSpaceAppSigner.signedQuery(
            listOf("keyword" to "测试 空格"),
            timestampSeconds = 1_700_000_000L
        )

        assertTrue(query.contains("keyword=%E6%B5%8B%E8%AF%95+%E7%A9%BA%E6%A0%BC"))
        assertTrue(Regex("""(?:^|&)sign=[0-9a-f]{32}$""").containsMatchIn(query))
    }
}
