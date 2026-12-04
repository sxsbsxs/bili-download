package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliAvailableQualityPolicyTest {
    @Test
    fun highestPlayableQualityUsesOnlyActualPlayableRepresentations() {
        assertEquals(
            32,
            BiliAvailableQualityPolicy.highestPlayableQuality(
                dashQualityIds = listOf(32, 16, 32),
                directQualityId = 80
            )
        )
        assertEquals(
            80,
            BiliAvailableQualityPolicy.highestPlayableQuality(
                dashQualityIds = emptyList(),
                directQualityId = 80
            )
        )
        assertEquals(
            null,
            BiliAvailableQualityPolicy.highestPlayableQuality(
                dashQualityIds = emptyList(),
                directQualityId = null
            )
        )
    }

    @Test
    fun onlyDashRenditionsAreShownEvenWhenAcceptQualityAdvertisesMore() {
        val actual = BiliAvailableQualityPolicy.fromPlayableStreams(
            dashQualityIds = listOf(32, 16, 32),
            directQualityId = null,
            labels = mapOf(80 to "1080P", 64 to "720P", 32 to "480P", 16 to "360P")
        )

        assertEquals(listOf(BiliQuality(32, "480P"), BiliQuality(16, "360P")), actual)
    }

    @Test
    fun directDownloadShowsOnlyTheSingleReturnedQuality() {
        val actual = BiliAvailableQualityPolicy.fromPlayableStreams(
            dashQualityIds = emptyList(),
            directQualityId = 32,
            labels = mapOf(64 to "720P", 32 to "480P", 16 to "360P")
        )

        assertEquals(listOf(BiliQuality(32, "480P")), actual)
    }

    @Test
    fun anonymousQualityMenuAllows1080pButFiltersHigherRenditions() {
        val actual = BiliAvailableQualityPolicy.fromPlayableStreams(
            dashQualityIds = listOf(120, 116, 112, 80, 74, 64, 32, 16),
            directQualityId = null,
            labels = mapOf(
                120 to "4K",
                116 to "1080P 60帧",
                112 to "1080P+",
                80 to "1080P",
                74 to "720P 60帧",
                64 to "720P",
                32 to "480P",
                16 to "360P"
            ),
            maxQualityId = BiliAvailableQualityPolicy.maxQualityId(hasSessionCookie = false)
        )

        assertEquals(
            listOf(
                BiliQuality(80, "1080P"),
                BiliQuality(74, "720P 60帧"),
                BiliQuality(64, "720P"),
                BiliQuality(32, "480P"),
                BiliQuality(16, "360P")
            ),
            actual
        )
    }

    @Test
    fun authenticatedQualityMenuRemainsUncapped() {
        assertEquals(
            null,
            BiliAvailableQualityPolicy.maxQualityId(hasSessionCookie = true)
        )
    }

    @Test
    fun authenticatedQualityMenuCanShowAllActuallyReturnedRenditions() {
        val actual = BiliAvailableQualityPolicy.fromPlayableStreams(
            dashQualityIds = listOf(80, 64, 32),
            directQualityId = null,
            labels = mapOf(80 to "1080P", 64 to "720P", 32 to "480P")
        )

        assertEquals(listOf(BiliQuality(80, "1080P"), BiliQuality(64, "720P"), BiliQuality(32, "480P")), actual)
    }

    @Test
    fun noPlayableRepresentationMeansNoQualityOptions() {
        val actual = BiliAvailableQualityPolicy.fromPlayableStreams(
            dashQualityIds = emptyList(),
            directQualityId = null,
            labels = mapOf(64 to "720P", 32 to "480P")
        )

        assertEquals(emptyList<BiliQuality>(), actual)
    }

    @Test
    fun actualStreamWithoutDescriptionUsesKnownQualityName() {
        val actual = BiliAvailableQualityPolicy.fromPlayableStreams(
            dashQualityIds = listOf(64),
            directQualityId = null,
            labels = emptyMap()
        )

        assertEquals(listOf(BiliQuality(64, "720P")), actual)
    }
}
