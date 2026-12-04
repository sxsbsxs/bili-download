package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliFileNameFormatterTest {
    private fun video(
        title: String = "标题/带非法字符",
        uploader: String = "UP 主",
        bvid: String? = "BV1xx411c7mD",
        aid: Long = 123L,
        cid: Long = 456L,
        page: Int = 2
    ) = BiliVideo(
        bvid = bvid, aid = aid, cid = cid, page = page, title = title,
        uploader = uploader, durationSeconds = 60, coverUrl = null,
        cover = null, qualities = emptyList()
    )

    @Test fun expandsMetadataTokensAndSanitizesPathSeparators() {
        assertEquals(
            "UP 主 - 标题_带非法字符 - BV1xx411c7mD - P02 - 1080P",
            BiliFileNameFormatter.format(
                "{uploader} - {title} - {bvid} - P{page} - {quality}", video(), 80
            )
        )
    }

    @Test fun leavesUnknownTokensVisibleAndFallsBackForBlankTemplate() {
        assertEquals("标题_带非法字符 - {unknown}",
            BiliFileNameFormatter.format("{title} - {unknown}", video(), 80))
        assertEquals("标题_带非法字符",
            BiliFileNameFormatter.format("   ", video(), 80))
    }

    @Test fun missingIdentifiersRenderAsEmptyValues() {
        assertEquals("标题_带非法字符 - ",
            BiliFileNameFormatter.format("{title} - {bvid}", video(bvid = null), 80))
    }
}
