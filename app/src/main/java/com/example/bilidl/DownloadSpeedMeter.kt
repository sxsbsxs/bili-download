package com.example.bilidl

import java.util.Locale

/**
 * Calculates a rolling throughput sample from bytes actually written by the
 * active transfer. A counter rollback means a failed range was discarded.
 */
internal class DownloadSpeedMeter(
    private val clockNanos: () -> Long = System::nanoTime,
    private val minimumSampleIntervalNanos: Long = 750_000_000L
) {
    private var lastSampleNanos = clockNanos()
    private var lastSampleBytes = 0L

    @Synchronized
    fun sample(transferredBytes: Long): String? {
        val now = clockNanos()
        val safeBytes = transferredBytes.coerceAtLeast(0L)
        if (safeBytes < lastSampleBytes) {
            lastSampleBytes = safeBytes
            lastSampleNanos = now
            return null
        }

        val elapsedNanos = now - lastSampleNanos
        if (elapsedNanos < minimumSampleIntervalNanos) return null

        val deltaBytes = safeBytes - lastSampleBytes
        lastSampleBytes = safeBytes
        lastSampleNanos = now
        if (deltaBytes <= 0L) return null

        val bytesPerSecond = deltaBytes.toDouble() * 1_000_000_000.0 / elapsedNanos
        val mebibytesPerSecond = bytesPerSecond / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MiB/s", mebibytesPerSecond)
    }
}
