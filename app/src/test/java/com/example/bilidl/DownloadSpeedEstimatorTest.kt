package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadSpeedEstimatorTest {
    @Test
    fun estimatesThroughputAndRemainingTimeFromWrittenBytes() {
        val estimator = DownloadSpeedEstimator(sampleWindowMillis = 1_000L)
        estimator.update(0L, 4_000_000L, 0L)
        val snapshot = estimator.update(2_000_000L, 4_000_000L, 1_000L)

        assertEquals(2_000_000.0, snapshot.bytesPerSecond, 1.0)
        assertEquals(1L, snapshot.remainingSeconds)
        assertEquals(2_000_000L, snapshot.downloadedBytes)
    }

    @Test
    fun unknownContentLengthDoesNotInventAnEta() {
        val estimator = DownloadSpeedEstimator(sampleWindowMillis = 500L)
        estimator.update(0L, 0L, 0L)
        val snapshot = estimator.update(1_000L, 0L, 1_000L)

        assertTrue(snapshot.bytesPerSecond > 0.0)
        assertEquals(null, snapshot.remainingSeconds)
    }

    @Test
    fun retryThatMovesBytePositionBackwardsResetsTheSampleWindow() {
        val estimator = DownloadSpeedEstimator(sampleWindowMillis = 500L)
        estimator.update(0L, 10_000L, 0L)
        estimator.update(5_000L, 10_000L, 500L)
        val reset = estimator.update(1_000L, 10_000L, 600L)

        assertEquals(0.0, reset.bytesPerSecond, 0.0)
        assertEquals(null, reset.remainingSeconds)
    }

    @Test
    fun staleSamplesStopShowingAnOldSpeed() {
        val estimator = DownloadSpeedEstimator(sampleWindowMillis = 500L, staleAfterMillis = 1_000L)
        estimator.update(0L, 10_000L, 0L)
        estimator.update(5_000L, 10_000L, 500L)
        val stale = estimator.update(5_000L, 10_000L, 2_000L)

        assertEquals(0.0, stale.bytesPerSecond, 0.0)
        assertEquals(null, stale.remainingSeconds)
    }

    @Test
    fun formatsRatesAndDurations() {
        assertEquals("1.00 MB/s", DownloadSpeedEstimator.formatRate(1_048_576.0))
        assertEquals("1:01:01", DownloadSpeedEstimator.formatDuration(3_661L))
    }
}
