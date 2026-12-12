package com.example.bilidl

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.example.bilidl.common.content.BiliContentExporter
import com.example.bilidl.common.content.BiliDanmaku
import com.example.bilidl.common.content.BiliDanmakuProtoParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class SavedResource(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val resourceType: Int
)

data class SavedDownload(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val additionalFiles: List<String> = emptyList(),
    val additionalResources: List<SavedResource> = emptyList(),
    val warnings: List<String> = emptyList()
)

private data class SidecarSummary(
    val resources: List<SavedResource>,
    val warnings: List<String>
)


object BiliDownloadEngine {
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36"
    private const val DANMAKU_SEGMENT_SECONDS = 360
    private const val MAX_DANMAKU_SEGMENTS = 512
    private const val MAX_SUBTITLE_TRACKS = 12

    suspend fun download(
        context: Context,
        video: BiliVideo,
        qualityId: Int,
        audioOnly: Boolean,
        transferId: String,
        concurrency: Int,
        cookie: String?,
        downloadDanmaku: Boolean = false,
        downloadSubtitles: Boolean = false,
        downloadCover: Boolean = false,
        videoChoice: BiliStreamChoice? = null,
        audioChoice: BiliStreamChoice? = null,
        includeAudio: Boolean = true,
        sourceMode: BiliDownloadSourceMode = BiliDownloadSourceMode.AUTO_PROBE,
        customHost: String = "",
        fileNameOverride: String = "",
        outputExtension: String = "auto",
        isCancelled: () -> Boolean = { false },
        // 下载页任务行要自己画「已传/总量 · 速度 · 圆环」，因此除了人读文案还要数字。
        onTransferStats: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit =
            { _, _, _ -> },
        onDiagnostics: (connections: Int, chunks: Int, host: String) -> Unit = { _, _, _ -> },
        progress: (Int, String) -> Unit
    ): SavedDownload = withContext(Dispatchers.IO) {
        val repository = BiliRepository { cookie }
        val source = repository.getPlaySource(
            video = video,
            requestedQuality = qualityId,
            videoChoice = videoChoice,
            audioChoice = audioChoice,
            includeAudio = includeAudio,
            audioOnly = audioOnly
        )
        val namePreferences = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
        val outputFormat = BiliDownloadOutputFormatPolicy.resolve(
            source.format,
            source.videoMime,
            isDash = source.format.equals("dash", ignoreCase = true)
        ) ?: throw IOException(
            "B站返回了暂不支持的媒体容器（format=${source.format}, mime=${source.videoMime}），已停止以避免文件后缀与内容不符"
        )
        val configuredOutputExtension = BiliDownloadOutputFormatPolicy.configuredDefaultExtension(
            outputFormat,
            mp4Preference = namePreferences.getString("mp4_output_extension", "mp4"),
            flvPreference = namePreferences.getString("flv_output_extension", "flv")
        )
        val preferredOutputExtension = outputExtension
            .takeIf { it.isNotBlank() && !it.equals("auto", ignoreCase = true) }
            ?: configuredOutputExtension
        val selectedOutputExtension = BiliDownloadOutputFormatPolicy.resolveOutputExtension(
            outputFormat,
            preferredOutputExtension
        )
        val effectivePageCount = video.pageCount.coerceAtLeast(video.pages.size).coerceAtLeast(1)
        val partName = video.pages.firstOrNull { it.pageNumber == video.page }?.part
            ?: video.pages.firstOrNull()?.part.orEmpty()
        val pageNumber = if (effectivePageCount > 1) video.page.toString() else ""
        val videoFileName = BiliDownloadFileNamePolicy.render(
            namePreferences.getString(BiliDownloadFileNamePolicy.KEY_VIDEO_TEMPLATE, null),
            BiliDownloadFileNamePolicy.DEFAULT_VIDEO_TEMPLATE,
            video.title,
            partName,
            video.bvid.orEmpty(),
            video.uploader,
            pageNumber,
            aid = video.aid.toString()
        ).let { defaultName ->
            BiliDownloadFileNamePolicy.normalizeOverride(fileNameOverride).ifBlank { defaultName }
        }
        val audioFileName = BiliDownloadFileNamePolicy.render(
            namePreferences.getString(BiliDownloadFileNamePolicy.KEY_AUDIO_TEMPLATE, null),
            BiliDownloadFileNamePolicy.DEFAULT_AUDIO_TEMPLATE,
            video.title,
            partName,
            video.bvid.orEmpty(),
            video.uploader,
            pageNumber,
            aid = video.aid.toString()
        ).let { defaultName ->
            BiliDownloadFileNamePolicy.normalizeOverride(fileNameOverride).ifBlank { defaultName }
        }
        val mixedFileName = BiliDownloadFileNamePolicy.render(
            namePreferences.getString(BiliDownloadFileNamePolicy.KEY_MIXED_TEMPLATE, null),
            BiliDownloadFileNamePolicy.DEFAULT_MIXED_TEMPLATE,
            video.title,
            partName,
            video.bvid.orEmpty(),
            video.uploader,
            pageNumber,
            aid = video.aid.toString()
        ).let { defaultName ->
            BiliDownloadFileNamePolicy.normalizeOverride(fileNameOverride).ifBlank { defaultName }
        }
        val mediaFileName = when {
            audioOnly -> audioFileName
            includeAudio -> mixedFileName
            else -> videoFileName
        }
        val workDir = File(context.filesDir, "bilidl_transfers").apply { mkdirs() }
        val safeId = transferId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80)
        val prefix = "task_" + safeId
        var completed = false
        val publishedUris = linkedSetOf<Uri>()
        val finalTemp = File(workDir, prefix + ".mp4")
        val audioOutputTemp = File(workDir, prefix + "_audio.m4a")
        val videoTemp = File(workDir, prefix + "_video.m4s")
        val audioTemp = File(workDir, prefix + "_audio.m4s")
        val directTemp = File(workDir, prefix + "_direct")
        val directSegments = source.directSegments.ifEmpty {
            source.directUrls.takeIf { it.isNotEmpty() }?.let {
                listOf(BiliDirectSegment(urls = it, lengthMs = 0L, sizeBytes = 0L, order = 1))
            }.orEmpty()
        }
        val directSegmentTemps = directSegments.mapIndexed { index, _ ->
            File(workDir, prefix + "_durl_${index.toString().padStart(3, '0')}.segment")
        }
        try {
            if (source.videoUrls.isNotEmpty() || (audioOnly && source.audioUrls.isNotEmpty())) {
                if (audioOnly) {
                    if (source.audioUrls.isEmpty()) throw IOException("这个视频没有独立音频流")
                    progress(3, "正在下载音频流")
                    val audioPercent = AtomicInteger(0)
                    val audioRate = AtomicLong(0L)
                    fun reportAudioProgress() {
                        progress(
                            3 + audioPercent.get() * 78 / 100,
                            "音频流 · " + audioRateText(audioRate.get())
                        )
                    }
                    downloadStream(
                        source.audioUrls,
                        audioTemp,
                        cookie,
                        concurrency,
                        sourceMode,
                        customHost,
                        isCancelled,
                        onTransfer = { bytes, total, rate ->
                            if (rate > 0L) audioRate.set(rate)
                            onTransferStats(bytes, total, rate)
                            reportAudioProgress()
                        },
                        onDiagnostics = onDiagnostics
                    ) { value ->
                        audioPercent.set(value)
                        reportAudioProgress()
                    }
                    if (BiliMediaMuxer.isValidM4a(audioOutputTemp)) {
                        progress(97, "已复用已封装的 M4A 文件")
                    } else {
                        DownloadStoragePolicy.ensureMuxAvailable(
                            workDir,
                            videoBytes = 0L,
                            audioBytes = audioTemp.length()
                        )
                        progress(84, "正在封装 M4A")
                        muxAudioToM4a(
                            audioTemp,
                            audioOutputTemp,
                            isCancelled,
                            onProgress = { value -> progress(value, "正在封装 M4A · $value%") }
                        )
                    }
                    progress(98, "正在保存 M4A")
                    val saved = publishFile(
                        context,
                        audioOutputTemp,
                        audioFileName,
                        "m4a",
                        "audio/mp4",
                        isCancelled = isCancelled,
                        onCopyProgress = { value -> progress(98, "正在保存音频文件 · $value%") }
                    )
                    publishedUris.add(saved.uri)
                    val sidecars = exportSidecars(
                        context = context,
                        workDir = workDir,
                        prefix = prefix,
                        repository = repository,
                        video = video,
                        downloadDanmaku = downloadDanmaku,
                        downloadSubtitles = downloadSubtitles,
                        downloadCover = downloadCover,
                        isCancelled = isCancelled,
                        onPublished = { publishedUris.add(it) },
                        progress = progress
                    )
                    if (isCancelled()) throw CancellationException("下载已取消")
                    progress(100, completionDetail("音频已保存", sidecars))
                    completed = true
                    saved.copy(
                        additionalFiles = sidecars.resources.map { it.displayName },
                        additionalResources = sidecars.resources,
                        warnings = sidecars.warnings
                    )
                } else {
                    if (source.audioUrls.isNotEmpty()) {
                        val videoPercent = AtomicInteger(0)
                        val audioPercent = AtomicInteger(0)
                        val videoRate = AtomicLong(0L)
                        val audioRate = AtomicLong(0L)
                        // 任务行显示的是这一条下载的总量，所以两条流的字节要合并后再上报。
                        val videoBytes = AtomicLong(0L)
                        val videoTotal = AtomicLong(0L)
                        val audioBytes = AtomicLong(0L)
                        val audioTotal = AtomicLong(0L)
                        // Each downloader reports its validated range checkpoint before
                        // any transfer-speed sample. Do not publish the combined DASH
                        // phase until both streams have supplied that first snapshot.
                        val videoCheckpointReported = AtomicBoolean(false)
                        val audioCheckpointReported = AtomicBoolean(false)
                        val videoConcurrency = maxOf(1, (concurrency + 1) / 2)
                        val audioConcurrency = maxOf(1, concurrency / 2)
                        progress(2, "正在并行下载视频和音频")
                        fun reportParallelProgress() {
                            val videoValue = videoPercent.get()
                            val audioValue = audioPercent.get()
                            val combined = (videoValue + audioValue) / 2
                            val checkpointsReady =
                                videoCheckpointReported.get() && audioCheckpointReported.get()
                            val detail = if (checkpointsReady) {
                                "并行媒体流 · 视频 $videoValue% · ${audioRateText(videoRate.get())}  |  " +
                                    "音频 $audioValue% · ${audioRateText(audioRate.get())}"
                            } else {
                                "正在校验双流断点 · 视频 $videoValue%  |  音频 $audioValue%"
                            }
                            val publishedPercent = if (checkpointsReady) {
                                2 + combined * 90 / 100
                            } else {
                                2
                            }
                            if (checkpointsReady) {
                                onTransferStats(
                                    videoBytes.get() + audioBytes.get(),
                                    videoTotal.get() + audioTotal.get(),
                                    videoRate.get() + audioRate.get()
                                )
                            }
                            progress(publishedPercent, detail)
                        }
                        coroutineScope {
                            val videoJob = async(Dispatchers.IO) {
                                downloadStream(
                                    source.videoUrls,
                                    videoTemp,
                                    cookie,
                                    videoConcurrency,
                                    sourceMode,
                                    customHost,
                                    isCancelled,
                                    onTransfer = { bytes, total, rate ->
                                        videoBytes.set(bytes)
                                        videoTotal.set(total)
                                        if (rate > 0L) videoRate.set(rate)
                                        reportParallelProgress()
                                    },
                                    onDiagnostics = onDiagnostics
                                ) { value ->
                                    videoPercent.set(value)
                                    videoCheckpointReported.set(true)
                                    reportParallelProgress()
                                }
                            }
                            val audioJob = async(Dispatchers.IO) {
                                downloadStream(
                                    source.audioUrls,
                                    audioTemp,
                                    cookie,
                                    audioConcurrency,
                                    sourceMode,
                                    customHost,
                                    isCancelled,
                                    onTransfer = { bytes, total, rate ->
                                        audioBytes.set(bytes)
                                        audioTotal.set(total)
                                        if (rate > 0L) audioRate.set(rate)
                                        reportParallelProgress()
                                    }
                                ) { value ->
                                    audioPercent.set(value)
                                    audioCheckpointReported.set(true)
                                    reportParallelProgress()
                                }
                            }
                            videoJob.await()
                            audioJob.await()
                        }
                    } else {
                        progress(2, "正在下载视频流")
                        val videoPercent = AtomicInteger(0)
                        val videoRate = AtomicLong(0L)
                        fun reportVideoProgress() {
                            progress(
                                2 + videoPercent.get() * 90 / 100,
                                "视频流 · " + audioRateText(videoRate.get())
                            )
                        }
                        downloadStream(
                            source.videoUrls,
                            videoTemp,
                            cookie,
                            concurrency,
                            sourceMode,
                            customHost,
                            isCancelled,
                            onTransfer = { bytes, total, rate ->
                                if (rate > 0L) videoRate.set(rate)
                                onTransferStats(bytes, total, rate)
                                reportVideoProgress()
                            },
                            onDiagnostics = onDiagnostics
                        ) { value ->
                            videoPercent.set(value)
                            reportVideoProgress()
                        }
                    }
                    if (BiliMediaMuxer.isValidMp4(finalTemp)) {
                        progress(97, "已复用已封装的 MP4 文件")
                    } else {
                        DownloadStoragePolicy.ensureMuxAvailable(
                            workDir,
                            videoBytes = videoTemp.length(),
                            audioBytes = audioTemp.takeIf { it.isFile }?.length() ?: 0L
                        )
                        progress(93, "正在封装 MP4")
                        muxToMp4(
                            videoTemp,
                            audioTemp.takeIf { it.exists() },
                            finalTemp,
                            isCancelled = isCancelled,
                            onProgress = { value ->
                                progress(value, "正在封装 MP4 · 媒体样本处理 ${value - 93}/4")
                            }
                        )
                    }
                    progress(98, "正在保存 MP4")
                    val saved = publishFile(
                        context,
                        finalTemp,
                        mediaFileName,
                        selectedOutputExtension,
                        BiliDownloadOutputFormatPolicy.mimeTypeForExtension(
                            selectedOutputExtension,
                            "video/mp4"
                        ),
                        isCancelled = isCancelled,
                        onCopyProgress = { value -> progress(98, "正在保存 MP4 文件 · $value%") }
                    )
                    publishedUris.add(saved.uri)
                    val sidecars = exportSidecars(
                        context = context,
                        workDir = workDir,
                        prefix = prefix,
                        repository = repository,
                        video = video,
                        downloadDanmaku = downloadDanmaku,
                        downloadSubtitles = downloadSubtitles,
                        downloadCover = downloadCover,
                        isCancelled = isCancelled,
                        onPublished = { publishedUris.add(it) },
                        progress = progress
                    )
                    if (isCancelled()) throw CancellationException("下载已取消")
                    progress(100, completionDetail("下载完成", sidecars))
                    completed = true
                    saved.copy(
                    additionalFiles = sidecars.resources.map { it.displayName },
                    additionalResources = sidecars.resources,
                    warnings = sidecars.warnings
                )
                }
            } else {
                val segments = directSegments
                if (segments.isEmpty()) throw IOException("B站没有返回可下载的直连分段")
                val isFlv = outputFormat.family == "flv"
                if (segments.size > 1) {
                    if (audioOnly) throw IOException("多段旧式 FLV 暂不支持无损提取单独音频")
                    if (!isFlv) {
                        throw IOException("B站返回了多段非 FLV 直连流；当前尚未确认其分段容器边界，已停止以避免损坏文件")
                    }

                    val alreadyMerged = directTemp.isFile && BiliFlvSegmentMerger.isValid(directTemp)
                    if (!alreadyMerged) {
                        directTemp.delete()
                        val weights = segments.map { segment ->
                            when {
                                segment.sizeBytes > 0L -> segment.sizeBytes.toDouble()
                                segment.lengthMs > 0L -> segment.lengthMs.toDouble()
                                else -> 1.0
                            }
                        }
                        val totalWeight = weights.sum().coerceAtLeast(1.0)
                        var completedWeight = 0.0
                        segments.forEachIndexed { index, segment ->
                            if (isCancelled()) throw CancellationException("下载已取消")
                            val target = directSegmentTemps[index]
                            downloadStream(
                                segment.urls,
                                target,
                                cookie,
                                concurrency,
                                sourceMode,
                                customHost,
                                isCancelled
                            ) { value ->
                                val combined = (completedWeight + weights[index] * value.coerceIn(0, 100) / 100.0) /
                                    totalWeight
                                progress(
                                    (2 + combined * 86).toInt().coerceIn(2, 89),
                                    "旧式视频分段 ${index + 1}/${segments.size}"
                                )
                            }
                            completedWeight += weights[index]
                        }

                        val mergedSourceBytes = directSegmentTemps.sumOf { it.length() }
                        DownloadStoragePolicy.ensureAvailable(workDir, mergedSourceBytes)
                        progress(90, "正在合并旧式 FLV 分段")
                        BiliFlvSegmentMerger.merge(
                            segments.mapIndexed { index, segment ->
                                BiliFlvSegmentInput(
                                    file = directSegmentTemps[index],
                                    declaredDurationMs = segment.lengthMs
                                )
                            },
                            directTemp,
                            isCancelled = isCancelled,
                            onProgress = { value ->
                                progress(90 + value * 7 / 100, "正在合并旧式 FLV 分段 · $value%")
                            }
                        )
                    }
                } else {
                    val directCandidates = segments.single().urls
                    if (audioOnly && isFlv) {
                        throw IOException("当前 B站返回的是旧式 FLV 分段流，设备无法可靠地无损提取音频")
                    }

                    progress(2, if (audioOnly) "正在下载原始视频流以提取音频" else "正在下载视频")
                    val mediaPercent = AtomicInteger(0)
                    val mediaRate = AtomicLong(0L)
                    fun reportMediaProgress() {
                        progress(
                            mediaPercent.get() * 78 / 100,
                            (if (audioOnly) "原始媒体流" else "视频流") +
                                " · " + audioRateText(mediaRate.get())
                        )
                    }
                    downloadStream(
                        directCandidates,
                        directTemp,
                        cookie,
                        concurrency,
                        sourceMode,
                        customHost,
                        isCancelled,
                        onTransfer = { bytes, total, rate ->
                            if (rate > 0L) mediaRate.set(rate)
                            onTransferStats(bytes, total, rate)
                            reportMediaProgress()
                        },
                        onDiagnostics = onDiagnostics
                    ) { value ->
                        mediaPercent.set(value)
                        reportMediaProgress()
                    }
                }

                if (audioOnly) {
                    if (outputFormat.family != "mp4") {
                        throw IOException("当前返回的 ${outputFormat.sourceDescription} 不支持可靠的无损音频提取")
                    }
                    inspectMp4OrThrow(directTemp, "源 MP4")
                    if (BiliMediaMuxer.isValidM4a(audioOutputTemp)) {
                        progress(97, "已复用已封装的 M4A 文件")
                    } else {
                        DownloadStoragePolicy.ensureMuxAvailable(
                            workDir,
                            videoBytes = directTemp.length(),
                            audioBytes = 0L
                        )
                        progress(84, "正在提取并封装 AAC 音频")
                        muxAudioToM4a(
                            directTemp,
                            audioOutputTemp,
                            isCancelled,
                            onProgress = { value -> progress(value, "正在提取音频 · $value%") }
                        )
                    }
                    progress(98, "正在保存 M4A")
                    val saved = publishFile(
                        context,
                        audioOutputTemp,
                        audioFileName,
                        "m4a",
                        "audio/mp4",
                        isCancelled = isCancelled,
                        onCopyProgress = { value -> progress(98, "正在保存音频文件 · $value%") }
                    )
                    publishedUris.add(saved.uri)
                    val sidecars = exportSidecars(
                        context = context,
                        workDir = workDir,
                        prefix = prefix,
                        repository = repository,
                        video = video,
                        downloadDanmaku = downloadDanmaku,
                        downloadSubtitles = downloadSubtitles,
                        downloadCover = downloadCover,
                        isCancelled = isCancelled,
                        onPublished = { publishedUris.add(it) },
                        progress = progress
                    )
                    if (isCancelled()) throw CancellationException("下载已取消")
                    progress(100, completionDetail("音频已保存", sidecars))
                    completed = true
                    saved.copy(
                        additionalFiles = sidecars.resources.map { it.displayName },
                        additionalResources = sidecars.resources,
                        warnings = sidecars.warnings
                    )
                } else {
                    when (outputFormat.family) {
                        "flv" -> if (!BiliFlvSegmentMerger.isValid(directTemp)) {
                            throw IOException("源文件标记为 FLV/BLV/HLV，但 FLV 文件头校验失败")
                        }
                        "mp4" -> inspectMp4OrThrow(directTemp, "源 MP4")
                        else -> if (!BiliDownloadOutputFormatPolicy.hasValidContainerHeader(
                                directTemp,
                                outputFormat.family
                            )
                        ) {
                            throw IOException(
                                "B站返回的容器文件头校验失败（${outputFormat.sourceDescription}），已停止发布"
                            )
                        }
                    }
                    val ext = selectedOutputExtension
                    val mime = BiliDownloadOutputFormatPolicy.mimeTypeForExtension(ext, source.videoMime)
                    progress(98, "正在保存视频文件")
                    val saved = publishFile(
                        context,
                        directTemp,
                        mediaFileName,
                        ext,
                        mime,
                        isCancelled = isCancelled,
                        onCopyProgress = { value -> progress(98, "正在保存视频文件 · $value%") }
                    )
                    publishedUris.add(saved.uri)
                    val sidecars = exportSidecars(
                        context = context,
                        workDir = workDir,
                        prefix = prefix,
                        repository = repository,
                        video = video,
                        downloadDanmaku = downloadDanmaku,
                        downloadSubtitles = downloadSubtitles,
                        downloadCover = downloadCover,
                        isCancelled = isCancelled,
                        onPublished = { publishedUris.add(it) },
                        progress = progress
                    )
                    if (isCancelled()) throw CancellationException("下载已取消")
                    progress(100, completionDetail("下载完成", sidecars))
                    completed = true
                    saved.copy(
                        additionalFiles = sidecars.resources.map { it.displayName },
                        additionalResources = sidecars.resources,
                        warnings = sidecars.warnings
                    )
                }
            }
        } finally {
            audioOutputTemp.delete()
            if (completed) {
                videoTemp.delete()
                audioTemp.delete()
                directTemp.delete()
                finalTemp.delete()
                directSegmentTemps.forEach { file ->
                    file.delete()
                    File(file.absolutePath + ".ranges").delete()
                    File(file.absolutePath + ".meta").delete()
                }
                listOf(videoTemp, audioTemp, directTemp).forEach { file ->
                    File(file.absolutePath + ".ranges").delete()
                    File(file.absolutePath + ".meta").delete()
                    File(file.absolutePath + ".sequential").delete()
                    File(file.absolutePath + ".complete").delete()
                }
                directSegmentTemps.forEach { file ->
                    File(file.absolutePath + ".sequential").delete()
                    File(file.absolutePath + ".complete").delete()
                }
            } else {
                // The main media is published before optional sidecars are fetched.
                // If cancellation/error occurs before task completion, roll back every
                // MediaStore row created by this attempt so a paused retry cannot leave
                // apparently-complete orphan files in Downloads/BiliDl.
                publishedUris.forEach { uri ->
                    runCatching { context.contentResolver.delete(uri, null, null) }
                }
            }
        }
    }

    private fun exportSidecars(
        context: Context,
        workDir: File,
        prefix: String,
        repository: BiliRepository,
        video: BiliVideo,
        downloadDanmaku: Boolean,
        downloadSubtitles: Boolean,
        downloadCover: Boolean,
        isCancelled: () -> Boolean,
        onPublished: (Uri) -> Unit,
        progress: (Int, String) -> Unit
    ): SidecarSummary {
        // Kodi-compatible NFO metadata is always exported alongside the media.
        // It is local metadata only: no account cookie or network request is needed.
        val files = ArrayList<SavedResource>()
        val warnings = ArrayList<String>()

        try {
            if (isCancelled()) throw CancellationException("下载已取消")
            progress(96, "正在生成 NFO 元数据")
            val temp = File(workDir, "${prefix}_metadata.nfo")
            try {
                temp.writeText(BiliNfoExporter.toKodiMovie(video), Charsets.UTF_8)
                val published = publishFile(
                    context,
                    temp,
                    video.title,
                    "nfo",
                    "application/xml",
                    isCancelled = isCancelled
                )
                onPublished(published.uri)
                files += SavedResource(
                    uri = published.uri,
                    displayName = published.displayName,
                    sizeBytes = published.sizeBytes,
                    mimeType = published.mimeType,
                    resourceType = com.example.bilidl.data.local.entity.DownloadResourceType.NFO
                )
            } finally {
                temp.delete()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            warnings += "NFO 元数据导出失败：" + (error.message ?: "未知错误")
        }

        if (downloadCover) {
            try {
                progress(96, "正在保存封面")
                if (isCancelled()) throw CancellationException("下载已取消")
                val bitmap = repository.loadCoverImage(video.coverUrl)
                if (bitmap == null) {
                    warnings += "封面获取失败：B站没有返回可用图片"
                } else {
                    val temp = File(workDir, "${prefix}_cover.jpg")
                    try {
                        FileOutputStream(temp).use { output ->
                            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, output)) {
                                throw IOException("封面图片编码失败")
                            }
                        }
                        val published = publishFile(
                            context,
                            temp,
                            video.title + "_封面",
                            "jpg",
                            "image/jpeg"
                        )
                        onPublished(published.uri)
                        files += SavedResource(
                            uri = published.uri,
                            displayName = published.displayName,
                            sizeBytes = published.sizeBytes,
                            mimeType = published.mimeType,
                            resourceType = com.example.bilidl.data.local.entity.DownloadResourceType.COVER_IMAGE
                        )
                    } finally {
                        bitmap.recycle()
                        temp.delete()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                warnings += "封面导出失败：" + (error.message ?: "未知错误")
            }
        }

        if (downloadDanmaku) {
            try {
                progress(99, "正在获取弹幕")
                val requestedSegments = (
                    (video.durationSeconds.coerceAtLeast(1) + DANMAKU_SEGMENT_SECONDS - 1) /
                        DANMAKU_SEGMENT_SECONDS
                    )
                val segmentCount = requestedSegments.coerceIn(1, MAX_DANMAKU_SEGMENTS)
                progress(99, "正在获取弹幕 0/$segmentCount")
                val comments = ArrayList<BiliDanmaku>()
                var failedSegments = 0
                for (segment in 1..segmentCount) {
                    if (isCancelled()) throw CancellationException("下载已取消")
                    try {
                        val bytes = repository.getDanmakuSegment(video.cid, segment)
                        comments += BiliDanmakuProtoParser.parse(bytes)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        failedSegments++
                    }
                    progress(99, "正在获取弹幕 $segment/$segmentCount")
                }

                if (comments.isEmpty()) {
                    warnings += if (failedSegments == segmentCount) {
                        "弹幕获取失败：B站未返回可用分段"
                    } else {
                        "该视频没有可导出的弹幕"
                    }
                } else {
                    val temp = File(workDir, "${prefix}_danmaku.xml")
                    try {
                        temp.writeText(
                            BiliContentExporter.danmakuToXml(video.cid, comments),
                            Charsets.UTF_8
                        )
                        val published = publishFile(
                            context,
                            temp,
                            video.title + "_弹幕",
                            "xml",
                            "application/xml"
                        )
                        onPublished(published.uri)
                        files += SavedResource(
                            uri = published.uri,
                            displayName = published.displayName,
                            sizeBytes = published.sizeBytes,
                            mimeType = published.mimeType,
                            resourceType = com.example.bilidl.data.local.entity.DownloadResourceType.DANMAKU_XML
                        )
                    } finally {
                        temp.delete()
                    }
                    if (failedSegments > 0) {
                        warnings += "弹幕部分导出：${failedSegments}/$segmentCount 个分段获取失败"
                    }
                }
                if (requestedSegments > MAX_DANMAKU_SEGMENTS) {
                    warnings += "视频时长过长，本次最多获取 $MAX_DANMAKU_SEGMENTS 个弹幕分段"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                warnings += "弹幕导出失败：" + (error.message ?: "未知错误")
            }
        }

        if (downloadSubtitles) {
            try {
                progress(99, "正在获取字幕")
                if (isCancelled()) throw CancellationException("下载已取消")
                val allTracks = repository.getSubtitleTracks(video)
                val tracks = allTracks.take(MAX_SUBTITLE_TRACKS)
                if (tracks.isEmpty()) {
                    warnings += "该视频没有可下载的字幕轨道"
                } else {
                    var exportedTracks = 0
                    tracks.forEachIndexed { index, track ->
                        if (isCancelled()) throw CancellationException("下载已取消")
                        try {
                            val cues = repository.getSubtitleCues(track)
                            if (cues.isNotEmpty()) {
                                val temp = File(workDir, "${prefix}_subtitle_$index.srt")
                                try {
                                    temp.writeText(BiliContentExporter.subtitlesToSrt(cues), Charsets.UTF_8)
                                    val baseName = video.title + "_" + track.languageName
                                    val published = publishFile(
                                        context,
                                        temp,
                                        baseName,
                                        "srt",
                                        "application/x-subrip"
                                    )
                                    onPublished(published.uri)
                                    files += SavedResource(
                                        uri = published.uri,
                                        displayName = published.displayName,
                                        sizeBytes = published.sizeBytes,
                                        mimeType = published.mimeType,
                                        resourceType = com.example.bilidl.data.local.entity.DownloadResourceType.SUBTITLE_SRT
                                    )
                                    exportedTracks++
                                } finally {
                                    temp.delete()
                                }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            warnings += "字幕 ${track.languageName} 导出失败：" +
                                (error.message ?: "未知错误")
                        }
                        progress(99, "正在获取字幕 ${index + 1}/${tracks.size}")
                    }
                    if (exportedTracks == 0 && warnings.none { it.startsWith("字幕") }) {
                        warnings += "字幕轨道没有可导出的文字"
                    }
                }
                if (allTracks.size > MAX_SUBTITLE_TRACKS) {
                    warnings += "字幕轨道较多，本次最多导出 $MAX_SUBTITLE_TRACKS 条"
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                warnings += "字幕导出失败：" + (error.message ?: "未知错误")
            }
        }

        return SidecarSummary(files.distinctBy { it.uri }, warnings.distinct())
    }

    private fun completionDetail(label: String, sidecars: SidecarSummary): String {
        return when {
            sidecars.resources.isNotEmpty() && sidecars.warnings.isNotEmpty() ->
                "$label · 已保存 ${sidecars.resources.size} 个附加文件，部分资源未能获取"
            sidecars.resources.isNotEmpty() ->
                "$label · 已保存 ${sidecars.resources.size} 个附加文件"
            sidecars.warnings.isNotEmpty() ->
                "$label · 附加资源未能获取"
            else -> label
        }
    }

    /** 首个 750ms 采样窗口之前还没有速率，用文案占位而不是显示 0.0 MiB/s。 */
    private fun audioRateText(bytesPerSecond: Long): String =
        if (bytesPerSecond > 0L) DownloadSpeedMeter.formatRate(bytesPerSecond) else "测速中"

    private suspend fun downloadStream(
        candidates: List<String>,
        target: File,
        cookie: String?,
        concurrency: Int,
        sourceMode: BiliDownloadSourceMode,
        customHost: String,
        isCancelled: () -> Boolean,
        onTransfer: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit =
            { _, _, _ -> },
        onDiagnostics: (connections: Int, chunks: Int, host: String) -> Unit = { _, _, _ -> },
        onProgress: (Int) -> Unit
    ) {
        val speedMeter = DownloadSpeedMeter()
        var lastRate = 0L
        SegmentedHttpDownloader.download(
            urls = candidates,
            target = target,
            cookie = cookie,
            concurrency = concurrency,
            sourceMode = sourceMode,
            customHost = customHost,
            isCancelled = isCancelled,
            onProgress = onProgress,
            onTransferStats = { transferredBytes, totalBytes ->
                speedMeter.sampleRate(transferredBytes)?.let { lastRate = it }
                onTransfer(transferredBytes, totalBytes, lastRate)
            },
            onDiagnostics = onDiagnostics
        )
    }

    private fun muxToMp4(
        videoFile: File,
        audioFile: File?,
        output: File,
        isCancelled: () -> Boolean,
        onProgress: (Int) -> Unit
    ) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = if (audioFile != null) MediaExtractor() else null
        var muxer: MediaMuxer? = null
        try {
            if (isCancelled()) throw CancellationException("下载已暂停")
            videoExtractor.setDataSource(videoFile.absolutePath)
            val videoTrack = findTrack(videoExtractor, "video/")
                ?: throw IOException("视频流格式无法由当前 Android 设备读取")
            var audioTrack = -1
            if (audioExtractor != null && audioFile != null) {
                audioExtractor.setDataSource(audioFile.absolutePath)
                audioTrack = findTrack(audioExtractor, "audio/")
                    ?: throw IOException("音频流格式无法由当前 Android 设备读取")
            }

            val videoFormat = videoExtractor.getTrackFormat(videoTrack)
            val audioFormat = if (audioTrack >= 0 && audioExtractor != null) {
                audioExtractor.getTrackFormat(audioTrack)
            } else {
                null
            }
            val videoDuration = runCatching { videoFormat.getLong(MediaFormat.KEY_DURATION) }
                .getOrDefault(0L)
            val audioDuration = audioFormat?.let {
                runCatching { it.getLong(MediaFormat.KEY_DURATION) }.getOrDefault(0L)
            } ?: 0L
            val totalDurationUs = maxOf(videoDuration, audioDuration).coerceAtLeast(0L)

            output.parentFile?.mkdirs()
            if (output.exists() && !output.delete()) {
                throw IOException("无法清理上一次未完成的 MP4 临时文件")
            }
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outVideo = muxer.addTrack(videoFormat)
            val outAudio = if (audioTrack >= 0 && audioExtractor != null && audioFormat != null) {
                muxer.addTrack(audioFormat)
            } else {
                -1
            }
            muxer.start()
            val videoBuffer = sampleBuffer(videoFormat)
            val audioBuffer = if (audioTrack >= 0 && audioFormat != null) {
                sampleBuffer(audioFormat)
            } else {
                null
            }
            writeInterleavedSamples(
                videoExtractor = videoExtractor,
                videoBuffer = videoBuffer,
                videoOutputTrack = outVideo,
                audioExtractor = audioExtractor?.takeIf { audioTrack >= 0 },
                audioBuffer = audioBuffer,
                audioOutputTrack = outAudio,
                muxer = muxer,
                totalDurationUs = totalDurationUs,
                isCancelled = isCancelled,
                onProgress = onProgress
            )
            if (isCancelled()) throw CancellationException("下载已暂停")
            muxer.stop()
            inspectMp4OrThrow(output, "MP4")
            onProgress(97)
        } catch (cancelled: CancellationException) {
            output.delete()
            throw cancelled
        } catch (error: Exception) {
            output.delete()
            if (error is IOException) throw error
            throw IOException("音视频合并失败：" + (error.message ?: "当前设备可能不支持该编码"))
        } finally {
            try { muxer?.release() } catch (_: Exception) {}
            try { videoExtractor.release() } catch (_: Exception) {}
            try { audioExtractor?.release() } catch (_: Exception) {}
        }
    }

    /**
     * Package the AAC DASH track into a standalone M4A container. The downloaded
     * .m4s is only a transport fragment; it must not be published by renaming it.
     */
    private fun muxAudioToM4a(
        audioFile: File,
        output: File,
        isCancelled: () -> Boolean,
        onProgress: (Int) -> Unit
    ) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            if (isCancelled()) throw CancellationException("下载已暂停")
            extractor.setDataSource(audioFile.absolutePath)
            val audioTrack = findTrack(extractor, "audio/")
                ?: throw IOException("下载的音频流中没有可读取的音轨")
            val format = extractor.getTrackFormat(audioTrack)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime != "audio/mp4a-latm") {
                throw IOException("当前 B站返回的音频编码为 $mime，暂不支持无损封装为 M4A")
            }
            val durationUs = runCatching {
                format.getLong(MediaFormat.KEY_DURATION)
            }.getOrDefault(0L).coerceAtLeast(0L)

            output.parentFile?.mkdirs()
            if (output.exists() && !output.delete()) {
                throw IOException("无法清理上一次未完成的 M4A 临时文件")
            }
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outputTrack = muxer.addTrack(format)
            muxer.start()

            val buffer = sampleBuffer(format)
            val sampleInfo = MediaCodec.BufferInfo()
            var lastProgress = -1
            onProgress(84)
            while (readNextSample(extractor, buffer, sampleInfo)) {
                if (isCancelled()) throw CancellationException("下载已暂停")
                muxer.writeSampleData(outputTrack, buffer, sampleInfo)
                if (durationUs > 0L) {
                    val percent = (
                        84L + sampleInfo.presentationTimeUs.coerceIn(0L, durationUs) * 11L / durationUs
                    ).toInt().coerceIn(84, 95)
                    if (percent != lastProgress) {
                        lastProgress = percent
                        onProgress(percent)
                    }
                }
                extractor.advance()
            }
            if (isCancelled()) throw CancellationException("下载已暂停")
            muxer.stop()

            inspectMp4OrThrow(output, "M4A")
            if (output.length() <= 0L) throw IOException("生成的 M4A 文件为空")
            onProgress(96)
        } catch (cancelled: CancellationException) {
            output.delete()
            throw cancelled
        } catch (error: Exception) {
            output.delete()
            if (error is IOException) throw error
            throw IOException("M4A 封装失败：" + (error.message ?: "设备不支持此音频格式"))
        } finally {
            try { muxer?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    /**
     * Verify the actual sample tables and media-data references before publishing.
     * A plausible ftyp/moov/mdat header is not enough to prove a playable file.
     */
    private fun inspectMp4OrThrow(file: File, formatLabel: String) {
        val report = NativeTransfer.inspectMp4(file.absolutePath)
        if (!report.startsWith("OK:")) {
            throw IOException("$formatLabel 容器结构校验失败：$report")
        }
    }

    private fun findTrack(extractor: MediaExtractor, prefix: String): Int? {
        for (index in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(prefix)) {
                extractor.selectTrack(index)
                return index
            }
        }
        return null
    }

    /**
     * Keep a sample buffer large enough for the selected codec's declared input size.
     * Some high-bitrate keyframes are larger than a small fixed 4 MiB buffer.
     */
    private fun sampleBuffer(format: MediaFormat): java.nio.ByteBuffer {
        val declaredSize = runCatching {
            format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
        }.getOrDefault(0)
        val maxSafeSampleBytes = 64 * 1024 * 1024
        if (declaredSize > maxSafeSampleBytes) {
            throw IOException("媒体关键帧声明超过 64 MiB 安全缓冲上限，已停止以避免内存耗尽")
        }
        val capacity = maxOf(4 * 1024 * 1024, declaredSize)
        return java.nio.ByteBuffer.allocateDirect(capacity)
    }

    private fun readNextSample(
        extractor: MediaExtractor,
        buffer: java.nio.ByteBuffer,
        info: MediaCodec.BufferInfo
    ): Boolean {
        val presentationTimeUs = extractor.sampleTime
        if (presentationTimeUs < 0L) return false

        buffer.clear()
        val size = extractor.readSampleData(buffer, 0)
        if (size < 0) return false

        val sampleFlags = extractor.sampleFlags
        val codecFlags =
            (if (sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0) or
                (if (sampleFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME != 0) MediaCodec.BUFFER_FLAG_PARTIAL_FRAME else 0)
        info.set(0, size, presentationTimeUs, codecFlags)
        buffer.position(0)
        buffer.limit(size)
        return true
    }

    /**
     * The video and audio DASH streams have independent extractors. Read one
     * pending sample from each and write whichever has the earlier timestamp.
     * This produces a properly time-ordered MP4 without re-encoding either track.
     */
    private fun writeInterleavedSamples(
        videoExtractor: MediaExtractor,
        videoBuffer: java.nio.ByteBuffer,
        videoOutputTrack: Int,
        audioExtractor: MediaExtractor?,
        audioBuffer: java.nio.ByteBuffer?,
        audioOutputTrack: Int,
        muxer: MediaMuxer,
        totalDurationUs: Long,
        isCancelled: () -> Boolean,
        onProgress: (Int) -> Unit
    ) {
        var lastProgress = -1
        fun report(sampleTimeUs: Long) {
            val percent = if (totalDurationUs > 0L) {
                (sampleTimeUs.coerceAtLeast(0L) * 100L / totalDurationUs)
                    .toInt().coerceIn(0, 100)
            } else {
                0
            }
            val stage = 94 + percent * 3 / 100
            if (stage > lastProgress) {
                lastProgress = stage
                onProgress(stage)
            }
        }

        val videoInfo = MediaCodec.BufferInfo()
        val audioInfo = MediaCodec.BufferInfo()
        var hasVideoSample = readNextSample(videoExtractor, videoBuffer, videoInfo)
        var hasAudioSample = if (audioExtractor != null && audioBuffer != null) {
            readNextSample(audioExtractor, audioBuffer, audioInfo)
        } else {
            false
        }

        while (hasVideoSample || hasAudioSample) {
            if (isCancelled()) throw CancellationException("下载已暂停")
            val nextTime = minOf(
                if (hasVideoSample) videoInfo.presentationTimeUs else Long.MAX_VALUE,
                if (hasAudioSample) audioInfo.presentationTimeUs else Long.MAX_VALUE
            )
            report(nextTime)
            val writeVideo = !hasAudioSample ||
                (hasVideoSample && videoInfo.presentationTimeUs <= audioInfo.presentationTimeUs)

            if (writeVideo) {
                muxer.writeSampleData(videoOutputTrack, videoBuffer, videoInfo)
                videoExtractor.advance()
                hasVideoSample = readNextSample(videoExtractor, videoBuffer, videoInfo)
            } else {
                val extractor = audioExtractor ?: break
                val buffer = audioBuffer ?: break
                muxer.writeSampleData(audioOutputTrack, buffer, audioInfo)
                extractor.advance()
                hasAudioSample = readNextSample(extractor, buffer, audioInfo)
            }
        }
        onProgress(97)
    }

    private fun publishFile(
        context: Context,
        source: File,
        title: String,
        extension: String,
        mimeType: String,
        isCancelled: () -> Boolean = { false },
        onCopyProgress: (Int) -> Unit = {}
    ): SavedDownload {
        if (!source.isFile || source.length() <= 0L) {
            throw IOException("待保存文件为空或不存在")
        }
        if (isCancelled()) throw CancellationException("下载已暂停")
        val safeTitle = title
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(80)
            .ifBlank { "BiliDl video" }
        val displayName = safeTitle + "." + extension
        val uiPreferences = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
        val duplicateFilePolicy = uiPreferences.getInt(
            BiliDownloadFileNamePolicy.KEY_DUPLICATE_FILE_POLICY,
            BiliDownloadFileNamePolicy.DUPLICATE_APPEND_SUFFIX
        ).coerceIn(
            BiliDownloadFileNamePolicy.DUPLICATE_APPEND_SUFFIX,
            BiliDownloadFileNamePolicy.DUPLICATE_KEEP_NAME
        )
        val selectedTree = uiPreferences.getString("download_tree_uri", null)
        if (selectedTree.isNullOrBlank()) {
            // MediaStore needs a second copy while the verified temporary file is
            // still retained for rollback/retry. Detect low storage before creating
            // an IS_PENDING row, instead of failing at 98% with a half-written file.
            DownloadStoragePolicy.ensureAvailable(
                Environment.getExternalStorageDirectory(),
                source.length()
            )
        }
        if (!selectedTree.isNullOrBlank()) {
            return publishFileToTree(
                context,
                source,
                displayName,
                mimeType,
                selectedTree,
                duplicateFilePolicy,
                isCancelled,
                onCopyProgress
            )
        }
        val relativePath = Environment.DIRECTORY_DOWNLOADS + "/BiliDl/"
        val outputName = if (
            duplicateFilePolicy == BiliDownloadFileNamePolicy.DUPLICATE_APPEND_SUFFIX
        ) {
            uniqueMediaStoreName(context, displayName, relativePath)
        } else {
            displayName
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, outputName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                relativePath
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values) ?: throw IOException("无法创建下载文件")
        try {
            val expectedBytes = source.length()
            val output = resolver.openOutputStream(uri, "w")
                ?: throw IOException("无法写入下载文件")
            val copiedBytes = copyWithCancellation(
                source = source,
                output = output,
                totalBytes = expectedBytes,
                isCancelled = isCancelled,
                onProgress = onCopyProgress
            )
            if (copiedBytes != expectedBytes) {
                throw IOException("保存文件时长度不匹配：$copiedBytes / $expectedBytes 字节")
            }
            if (isCancelled()) throw CancellationException("下载已暂停")
            val complete = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            if (resolver.update(uri, complete, null, null) <= 0) {
                throw IOException("下载文件已写入，但无法完成 MediaStore 发布")
            }
            return SavedDownload(uri, outputName, copiedBytes, mimeType)
        } catch (cancelled: CancellationException) {
            resolver.delete(uri, null, null)
            throw cancelled
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
    }

    /**
     * Publishes an output through the Storage Access Framework. The tree URI is
     * persisted by MainActivity and is shared by WorkManager workers through the
     * app's "ui" preferences. All sidecar files use this same path.
     */
    private fun publishFileToTree(
        context: Context,
        source: File,
        displayName: String,
        mimeType: String,
        treeUriValue: String,
        duplicateFilePolicy: Int,
        isCancelled: () -> Boolean,
        onCopyProgress: (Int) -> Unit
    ): SavedDownload {
        if (!source.isFile || source.length() <= 0L) {
            throw IOException("待保存文件为空或不存在")
        }
        if (isCancelled()) throw CancellationException("下载已暂停")
        val treeUri = runCatching { Uri.parse(treeUriValue) }
            .getOrElse { throw IOException("保存目录地址无效，请重新选择保存文件夹", it) }
        val folder = try {
            DocumentFile.fromTreeUri(context, treeUri)
        } catch (error: SecurityException) {
            throw IOException("保存目录授权已失效，请回到设置重新选择保存位置", error)
        } ?: throw IOException("无法打开所选保存目录，请重新选择")

        if (!folder.isDirectory || !folder.canWrite()) {
            throw IOException("所选目录不可写或授权已失效，请回到设置重新选择保存位置")
        }

        val uniqueName = if (
            duplicateFilePolicy == BiliDownloadFileNamePolicy.DUPLICATE_APPEND_SUFFIX
        ) {
            uniqueDocumentName(folder, displayName)
        } else {
            displayName
        }
        val target = try {
            folder.createFile(mimeType, uniqueName)
        } catch (error: SecurityException) {
            throw IOException("系统拒绝向所选目录写入文件，请重新授权保存位置", error)
        } ?: throw IOException("无法在所选文件夹中创建文件")

        try {
            val expectedBytes = source.length()
            val output = context.contentResolver.openOutputStream(target.uri, "w")
                ?: throw IOException("无法打开所选目录中的文件输出流")
            val copiedBytes = copyWithCancellation(
                source = source,
                output = output,
                totalBytes = expectedBytes,
                isCancelled = isCancelled,
                onProgress = onCopyProgress
            )
            if (copiedBytes != expectedBytes) {
                throw IOException("保存文件时长度不匹配：$copiedBytes / $expectedBytes 字节")
            }
            if (isCancelled()) throw CancellationException("下载已暂停")
            return SavedDownload(
                uri = target.uri,
                displayName = target.name ?: uniqueName,
                sizeBytes = copiedBytes,
                mimeType = mimeType
            )
        } catch (cancelled: CancellationException) {
            runCatching { target.delete() }
            throw cancelled
        } catch (error: Exception) {
            runCatching { target.delete() }
            if (error is SecurityException) {
                throw IOException("保存目录权限已失效，请重新选择保存文件夹", error)
            }
            throw error
        }
    }

    private fun copyWithCancellation(
        source: File,
        output: java.io.OutputStream,
        totalBytes: Long,
        isCancelled: () -> Boolean,
        onProgress: (Int) -> Unit
    ): Long {
        var copied = 0L
        var lastPercent = -1
        source.inputStream().buffered().use { input ->
            output.buffered().use { destination ->
                val buffer = ByteArray(1024 * 1024)
                while (true) {
                    if (isCancelled()) throw CancellationException("下载已暂停")
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    destination.write(buffer, 0, count)
                    copied += count
                    if (totalBytes > 0L) {
                        val percent = (copied * 100L / totalBytes).toInt().coerceIn(0, 100)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            onProgress(percent)
                        }
                    }
                }
                destination.flush()
            }
        }
        return copied
    }

    private fun uniqueMediaStoreName(
        context: Context,
        desiredName: String,
        relativePath: String
    ): String {
        val resolver = context.contentResolver
        val pathWithoutSlash = relativePath.trimEnd('/')
        val pathWithSlash = "$pathWithoutSlash/"
        val existingNames = HashSet<String>()
        val projection = arrayOf(
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.RELATIVE_PATH
        )
        val selection = MediaStore.MediaColumns.RELATIVE_PATH + " IN (?, ?)"
        resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            arrayOf(pathWithSlash, pathWithoutSlash),
            null
        )?.use { cursor ->
            val nameColumn = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
            val pathColumn = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
            if (nameColumn >= 0 && pathColumn >= 0) {
                while (cursor.moveToNext()) {
                    val storedPath = cursor.getString(pathColumn).orEmpty().trimEnd('/')
                    if (storedPath == pathWithoutSlash) {
                        cursor.getString(nameColumn)?.let(existingNames::add)
                    }
                }
            }
        }
        if (desiredName !in existingNames) return desiredName

        var suffix = 1
        var candidate: String
        do {
            candidate = BiliDownloadFileNamePolicy.nameWithSuffix(desiredName, suffix)
            suffix++
        } while (candidate in existingNames)
        return candidate
    }

    private fun uniqueDocumentName(folder: DocumentFile, desiredName: String): String {
        if (folder.findFile(desiredName) == null) return desiredName

        val extensionStart = desiredName.lastIndexOf('.').takeIf { it > 0 }
            ?: desiredName.length
        val base = desiredName.substring(0, extensionStart)
        val extension = desiredName.substring(extensionStart)
        var suffix = 1
        var candidate: String
        do {
            candidate = "$base ($suffix)$extension"
            suffix++
        } while (folder.findFile(candidate) != null)
        return candidate
    }

    private fun extensionForMime(mime: String, fallback: String): String {
        return when {
            mime.contains("mp4", true) || mime.contains("m4a", true) -> "m4a"
            mime.contains("mpeg", true) -> "mp3"
            mime.contains("webm", true) -> "webm"
            else -> fallback
        }
    }

    fun formatSize(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mb)
    }
}
