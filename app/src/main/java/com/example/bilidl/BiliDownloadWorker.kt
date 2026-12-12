package com.example.bilidl

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.bilidl.data.local.entity.DownloadResourceEntity
import com.example.bilidl.data.local.entity.DownloadTaskEntity
import com.example.bilidl.data.local.entity.DownloadTaskStatus
import com.example.bilidl.data.repository.BiliDownloadTaskRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BiliDownloadWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID).orEmpty()
        val taskRepository = BiliDownloadTaskRepository.getInstance(applicationContext)
        val settings = applicationContext.getSharedPreferences("ui", Context.MODE_PRIVATE)
        val sourceMode = BiliDownloadSourceMode.fromCode(
            settings.getInt(
                BiliDownloadSourcePolicy.KEY_MODE,
                BiliDownloadSourceMode.AUTO_PROBE.code
            )
        )
        val customHost = settings.getString(
            BiliDownloadSourcePolicy.KEY_CUSTOM_HOST,
            BiliDownloadSourcePreset.ALI.host
        )?.let(BiliDownloadSourcePolicy::normalizeHost) ?: BiliDownloadSourcePreset.ALI.host
        val autoRefreshExpiredUrls = settings.getBoolean(
            BiliDownloadRetryPolicy.PREF_AUTO_REFRESH_EXPIRED_URLS,
            true
        )
        val maxRetries = (inputData.getInt(KEY_RETRY_COUNT, -1).takeIf { it >= 0 }
            ?: settings.getInt(
                BiliDownloadRetryPolicy.PREF_RETRY_COUNT,
                3
            )).coerceIn(0, 5)
        return try {
            setForeground(foregroundInfo())
            val bvid = inputData.getString(KEY_BVID)
            val aid = inputData.getLong(KEY_AID, 0L)
            val cid = inputData.getLong(KEY_CID, 0L)
            val title = inputData.getString(KEY_TITLE).orEmpty()
            val uploader = inputData.getString(KEY_UPLOADER).orEmpty()
            val partName = inputData.getString(KEY_PART_NAME).orEmpty()
            val pageCount = inputData.getInt(KEY_PAGE_COUNT, 1).coerceAtLeast(1)
            val quality = inputData.getInt(KEY_QUALITY, 80)
            val audioOnly = inputData.getBoolean(KEY_AUDIO_ONLY, false)
            val downloadDanmaku = inputData.getBoolean(KEY_DOWNLOAD_DANMAKU, false)
            val downloadSubtitles = inputData.getBoolean(KEY_DOWNLOAD_SUBTITLES, false)
            val downloadCover = inputData.getBoolean(KEY_DOWNLOAD_COVER, false)
            val videoChoice = BiliStreamChoice.fromStorage(inputData.getString(KEY_VIDEO_CHOICE))
            val audioChoice = BiliStreamChoice.fromStorage(inputData.getString(KEY_AUDIO_CHOICE))
            val includeAudio = inputData.getBoolean(KEY_INCLUDE_AUDIO, true)
            val coverUrl = inputData.getString(KEY_COVER_URL)?.takeIf { it.isNotBlank() }
            val durationSeconds = inputData.getInt(KEY_DURATION, 0)
            val page = inputData.getInt(KEY_PAGE, 1)
            val transferId = inputData.getString(KEY_TASK_ID).orEmpty()
            val concurrency = inputData.getInt(
                KEY_CONCURRENT,
                DownloadConcurrencyPolicy.connectionsForIndex(DownloadConcurrencyPolicy.DEFAULT_INDEX)
            )
            val fileNameOverride = inputData.getString(KEY_FILE_NAME_OVERRIDE).orEmpty()
            val outputExtension = inputData.getString(KEY_OUTPUT_EXTENSION).orEmpty()
                .ifBlank { "auto" }
            if (taskId.isBlank()) {
                return Result.failure(workDataOf(KEY_ERROR to "任务编号缺失"))
            }

            taskRepository.registerTask(
                DownloadTaskEntity(
                    taskId = taskId,
                    bvid = bvid,
                    aid = aid,
                    cid = cid,
                    pageNumber = page,
                    title = title,
                    uploader = uploader,
                    durationSeconds = durationSeconds,
                    coverUrl = coverUrl,
                    qualityId = quality,
                    audioOnly = audioOnly,
                    downloadDanmaku = downloadDanmaku,
                    downloadSubtitles = downloadSubtitles,
                    downloadCover = downloadCover,
                    videoStreamChoice = videoChoice?.toStorage(),
                    audioStreamChoice = audioChoice?.toStorage(),
                    includeAudio = includeAudio
                )
            )
            if (cid <= 0L || (bvid.isNullOrBlank() && aid <= 0L)) {
                taskRepository.markFailed(taskId, "下载参数无效")
                return Result.failure(workDataOf(KEY_ERROR to "下载参数无效"))
            }

            val persistedTask = taskRepository.getTask(taskId)
            val persistedStatus = persistedTask?.status
            val restoredProgress = persistedTask?.progress?.coerceIn(0, 99) ?: 0
            val restoredStage = DownloadResumeCheckpointPolicy.normalizeStage(
                persistedTask?.stage.orEmpty()
            )
            if (persistedStatus == DownloadTaskStatus.FAILED || persistedStatus == DownloadTaskStatus.PAUSED) {
                taskRepository.markQueued(
                    taskId,
                    "任务已重新加入队列",
                    countAttempt = true,
                    preserveStage = true
                )
            }
            taskRepository.markRunning(taskId)
            val initialDetail = if (restoredProgress > 0) {
                "正在恢复下载断点 · $restoredProgress%"
            } else {
                "正在准备下载"
            }
            setProgress(workDataOf(KEY_PROGRESS to restoredProgress, KEY_DETAIL to initialDetail))
            setForeground(foregroundInfo(restoredProgress, initialDetail))

            val video = BiliVideo(
                bvid = bvid,
                aid = aid,
                cid = cid,
                page = page,
                title = title,
                uploader = uploader,
                durationSeconds = durationSeconds,
                coverUrl = coverUrl,
                cover = null,
                qualities = emptyList(),
                pages = if (pageCount > 1 && partName.isNotBlank()) {
                    listOf(BiliPage(page, cid, partName, durationSeconds))
                } else {
                    emptyList()
                },
                pageCount = pageCount
            )
            var lastReportedPercent = -1
            var lastReportedDetail = ""
            var lastPersistedPercent = restoredProgress
            var lastPersistedStage = restoredStage
            var progressCheckpointValidated = restoredProgress == 0
            val progressLock = Any()
            data class PendingProgress(
                val progress: Int,
                val stage: String,
                val detail: String,
                val allowRegression: Boolean
            )
            // The engine exposes a synchronous progress callback. Queue durable Room
            // updates in order instead of blocking its transfer thread.
            val progressUpdates = Channel<PendingProgress>(Channel.UNLIMITED)
            val progressWriterScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val progressWriterJob = progressWriterScope.launch {
                for (update in progressUpdates) {
                    runCatching {
                        taskRepository.reportProgress(
                            taskId = taskId,
                            progress = update.progress,
                            stage = update.stage,
                            detail = update.detail,
                            allowRegression = update.allowRegression
                        )
                    }.onFailure {
                        android.util.Log.w("BiliDownloadWorker", "Unable to persist progress for $taskId", it)
                    }
                }
            }
            val saved = try {
                BiliDownloadEngine.download(
                applicationContext,
                video,
                quality,
                audioOnly,
                transferId.ifBlank { id.toString() },
                concurrency,
                SecureCookieStore.loadCookieHeader(applicationContext)
                    ?: SecureCookieStore.load(applicationContext),
                downloadDanmaku = downloadDanmaku,
                downloadSubtitles = downloadSubtitles,
                downloadCover = downloadCover,
                videoChoice = videoChoice,
                audioChoice = audioChoice,
                includeAudio = includeAudio,
                sourceMode = sourceMode,
                customHost = customHost,
                fileNameOverride = fileNameOverride,
                outputExtension = outputExtension,
                isCancelled = { isStopped },
                onTransferStats = { downloadedBytes, totalBytes, speedBytesPerSec ->
                    DownloadLiveTransferStats.update(
                        taskId,
                        downloadedBytes,
                        totalBytes,
                        speedBytesPerSec
                    )
                },
                onDiagnostics = { connections, chunks, host ->
                    DownloadLiveTransferStats.updateDiagnostics(taskId, connections, chunks, host)
                }
            ) { percent, detail ->
                synchronized(progressLock) {
                    // The range engine reports each buffer write; update WorkManager
                    // only when the visible percentage or stage actually changes.
                    if (percent != lastReportedPercent || detail != lastReportedDetail) {
                        lastReportedPercent = percent
                        lastReportedDetail = detail
                        val stage = DownloadResumeCheckpointPolicy.normalizeStage(detail)
                        val validatesSavedProgress = !progressCheckpointValidated &&
                            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                                restoredProgress = restoredProgress,
                                restoredStage = restoredStage,
                                audioOnly = audioOnly,
                                currentProgress = percent,
                                currentDetail = detail
                            )
                        if (validatesSavedProgress) progressCheckpointValidated = true

                        // Until the saved phase is reached, keep the last durable
                        // percentage visible. The first callback in that phase is
                        // authoritative: it may continue the range checkpoint or
                        // legitimately report a lower value after a CDN restart.
                        val waitingForCheckpoint = !progressCheckpointValidated
                        val visibleProgress = if (waitingForCheckpoint) restoredProgress else percent
                        val visibleDetail = if (waitingForCheckpoint) {
                            "正在校验下载断点 · $restoredProgress%"
                        } else {
                            detail
                        }
                        val progressData = workDataOf(
                            KEY_PROGRESS to visibleProgress,
                            KEY_DETAIL to visibleDetail
                        )
                        setProgressAsync(progressData)
                        setForegroundAsync(foregroundInfo(visibleProgress, visibleDetail))

                        // Persist only meaningful progress changes. Speed samples are
                        // published live, while Room stores a stable stage and percentage.
                        val isTransientDualStage =
                            stage == "正在并行下载视频和音频" || stage == "正在校验双流断点"
                        if (!waitingForCheckpoint && !isTransientDualStage && taskId.isNotBlank() &&
                            (validatesSavedProgress ||
                                visibleProgress - lastPersistedPercent >= 3 ||
                                stage != lastPersistedStage ||
                                visibleProgress >= 100)
                        ) {
                            val queued = progressUpdates.trySend(
                                PendingProgress(
                                    progress = visibleProgress,
                                    stage = stage,
                                    detail = detail,
                                    allowRegression = validatesSavedProgress
                                )
                            ).isSuccess
                            if (queued) {
                                lastPersistedPercent = visibleProgress
                                lastPersistedStage = stage
                            }
                        }
                    }
                }
            }
            } finally {
                progressUpdates.close()
                withContext(NonCancellable) { progressWriterJob.join() }
                progressWriterScope.cancel()
            }
            if (taskId.isNotBlank()) {
                val sidecarEntities = saved.additionalResources.mapIndexed { index, resource ->
                    DownloadResourceEntity(
                        resourceId = "$taskId:sidecar:$index:${resource.resourceType}",
                        taskId = taskId,
                        resourceType = resource.resourceType,
                        displayName = resource.displayName,
                        mimeType = resource.mimeType,
                        contentUri = resource.uri.toString(),
                        sizeBytes = resource.sizeBytes
                    )
                }
                taskRepository.markCompleted(
                    taskId = taskId,
                    outputUri = saved.uri.toString(),
                    outputName = saved.displayName,
                    mimeType = saved.mimeType,
                    sizeBytes = saved.sizeBytes,
                    additionalResources = sidecarEntities
                )
            }
            Result.success(
                workDataOf(
                    KEY_URI to saved.uri.toString(),
                    KEY_FILE_NAME to saved.displayName,
                    KEY_SIZE_TEXT to buildString {
                        append(BiliDownloadEngine.formatSize(saved.sizeBytes))
                        if (saved.additionalFiles.isNotEmpty()) {
                            append(" · 附加文件：")
                            append(saved.additionalFiles.joinToString("、"))
                        }
                        if (saved.warnings.isNotEmpty()) {
                            append(" · ")
                            append(saved.warnings.joinToString("；"))
                        }
                    },
                    KEY_CONTENT_FILES to saved.additionalFiles.toTypedArray(),
                    KEY_CONTENT_WARNINGS to saved.warnings.toTypedArray(),
                    KEY_PROGRESS to 100
                )
            )
        } catch (error: kotlinx.coroutines.CancellationException) {
            if (taskId.isNotBlank()) {
                withContext(NonCancellable + Dispatchers.IO) {
                    taskRepository.markPaused(taskId, "任务已取消")
                }
            }
            throw error
        } catch (error: Throwable) {
            // Regex/initializer/linkage failures extend Error rather than Exception.
            // Persist recoverable linkage failures so the task never remains stuck on
            // the generic “正在恢复下载任务” state, but never swallow VM-fatal errors.
            if (error is VirtualMachineError || error is ThreadDeath) throw error
            val failureMessage = describeDownloadFailure(error)
            android.util.Log.e(
                "BiliDownloadWorker",
                "Download task $taskId failed on attempt $runAttemptCount",
                error
            )
            val refreshPlaybackAddress = autoRefreshExpiredUrls &&
                BiliDownloadRetryPolicy.shouldRefreshPlaybackAddress(error)
            val shouldRetry = runAttemptCount < maxRetries &&
                (refreshPlaybackAddress || BiliDownloadRetryPolicy.isRetryable(error))
            if (shouldRetry) {
                if (taskId.isNotBlank()) {
                    taskRepository.markQueued(
                        taskId,
                        if (refreshPlaybackAddress) {
                            "CDN 地址失效：$failureMessage；正在重新获取播放地址后重试"
                        } else {
                            "本次下载失败：$failureMessage；等待自动重试"
                        },
                        countAttempt = true,
                        errorMessage = failureMessage,
                        preserveStage = true
                    )
                }
                Result.retry()
            } else {
                if (taskId.isNotBlank()) {
                    taskRepository.markFailed(taskId, failureMessage)
                }
                Result.failure(workDataOf(KEY_ERROR to failureMessage))
            }
        }
    }

    private fun describeDownloadFailure(error: Throwable): String {
        val chain = generateSequence(error) { it.cause }.take(8).toList()
        val types = chain.map { it.javaClass.simpleName.ifBlank { it.javaClass.name } }
            .distinct()
            .joinToString(" → ")
        val details = mutableListOf("异常链：$types")
        val patternError = chain.filterIsInstance<java.util.regex.PatternSyntaxException>().firstOrNull()
        if (patternError != null) {
            details += "根本原因：PatternSyntaxException"
            details += "正则错误：${patternError.description}"
            details += "错误正则：${patternError.pattern}"
            details += "错误位置：${patternError.index}"
        } else {
            val root = chain.lastOrNull()
            val message = root?.message?.trim()?.takeIf(String::isNotBlank)
                ?: chain.firstNotNullOfOrNull { it.message?.trim()?.takeIf(String::isNotBlank) }
                ?: "异常未提供详细文本"
            details += "根本原因：${root?.javaClass?.simpleName ?: "Exception"}"
            details += "详细信息：$message"
        }
        // Keep the failed class name (for example d5.L) and every distinct cause message.
        chain.mapNotNull { it.message?.trim()?.takeIf(String::isNotBlank) }
            .distinct()
            .filterNot { message -> details.any { it.endsWith(message) } }
            .forEach { details += "调用上下文：$it" }
        return details.joinToString("\n").take(2400)
    }

    private fun foregroundInfo(
        progress: Int? = null,
        detail: String = ""
    ): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "BiliDl 下载", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val isComplete = progress != null && progress >= 100
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(com.sxsbsxs.bilidl.R.drawable.ic_stat_download)
            .setContentTitle(if (isComplete) "BiliDl 下载完成" else "BiliDl 正在下载")
            .setContentText(detail.ifBlank { inputData.getString(KEY_TITLE).orEmpty() })
            .setOngoing(!isComplete)
            .setOnlyAlertOnce(true)
            .setProgress(100, (progress ?: 0).coerceIn(0, 100), progress == null)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val KEY_BVID = "bvid"
        const val KEY_AID = "aid"
        const val KEY_CID = "cid"
        const val KEY_TITLE = "title"
        const val KEY_UPLOADER = "uploader"
        const val KEY_PART_NAME = "part_name"
        const val KEY_PAGE_COUNT = "page_count"
        const val KEY_QUALITY = "quality"
        const val KEY_AUDIO_ONLY = "audio_only"
        const val KEY_DOWNLOAD_DANMAKU = "download_danmaku"
        const val KEY_DOWNLOAD_SUBTITLES = "download_subtitles"
        const val KEY_DOWNLOAD_COVER = "download_cover"
        const val KEY_VIDEO_CHOICE = "video_stream_choice"
        const val KEY_AUDIO_CHOICE = "audio_stream_choice"
        const val KEY_INCLUDE_AUDIO = "include_audio"
        const val KEY_COVER_URL = "cover_url"
        const val KEY_DURATION = "duration_seconds"
        const val KEY_PAGE = "page_number"
        const val KEY_CONTENT_FILES = "content_files"
        const val KEY_CONTENT_WARNINGS = "content_warnings"
        const val KEY_CONCURRENT = "concurrent"
        const val KEY_FILE_NAME_OVERRIDE = "file_name_override"
        const val KEY_RETRY_COUNT = "retry_count"
        const val KEY_OUTPUT_EXTENSION = "output_extension"
        const val KEY_PROGRESS = "progress"
        const val KEY_DETAIL = "detail"
        const val KEY_ERROR = "error"
        const val KEY_URI = "uri"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_SIZE_TEXT = "size_text"
        const val CHANNEL_ID = "bilidl_downloads"
        const val NOTIFICATION_ID = 4107
    }
}
