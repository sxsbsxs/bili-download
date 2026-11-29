package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadSpeedMeterTest {
    @Test
    fun reportsThroughputFromBytesAndElapsedTime() {
        var now = 0L
        val meter = DownloadSpeedMeter(
            clockNanos = { now },
            minimumSampleIntervalNanos = 1_000_000_000L
        )

        assertNull(meter.sample(0L))
        now = 1_000_000_000L
        assertEquals("2.0 MiB/s", meter.sample(2L * 1024L * 1024L))
    }

    @Test
    fun doesNotReportAFalseSpeedWhenNoBytesArrive() {
        var now = 0L
        val meter = DownloadSpeedMeter(
            clockNanos = { now },
            minimumSampleIntervalNanos = 1_000_000_000L
        )

        assertNull(meter.sample(0L))
        now = 1_000_000_000L
        assertNull(meter.sample(0L))
    }

    @Test
    fun resetsItsWindowWhenARangeAttemptIsRolledBack() {
        var now = 0L
        val meter = DownloadSpeedMeter(
            clockNanos = { now },
            minimumSampleIntervalNanos = 1_000_000_000L
        )

        now = 1_000_000_000L
        assertEquals("2.0 MiB/s", meter.sample(2L * 1024L * 1024L))

        now = 2_000_000_000L
        assertNull(meter.sample(2L * 1024L * 1024L))

        now = 3_000_000_000L
        assertNull(meter.sample(1024L * 1024L))

        now = 4_000_000_000L
        assertEquals("3.0 MiB/s", meter.sample(4L * 1024L * 1024L))
    }
}
