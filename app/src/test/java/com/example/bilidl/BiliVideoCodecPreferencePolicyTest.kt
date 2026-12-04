package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BiliVideoCodecPreferencePolicyTest {
    private fun choice(id: Int, codec: String, bandwidth: Long) = BiliStreamChoice(
        id = id,
        codecs = codec,
        bandwidth = bandwidth
    )

    @Test
    fun autoUsesHighestRequestedQualityAndPrefersAvcCompatibility() {
        val choices = listOf(
            choice(80, "hev1.1.6.L120", 6_000_000),
            choice(80, "avc1.640028", 5_000_000),
            choice(64, "avc1.64001f", 2_000_000)
        )

        assertEquals(
            1,
            BiliVideoCodecPreferencePolicy.preferredIndex(
                choices, 80, BiliVideoCodecPreferencePolicy.AUTO
            )
        )
    }

    @Test
    fun codecPreferenceSelectsOnlyAmongTheBestAvailableQuality() {
        val choices = listOf(
            choice(80, "hev1.1.6.L120", 6_000_000),
            choice(80, "avc1.640028", 5_000_000),
            choice(80, "av01.0.08M.08", 4_000_000),
            choice(64, "avc1.64001f", 2_000_000)
        )

        assertEquals(
            2,
            BiliVideoCodecPreferencePolicy.preferredIndex(
                choices, 80, BiliVideoCodecPreferencePolicy.AV1
            )
        )
        assertEquals(
            1,
            BiliVideoCodecPreferencePolicy.preferredIndex(
                choices, 80, BiliVideoCodecPreferencePolicy.AVC
            )
        )
    }

    @Test
    fun unavailablePreferredCodecFallsBackWithoutLoweringQuality() {
        val choices = listOf(
            choice(80, "hev1.1.6.L120", 6_000_000),
            choice(64, "avc1.64001f", 2_000_000)
        )

        assertEquals(
            0,
            BiliVideoCodecPreferencePolicy.preferredIndex(
                choices, 80, BiliVideoCodecPreferencePolicy.AVC
            )
        )
    }

    @Test
    fun av1PreferenceFallsBackWhenPlatformMuxerDoesNotSupportAv1() {
        val choices = listOf(
            choice(80, "av01.0.08M.08", 7_000_000),
            choice(80, "avc1.640028", 5_000_000),
            choice(80, "hev1.1.6.L120", 6_000_000)
        )

        assertEquals(
            1,
            BiliVideoCodecPreferencePolicy.preferredIndex(
                choices,
                80,
                BiliVideoCodecPreferencePolicy.AV1,
                supportsAv1Muxing = false
            )
        )
        assertEquals(
            1,
            BiliVideoCodecPreferencePolicy.preferredIndex(
                choices,
                80,
                BiliVideoCodecPreferencePolicy.AUTO,
                supportsAv1Muxing = false
            )
        )
    }

    @Test
    fun explicitAvcPreferenceNeverFallsBackToUnsupportedAv1() {
        val choices = listOf(
            choice(80, "av01.0.08M.08", 8_000_000),
            choice(80, "hev1.1.6.L120", 6_000_000)
        )

        assertEquals(
            1,
            BiliVideoCodecPreferencePolicy.preferredIndex(
                choices,
                80,
                BiliVideoCodecPreferencePolicy.AVC,
                supportsAv1Muxing = false
            )
        )
    }

    @Test
    fun requestedQualityNeverSilentlyUpgrades() {
        val choices = listOf(
            choice(80, "avc1.640028", 5_000_000),
            choice(64, "hev1.1.6.L120", 3_000_000),
            choice(32, "avc1.64001e", 1_000_000)
        )

        assertEquals(
            1,
            BiliVideoCodecPreferencePolicy.preferredIndex(
                choices, 64, BiliVideoCodecPreferencePolicy.HEVC
            )
        )
    }

    @Test
    fun returnsNullWhenNoRepresentationMeetsRequestedQuality() {
        assertNull(
            BiliVideoCodecPreferencePolicy.preferredIndex(
                listOf(choice(32, "avc1.64001e", 1_000_000)),
                16,
                BiliVideoCodecPreferencePolicy.AUTO
            )
        )
    }
}
