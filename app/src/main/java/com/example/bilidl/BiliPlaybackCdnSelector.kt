package com.example.bilidl

import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit

internal data class BiliPlaybackCdnSample(
    val url: String,
    val bytes: Int,
    val elapsedNanos: Long
)

internal data class BiliPlaybackCandidate(
    val videoUrl: String? = null,
    val audioUrl: String? = null,
    val directUrl: String? = null
)

internal object BiliPlaybackRetryPolicy {
    fun shouldTryNext(errorCodeName: String, nextIndex: Int, candidateCount: Int): Boolean =
        errorCodeName.startsWith("ERROR_CODE_IO_") && nextIndex in 1 until candidateCount
}

internal object BiliPlaybackCdnPolicy {
    fun isRejectedProbeContentType(contentType: String?): Boolean {
        val normalized = contentType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            .orEmpty()
        return normalized.startsWith("text/") ||
            normalized.contains("html") ||
            normalized.contains("json") ||
            normalized.contains("xml")
    }

    fun rank(
        originalUrls: List<String>,
        samples: List<BiliPlaybackCdnSample>
    ): List<String> {
        val candidates = originalUrls.distinct()
        val ranked = samples.asSequence()
            .filter { it.bytes > 0 && it.url in candidates }
            .sortedByDescending {
                it.bytes.toDouble() / it.elapsedNanos.coerceAtLeast(1L)
            }
            .map { it.url }
            .toList()
        return (ranked + candidates).distinct()
    }

    fun orderAudioForVideo(videoUrl: String?, audioUrls: List<String>): List<String> {
        val candidates = audioUrls.distinct()
        val videoHost = videoUrl?.let(::hostOf)?.takeIf { it.isNotBlank() } ?: return candidates
        val matching = candidates.filter { hostOf(it) == videoHost }
        return (matching + candidates).distinct()
    }

    fun probeCandidateUrls(
        source: BiliPlaySource,
        maxCandidates: Int = 4
    ): List<String> = buildList {
        source.videoUrls.distinct().firstOrNull()?.let(::add)
        source.audioUrls.distinct().firstOrNull()?.let(::add)
        source.videoUrls.distinct().getOrNull(1)?.let(::add)
        source.audioUrls.distinct().getOrNull(1)?.let(::add)
        source.directUrls.distinct().forEach { add(it) }
    }.distinct().take(maxCandidates.coerceAtLeast(0))

    fun fallbackCandidates(
        source: BiliPlaySource,
        maxCandidates: Int = 8
    ): List<BiliPlaybackCandidate> {
        val videos = source.videoUrls.distinct()
        if (videos.isNotEmpty()) {
            val audios = source.audioUrls.distinct()
            val audioOptions = videos.map { video ->
                video to orderAudioForVideo(video, audios)
            }
            val primaryPairs = audioOptions.map { (video, options) ->
                BiliPlaybackCandidate(videoUrl = video, audioUrl = options.firstOrNull())
            }
            val alternateAudioPairs = audioOptions.flatMap { (video, options) ->
                options.drop(1).map { audio ->
                    BiliPlaybackCandidate(videoUrl = video, audioUrl = audio)
                }
            }
            val directFallbacks = source.directUrls.distinct().map { url ->
                BiliPlaybackCandidate(directUrl = url)
            }
            return (primaryPairs + alternateAudioPairs + directFallbacks)
                .distinctBy { it.videoUrl to it.audioUrl to it.directUrl }
                .take(maxCandidates.coerceAtLeast(1))
        }
        return source.directUrls.distinct()
            .take(maxCandidates.coerceAtLeast(1))
            .map { url -> BiliPlaybackCandidate(directUrl = url) }
    }

    private fun hostOf(value: String): String =
        runCatching { URL(value).host.lowercase() }.getOrDefault("")
}

/**
 * Chooses the initial CDN route with small, bounded probes.
 *
 * Only Referer and User-Agent are applied to media endpoints. Account cookies
 * are reserved for Bilibili playurl API requests and never enter this selector.
 * Failed/unsupported probes keep the server-provided URL order as fallback.
 */
internal object BiliPlaybackCdnSelector {
    private const val SAMPLE_BYTES = 64 * 1024
    private const val CONNECT_TIMEOUT_MS = 1_800
    private const val READ_TIMEOUT_MS = 1_800
    private const val TOTAL_PROBE_BUDGET_MS = 2_300L
    private const val MAX_PROBES = 4

    fun rankSource(
        source: BiliPlaySource,
        mediaHeaders: Map<String, String>
    ): BiliPlaySource {
        val videoUrls = source.videoUrls.distinct()
        val audioUrls = source.audioUrls.distinct()
        val directUrls = source.directUrls.distinct()
        val probeUrls = BiliPlaybackCdnPolicy.probeCandidateUrls(source, MAX_PROBES)

        if (probeUrls.size < 2) return source

        val samples = probeCandidates(probeUrls, mediaHeaders)
        val rankedVideo = BiliPlaybackCdnPolicy.rank(videoUrls, samples)
        val rankedAudio = BiliPlaybackCdnPolicy.rank(audioUrls, samples)
        val alignedAudio = BiliPlaybackCdnPolicy.orderAudioForVideo(
            rankedVideo.firstOrNull(),
            rankedAudio
        )
        val rankedDirect = BiliPlaybackCdnPolicy.rank(directUrls, samples)

        return source.copy(
            videoUrls = rankedVideo,
            audioUrls = alignedAudio,
            directUrls = rankedDirect
        )
    }

    private fun probeCandidates(
        urls: List<String>,
        headers: Map<String, String>
    ): List<BiliPlaybackCdnSample> {
        if (urls.isEmpty()) return emptyList()
        val executor = Executors.newFixedThreadPool(minOf(urls.size, MAX_PROBES))
        val completion = ExecutorCompletionService<BiliPlaybackCdnSample>(executor)
        val futures: List<Future<BiliPlaybackCdnSample>> = urls.map { url ->
            completion.submit(Callable { probeOne(url, headers) })
        }
        val deadline = System.nanoTime() +
            TimeUnit.MILLISECONDS.toNanos(TOTAL_PROBE_BUDGET_MS)
        val results = ArrayList<BiliPlaybackCdnSample>(urls.size)
        try {
            var received = 0
            while (received < futures.size) {
                val remaining = deadline - System.nanoTime()
                if (remaining <= 0L) break
                val completed = completion.poll(remaining, TimeUnit.NANOSECONDS) ?: break
                received++
                try {
                    results += completed.get()
                } catch (_: ExecutionException) {
                    // An individual CDN failure is not a reason to block playback.
                } catch (_: java.util.concurrent.CancellationException) {
                    // A timed-out probe is ignored; original URLs remain as fallback.
                }
            }
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            futures.forEach { if (!it.isDone) it.cancel(true) }
            executor.shutdownNow()
        }
        return results
    }

    private fun probeOne(
        url: String,
        headers: Map<String, String>
    ): BiliPlaybackCdnSample {
        val startedAt = System.nanoTime()
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Range", "bytes=0-${SAMPLE_BYTES - 1}")
                setRequestProperty("Accept-Encoding", "identity")
                // Defensively allow only non-credential media headers here.
                headers.forEach { (name, value) ->
                    if (name.equals("Referer", true) || name.equals("User-Agent", true)) {
                        setRequestProperty(name, value)
                    }
                }
            }
            val status = connection.responseCode
            if ((status != HttpURLConnection.HTTP_OK &&
                    status != HttpURLConnection.HTTP_PARTIAL) ||
                BiliPlaybackCdnPolicy.isRejectedProbeContentType(connection.contentType)
            ) {
                return sampleFailure(url, startedAt)
            }

            var bytesRead = 0
            val buffer = ByteArray(8 * 1024)
            connection.inputStream.use { input ->
                while (bytesRead < SAMPLE_BYTES) {
                    val count = input.read(
                        buffer,
                        0,
                        minOf(buffer.size, SAMPLE_BYTES - bytesRead)
                    )
                    if (count < 0) break
                    if (count > 0) bytesRead += count
                }
            }

            val validRange = if (status == HttpURLConnection.HTTP_PARTIAL) {
                val match = Regex(
                    """bytes\s+0-(\d+)/(\d+)""",
                    RegexOption.IGNORE_CASE
                ).find(connection.getHeaderField("Content-Range").orEmpty())
                val end = match?.groupValues?.getOrNull(1)?.toLongOrNull()
                val total = match?.groupValues?.getOrNull(2)?.toLongOrNull()
                end != null && total != null &&
                    end + 1L == bytesRead.toLong() && total >= end + 1L
            } else {
                true
            }
            BiliPlaybackCdnSample(
                url = url,
                bytes = if (bytesRead > 0 && validRange) bytesRead else 0,
                elapsedNanos = (System.nanoTime() - startedAt).coerceAtLeast(1L)
            )
        } catch (_: Exception) {
            sampleFailure(url, startedAt)
        } finally {
            connection?.disconnect()
        }
    }

    private fun sampleFailure(url: String, startedAt: Long) = BiliPlaybackCdnSample(
        url = url,
        bytes = 0,
        elapsedNanos = (System.nanoTime() - startedAt).coerceAtLeast(1L)
    )
}
