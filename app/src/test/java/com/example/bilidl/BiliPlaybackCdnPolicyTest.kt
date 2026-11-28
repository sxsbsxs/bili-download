package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliPlaybackCdnPolicyTest {
    @Test
    fun rejectsHtmlAndJsonResponsesAsFalseCdnSpeedSamples() {
        assertEquals(true, BiliPlaybackCdnPolicy.isRejectedProbeContentType("text/html; charset=UTF-8"))
        assertEquals(true, BiliPlaybackCdnPolicy.isRejectedProbeContentType("application/json"))
        assertEquals(true, BiliPlaybackCdnPolicy.isRejectedProbeContentType("application/xml"))
        assertEquals(false, BiliPlaybackCdnPolicy.isRejectedProbeContentType("video/mp4"))
        assertEquals(false, BiliPlaybackCdnPolicy.isRejectedProbeContentType("application/octet-stream"))
        assertEquals(false, BiliPlaybackCdnPolicy.isRejectedProbeContentType(null))
    }

    @Test
    fun onlyIoFailuresAdvanceToAnotherCdnCandidate() {
        assertTrue(BiliPlaybackRetryPolicy.shouldTryNext(
            "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED", 1, 3
        ))
        assertTrue(BiliPlaybackRetryPolicy.shouldTryNext(
            "ERROR_CODE_IO_BAD_HTTP_STATUS", 2, 3
        ))
        assertFalse(BiliPlaybackRetryPolicy.shouldTryNext(
            "ERROR_CODE_DECODING_FAILED", 1, 3
        ))
        assertFalse(BiliPlaybackRetryPolicy.shouldTryNext(
            "ERROR_CODE_IO_BAD_HTTP_STATUS", 3, 3
        ))
    }

    @Test
    fun ranksSuccessfulCdnSamplesByThroughputAndKeepsOriginalFallbacks() {
        val urls = listOf("https://slow.example/v.m4s", "https://backup.example/v.m4s", "https://fast.example/v.m4s")
        val ranked = BiliPlaybackCdnPolicy.rank(
            originalUrls = urls,
            samples = listOf(
                BiliPlaybackCdnSample(urls[0], 64 * 1024, 2_000_000_000L),
                BiliPlaybackCdnSample(urls[1], 0, 300_000_000L),
                BiliPlaybackCdnSample(urls[2], 64 * 1024, 400_000_000L)
            )
        )
        assertEquals(listOf(urls[2], urls[0], urls[1]), ranked)
    }

    @Test
    fun ignoresForeignAndFailedProbeResults() {
        val urls = listOf("https://primary.example/video", "https://backup.example/video")
        val ranked = BiliPlaybackCdnPolicy.rank(
            urls,
            listOf(
                BiliPlaybackCdnSample("https://outside.example/video", 100_000, 1L),
                BiliPlaybackCdnSample(urls[1], 0, 1L)
            )
        )
        assertEquals(urls, ranked)
    }

    @Test
    fun audioFromTheSelectedVideoHostIsPreferred() {
        val video = "https://upos-cs-upcdn.bilivideo.com/video.m4s"
        val audioOnOtherHost = "https://upos-sz-mirrorali.bilivideo.com/audio-a.m4s"
        val audioOnSameHost = "https://upos-cs-upcdn.bilivideo.com/audio-b.m4s"

        assertEquals(
            listOf(audioOnSameHost, audioOnOtherHost),
            BiliPlaybackCdnPolicy.orderAudioForVideo(
                video,
                listOf(audioOnOtherHost, audioOnSameHost)
            )
        )
    }

    @Test
    fun keepsAudioOrderWhenNoSameHostCandidateExists() {
        val audio = listOf(
            "https://audio-a.example/audio.m4s",
            "https://audio-b.example/audio.m4s"
        )
        assertEquals(audio, BiliPlaybackCdnPolicy.orderAudioForVideo(
            "https://video.example/video.m4s",
            audio
        ))
    }

    @Test
    fun buildsDashFallbacksWithMatchedAudioAndDirectFileFallbacks() {
        val dash = BiliPlaySource(
            videoUrls = listOf(
                "https://cdn-a.example/video.m4s",
                "https://cdn-b.example/video.m4s"
            ),
            audioUrls = listOf(
                "https://cdn-b.example/audio.m4s",
                "https://cdn-a.example/audio.m4s"
            ),
            directUrls = emptyList(),
            format = "dash",
            videoMime = "video/mp4",
            audioMime = "audio/mp4"
        )
        val candidates = BiliPlaybackCdnPolicy.fallbackCandidates(dash)
        assertEquals(4, candidates.size)
        assertEquals("https://cdn-a.example/audio.m4s", candidates[0].audioUrl)
        assertEquals("https://cdn-b.example/audio.m4s", candidates[1].audioUrl)
        assertEquals("https://cdn-b.example/audio.m4s", candidates[2].audioUrl)
        assertEquals("https://cdn-a.example/audio.m4s", candidates[3].audioUrl)

        val direct = dash.copy(
            videoUrls = emptyList(),
            audioUrls = emptyList(),
            directUrls = listOf("https://direct-a.example/video.mp4", "https://direct-b.example/video.mp4")
        )
        assertEquals(
            listOf(
                BiliPlaybackCandidate(directUrl = "https://direct-a.example/video.mp4"),
                BiliPlaybackCandidate(directUrl = "https://direct-b.example/video.mp4")
            ),
            BiliPlaybackCdnPolicy.fallbackCandidates(direct)
        )

        val dashWithDirectFallback = dash.copy(
            directUrls = listOf("https://direct-backup.example/video.mp4")
        )
        assertEquals(
            BiliPlaybackCandidate(directUrl = "https://direct-backup.example/video.mp4"),
            BiliPlaybackCdnPolicy.fallbackCandidates(dashWithDirectFallback).last()
        )
    }

    @Test
    fun probesTwoDirectUrlsWhenThereAreNoDashTracks() {
        val source = BiliPlaySource(
            videoUrls = emptyList(),
            audioUrls = emptyList(),
            directUrls = listOf("https://direct-a.example/video.mp4", "https://direct-b.example/video.mp4"),
            format = "mp4",
            videoMime = "video/mp4",
            audioMime = ""
        )
        assertEquals(
            listOf("https://direct-a.example/video.mp4", "https://direct-b.example/video.mp4"),
            BiliPlaybackCdnPolicy.probeCandidateUrls(source)
        )
    }

    @Test
    fun aSingleVideoCanTryAlternateAudioCdnAfterItsPreferredAudioFails() {
        val source = BiliPlaySource(
            videoUrls = listOf("https://video.example/video.m4s"),
            audioUrls = listOf("https://video.example/audio-a.m4s", "https://backup.example/audio-b.m4s"),
            directUrls = emptyList(),
            format = "dash",
            videoMime = "video/mp4",
            audioMime = "audio/mp4"
        )
        val candidates = BiliPlaybackCdnPolicy.fallbackCandidates(source)
        assertEquals(2, candidates.size)
        assertEquals("https://video.example/audio-a.m4s", candidates[0].audioUrl)
        assertEquals("https://backup.example/audio-b.m4s", candidates[1].audioUrl)
    }

    @Test
    fun singleSourceDoesNotInventFallbacks() {
        val source = BiliPlaySource(
            videoUrls = listOf("https://cdn.example/video.m4s"),
            audioUrls = emptyList(),
            directUrls = emptyList(),
            format = "dash",
            videoMime = "video/mp4",
            audioMime = ""
        )
        assertEquals(1, BiliPlaybackCdnPolicy.fallbackCandidates(source).size)
        assertFalse(BiliPlaybackCdnPolicy.fallbackCandidates(source).first().directUrl != null)
    }
}
