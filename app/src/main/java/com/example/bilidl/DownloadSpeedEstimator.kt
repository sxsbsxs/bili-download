package com.example.bilidl

import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

internal data class DownloadSpeedSnapshot(
    val bytesPerSecond: Double,
    val remainingSeconds: Long?,
    val downloadedBytes: Long,
    val totalBytes: Long
)

/**
 * Estimates transfer speed from actual bytes written by the downloader.
 * Retry rollbacks reset the sample window so failed attempts cannot inflate speed.
 */
internal class DownloadSpeedEstimator(
    private val sampleWindowMillis: Long = 1_000L,
    private val staleAfterMillis: Long = 3_000L
) {
    private var sampleStartMillis = -1L
    private var sampleStartBytes = 0L
    private var lastUpdateMillis = -1L
    private var lastUpdateBytes = 0L
    private var lastSampleMillis = -1L
    private var smoothedBytesPerSecond = 0.0

    @Synchronized
    fun update(downloadedBytes: Long, totalBytes: Long, nowMillis: Long): DownloadSpeedSnapshot {
        val safeDownloaded = downloadedBytes.coerceAtLeast(0L)
        val safeTotal = totalBytes.coerceAtLeast(0L)

        if (
            sampleStartMillis < 0L ||
            nowMillis < lastUpdateMillis ||
            safeDownloaded < lastUpdateBytes
        ) {
            resetWindow(safeDownloaded, nowMillis)
        } else if (nowMillis - sampleStartMillis >= sampleWindowMillis) {
            val elapsed = nowMillis - sampleStartMillis
            val delta = (safeDownloaded - sampleStartBytes).coerceAtLeast(0L)
            val measured = if (elapsed > 0L) delta.toDouble() * 1000.0 / elapsed else 0.0
            if (measured > 0.0) {
                smoothedBytesPerSecond = if (smoothedBytesPerSecond <= 0.0) {
                    measured
                } else {
                    measured * 0.35 + smoothedBytesPerSecond * 0.65
                }
                lastSampleMillis = nowMillis
            } else if (
                lastSampleMillis >= 0L &&
                nowMillis - lastSampleMillis > staleAfterMillis
            ) {
                smoothedBytesPerSecond = 0.0
            }
            sampleStartMillis = nowMillis
            sampleStartBytes = safeDownloaded
        }

        lastUpdateMillis = nowMillis
        lastUpdateBytes = safeDownloaded

        val speed = if (
            lastSampleMillis < 0L ||
            nowMillis - lastSampleMillis > staleAfterMillis
        ) 0.0 else smoothedBytesPerSecond

        val remaining = if (safeTotal > safeDownloaded && speed > 0.0) {
            ((safeTotal - safeDownloaded).toDouble() / speed).roundToLong().coerceAtLeast(0L)
        } else null

        return DownloadSpeedSnapshot(speed, remaining, safeDownloaded, safeTotal)
    }

    @Synchronized
    fun describe(
        downloadedBytes: Long,
        totalBytes: Long,
        nowMillis: Long = System.nanoTime() / 1_000_000L
    ): String {
        val snapshot = update(downloadedBytes, totalBytes, nowMillis)
        if (snapshot.bytesPerSecond <= 0.0) {
            return "正在测算速度 · 已下载 " + formatBytes(snapshot.downloadedBytes)
        }
        val remaining = snapshot.remainingSeconds?.let {
            " · 本段剩余 " + formatDuration(it)
        }.orEmpty()
        return formatRate(snapshot.bytesPerSecond) + remaining
    }

    private fun resetWindow(bytes: Long, nowMillis: Long) {
        sampleStartMillis = nowMillis
        sampleStartBytes = bytes
        lastUpdateMillis = nowMillis
        lastUpdateBytes = bytes
        lastSampleMillis = -1L
        smoothedBytesPerSecond = 0.0
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            val value = bytes.coerceAtLeast(0L).toDouble()
            return when {
                value >= 1024.0 * 1024.0 * 1024.0 ->
                    String.format(Locale.US, "%.2f GB", value / (1024.0 * 1024.0 * 1024.0))
                value >= 1024.0 * 1024.0 ->
                    String.format(Locale.US, "%.1f MB", value / (1024.0 * 1024.0))
                value >= 1024.0 ->
                    String.format(Locale.US, "%.1f KB", value / 1024.0)
                else -> String.format(Locale.US, "%.0f B", value)
            }
        }

        fun formatRate(bytesPerSecond: Double): String {
            val value = max(0.0, bytesPerSecond)
            return when {
                value >= 1024.0 * 1024.0 ->
                    String.format(Locale.US, "%.2f MB/s", value / (1024.0 * 1024.0))
                value >= 1024.0 ->
                    String.format(Locale.US, "%.1f KB/s", value / 1024.0)
                else -> String.format(Locale.US, "%.0f B/s", value)
            }
        }

        fun formatDuration(seconds: Long): String {
            val safe = seconds.coerceAtLeast(0L)
            val hours = safe / 3600L
            val minutes = (safe % 3600L) / 60L
            val remainingSeconds = safe % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, remainingSeconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, remainingSeconds)
            }
        }
    }
}
