package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliAvailableQualityPolicyTest {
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
