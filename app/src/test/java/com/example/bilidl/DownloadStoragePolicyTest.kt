package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadStoragePolicyTest {
    @Test
    fun reservesEightMibForSmallOutputs() {
        assertEquals(8L * 1024L * 1024L, DownloadStoragePolicy.requiredFreeBytes(0L))
        assertEquals(
            10L * 1024L * 1024L,
            DownloadStoragePolicy.requiredFreeBytes(2L * 1024L * 1024L)
        )
    }

    @Test
    fun reservesFivePercentForLargeOutputs() {
        val sourceBytes = 200L * 1024L * 1024L
        assertEquals(210L * 1024L * 1024L, DownloadStoragePolicy.requiredFreeBytes(sourceBytes))
    }

    @Test
    fun reservesSpaceForBothVideoAndAudioDuringMuxing() {
        val videoBytes = 100L * 1024L * 1024L
        val audioBytes = 20L * 1024L * 1024L

        assertEquals(
            128L * 1024L * 1024L,
            DownloadStoragePolicy.requiredFreeBytesForMux(videoBytes, audioBytes)
        )
    }

    @Test
    fun saturatesCombinedTrackSizeInsteadOfOverflowing() {
        assertEquals(
            Long.MAX_VALUE,
            DownloadStoragePolicy.requiredFreeBytesForMux(Long.MAX_VALUE, 1L)
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeSourceSize() {
        DownloadStoragePolicy.requiredFreeBytes(-1L)
    }
}
