package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadConcurrencyPolicyTest {
    @Test
    fun presetsMatchTheSupportedRangeConnectionLimits() {
        assertEquals(1, DownloadConcurrencyPolicy.connectionsForIndex(0))
        assertEquals(2, DownloadConcurrencyPolicy.connectionsForIndex(1))
        assertEquals(3, DownloadConcurrencyPolicy.connectionsForIndex(2))
        assertEquals(5, DownloadConcurrencyPolicy.connectionsForIndex(3))
        assertEquals(8, DownloadConcurrencyPolicy.connectionsForIndex(4))
        assertEquals(16, DownloadConcurrencyPolicy.connectionsForIndex(5))
    }

    @Test
    fun defaultUsesEightConnectionsAndIndexesAreClamped() {
        assertEquals(4, DownloadConcurrencyPolicy.DEFAULT_INDEX)
        assertEquals(8, DownloadConcurrencyPolicy.connectionsForIndex(DownloadConcurrencyPolicy.DEFAULT_INDEX))
        assertEquals(1, DownloadConcurrencyPolicy.connectionsForIndex(-20))
        assertEquals(16, DownloadConcurrencyPolicy.connectionsForIndex(99))
    }
}
