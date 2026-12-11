package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BiliLinkParserTest {
    @Test
    fun extractsBvidFromShareText() {
        assertEquals(
            "https://www.bilibili.com/video/BV1xx411c7mD",
            BiliLinkParser.normalize("复制打开 https://www.bilibili.com/video/BV1xx411c7mD 看看")
        )
    }

    @Test
    fun convertsAvid() {
        assertEquals(
            "https://www.bilibili.com/video/av170001",
            BiliLinkParser.normalize("av170001")
        )
    }

    @Test
    fun keepsShortLinkForRedirectResolution() {
        assertEquals(
            "https://b23.tv/AbCd12",
            BiliLinkParser.normalize("分享链接：https://b23.tv/AbCd12。")
        )
    }

    @Test
    fun acceptsBili2233ShortLinkForRedirectResolution() {
        assertEquals(
            "https://bili2233.cn/8zrZ2sV",
            BiliLinkParser.normalize("复制打开 https://bili2233.cn/8zrZ2sV")
        )
    }

    @Test
    fun convertsBangumiEpisode() {
        assertEquals(
            "https://www.bilibili.com/bangumi/play/ep12345",
            BiliLinkParser.normalize("ep12345")
        )
    }

    @Test
    fun parsesUploaderSpaceLinks() {
        assertEquals(
            BiliLinkTarget.Uploader(123456L),
            BiliLinkParser.parseTarget("https://space.bilibili.com/123456")
        )
        assertEquals(
            BiliLinkTarget.Uploader(123456L),
            BiliLinkParser.parseTarget("复制打开 https://space.bilibili.com/123456/upload/video")
        )
    }

    @Test
    fun parsesSeasonAndSeriesCollectionLinks() {
        assertEquals(
            BiliLinkTarget.Collection(123456L, 7890L, false),
            BiliLinkParser.parseTarget(
                "https://space.bilibili.com/123456/channel/collectiondetail?sid=7890"
            )
        )
        assertEquals(
            BiliLinkTarget.Collection(123456L, 7891L, true),
            BiliLinkParser.parseTarget(
                "https://space.bilibili.com/123456/lists/7891?type=series"
            )
        )
    }

    @Test
    fun rejectsForeignHost() {
        assertNull(BiliLinkParser.normalize("https://example.com/video/BV1xx411c7mD"))
    }
}
