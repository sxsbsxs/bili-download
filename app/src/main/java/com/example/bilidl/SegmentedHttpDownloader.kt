package com.example.bilidl

import android.os.ParcelFileDescriptor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicIntegerArray
import java.util.concurrent.atomic.AtomicLong

/**
 * BiliDl's own range downloader. It uses Android's HTTP/TLS implementation,
 * but owns range scheduling, checkpointing, concurrent writes and resume logic.
 */
internal data class DownloadSourceSample(
    val url: String,
    val bytes: Int,
    val elapsedNanos: Long
)

internal object DownloadSourceRankingPolicy {
    /** Faster successful probes first; all original candidates remain as fallbacks. */
    fun rank(
        originalUrls: List<String>,
        samples: List<DownloadSourceSample>
    ): List<String> {
        val ranked = samples.asSequence()
            .filter { it.bytes > 0 && it.url in originalUrls }
            .sortedByDescending {
                it.bytes.toDouble() / it.elapsedNanos.coerceAtLeast(1L)
            }
            .map { it.url }
            .toList()
        return (ranked + originalUrls).distinct()
    }
}

internal interface PositionalFileWriter : Closeable {
    fun writeAt(offset: Long, bytes: ByteArray): Int
    fun sync(): Boolean
}

internal fun interface PositionalFileWriterFactory {
    fun open(target: File): PositionalFileWriter
}

/** The installed app always uses the native positional writer. Tests may inject a JVM writer. */
private object NativePositionalFileWriterFactory : PositionalFileWriterFactory {
    override fun open(target: File): PositionalFileWriter {
        val descriptor = ParcelFileDescriptor.open(
            target,
            ParcelFileDescriptor.MODE_READ_WRITE
        )
        return object : PositionalFileWriter {
            override fun writeAt(offset: Long, bytes: ByteArray): Int =
                NativeTransfer.writeAt(descriptor.fd, offset, bytes)

            override fun sync(): Boolean = NativeTransfer.sync(descriptor.fd)

            override fun close() = descriptor.close()
        }
    }
}

internal object SegmentedHttpDownloader {
    private const val CHUNK_SIZE = 4L * 1024L * 1024L
    private const val BUFFER_SIZE = 64 * 1024
    private const val MAX_RANGE_CONNECTIONS = 256
    private const val MAX_RANGE_ATTEMPTS = 3
    private const val MAX_SEQUENTIAL_ATTEMPTS = 3

    private data class Probe(
        val totalBytes: Long,
        val etag: String,
        val lastModified: String,
        val resourceKey: String
    )

    private data class RangeLease(
        val chunkIndex: Int,
        val start: Long,
        @Volatile var end: Long
    ) {
        @Volatile var currentOffset: Long = start
        @Volatile var connected: Boolean = false
        @Volatile var attemptStartedAtNanos: Long = System.nanoTime()
        val transferredBytes = AtomicLong(0L)
    }

    private const val SOURCE_SAMPLE_BYTES = 32 * 1024
    private const val COMPLETE_MARKER_VERSION = "bili-transfer-v2"
    private const val SOURCE_PROBE_TIMEOUT_MS = 1_500
    private const val MAX_SOURCE_PROBES = 3

    /**
     * Low-overhead CDN sampling: probe up to three candidates in parallel with at
     * most 32 KiB per URL and a short timeout, then try the fastest verified sample first. Every
     * original URL remains in the fallback list if a sample is blocked/unsupported.
     */
    private suspend fun rankCandidatesBySpeed(
        urls: List<String>,
        cookie: String?
    ): List<String> = coroutineScope {
        if (urls.size <= 1) return@coroutineScope urls
        val samples = urls.take(MAX_SOURCE_PROBES).map { url ->
            async(Dispatchers.IO) { sampleSource(url, cookie) }
        }.awaitAll()
        DownloadSourceRankingPolicy.rank(
            originalUrls = urls,
            samples = samples
        )
    }

    private suspend fun sampleSource(
        url: String,
        cookie: String?
    ): DownloadSourceSample {
        val startedAt = System.nanoTime()
        val connection = openConnection(url, cookie).apply {
            connectTimeout = SOURCE_PROBE_TIMEOUT_MS
            readTimeout = SOURCE_PROBE_TIMEOUT_MS
            setRequestProperty("Range", "bytes=0-${SOURCE_SAMPLE_BYTES - 1}")
            setRequestProperty("Accept-Encoding", "identity")
        }
        return try {
            val status = connection.responseCode
            if (status != HttpURLConnection.HTTP_OK &&
                status != HttpURLConnection.HTTP_PARTIAL
            ) {
                return DownloadSourceSample(url, 0, elapsedSince(startedAt))
            }
            val expected = connection.contentLengthLong
                .takeIf { it >= 0L }
                ?.coerceAtMost(SOURCE_SAMPLE_BYTES.toLong())
            var count = 0
            val buffer = ByteArray(8 * 1024)
            connection.inputStream.use { input ->
                while (count < SOURCE_SAMPLE_BYTES) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer, 0, minOf(buffer.size, SOURCE_SAMPLE_BYTES - count))
                    if (read < 0) break
                    if (read > 0) count += read
                }
            }
            val rangeValid = if (status == HttpURLConnection.HTTP_PARTIAL) {
                val match = Regex(
                    """bytes\s+0-(\d+)/(\d+)""",
                    RegexOption.IGNORE_CASE
                ).find(connection.getHeaderField("Content-Range").orEmpty())
                match != null && match.groupValues[1].toLongOrNull() == count.toLong() - 1L &&
                    (match.groupValues[2].toLongOrNull() ?: 0L) > count.toLong() - 1L
            } else {
                true
            }
            val bodyValid = expected == null || count.toLong() == expected
            DownloadSourceSample(
                url = url,
                bytes = if (count > 0 && bodyValid && rangeValid) count else 0,
                elapsedNanos = elapsedSince(startedAt)
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            DownloadSourceSample(url, 0, elapsedSince(startedAt))
        } finally {
            releaseConnection(connection)
        }
    }

    private fun elapsedSince(startedAt: Long): Long =
        (System.nanoTime() - startedAt).coerceAtLeast(1L)

    suspend fun download(
        urls: List<String>,
        target: File,
        cookie: String?,
        concurrency: Int,
        isCancelled: () -> Boolean,
        onProgress: (Int) -> Unit,
        onTransferStats: (Long, Long) -> Unit = { _, _ -> },
        writerFactory: PositionalFileWriterFactory = NativePositionalFileWriterFactory,
        sourceMode: BiliDownloadSourceMode = BiliDownloadSourceMode.AUTO_PROBE,
        customHost: String = ""
    ) = withContext(Dispatchers.IO) {
        if (isCancelled()) throw CancellationException("下载已暂停")
        val originalUrls = urls.distinct()
        val customUrls = if (sourceMode == BiliDownloadSourceMode.CUSTOM_HOST) {
            BiliDownloadSourcePolicy.customHostCandidates(originalUrls, customHost)
        } else {
            emptyList()
        }
        val completeMarker = File(target.absolutePath + ".complete")
        if (isReusableCompleteTransfer(
                target,
                completeMarker,
                (customUrls + originalUrls).distinct(),
                cookie
            )
        ) {
            onProgress(100)
            return@withContext
        }
        // A marker from another source or remote representation must never bless
        // the current bytes. The marker is only a post-processing retry shortcut.
        completeMarker.delete()
        val orderedUrls = when (sourceMode) {
            BiliDownloadSourceMode.DEFAULT -> originalUrls
            BiliDownloadSourceMode.AUTO_PROBE -> rankCandidatesBySpeed(originalUrls, cookie)
            BiliDownloadSourceMode.CUSTOM_HOST -> {
                if (customUrls.isEmpty()) {
                    originalUrls
                } else {
                    (rankCandidatesBySpeed(customUrls, cookie) + originalUrls).distinct()
                }
            }
        }
        var lastError: Exception? = null
        for (url in orderedUrls) {
            try {
                val validatedProbe = downloadOne(
                    url, target, cookie, concurrency, isCancelled,
                    onProgress, onTransferStats, writerFactory
                )
                // Only validator-backed range transfers can be safely reused after
                // a mux/publish retry. A plain GET without a stable validator is not
                // cached as complete because the same CDN path may serve new bytes.
                if (validatedProbe != null) {
                    runCatching {
                        writeCompleteTransferMarker(
                            target, completeMarker, listOf(url), validatedProbe
                        )
                    }
                }
                return@withContext
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                lastError = error
            }
        }
        throw IOException("分段下载失败：" + (lastError?.message ?: "没有可用 CDN 地址"), lastError)
    }

    private fun sourceIdentity(rawUrl: String): String? = runCatching {
        val url = URL(rawUrl)
        val port = if (url.port >= 0) ":" + url.port else ""
        url.protocol.lowercase() + "://" + url.host.lowercase() + port + url.path
    }.getOrNull()

    private suspend fun isReusableCompleteTransfer(
        target: File,
        marker: File,
        urls: List<String>,
        cookie: String?
    ): Boolean {
        if (!target.isFile || target.length() <= 0L || !marker.isFile) return false
        val lines = runCatching { marker.readLines() }.getOrNull() ?: return false
        if (lines.size < 5 || lines[0] != COMPLETE_MARKER_VERSION) return false
        val recordedSize = lines[1].toLongOrNull() ?: return false
        if (recordedSize != target.length()) return false
        val recordedEtag = lines[2]
        val recordedLastModified = lines[3]
        if (!DownloadTransportPolicy.supportsVerifiedRanges(recordedEtag, recordedLastModified)) {
            return false
        }
        val recordedSources = lines.drop(4).filter(String::isNotBlank).toSet()
        val matchingUrl = urls.firstOrNull { sourceIdentity(it) in recordedSources } ?: return false
        // Revalidate the remote representation before trusting a local completion
        // marker. URL paths and file sizes alone do not identify immutable media.
        val currentProbe = try {
            probeWithRetry(matchingUrl, cookie)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: return false
        return currentProbe.totalBytes == recordedSize &&
            currentProbe.etag == recordedEtag &&
            currentProbe.lastModified == recordedLastModified
    }

    private fun writeCompleteTransferMarker(
        target: File,
        marker: File,
        urls: List<String>,
        probe: Probe
    ) {
        val identities = urls.mapNotNull(::sourceIdentity).distinct().sorted()
        if (identities.isEmpty() || !target.isFile || target.length() <= 0L) return
        if (probe.totalBytes != target.length() ||
            !DownloadTransportPolicy.supportsVerifiedRanges(probe.etag, probe.lastModified)
        ) return
        val temporary = File(marker.absolutePath + ".tmp")
        temporary.writeText(
            (listOf(
                COMPLETE_MARKER_VERSION,
                target.length().toString(),
                probe.etag,
                probe.lastModified
            ) + identities).joinToString("\n")
        )
        try {
            java.nio.file.Files.move(
                temporary.toPath(),
                marker.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            java.nio.file.Files.move(
                temporary.toPath(),
                marker.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING
            )
        } finally {
            temporary.delete()
        }
    }

    private suspend fun downloadOne(
        url: String,
        target: File,
        cookie: String?,
        concurrency: Int,
        isCancelled: () -> Boolean,
        onProgress: (Int) -> Unit,
        onTransferStats: (Long, Long) -> Unit,
        writerFactory: PositionalFileWriterFactory
    ): Probe? {
        val probe = probeWithRetry(url, cookie)
        if (
            probe == null ||
            !DownloadTransportPolicy.supportsVerifiedRanges(probe.etag, probe.lastModified)
        ) {
            // Without a stable validator, parallel ranges could mix bytes from
            // different CDN representations. Use a clean sequential response.
            downloadSequentialWithRetry(url, target, cookie, isCancelled, onProgress, onTransferStats)
            return null
        }
        try {
            downloadRanges(
                url, target, cookie, probe, concurrency, isCancelled,
                onProgress, onTransferStats, writerFactory
            )
            return probe
        } catch (error: BiliHttpException) {
            if (!BiliDownloadRetryPolicy.shouldFallbackToSequential(error.statusCode)) {
                throw error
            }
            // Some CDN nodes allow the one-byte capability probe but reject the
            // subsequent chunk requests. Retry as a complete GET into a separate
            // staging file; only replace the existing checkpoint after full success.
            downloadSequentialWithRetry(
                url, target, cookie, isCancelled, onProgress, onTransferStats
            )
            return null
        }
    }

    private suspend fun probeWithRetry(url: String, cookie: String?): Probe? {
        var lastError: Exception? = null
        for (attempt in 0 until MAX_RANGE_ATTEMPTS) {
            try {
                return probe(url, cookie)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // A CDN may permit complete GETs while rejecting all Range requests.
                // Treat those responses as an unsupported range capability, not a dead URL.
                if (error is BiliHttpException &&
                    BiliDownloadRetryPolicy.shouldFallbackToSequential(error.statusCode)
                ) {
                    return null
                }
                lastError = error
                if (!BiliDownloadRetryPolicy.shouldRetry(error, attempt, MAX_RANGE_ATTEMPTS)) {
                    throw error
                }
                delay(500L * (attempt + 1))
            }
        }
        throw lastError ?: IOException("CDN 探测失败")
    }

    private fun probe(url: String, cookie: String?): Probe? {
        val connection = openConnection(url, cookie).apply {
            setRequestProperty("Range", "bytes=0-0")
        }
        try {
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_OK) return null
            if (status != HttpURLConnection.HTTP_PARTIAL) {
                throw BiliHttpException(status, "CDN 探测", readHttpErrorDetail(connection))
            }
            val contentRange = connection.getHeaderField("Content-Range").orEmpty()
            val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)
                .find(contentRange) ?: throw IOException("CDN 未提供有效的 Content-Range")
            val start = match.groupValues[1].toLong()
            val end = match.groupValues[2].toLong()
            val total = match.groupValues[3].toLong()
            if (start != 0L || end != 0L || total <= 0L) {
                throw IOException("CDN 探测返回了不匹配的字节范围")
            }
            connection.inputStream.use { input ->
                if (input.read() < 0) throw IOException("CDN 返回了空数据")
            }
            return Probe(
                totalBytes = total,
                etag = connection.getHeaderField("ETag").orEmpty(),
                lastModified = connection.getHeaderField("Last-Modified").orEmpty(),
                resourceKey = runCatching {
                    URL(url).let { it.host + it.path }
                }.getOrDefault("")
            )
        } finally {
            releaseConnection(connection)
        }
    }

    private suspend fun downloadRanges(
        url: String,
        target: File,
        cookie: String?,
        probe: Probe,
        concurrency: Int,
        isCancelled: () -> Boolean,
        onProgress: (Int) -> Unit,
        onTransferStats: (Long, Long) -> Unit,
        writerFactory: PositionalFileWriterFactory
    ) = coroutineScope {
        target.parentFile?.mkdirs()
        val mapFile = File(target.absolutePath + ".ranges")
        val metaFile = File(target.absolutePath + ".meta")
        val chunkCountLong = ((probe.totalBytes - 1L) / CHUNK_SIZE) + 1L
        if (chunkCountLong > Int.MAX_VALUE) {
            throw IOException("文件分段数量超过当前设备支持范围")
        }
        val chunkCount = chunkCountLong.toInt()
        val expectedMeta = listOf(
            probe.totalBytes.toString(),
            probe.etag,
            probe.lastModified,
            probe.resourceKey,
            CHUNK_SIZE.toString()
        ).joinToString("\n")

        val targetMatches = target.isFile && target.length() == probe.totalBytes
        val metadataMatches = metaFile.isFile && metaFile.readText() == expectedMeta
        val mapMatches = mapFile.isFile && mapFile.readText().length == chunkCount
        val reusable = TransferCheckpointPolicy.canReuse(
            etag = probe.etag,
            lastModified = probe.lastModified,
            targetMatches = targetMatches,
            metadataMatches = metadataMatches,
            mapMatches = mapMatches
        )

        var reusableCheckpoint = reusable
        val completed = if (reusableCheckpoint) {
            mapFile.readText().map { it == '1' }.toBooleanArray()
        } else {
            BooleanArray(chunkCount)
        }

        if (completed.size != chunkCount) {
            completed.fill(false)
            reusableCheckpoint = false
        }

        val additionalBytes = DownloadTransportPolicy.additionalBytesRequired(
            totalBytes = probe.totalBytes,
            chunkSize = CHUNK_SIZE,
            completed = completed
        )
        val availableBytes = target.parentFile?.usableSpace ?: 0L
        if (!DownloadTransportPolicy.hasEnoughSpace(availableBytes, additionalBytes)) {
            throw IOException(
                "存储空间不足：还需要约 " +
                    BiliDownloadEngine.formatSize(additionalBytes) +
                    "，请清理下载目录后重试"
            )
        }

        if (!reusableCheckpoint) {
            java.io.RandomAccessFile(target, "rw").use { it.setLength(probe.totalBytes) }
            metaFile.writeText(expectedMeta)
            mapFile.writeText("0".repeat(chunkCount))
        }

        val completedBytes = AtomicLong(
            completed.indices.sumOf { index ->
                if (!completed[index]) 0L
                else minOf(CHUNK_SIZE, probe.totalBytes - index.toLong() * CHUNK_SIZE)
            }
        )
        val total = probe.totalBytes
        val inFlightBytes = AtomicLong(0L)
        val lastStatsPublishNanos = AtomicLong(0L)
        fun publishTransferStats(currentBytes: Long, force: Boolean = false) {
            val now = System.nanoTime()
            val previous = lastStatsPublishNanos.get()
            if (force || (now - previous >= 150_000_000L &&
                    lastStatsPublishNanos.compareAndSet(previous, now))
            ) {
                if (force) lastStatsPublishNanos.set(now)
                onProgress(((currentBytes.coerceAtLeast(0L) * 100L) / total)
                    .toInt().coerceIn(0, 99))
                onTransferStats(currentBytes.coerceAtLeast(0L), total)
            }
        }
        val lock = Any()
        val resumedPercent = ((completedBytes.get() * 100L) / total)
            .toInt()
            .coerceIn(0, 99)
        onProgress(resumedPercent)
        onTransferStats(completedBytes.get(), total)

        writerFactory.open(target).use { writer ->
            val effectiveConcurrency = concurrency.coerceIn(1, MAX_RANGE_CONNECTIONS)
            val pendingIndices = completed.indices.filterNot { completed[it] }
            val pendingRanges = ConcurrentLinkedQueue<RangeLease>()
            val outstandingParts = AtomicIntegerArray(chunkCount)
            pendingIndices.forEach { index ->
                outstandingParts.set(index, 1)
                val rangeStart = index.toLong() * CHUNK_SIZE
                val rangeEnd = minOf(total - 1L, rangeStart + CHUNK_SIZE - 1L)
                pendingRanges.add(RangeLease(index, rangeStart, rangeEnd))
            }
            val activeRanges = mutableListOf<RangeLease>()
            val activeRangesLock = Any()
            val concurrencyController = AdaptiveRangeConcurrency(effectiveConcurrency)
            var completedSinceSync = 0
            var transferFailure: Throwable? = null

            // Tail stealing: when workers go idle, split the largest remaining
            // ranges so the final megabytes still use the full connection window.
            // During the main transfer we only steal from ranges that are clearly
            // slow, avoiding needless requests while the queue is still full.
            fun stealRangeTail(): Boolean = synchronized(activeRangesLock) {
                val pendingIsEmpty = pendingRanges.isEmpty()
                val idleWorkers = concurrencyController.currentLimit() - activeRanges.size
                val underutilized = pendingIsEmpty && idleWorkers > 0
                val minimumPartBytes = if (underutilized) 256L * 1024L else 512L * 1024L

                var victim: RangeLease? = null
                if (underutilized) {
                    var largestRemaining = minimumPartBytes * 2L
                    for (candidate in activeRanges) {
                        val remaining = candidate.end - candidate.currentOffset + 1L
                        if (!candidate.connected || remaining < largestRemaining) continue
                        largestRemaining = remaining
                        victim = candidate
                    }
                } else {
                    var longestRemainingSeconds = 3.0
                    for (candidate in activeRanges) {
                        val remaining = candidate.end - candidate.currentOffset + 1L
                        if (!candidate.connected || remaining < 1024L * 1024L) continue
                        val elapsedNanos = (System.nanoTime() - candidate.attemptStartedAtNanos)
                            .coerceAtLeast(1L)
                        val transferred = candidate.transferredBytes.get()
                        val bytesPerSecond = transferred.toDouble() * 1_000_000_000.0 /
                            elapsedNanos.toDouble()
                        val remainingSeconds = if (bytesPerSecond > 0.0) {
                            remaining.toDouble() / bytesPerSecond
                        } else {
                            4.0
                        }
                        if (remainingSeconds > longestRemainingSeconds) {
                            longestRemainingSeconds = remainingSeconds
                            victim = candidate
                        }
                    }
                }
                val slowRange = victim ?: return@synchronized false
                val remaining = slowRange.end - slowRange.currentOffset + 1L
                val tailBytes = remaining / 2L
                if (tailBytes < minimumPartBytes ||
                    remaining - tailBytes < minimumPartBytes
                ) return@synchronized false

                val stolenStart = slowRange.currentOffset + remaining - tailBytes
                val stolenEnd = slowRange.end
                if (stolenStart <= slowRange.currentOffset || stolenStart > stolenEnd) {
                    return@synchronized false
                }
                slowRange.end = stolenStart - 1L
                outstandingParts.incrementAndGet(slowRange.chunkIndex)
                pendingRanges.add(RangeLease(slowRange.chunkIndex, stolenStart, stolenEnd))
                true
            }

            suspend fun transferRange(lease: RangeLease) {
                if (isCancelled()) throw CancellationException("下载已暂停")
                downloadRangeWithRetry(
                    url = url,
                    cookie = cookie,
                    probe = probe,
                    writer = writer,
                    lease = lease,
                    activeRangesLock = activeRangesLock,
                    onConnected = { concurrencyController.onSuccess() },
                    isCancelled = isCancelled,
                    completedBytes = completedBytes,
                    inFlightBytes = inFlightBytes,
                    publishTransferStats = ::publishTransferStats,
                    onRateLimited = { concurrencyController.onThrottle() }
                )
                if (outstandingParts.decrementAndGet(lease.chunkIndex) == 0) {
                    synchronized(lock) {
                        completed[lease.chunkIndex] = true
                        completedSinceSync++
                    }
                }
            }

            try {
                val workerCount = minOf(
                    effectiveConcurrency.toLong(),
                    maxOf(2L, pendingIndices.size.toLong() * 8L)
                ).toInt()
                (0 until workerCount).map { workerId ->
                    async(Dispatchers.IO) {
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            if (workerId >= concurrencyController.currentLimit()) {
                                val noWorkLeft = synchronized(activeRangesLock) {
                                    activeRanges.isEmpty() && pendingRanges.isEmpty()
                                }
                                if (noWorkLeft) break
                                delay(50)
                                continue
                            }
                            val lease = synchronized(activeRangesLock) {
                                pendingRanges.poll()?.also { activeRanges.add(it) }
                            }
                            if (lease == null) {
                                val noWorkLeft = synchronized(activeRangesLock) {
                                    activeRanges.isEmpty() && pendingRanges.isEmpty()
                                }
                                if (noWorkLeft) break
                                if (!stealRangeTail()) delay(25)
                                continue
                            }
                            try {
                                transferRange(lease)
                            } finally {
                                synchronized(activeRangesLock) {
                                    activeRanges.remove(lease)
                                }
                            }
                            stealRangeTail()
                        }
                    }
                }.awaitAll()

                // Commit all remaining completed ranges before reporting 100%.
                synchronized(lock) {
                    if (!writer.sync()) {
                        throw IOException("无法将下载数据同步到磁盘")
                    }
                    mapFile.writeText(
                        completed.joinToString("") { if (it) "1" else "0" }
                    )
                    completedSinceSync = 0
                }
            } catch (error: Throwable) {
                transferFailure = error
                throw error
            } finally {
                // Coroutine cancellation waits for child range jobs to stop before
                // reaching this block. Flush only fully completed ranges so pause
                // and retry retain a truthful, durable checkpoint.
                synchronized(lock) {
                    if (completedSinceSync > 0) {
                        try {
                            if (!writer.sync()) {
                                throw IOException("暂停时无法同步已完成分段")
                            }
                            mapFile.writeText(
                                completed.joinToString("") { if (it) "1" else "0" }
                            )
                            completedSinceSync = 0
                        } catch (checkpointError: Exception) {
                            if (transferFailure == null) throw checkpointError
                        }
                    }
                }
            }
        }

        mapFile.delete()
        metaFile.delete()
        onProgress(100)
    }

    private suspend fun downloadRangeWithRetry(
        url: String,
        cookie: String?,
        probe: Probe,
        writer: PositionalFileWriter,
        lease: RangeLease,
        activeRangesLock: Any,
        onConnected: () -> Unit,
        isCancelled: () -> Boolean,
        completedBytes: AtomicLong,
        inFlightBytes: AtomicLong,
        publishTransferStats: (Long, Boolean) -> Unit,
        onRateLimited: () -> Unit
    ): Long {
        var lastError: Exception? = null

        for (attempt in 0 until MAX_RANGE_ATTEMPTS) {
            val attemptBytes = AtomicLong(0L)
            try {
                // A failed request restarts this lease from its first byte. A stolen
                // suffix is a separate lease and never overlaps this retry.
                val requestEnd = synchronized(activeRangesLock) {
                    lease.currentOffset = lease.start
                    lease.connected = false
                    lease.transferredBytes.set(0L)
                    lease.attemptStartedAtNanos = System.nanoTime()
                    lease.end
                }
                val received = downloadRange(
                    url = url,
                    cookie = cookie,
                    probe = probe,
                    writer = writer,
                    lease = lease,
                    requestEnd = requestEnd,
                    activeRangesLock = activeRangesLock,
                    onConnected = onConnected,
                    isCancelled = isCancelled
                ) { bytes ->
                    attemptBytes.addAndGet(bytes)
                    inFlightBytes.addAndGet(bytes)
                    val current = (completedBytes.get() + inFlightBytes.get()).coerceAtLeast(0L)
                    publishTransferStats(current, false)
                }
                val expectedAfterStealing = synchronized(activeRangesLock) {
                    lease.end - lease.start + 1L
                }
                if (received != expectedAfterStealing) {
                    throw RetryableDownloadException(
                        "分段长度不匹配：$received / $expectedAfterStealing"
                    )
                }

                inFlightBytes.addAndGet(-attemptBytes.get())
                completedBytes.addAndGet(received)
                val current = (completedBytes.get() + inFlightBytes.get()).coerceAtLeast(0L)
                publishTransferStats(current, true)
                return received
            } catch (cancelled: CancellationException) {
                inFlightBytes.addAndGet(-attemptBytes.get())
                throw cancelled
            } catch (error: Exception) {
                inFlightBytes.addAndGet(-attemptBytes.get())
                val current = (completedBytes.get() + inFlightBytes.get()).coerceAtLeast(0L)
                publishTransferStats(current, true)
                lastError = error
                lease.connected = false
                val status = BiliDownloadRetryPolicy.httpStatus(error)
                if (status == 429 || status == 503 || status == 509) onRateLimited()
                if (!BiliDownloadRetryPolicy.shouldRetry(error, attempt, MAX_RANGE_ATTEMPTS)) {
                    throw error
                }
                delay(500L * (attempt + 1))
            }
        }
        throw lastError ?: IOException("CDN 分段下载失败")
    }

    private suspend fun downloadRange(
        url: String,
        cookie: String?,
        probe: Probe,
        writer: PositionalFileWriter,
        lease: RangeLease,
        requestEnd: Long,
        activeRangesLock: Any,
        onConnected: () -> Unit,
        isCancelled: () -> Boolean,
        onBytes: (Long) -> Unit
    ): Long = withContext(Dispatchers.IO) {
        val start = lease.start
        val connection = openConnection(url, cookie).apply {
            setRequestProperty("Range", "bytes=$start-$requestEnd")
            val validator = DownloadTransportPolicy.ifRangeValidator(
                probe.etag,
                probe.lastModified
            )
            if (validator.isNotBlank()) setRequestProperty("If-Range", validator)
        }
        try {
            val status = connection.responseCode
            if (status != HttpURLConnection.HTTP_PARTIAL) {
                throw BiliHttpException(status, "CDN 分段请求", readHttpErrorDetail(connection))
            }
            val range = connection.getHeaderField("Content-Range").orEmpty()
            val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+)""", RegexOption.IGNORE_CASE)
                .find(range) ?: throw IOException("CDN 未提供有效的分段范围")
            val actualStart = match.groupValues[1].toLong()
            val actualEnd = match.groupValues[2].toLong()
            val actualTotal = match.groupValues[3].toLong()
            if (actualStart != start || actualEnd != requestEnd || actualTotal != probe.totalBytes) {
                throw IOException("CDN 返回了不匹配的分段范围")
            }
            if (!DownloadTransportPolicy.responseMatchesValidator(
                    expectedEtag = probe.etag,
                    expectedLastModified = probe.lastModified,
                    responseEtag = connection.getHeaderField("ETag").orEmpty(),
                    responseLastModified = connection.getHeaderField("Last-Modified").orEmpty()
                )
            ) {
                throw IOException("CDN 文件版本在下载期间发生变化，已停止合并不同版本的数据")
            }
            // Expand the worker window as soon as the CDN accepts a validated
            // range connection; do not wait for the entire chunk to finish.
            lease.connected = true
            onConnected()

            var offset = start
            var received = 0L
            val buffer = ByteArray(BUFFER_SIZE)
            connection.inputStream.use { input ->
                while (true) {
                    if (isCancelled()) throw CancellationException("下载已取消")
                    val currentEnd = synchronized(activeRangesLock) { lease.end }
                    val remaining = currentEnd - offset + 1L
                    if (remaining <= 0L) break
                    val count = input.read(
                        buffer,
                        0,
                        minOf(buffer.size.toLong(), remaining).toInt()
                    )
                    if (count < 0) throw RetryableDownloadException("分段连接提前结束")
                    if (count == 0) continue
                    val block = if (count == buffer.size) buffer else buffer.copyOf(count)
                    val written = writer.writeAt(offset, block)
                    if (written != count) {
                        throw IOException("本地分段写入失败（$written）")
                    }
                    offset += count
                    received += count
                    synchronized(activeRangesLock) {
                        lease.currentOffset = offset
                    }
                    lease.transferredBytes.addAndGet(count.toLong())
                    onBytes(count.toLong())
                }
            }
            received
        } finally {
            releaseConnection(connection)
        }
    }

    private suspend fun downloadSequentialWithRetry(
        url: String,
        target: File,
        cookie: String?,
        isCancelled: () -> Boolean,
        onProgress: (Int) -> Unit,
        onTransferStats: (Long, Long) -> Unit
    ) {
        val staging = File(target.absolutePath + ".sequential")
        var lastError: Exception? = null
        for (attempt in 0 until MAX_SEQUENTIAL_ATTEMPTS) {
            if (isCancelled()) throw CancellationException("下载已取消")
            // Keep the incomplete full-GET response as a resume checkpoint. The next
            // GET verifies the local prefix before appending, even when Range is absent.
            try {
                downloadSequential(url, staging, cookie, isCancelled, onProgress, onTransferStats)
                promoteCompletedFile(staging, target)
                File(target.absolutePath + ".ranges").delete()
                File(target.absolutePath + ".meta").delete()
                return
            } catch (cancelled: CancellationException) {
                // The staging file is intentionally retained for the next worker run.
                throw cancelled
            } catch (error: Exception) {
                lastError = error
                if (!BiliDownloadRetryPolicy.shouldRetry(error, attempt, MAX_SEQUENTIAL_ATTEMPTS)) {
                    throw error
                }
                delay(750L * (attempt + 1))
            }
        }
        throw lastError ?: IOException("顺序下载失败")
    }

    private fun promoteCompletedFile(staging: File, target: File) {
        if (!staging.isFile || staging.length() <= 0L) {
            throw IOException("顺序下载的临时文件为空")
        }
        try {
            java.nio.file.Files.move(
                staging.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
            java.nio.file.Files.move(
                staging.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING
            )
        } catch (error: Exception) {
            throw IOException("无法安全替换已下载文件", error)
        }
    }

    private fun downloadSequential(
        url: String,
        target: File,
        cookie: String?,
        isCancelled: () -> Boolean,
        onProgress: (Int) -> Unit,
        onTransferStats: (Long, Long) -> Unit
    ) {
        val connection = openConnection(url, cookie)
        var restartFromBeginning = false
        try {
            val status = connection.responseCode
            // A 206 response is only a partial representation and must never be
            // published as a complete video, even if Content-Length matches its body.
            if (status != HttpURLConnection.HTTP_OK) {
                throw BiliHttpException(status, "完整文件下载请求", readHttpErrorDetail(connection))
            }
            val total = connection.contentLengthLong
            target.parentFile?.mkdirs()
            val existingLength = target.takeIf { it.isFile }?.length() ?: 0L
            ensureSequentialStorage(target, total, existingLength)

            connection.inputStream.use { input ->
                var compared = 0L
                var prefixMatches = true
                if (existingLength > 0L) {
                    // A no-Range CDN requires a full GET. Verify the already-downloaded
                    // prefix locally, without writing a second copy of a potentially
                    // multi-gigabyte partial file. If it differs, restart from byte zero
                    // on a fresh GET so different representations are never concatenated.
                    target.inputStream().buffered().use { existing ->
                        val remoteBuffer = ByteArray(BUFFER_SIZE)
                        val existingBuffer = ByteArray(BUFFER_SIZE)
                        while (compared < existingLength) {
                            if (isCancelled()) throw CancellationException("下载已暂停")
                            val count = input.read(
                                remoteBuffer,
                                0,
                                minOf(
                                    BUFFER_SIZE.toLong(),
                                    existingLength - compared
                                ).toInt()
                            )
                            if (count < 0) {
                                prefixMatches = false
                                break
                            }
                            if (count == 0) continue

                            var existingRead = 0
                            while (existingRead < count) {
                                val read = existing.read(
                                    existingBuffer,
                                    existingRead,
                                    count - existingRead
                                )
                                if (read < 0) {
                                    prefixMatches = false
                                    break
                                }
                                if (read > 0) existingRead += read
                            }
                            if (prefixMatches && !remoteBuffer
                                    .copyOfRange(0, count)
                                    .contentEquals(existingBuffer.copyOfRange(0, count))
                            ) {
                                prefixMatches = false
                            }
                            compared += count
                            // Prefix verification is re-reading already-downloaded bytes.
                            // Keep the saved progress stable until the prefix is confirmed;
                            // appendSequentialResponse then reports from the durable offset.
                            if (!prefixMatches) break
                        }
                    }
                }

                if (prefixMatches && compared == existingLength) {
                    val copied = appendSequentialResponse(
                        input = input,
                        target = target,
                        append = true,
                        startingBytes = existingLength,
                        totalBytes = total,
                        isCancelled = isCancelled,
                        onProgress = onProgress,
                        onTransferStats = onTransferStats
                    )
                    validateSequentialLength(copied, total)
                } else {
                    restartFromBeginning = true
                }
            }
        } finally {
            releaseConnection(connection)
        }

        if (restartFromBeginning) {
            // The old checkpoint belongs to a different representation. Download a
            // new complete response into the same staging file, truncating only after
            // the replacement request has returned a valid HTTP 200 response.
            downloadSequentialFromStart(
                url = url,
                target = target,
                cookie = cookie,
                isCancelled = isCancelled,
                onProgress = onProgress,
                onTransferStats = onTransferStats
            )
        }

        File(target.absolutePath + ".ranges").delete()
        File(target.absolutePath + ".meta").delete()
        onProgress(100)
    }

    private fun downloadSequentialFromStart(
        url: String,
        target: File,
        cookie: String?,
        isCancelled: () -> Boolean,
        onProgress: (Int) -> Unit,
        onTransferStats: (Long, Long) -> Unit
    ) {
        if (isCancelled()) throw CancellationException("下载已暂停")
        val connection = openConnection(url, cookie)
        try {
            val status = connection.responseCode
            if (status != HttpURLConnection.HTTP_OK) {
                throw BiliHttpException(status, "完整文件重新下载请求", readHttpErrorDetail(connection))
            }
            val total = connection.contentLengthLong
            val existingLength = target.takeIf { it.isFile }?.length() ?: 0L
            ensureSequentialStorage(target, total, existingLength)
            connection.inputStream.use { input ->
                val copied = appendSequentialResponse(
                    input = input,
                    target = target,
                    append = false,
                    startingBytes = 0L,
                    totalBytes = total,
                    isCancelled = isCancelled,
                    onProgress = onProgress,
                    onTransferStats = onTransferStats
                )
                validateSequentialLength(copied, total)
            }
        } finally {
            releaseConnection(connection)
        }
    }

    private fun ensureSequentialStorage(target: File, totalBytes: Long, existingBytes: Long) {
        if (totalBytes <= 0L) return
        val additionalBytes = (totalBytes - existingBytes).coerceAtLeast(0L)
        val availableBytes = target.parentFile?.usableSpace ?: 0L
        if (!DownloadTransportPolicy.hasEnoughSpace(availableBytes, additionalBytes)) {
            throw IOException(
                "存储空间不足：还需要约 " +
                    BiliDownloadEngine.formatSize(additionalBytes) +
                    "，请清理下载目录后重试"
            )
        }
    }

    private fun appendSequentialResponse(
        input: java.io.InputStream,
        target: File,
        append: Boolean,
        startingBytes: Long,
        totalBytes: Long,
        isCancelled: () -> Boolean,
        onProgress: (Int) -> Unit,
        onTransferStats: (Long, Long) -> Unit
    ): Long {
        var copied = startingBytes
        onTransferStats(copied, totalBytes)
        if (totalBytes > 0L) {
            onProgress(((copied * 100L) / totalBytes).toInt().coerceIn(0, 99))
        }

        FileOutputStream(target, append).use { fileOutput ->
            val output = fileOutput.buffered()
            val buffer = ByteArray(BUFFER_SIZE)
            var lastPercent = if (totalBytes > 0L) {
                ((copied * 100L) / totalBytes).toInt().coerceIn(0, 99)
            } else {
                -1
            }
            try {
                while (true) {
                    if (isCancelled()) throw CancellationException("下载已暂停")
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    output.write(buffer, 0, count)
                    copied += count
                    onTransferStats(copied, totalBytes)
                    if (totalBytes > 0L) {
                        val percent = ((copied * 100L) / totalBytes).toInt().coerceIn(0, 99)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent)
                        }
                    }
                }
            } finally {
                // A pause or socket failure must leave a durable local checkpoint.
                output.flush()
                fileOutput.fd.sync()
            }
        }
        return copied
    }

    private fun validateSequentialLength(copied: Long, total: Long) {
        if (copied == 0L) throw IOException("下载到的文件为空")
        if (total > 0L && copied != total) {
            throw RetryableDownloadException("下载长度不匹配：$copied / $total 字节")
        }
    }

    /**
     * Close response streams but do not explicitly disconnect the HttpURLConnection.
     * Fully consumed HTTP/1.1 responses can therefore return their socket to the
     * platform keep-alive pool for the next CDN range request.
     */
    private fun releaseConnection(connection: HttpURLConnection) {
        runCatching { connection.errorStream?.close() }
        runCatching { connection.inputStream.close() }
    }

    /** Read a short CDN error response so an HTTP 403 is actionable in task details. */
    private fun readHttpErrorDetail(connection: HttpURLConnection): String {
        val body = runCatching {
            connection.errorStream?.use { stream ->
                val buffer = ByteArray(512)
                val count = stream.read(buffer)
                if (count > 0) String(buffer, 0, count, Charsets.UTF_8) else ""
            }.orEmpty()
        }.getOrDefault("")
        val normalized = body.replace(Regex("\\s+"), " ").trim()
        if (normalized.isNotBlank()) return normalized.take(240)
        val contentType = connection.getHeaderField("Content-Type").orEmpty()
        val server = connection.getHeaderField("Server").orEmpty()
        return listOf(contentType, server).filter(String::isNotBlank).joinToString(" · ").take(120)
    }

    private fun openConnection(url: String, cookie: String?): HttpURLConnection {
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 45_000
            instanceFollowRedirects = true
            // Keep CDN probing and real media transfer on the same BVD-style
            // request profile, including the public visitor-cookie fallback.
            BiliCdnRequestPolicy.configure(this, cookie)
        }
    }
}