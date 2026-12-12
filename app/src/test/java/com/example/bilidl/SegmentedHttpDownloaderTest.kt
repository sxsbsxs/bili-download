package com.example.bilidl

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class SegmentedHttpDownloaderTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun reusesCompletedRawStreamOnTheNextPassWithoutContactingTheCdn() = runBlocking {
        val bytes = payload(CHUNK_SIZE + 7_321)
        LocalRangeServer(payload = bytes, etag = "\"stable-stream\"").use { server ->
            val target = File(temporaryFolder.root, "completed-stream.bin")
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )
            val requestCountAfterDownload = server.requests.size
            assertTrue(File(target.absolutePath + ".complete").isFile)

            var resumedProgress = -1
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { resumedProgress = it },
                writerFactory = TestFileWriterFactory
            )

            assertEquals(100, resumedProgress)
            // Revalidate ETag/size with one tiny probe; do not fetch media ranges again.
            assertEquals(requestCountAfterDownload + 1, server.requests.size)
            assertEquals("bytes=0-0", server.ranges.last())
            assertArrayEquals(bytes, target.readBytes())
        }
    }

    @Test
    fun exitsIdleWorkersWhenLargeConnectionPresetHasOnlyOneSmallRange() = runBlocking {
        val bytes = payload(256 * 1024)
        LocalRangeServer(payload = bytes, etag = "\"small-high-concurrency\"").use { server ->
            val target = File(temporaryFolder.root, "small-high-concurrency.bin")
            withTimeout(10_000) {
                SegmentedHttpDownloader.download(
                    urls = listOf(server.url),
                    target = target,
                    cookie = null,
                    concurrency = 256,
                    isCancelled = { false },
                    onProgress = { _ -> },
                    writerFactory = TestFileWriterFactory
                )
            }
            assertArrayEquals(bytes, target.readBytes())
        }
    }

    @Test
    fun stealsTheTailOfASlowRangeWithoutCorruptingTheOutput() = runBlocking {
        val bytes = payload(CHUNK_SIZE * 2)
        val slowRange = "bytes=$CHUNK_SIZE-${CHUNK_SIZE * 2 - 1}"
        LocalRangeServer(
            payload = bytes,
            etag = "\"tail-steal\"",
            delayedRange = slowRange,
            slowRangeDelayMs = 3_500
        ).use { server ->
            val target = File(temporaryFolder.root, "tail-steal.bin")
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(bytes, target.readBytes())
            assertTrue(
                "Expected a second worker to request a suffix of the slow range: ${server.ranges}",
                server.ranges.any { it.startsWith("bytes=${CHUNK_SIZE + CHUNK_SIZE / 2}-") }
            )
        }
    }

    @Test
    fun syncsAllCompletedRangesOnceAfterSuccessfulTransfer() = runBlocking {
        // Four full 4 MiB ranges verify the durable batch-sync path.
        val bytes = payload(CHUNK_SIZE * 4)
        val writerFactory = CountingFileWriterFactory()
        LocalRangeServer(payload = bytes, etag = "\"sync-once\"").use { server ->
            val target = File(temporaryFolder.root, "sync-once.bin")
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 4,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = writerFactory
            )
            assertEquals(CHUNK_SIZE.toLong() * 4L, target.length())
            assertEquals(1, writerFactory.syncCount.get())
        }
    }

    @Test
    fun syncsCompletedRangesAndPersistsCheckpointWhenPaused() = runBlocking {
        val bytes = payload(CHUNK_SIZE * 2)
        val writerFactory = CountingFileWriterFactory()
        val paused = AtomicBoolean(false)
        LocalRangeServer(payload = bytes, etag = "\"pause-sync\"").use { server ->
            val target = File(temporaryFolder.root, "pause-sync.bin")
            val failure = runCatching {
                SegmentedHttpDownloader.download(
                    urls = listOf(server.url),
                    target = target,
                    cookie = null,
                    concurrency = 1,
                    isCancelled = {
                        // Cancel as soon as the local server has received the second
                        // media-range request. This is deterministic and does not rely
                        // on throttled transfer-stat callbacks or network timing.
                        server.ranges.count { it != "bytes=0-0" } >= 2
                    },
                    onProgress = { _ -> },
                    writerFactory = writerFactory
                )
            }.exceptionOrNull()

            assertTrue("Expected the transfer to pause", failure != null)
            assertEquals(1, writerFactory.syncCount.get())
            assertEquals("10", File(target.absolutePath + ".ranges").readText())
            assertEquals(CHUNK_SIZE.toLong() * 2L, target.length())
        }
    }

    @Test
    fun doesNotReuseCompletedStreamWhenSameUrlServesDifferentBytesWithSameLength() = runBlocking {
        val firstBytes = payload(256 * 1024)
        val replacementBytes = payload(256 * 1024) { index -> ((index * 23 + 7) % 251).toByte() }
        LocalRangeServer(payload = firstBytes, etag = "\"first-version\"").use { server ->
            val target = File(temporaryFolder.root, "same-url-new-version.bin")
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )
            assertArrayEquals(firstBytes, target.readBytes())

            server.replaceResource(replacementBytes, "\"second-version\"")
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(replacementBytes, target.readBytes())
            assertTrue(server.ranges.count { it == "bytes=0-0" } >= 2)
            assertTrue(server.ranges.count { it == "bytes=0-" + (replacementBytes.lastIndex) } >= 1)
        }
    }

    @Test
    fun doesNotReuseCompletedStreamForADifferentSource() = runBlocking {
        val firstBytes = payload(128 * 1024)
        val secondBytes = payload(128 * 1024) { index -> ((index * 17 + 11) % 253).toByte() }
        val target = File(temporaryFolder.root, "source-identity.bin")
        LocalRangeServer(payload = firstBytes, etag = "\"first\"").use { first ->
            SegmentedHttpDownloader.download(
                urls = listOf(first.url),
                target = target,
                cookie = null,
                concurrency = 1,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )
        }
        LocalRangeServer(payload = secondBytes, etag = "\"second\"").use { second ->
            SegmentedHttpDownloader.download(
                urls = listOf(second.url),
                target = target,
                cookie = null,
                concurrency = 1,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )
            assertTrue(second.requests.isNotEmpty())
        }
        assertArrayEquals(secondBytes, target.readBytes())
    }

    @Test
    fun retriesTruncatedRangeAndProducesExactFile() = runBlocking {
        val bytes = payload(CHUNK_SIZE + 32_123)
        LocalRangeServer(
            payload = bytes,
            truncateFirstDataRange = "bytes=0-${CHUNK_SIZE - 1}"
        ).use { server ->
            val target = File(temporaryFolder.root, "retry.bin")
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(bytes, target.readBytes())
            assertTrue(
                "Expected the truncated prefix to be retried: ${server.ranges}",
                server.ranges.count { it == "bytes=0-${CHUNK_SIZE - 1}" } >= 2 ||
                    server.ranges.count {
                        it != "bytes=0-0" && it.startsWith("bytes=0-")
                    } >= 2
            )
            assertFalse(File(target.absolutePath + ".ranges").exists())
            assertFalse(File(target.absolutePath + ".meta").exists())
        }
    }

    @Test
    fun resumesOnlyChunksWhoseValidatorStillMatches() = runBlocking {
        val bytes = payload(CHUNK_SIZE + 9_777)
        LocalRangeServer(payload = bytes, etag = "\"stable\"").use { server ->
            val target = seedFirstChunk(
                "resume.bin", server.url, bytes, etag = "\"stable\""
            )
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(bytes, target.readBytes())
            assertEquals(0, server.ranges.count { it == "bytes=0-${CHUNK_SIZE - 1}" })
            assertTrue(server.ranges.contains("bytes=$CHUNK_SIZE-${bytes.lastIndex}"))
        }
    }

    @Test
    fun persistsEachFinishedRangeBeforeTheNextRangeStarts() = runBlocking {
        val bytes = payload(CHUNK_SIZE + 21_777)
        LocalRangeServer(payload = bytes).use { server ->
            val target = File(temporaryFolder.root, "per-range-checkpoint.bin")
            try {
                SegmentedHttpDownloader.download(
                    urls = listOf(server.url),
                    target = target,
                    cookie = null,
                    concurrency = 1,
                    isCancelled = {
                        server.ranges.count { it != "bytes=0-0" } >= 2
                    },
                    onProgress = { _ -> },
                    writerFactory = TestFileWriterFactory
                )
                throw AssertionError("Expected cancellation after the first completed range")
            } catch (_: kotlinx.coroutines.CancellationException) {
                // Expected.
            }

            assertEquals("10", File(target.absolutePath + ".ranges").readText())

            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 1,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(bytes, target.readBytes())
            assertEquals(1, server.ranges.count { it == "bytes=0-${CHUNK_SIZE - 1}" })
        }
    }

    @Test
    fun sequentialPauseDoesNotOverwriteExistingTargetAndRetryCompletesSafely() = runBlocking {
        val bytes = payload(768 * 1024)
        val original = "previous partial download".toByteArray()
        LocalRangeServer(payload = bytes, ignoreRanges = true).use { server ->
            val target = File(temporaryFolder.root, "sequential-preserved.bin")
            target.writeBytes(original)
            val staging = File(target.absolutePath + ".sequential")

            try {
                SegmentedHttpDownloader.download(
                    urls = listOf(server.url),
                    target = target,
                    cookie = null,
                    concurrency = 1,
                    isCancelled = { staging.isFile && staging.length() > 0L },
                    onProgress = { _ -> },
                    writerFactory = TestFileWriterFactory
                )
                throw AssertionError("Expected cancellation during the full GET")
            } catch (_: kotlinx.coroutines.CancellationException) {
                // Expected.
            }

            assertArrayEquals(original, target.readBytes())
            assertTrue(staging.isFile)
            val checkpointBytes = staging.length()
            assertTrue(checkpointBytes in 1L until bytes.size.toLong())

            val resumedProgress = CopyOnWriteArrayList<Int>()
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 1,
                isCancelled = { false },
                onProgress = { resumedProgress += it },
                writerFactory = TestFileWriterFactory
            )

            assertTrue(
                "Resume progress should start beyond zero; got $resumedProgress",
                resumedProgress.firstOrNull { it > 0 }?.let { it >= (checkpointBytes * 100 / bytes.size).toInt() } == true
            )
            assertArrayEquals(bytes, target.readBytes())
            assertFalse(staging.exists())
        }
    }

    @Test
    fun sequentialResumeReplacesCheckpointWhenTheRemotePrefixChanged() = runBlocking {
        val firstBytes = payload(768 * 1024)
        val nextBytes = payload(768 * 1024) { index -> ((index * 19 + 23) % 251).toByte() }
        LocalRangeServer(payload = firstBytes, ignoreRanges = true).use { server ->
            val target = File(temporaryFolder.root, "sequential-changed-resource.bin")
            val staging = File(target.absolutePath + ".sequential")

            try {
                SegmentedHttpDownloader.download(
                    urls = listOf(server.url),
                    target = target,
                    cookie = null,
                    concurrency = 1,
                    isCancelled = { staging.isFile && staging.length() > 0L },
                    onProgress = { _ -> },
                    writerFactory = TestFileWriterFactory
                )
                throw AssertionError("Expected cancellation during the full GET")
            } catch (_: kotlinx.coroutines.CancellationException) {
                // Expected; the partial response is retained as a checkpoint.
            }

            assertTrue(staging.isFile)
            assertTrue(staging.length() > 0L)
            server.replacePayload(nextBytes)

            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 1,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(nextBytes, target.readBytes())
            assertFalse(staging.exists())
        }
    }

    @Test
    fun changedEtagInvalidatesOldCheckpointAndRedownloadsEveryChunk() = runBlocking {
        val bytes = payload(CHUNK_SIZE + 4_321)
        LocalRangeServer(payload = bytes, etag = "\"new-representation\"").use { server ->
            val target = seedFirstChunk(
                "changed-etag.bin", server.url, bytes, etag = "\"old-representation\""
            )
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(bytes, target.readBytes())
            assertTrue(server.ranges.contains("bytes=0-${CHUNK_SIZE - 1}"))
        }
    }

    @Test
    fun fallsBackToSequentialWhenServerIgnoresRangeHeader() = runBlocking {
        val bytes = payload(192 * 1024)
        LocalRangeServer(payload = bytes, ignoreRanges = true).use { server ->
            val target = File(temporaryFolder.root, "sequential.bin")
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 4,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(bytes, target.readBytes())
            assertTrue(server.ranges.contains("bytes=0-0"))
            assertTrue(server.ranges.any { it.isEmpty() })
        }
    }

    @Test
    fun fallsBackToSequentialGetWhenCdnReturnsFullResponseForAChunk() = runBlocking {
        val bytes = payload(CHUNK_SIZE + 12_345)
        LocalRangeServer(payload = bytes, ignoreRangesAfterProbe = true).use { server ->
            val target = File(temporaryFolder.root, "range-ignored-after-probe.bin")
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(bytes, target.readBytes())
            assertTrue(server.ranges.contains("bytes=0-0"))
            assertTrue(server.ranges.any { it.isEmpty() })
            assertTrue(server.ranges.any { it.startsWith("bytes=") && it != "bytes=0-0" })
        }
    }

    @Test
    fun fallsBackToSequentialGetWhenCdnRejectsSingleByteProbe() = runBlocking {
        val bytes = payload(CHUNK_SIZE + 12_345)
        LocalRangeServer(payload = bytes, rejectSingleByteProbe = true).use { server ->
            val target = File(temporaryFolder.root, "bounded-probe.bin")
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(bytes, target.readBytes())
            assertTrue(server.ranges.contains("bytes=0-0"))
            assertTrue(server.ranges.any { it.isEmpty() })
        }
    }

    @Test
    fun fallsBackToSequentialGetWhenCdnRejectsRangeRequests() = runBlocking {
        val bytes = payload(192 * 1024)
        LocalRangeServer(payload = bytes, rejectRangeRequests = true).use { server ->
            val target = File(temporaryFolder.root, "sequential-after-range-403.bin")
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(bytes, target.readBytes())
            assertTrue(server.ranges.contains("bytes=0-0"))
            assertTrue(server.ranges.any { it.isEmpty() })
        }
    }

    @Test
    fun usesTheConfiguredMobileBilibiliRefererForCdnRequests() = runBlocking {
        val bytes = payload(160 * 1024)
        LocalRangeServer(payload = bytes).use { server ->
            val target = File(temporaryFolder.root, "referer.bin")
            SegmentedHttpDownloader.download(
                urls = listOf(server.url),
                target = target,
                cookie = null,
                concurrency = 2,
                isCancelled = { false },
                onProgress = { _ -> },
                writerFactory = TestFileWriterFactory
            )

            assertArrayEquals(bytes, target.readBytes())
            assertTrue(server.referers.isNotEmpty())
            assertTrue(server.referers.all { it == BiliCdnRequestPolicy.BILIBILI_REFERER })
        }
    }

    @Test
    fun switchesToBackupCdnAfterNonRetryablePrimaryFailure() = runBlocking {
        val bytes = payload(128 * 1024)
        LocalRangeServer(payload = bytes, statusCode = 403).use { rejected ->
            LocalRangeServer(payload = bytes).use { backup ->
                val target = File(temporaryFolder.root, "backup.bin")
                SegmentedHttpDownloader.download(
                    urls = listOf(rejected.url, backup.url),
                    target = target,
                    cookie = null,
                    concurrency = 2,
                    isCancelled = { false },
                    onProgress = { _ -> },
                    writerFactory = TestFileWriterFactory
                )

                assertArrayEquals(bytes, target.readBytes())
                assertTrue(rejected.requests.isNotEmpty())
                assertTrue(backup.requests.isNotEmpty())
            }
        }
    }

    private fun seedFirstChunk(
        name: String,
        url: String,
        payload: ByteArray,
        etag: String
    ): File {
        val target = File(temporaryFolder.root, name)
        RandomAccessFile(target, "rw").use { file ->
            file.setLength(payload.size.toLong())
            file.write(payload, 0, CHUNK_SIZE)
        }
        val parsedUrl = URL(url)
        val resourceKey = parsedUrl.host + parsedUrl.path
        File(target.absolutePath + ".meta").writeText(
            listOf(
                payload.size.toString(),
                etag,
                "",
                resourceKey,
                CHUNK_SIZE.toString()
            ).joinToString("\n")
        )
        File(target.absolutePath + ".ranges").writeText("10")
        return target
    }

    private fun payload(size: Int): ByteArray =
        ByteArray(size) { index -> ((index * 31 + index / 97) % 251).toByte() }

    private fun payload(size: Int, byteAt: (Int) -> Byte): ByteArray =
        ByteArray(size, byteAt)

    private companion object {
        const val CHUNK_SIZE = 4 * 1024 * 1024
    }
}

private object TestFileWriterFactory : PositionalFileWriterFactory {
    override fun open(target: File): PositionalFileWriter {
        val channel = RandomAccessFile(target, "rw").channel
        return object : PositionalFileWriter {
            override fun writeAt(offset: Long, bytes: ByteArray): Int {
                val buffer = ByteBuffer.wrap(bytes)
                var position = offset
                while (buffer.hasRemaining()) {
                    position += channel.write(buffer, position)
                }
                return bytes.size
            }

            override fun sync(): Boolean {
                channel.force(true)
                return true
            }

            override fun close() = channel.close()
        }
    }
}

private class CountingFileWriterFactory : PositionalFileWriterFactory {
    val syncCount = AtomicInteger(0)

    override fun open(target: File): PositionalFileWriter {
        val channel = RandomAccessFile(target, "rw").channel
        return object : PositionalFileWriter {
            override fun writeAt(offset: Long, bytes: ByteArray): Int {
                val buffer = ByteBuffer.wrap(bytes)
                var position = offset
                while (buffer.hasRemaining()) {
                    position += channel.write(buffer, position)
                }
                return bytes.size
            }

            override fun sync(): Boolean {
                syncCount.incrementAndGet()
                channel.force(true)
                return true
            }

            override fun close() = channel.close()
        }
    }
}

/**
 * Tiny local HTTP server used to exercise the real HttpURLConnection range
 * path without touching Bilibili's CDN or requiring native-library loading.
 */
private class LocalRangeServer(
    @Volatile private var payload: ByteArray,
    @Volatile private var etag: String = "\"test-etag\"",
    private val ignoreRanges: Boolean = false,
    private val ignoreRangesAfterProbe: Boolean = false,
    private val statusCode: Int? = null,
    private val truncateFirstDataRange: String? = null,
    private val rejectSingleByteProbe: Boolean = false,
    private val rejectRangeRequests: Boolean = false,
    private val delayedRange: String? = null,
    private val slowRangeDelayMs: Long = 0L
) : Closeable {
    private val server = ServerSocket(0)
    private val running = AtomicBoolean(true)
    private val executor = Executors.newCachedThreadPool()
    private val acceptThread = thread(isDaemon = true, name = "bili-test-http-accept") {
        while (running.get()) {
            try {
                val socket = server.accept()
                executor.execute { handle(socket) }
            } catch (error: IOException) {
                if (running.get()) throw error
            }
        }
    }

    val url: String = "http://127.0.0.1:${server.localPort}/media"
    val ranges = CopyOnWriteArrayList<String>()
    val requests = CopyOnWriteArrayList<String>()
    val referers = CopyOnWriteArrayList<String>()
    val completedDataResponses = AtomicInteger(0)
    private val truncated = AtomicBoolean(false)

    fun replacePayload(value: ByteArray) {
        payload = value
    }

    fun replaceResource(value: ByteArray, validator: String) {
        payload = value
        etag = validator
    }

    private fun handle(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 10_000
            val reader = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            val requestLine = reader.readLine() ?: return
            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                val split = line.indexOf(':')
                if (split > 0) {
                    headers[line.substring(0, split).trim().lowercase()] =
                        line.substring(split + 1).trim()
                }
            }

            val range = headers["range"].orEmpty()
            ranges += range
            requests += requestLine
            referers += headers["referer"].orEmpty()
            val output = client.getOutputStream()
            if (statusCode != null) {
                val body = "test error".toByteArray()
                output.write(
                    ("HTTP/1.1 $statusCode Test Error\r\n" +
                        "Content-Length: ${body.size}\r\n" +
                        "Connection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1)
                )
                output.write(body)
                output.flush()
                return
            }

            if (rejectRangeRequests && range.isNotBlank()) {
                val body = "range requests are not supported".toByteArray()
                output.write(
                    ("HTTP/1.1 403 Forbidden\r\n" +
                        "Content-Length: ${body.size}\r\n" +
                        "Connection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1)
                )
                output.write(body)
                output.flush()
                return
            }

            if (rejectSingleByteProbe && range == "bytes=0-0") {
                val body = "tiny probe ranges are not supported".toByteArray()
                output.write(
                    ("HTTP/1.1 403 Forbidden\r\n" +
                        "Content-Length: ${body.size}\r\n" +
                        "Connection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1)
                )
                output.write(body)
                output.flush()
                return
            }

            val match = Regex("bytes=(\\d+)-(\\d+)", RegexOption.IGNORE_CASE).matchEntire(range)
            val useRange = !ignoreRanges && match != null &&
                !(ignoreRangesAfterProbe && range != "bytes=0-0")
            val start = if (useRange) match!!.groupValues[1].toInt() else 0
            val requestedEnd = if (useRange) match!!.groupValues[2].toInt() else payload.lastIndex
            if (start !in payload.indices || requestedEnd < start) {
                output.write(
                    "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                        .toByteArray(Charsets.ISO_8859_1)
                )
                output.flush()
                return
            }
            // Servers may clamp a requested end beyond EOF to the final byte.
            val end = minOf(requestedEnd, payload.lastIndex)

            val body = payload.copyOfRange(start, end + 1)
            val code = if (useRange) 206 else 200
            val response = buildString {
                append("HTTP/1.1 $code ")
                append(if (useRange) "Partial Content" else "OK")
                append("\r\nContent-Length: ${body.size}\r\n")
                append("ETag: $etag\r\n")
                if (useRange) append("Content-Range: bytes $start-$end/${payload.size}\r\n")
                append("Accept-Ranges: bytes\r\n")
                append("Connection: close\r\n\r\n")
            }
            output.write(response.toByteArray(Charsets.ISO_8859_1))
            output.flush()
            if (range == delayedRange && slowRangeDelayMs > 0L) {
                Thread.sleep(slowRangeDelayMs)
            }

            val shouldTruncate = truncateFirstDataRange != null &&
                range == truncateFirstDataRange &&
                ranges.count { it == range } == 1 &&
                truncated.compareAndSet(false, true)
            if (shouldTruncate) {
                output.write(body, 0, minOf(body.size, 64 * 1024))
                output.flush()
                client.shutdownOutput()
            } else {
                output.write(body)
                output.flush()
                if (body.size > 1) completedDataResponses.incrementAndGet()
            }
        }
    }

    override fun close() {
        running.set(false)
        server.close()
        executor.shutdownNow()
        acceptThread.join(1_000)
    }
}