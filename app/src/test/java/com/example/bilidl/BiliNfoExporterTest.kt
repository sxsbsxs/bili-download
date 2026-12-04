package com.example.bilidl

import org.junit.Assert.assertTrue
import org.junit.Test

class BiliNfoExporterTest {
    @Test fun exportsKodiMetadataAndEscapesXml() {
        val xml = BiliNfoExporter.toXml(
            BiliVideo(
                bvid = "BV1xx411c7mD", aid = 123L, cid = 456L, page = 1,
                title = "A & B <测试>", uploader = "UP 主", durationSeconds = 125,
                coverUrl = "https://i.example/cover.jpg", cover = null,
                qualities = emptyList(), description = "说明 <内容>", viewCount = 99,
                tags = listOf("测试")
            )
        )
        assertTrue(xml.contains("<uniqueid type=\"bilibili\" default=\"true\">BV1xx411c7mD</uniqueid>"))
        assertTrue(xml.contains("A &amp; B &lt;测试&gt;"))
        assertTrue(xml.contains("说明 &lt;内容&gt;"))
        assertTrue(xml.contains("<thumb>https://i.example/cover.jpg</thumb>"))
    }
}
