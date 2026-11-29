package com.example.bilidl

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.example.bilidl.common.content.BiliContentExporter
import com.example.bilidl.common.content.BiliDanmaku
import com.example.bilidl.common.content.BiliDanmakuProtoParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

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
        destinationFolder: String = BiliDownloadFolder.DEFAULT,
        downloadDanmaku: Boolean = false,
        downloadSubtitles: Boolean = false,
        isCancelled: () -> Boolean = { false },
        progress: (Int, String) -> Unit
    ): SavedDownload = withContext(Dispatchers.IO) {
        val repository = BiliRepository { cookie }
        val source = repository.getPlaySource(video, qualityId)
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
        val directSegmentTemps = source.directSegments.mapIndexed { index, _ ->
            File(workDir, "${prefix}_direct_segment_${index + 1}.flv")
        }
        try {
            if (source.videoUrls.isNotEmpty()) {
                if (audioOnly) {
                    if (source.audioUrls.isEmpty()) throw IOException("这个视频没有独立音频流")
                    progress(3, "正在下载音频流")
                    downloadStream(source.audioUrls, audioTemp, cookie, concurrency, isCancelled) { value, speed ->
                        progress(3 + value * 78 / 100, "音频流 · $speed")
                    }
                    progress(84, "正在封装 M4A")
                    muxAudioToM4a(audioTemp, audioOutputTemp)
                    val saved = publishFile(
                        context,
                        audioOutputTemp,
                        video.title,
                        "m4a",
                        "audio/mp4",
                        destinationFolder
                    )
                    publishedUris.add(saved.uri)
                    val sidecars = exportSidecars(
                        context = context,
                        workDir = workDir,
                        prefix = prefix,
                        repository = repository,
                        video = video,
                        destinationFolder = destinationFolder,
                        downloadDanmaku = downloadDanmaku,
                        downloadSubtitles = downloadSubtitles,
                        isCancelled = isCancelled,
                        onPublished = { publishedUris.add(it) },
                        progress = progress
                    )
                    progress(100, completionDetail("音频已保存", sidecars))
                    completed = true
                    saved.copy(
                        additionalFiles = sidecars.resources.map { it.displayName },
                        additionalResources = sidecars.resources,
                        warnings = sidecars.warnings
                    )
                } else {
                    progress(2, "正在下载视频流")
                    downloadStream(source.videoUrls, videoTemp, cookie, concurrency, isCancelled) { value, speed ->
                        progress(2 + (value * if (source.audioUrls.isEmpty()) 92 else 45) / 100, "视频流 · $speed")
                    }
                    if (source.audioUrls.isNotEmpty()) {
                        progress(49, "正在下载音频流")
                        downloadStream(source.audioUrls, audioTemp, cookie, concurrency, isCancelled) { value, speed ->
                            progress(49 + value * 44 / 100, "音频流 · $speed")
                        }
                    }
                    progress(95, "正在封装 MP4")
                    muxToMp4(videoTemp, audioTemp.takeIf { it.exists() }, finalTemp)
                    val saved = publishFile(context, finalTemp, video.title, "mp4", "video/mp4", destinationFolder)
                    publishedUris.add(saved.uri)
                    val sidecars = exportSidecars(
                        context = context,
                        workDir = workDir,
                        prefix = prefix,
                        repository = repository,
                        video = video,
                        destinationFolder = destinationFolder,
                        downloadDanmaku = downloadDanmaku,
                        downloadSubtitles = downloadSubtitles,
                        isCancelled = isCancelled,
                        onPublished = { publishedUris.add(it) },
                        progress = progress
                    )
                    progress(100, completionDetail("下载完成", sidecars))
                    completed = true
                    saved.copy(
                    additionalFiles = sidecars.resources.map { it.displayName },
                    additionalResources = sidecars.resources,
                    warnings = sidecars.warnings
                )
                }
            } else {
                val segments = source.directSegments.ifEmpty {
                    source.directUrls.mapIndexed { index, url ->
                        BiliDirectSegment(listOf(url), 0L, 0L, index + 1)
                    }
                }
                if (segments.isEmpty()) throw IOException("B站没有返回可下载的直连分段")
                val isFlv = source.format.contains("flv", true)
                if (segments.size > 1 && !isFlv) {
                    throw IOException("B站返回多段非 FLV 直连流；为避免生成损坏文件，已停止下载")
                }
                if (audioOnly && isFlv) {
                    throw IOException("当前 B站返回旧式 FLV 分段流，暂不支持从该格式单独提取音频")
                }

                if (segments.size == 1) {
                    val reusableDirect = directTemp.isFile && if (isFlv) {
                        BiliFlvSegmentMerger.isValid(directTemp)
                    } else {
                        runCatching { inspectMp4OrThrow(directTemp, "源 MP4"); true }.getOrDefault(false)
                    }
                    if (!reusableDirect) {
                        downloadStreamWithRefresh(
                            repository = repository,
                            video = video,
                            qualityId = qualityId,
                            initialCandidates = segments.single().urls,
                            refreshedCandidates = { fresh ->
                                fresh.directSegments.firstOrNull()?.urls
                                    ?: fresh.directUrls
                            },
                            target = directTemp,
                            cookie = cookie,
                            concurrency = concurrency,
                            isCancelled = isCancelled,
                            onRefreshing = { progress(1, "CDN 拒绝访问，正在刷新直连地址…") }
                        ) { value, detail ->
                            progress(value.coerceIn(0, 99), "视频流 · $detail")
                        }
                    }
                    if (isFlv && !BiliFlvSegmentMerger.isValid(directTemp)) {
                        throw IOException("下载的 FLV 文件结构不完整，不能发布")
                    }
                    if (!isFlv) inspectMp4OrThrow(directTemp, "源 MP4")
                } else {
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
                            if (!BiliFlvSegmentMerger.isValid(target)) {
                                downloadStreamWithRefresh(
                                    repository = repository,
                                    video = video,
                                    qualityId = qualityId,
                                    initialCandidates = segment.urls,
                                    refreshedCandidates = { fresh ->
                                        fresh.directSegments.getOrNull(index)?.urls.orEmpty()
                                    },
                                    target = target,
                                    cookie = cookie,
                                    concurrency = concurrency,
                                    isCancelled = isCancelled,
                                    onRefreshing = {
                                        progress(2, "CDN 拒绝访问，正在刷新第 ${index + 1} 段地址…")
                                    }
                                ) { value, detail ->
                                    val combined = (
                                        completedWeight + weights[index] *
                                            value.coerceIn(0, 100) / 100.0
                                    ) / totalWeight
                                    progress(
                                        (2 + combined * 86).toInt().coerceIn(2, 89),
                                        "旧式视频分段 ${index + 1}/${segments.size} · $detail"
                                    )
                                }
                            }
                            if (!BiliFlvSegmentMerger.isValid(target)) {
                                throw IOException("第 ${index + 1} 段下载不完整，已保留断点供重试")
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
                            directTemp
                        )
                        directSegmentTemps.forEach(::deleteTransferArtifact)
                    }
                }

                if (audioOnly) {
                    inspectMp4OrThrow(directTemp, "源 MP4")
                    progress(84, "正在提取并封装 AAC 音频")
                    muxAudioToM4a(directTemp, audioOutputTemp)
                    val saved = publishFile(
                        context,
                        audioOutputTemp,
                        video.title,
                        "m4a",
                        "audio/mp4",
                        destinationFolder
                    )
                    publishedUris.add(saved.uri)
                    val sidecars = exportSidecars(
                        context = context,
                        workDir = workDir,
                        prefix = prefix,
                        repository = repository,
                        video = video,
                        destinationFolder = destinationFolder,
                        downloadDanmaku = downloadDanmaku,
                        downloadSubtitles = downloadSubtitles,
                        isCancelled = isCancelled,
                        onPublished = { publishedUris.add(it) },
                        progress = progress
                    )
                    progress(100, completionDetail("音频已保存", sidecars))
                    completed = true
                    saved.copy(
                        additionalFiles = sidecars.resources.map { it.displayName },
                        additionalResources = sidecars.resources,
                        warnings = sidecars.warnings
                    )
                } else {
                    val ext = if (source.format.contains("flv", true)) "flv" else "mp4"
                    val mime = if (ext == "flv") "video/x-flv" else "video/mp4"
                    if (ext == "flv") {
                        FlvContainerValidator.validate(directTemp)
                    } else {
                        inspectMp4OrThrow(directTemp, "源 MP4")
                    }
                    val saved = publishFile(context, directTemp, video.title, ext, mime, destinationFolder)
                    publishedUris.add(saved.uri)
                    val sidecars = exportSidecars(
                        context = context,
                        workDir = workDir,
                        prefix = prefix,
                        repository = repository,
                        video = video,
                        destinationFolder = destinationFolder,
                        downloadDanmaku = downloadDanmaku,
                        downloadSubtitles = downloadSubtitles,
                        isCancelled = isCancelled,
                        onPublished = { publishedUris.add(it) },
                        progress = progress
                    )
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
                (listOf(videoTemp, audioTemp, directTemp) + directSegmentTemps).forEach { file ->
                    file.delete()
                    File(file.absolutePath + ".ranges").delete()
                    File(file.absolutePath + ".meta").delete()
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

    private suspend fun downloadStreamWithRefresh(
        repository: BiliRepository,
        video: BiliVideo,
        qualityId: Int,
        initialCandidates: List<String>,
        refreshedCandidates: (BiliPlaySource) -> List<String>,
        target: File,
        cookie: String?,
        concurrency: Int,
        isCancelled: () -> Boolean,
        onRefreshing: () -> Unit = {},
        onProgress: (Int, String) -> Unit
    ) {
        try {
            downloadStream(
                initialCandidates,
                target,
                cookie,
                concurrency,
                isCancelled,
                onProgress
            )
        } catch (error: Exception) {
            if (BiliDownloadRetryPolicy.httpStatus(error) != 403) throw error
            onRefreshing()
            val refreshed = try {
                repository.getPlaySource(video, qualityId)
            } catch (refreshError: Exception) {
                throw IOException(
                    "CDN 返回 HTTP 403，刷新视频地址失败：" +
                        (refreshError.message ?: "B站暂时没有返回可用地址"),
                    refreshError
                )
            }
            val candidates = refreshedCandidates(refreshed).distinct()
            if (candidates.isEmpty()) {
                throw IOException("CDN 返回 HTTP 403，刷新后没有同类型可用地址", error)
            }
            downloadStream(
                candidates,
                target,
                cookie,
                concurrency,
                isCancelled,
                onProgress
            )
        }
    }

    private fun deleteTransferArtifact(file: File) {
        file.delete()
        File(file.absolutePath + ".ranges").delete()
        File(file.absolutePath + ".meta").delete()
    }

    private fun exportSidecars(
        context: Context,
        workDir: File,
        prefix: String,
        repository: BiliRepository,
        video: BiliVideo,
        destinationFolder: String,
        downloadDanmaku: Boolean,
        downloadSubtitles: Boolean,
        isCancelled: () -> Boolean,
        onPublished: (Uri) -> Unit,
        progress: (Int, String) -> Unit
    ): SidecarSummary {
        if (!downloadDanmaku && !downloadSubtitles) return SidecarSummary(emptyList(), emptyList())

        val files = ArrayList<SavedResource>()
        val warnings = ArrayList<String>()

        if (downloadDanmaku) {
            try {
                progress(96, "正在获取弹幕")
                val requestedSegments = (
                    (video.durationSeconds.coerceAtLeast(1) + DANMAKU_SEGMENT_SECONDS - 1) /
                        DANMAKU_SEGMENT_SECONDS
                    )
                val segmentCount = requestedSegments.coerceIn(1, MAX_DANMAKU_SEGMENTS)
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
                            "application/xml",
                            destinationFolder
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
                progress(98, "正在获取字幕")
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
                                        "application/x-subrip",
                                        destinationFolder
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

    private suspend fun downloadStream(
        candidates: List<String>,
        target: File,
        cookie: String?,
        concurrency: Int,
        isCancelled: () -> Boolean,
        onProgress: (Int, String) -> Unit
    ) {
        SegmentedHttpDownloader.download(
            candidates,
            target,
            cookie,
            concurrency,
            isCancelled,
            onProgress
        )
    }

    private fun muxToMp4(videoFile: File, audioFile: File?, output: File) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = if (audioFile != null) MediaExtractor() else null
        var muxer: MediaMuxer? = null
        try {
            videoExtractor.setDataSource(videoFile.absolutePath)
            val videoTrack = findTrack(videoExtractor, "video/")
                ?: throw IOException("视频流格式无法由当前 Android 设备读取")
            var audioTrack = -1
            if (audioExtractor != null && audioFile != null) {
                audioExtractor.setDataSource(audioFile.absolutePath)
                audioTrack = findTrack(audioExtractor, "audio/")
                    ?: throw IOException("音频流格式无法由当前 Android 设备读取")
            }

            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outVideo = muxer.addTrack(videoExtractor.getTrackFormat(videoTrack))
            val outAudio = if (audioTrack >= 0 && audioExtractor != null) {
                muxer.addTrack(audioExtractor.getTrackFormat(audioTrack))
            } else {
                -1
            }
            muxer.start()
            val videoBuffer = sampleBuffer(videoExtractor.getTrackFormat(videoTrack))
            val audioBuffer = if (audioTrack >= 0 && audioExtractor != null) {
                sampleBuffer(audioExtractor.getTrackFormat(audioTrack))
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
                muxer = muxer
            )
            muxer.stop()
            inspectMp4OrThrow(output, "MP4")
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
    private fun muxAudioToM4a(audioFile: File, output: File) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(audioFile.absolutePath)
            val audioTrack = findTrack(extractor, "audio/")
                ?: throw IOException("下载的音频流中没有可读取的音轨")
            val format = extractor.getTrackFormat(audioTrack)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime != "audio/mp4a-latm") {
                throw IOException("当前 B站返回的音频编码为 $mime，暂不支持无损封装为 M4A")
            }

            output.parentFile?.mkdirs()
            output.delete()
            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outputTrack = muxer.addTrack(format)
            muxer.start()

            val buffer = sampleBuffer(format)
            var sample = readNextSample(extractor, buffer)
            while (sample != null) {
                muxer.writeSampleData(outputTrack, buffer, sample)
                extractor.advance()
                sample = readNextSample(extractor, buffer)
            }
            muxer.stop()

            inspectMp4OrThrow(output, "M4A")
            if (output.length() <= 0L) throw IOException("生成的 M4A 文件为空")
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
        return java.nio.ByteBuffer.allocate(capacity)
    }

    private fun readNextSample(
        extractor: MediaExtractor,
        buffer: java.nio.ByteBuffer
    ): MediaCodec.BufferInfo? {
        val presentationTimeUs = extractor.sampleTime
        if (presentationTimeUs < 0L) return null

        buffer.clear()
        val size = extractor.readSampleData(buffer, 0)
        if (size < 0) return null

        return MediaCodec.BufferInfo().apply {
            set(0, size, presentationTimeUs, extractor.sampleFlags)
            buffer.position(0)
            buffer.limit(size)
        }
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
        muxer: MediaMuxer
    ) {
        var videoSample = readNextSample(videoExtractor, videoBuffer)
        var audioSample = if (audioExtractor != null && audioBuffer != null) {
            readNextSample(audioExtractor, audioBuffer)
        } else {
            null
        }

        while (videoSample != null || audioSample != null) {
            val writeVideo = audioSample == null ||
                (videoSample != null &&
                    videoSample.presentationTimeUs <= audioSample.presentationTimeUs)

            if (writeVideo) {
                val sample = videoSample ?: break
                muxer.writeSampleData(videoOutputTrack, videoBuffer, sample)
                videoExtractor.advance()
                videoSample = readNextSample(videoExtractor, videoBuffer)
            } else {
                val extractor = audioExtractor ?: break
                val buffer = audioBuffer ?: break
                val sample = audioSample ?: break
                muxer.writeSampleData(audioOutputTrack, buffer, sample)
                extractor.advance()
                audioSample = readNextSample(extractor, buffer)
            }
        }
    }

    private fun publishFile(
        context: Context,
        source: File,
        title: String,
        extension: String,
        mimeType: String,
        folderName: String
    ): SavedDownload {
        val safeTitle = title
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(80)
            .ifBlank { "BiliDl video" }
        val displayName = safeTitle + "." + extension
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(
                MediaStore.MediaColumns.RELATIVE_PATH,
                BiliDownloadFolder.relativePath(Environment.DIRECTORY_DOWNLOADS, folderName)
            )
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val uri = resolver.insert(collection, values) ?: throw IOException("无法创建下载文件")
        try {
            val expectedBytes = source.length()
            if (expectedBytes <= 0L) throw IOException("待保存文件为空")
            val copiedBytes = source.inputStream().buffered().use { input ->
                resolver.openOutputStream(uri, "w")?.use { output ->
                    input.copyTo(output)
                } ?: throw IOException("无法写入下载文件")
            }
            if (copiedBytes != expectedBytes) {
                throw IOException("保存文件时长度不匹配：$copiedBytes / $expectedBytes 字节")
            }
            val complete = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            if (resolver.update(uri, complete, null, null) <= 0) {
                throw IOException("下载文件已写入，但无法完成 MediaStore 发布")
            }
            return SavedDownload(uri, displayName, copiedBytes, mimeType)
        } catch (error: Exception) {
            resolver.delete(uri, null, null)
            throw error
        }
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
