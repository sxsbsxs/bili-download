package com.example.bilidl

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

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

    fun sample(transferredBytes: Long): String? =
        sampleRate(transferredBytes)?.let { formatRate(it) }

    /** 与 [sample] 同一套窗口，只是把结果留给需要数字的调用方（下载页速度行）。 */
    @Synchronized
    fun sampleRate(transferredBytes: Long): Long? {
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

        return (deltaBytes.toDouble() * 1_000_000_000.0 / elapsedNanos).toLong()
    }

    companion object {
        fun formatRate(bytesPerSecond: Long): String = String.format(
            Locale.US,
            "%.1f MiB/s",
            bytesPerSecond.coerceAtLeast(0L) / (1024.0 * 1024.0)
        )
    }
}

/**
 * 下载页任务行需要的实时数字：已传字节、总字节与合并后的速度。
 *
 * 引擎的进度回调只带百分比和一段人读文案，任务行要画「12 MB / 99 MB · 10 MB/s + 圆环」
 * 就必须有数字本身，因此 Worker 把每次统计写进这个进程内快照，Activity 组任务列表时取走。
 * 任务结束后保留最后一份快照即可，行上完成态用的是成品大小。
 */
internal object DownloadLiveTransferStats {
    internal data class Snapshot(
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSec: Long,
        val connections: Int = 0,
        val chunks: Int = 0,
        val host: String = ""
    )

    private class MutableSnapshot {
        @Volatile var downloadedBytes: Long = 0L
        @Volatile var totalBytes: Long = 0L
        @Volatile var speedBytesPerSec: Long = 0L
        @Volatile var connections: Int = 0
        @Volatile var chunks: Int = 0
        @Volatile var host: String = ""
    }

    private val entries = ConcurrentHashMap<String, MutableSnapshot>()

    fun update(
        taskId: String,
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long
    ) {
        if (taskId.isBlank()) return
        val entry = entries.getOrPut(taskId) { MutableSnapshot() }
        entry.downloadedBytes = downloadedBytes.coerceAtLeast(0L)
        entry.totalBytes = totalBytes.coerceAtLeast(0L)
        entry.speedBytesPerSec = speedBytesPerSec.coerceAtLeast(0L)
    }

    /** 下载详情里的诊断行：这条任务实际开了多少连接、切成多少段、走的是哪个 CDN。 */
    fun updateDiagnostics(taskId: String, connections: Int, chunks: Int, host: String) {
        if (taskId.isBlank()) return
        val entry = entries.getOrPut(taskId) { MutableSnapshot() }
        entry.connections = connections.coerceAtLeast(0)
        entry.chunks = chunks.coerceAtLeast(0)
        if (host.isNotBlank()) entry.host = host
    }

    fun snapshot(taskId: String): Snapshot? {
        val entry = entries[taskId] ?: return null
        return Snapshot(
            entry.downloadedBytes,
            entry.totalBytes,
            entry.speedBytesPerSec,
            entry.connections,
            entry.chunks,
            entry.host
        )
    }
}
