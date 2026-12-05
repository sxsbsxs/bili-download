package com.example.bilidl

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliNfoExporterTest {
    @Test
    fun exportsKodiMetadataAndEscapesXmlText() {
        val video = BiliVideo(
            bvid = "BV1xx411c7mD",
            aid = 123L,
            cid = 456L,
            page = 1,
            title = "A&B <Test>",
            uploader = "UP & Creator",
            durationSeconds = 125,
            coverUrl = null,
            cover = null,
            qualities = emptyList(),
            description = "Description <unsafe> & details",
            categoryName = "科技",
            tags = listOf("tag&one", "tag<two>")
        )

        val nfo = BiliNfoExporter.toKodiMovie(video)

        assertTrue(nfo.contains("<title>A&amp;B &lt;Test&gt;</title>"))
        assertTrue(nfo.contains("<plot>Description &lt;unsafe&gt; &amp; details</plot>"))
        assertTrue(nfo.contains("<uniqueid type=\"bvid\" default=\"true\">BV1xx411c7mD</uniqueid>"))
        assertTrue(nfo.contains("<uniqueid type=\"aid\">123</uniqueid>"))
        assertTrue(nfo.contains("<genre>科技</genre>"))
        assertTrue(nfo.contains("<tag>tag&amp;one</tag>"))
        assertFalse(nfo.contains("A&B <Test>"))
    }
}
