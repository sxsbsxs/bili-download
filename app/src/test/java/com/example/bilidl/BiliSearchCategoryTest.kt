package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliSearchCategoryTest {
    @Test
    fun mapsAllBvdSearchCategoriesToOfficialApiTypes() {
        assertEquals("all", BiliSearchCategory.ALL.apiType)
        assertEquals("video", BiliSearchCategory.VIDEO.apiType)
        assertEquals("media_bangumi", BiliSearchCategory.ANIME.apiType)
        assertEquals("bili_user", BiliSearchCategory.USER.apiType)
        assertEquals("media_ft", BiliSearchCategory.FILM_TV.apiType)
    }

    @Test
    fun exposesConciseChineseLabels() {
        assertEquals(
            listOf("综合", "视频", "番剧", "UP主", "影视"),
            BiliSearchCategory.values().map { it.displayName }
        )
    }
    @Test
    fun acceptsAllDocumentedVideoSortOrders() {
        assertEquals("totalrank", BiliSearchOrderPolicy.normalize("totalrank"))
        assertEquals("click", BiliSearchOrderPolicy.normalize("click"))
        assertEquals("pubdate", BiliSearchOrderPolicy.normalize("pubdate"))
        assertEquals("dm", BiliSearchOrderPolicy.normalize("dm"))
        assertEquals("stow", BiliSearchOrderPolicy.normalize("stow"))
        assertEquals("scores", BiliSearchOrderPolicy.normalize("scores"))
    }

    @Test
    fun fallsBackToComprehensiveRankingForUnknownSortKeys() {
        assertEquals("totalrank", BiliSearchOrderPolicy.normalize("unexpected"))
        assertEquals("totalrank", BiliSearchOrderPolicy.normalize(" "))
    }

    @Test
    fun recognizesBareAvAndBvIdentifiersWithoutTreatingUrlsAsSearchIds() {
        assertEquals(true, BiliSearchOrderPolicy.isBareVideoIdentifier("BV1xx411c7mD"))
        assertEquals(true, BiliSearchOrderPolicy.isBareVideoIdentifier("av170001"))
        assertEquals(false, BiliSearchOrderPolicy.isBareVideoIdentifier("https://www.bilibili.com/video/BV1xx411c7mD"))
        assertEquals(false, BiliSearchOrderPolicy.isBareVideoIdentifier("火影忍者"))
    }

}
