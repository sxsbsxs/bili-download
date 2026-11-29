package com.example.bilidl

/**
 * Decides when a resumed worker may replace the percentage shown before restart.
 *
 * A task can restart from the beginning of its pipeline even when its raw stream
 * checkpoint is reusable. Keep the saved percentage visible until the worker
 * reaches the same durable stage, then let the engine's first real callback
 * (including a legitimate CDN restart) become authoritative.
 */
internal object DownloadResumeCheckpointPolicy {
    private val transferStages = setOf("视频流", "音频流", "原始媒体流", "并行媒体流")

    fun normalizeStage(detail: String): String {
        val value = detail.trim()
        // Older versions stored the combined DASH detail itself as the Room stage.
        // Newer versions emit one stable label only after both initial checkpoints arrive.
        if (value.startsWith("并行媒体流 ·") ||
            (value.startsWith("视频 ") && value.contains("|") && value.contains("音频 "))
        ) {
            return "并行媒体流"
        }
        return value.substringBefore(" · ").trim()
    }

    fun hasReachedSavedCheckpoint(
        restoredProgress: Int,
        restoredStage: String,
        audioOnly: Boolean,
        currentProgress: Int,
        currentDetail: String
    ): Boolean {
        if (restoredProgress <= 0) return true

        val savedStage = normalizeStage(restoredStage)
        val currentStage = normalizeStage(currentDetail)
        val savedPhase = phase(savedStage)
        if (savedPhase != null) {
            return phase(currentStage) == savedPhase
        }

        // Older task records may contain only "已暂停" or another lifecycle
        // label because earlier versions overwrote the transfer stage.
        val isTransferSample = currentStage in transferStages &&
            currentDetail.contains(" · ")
        return when {
            restoredProgress < 49 -> isTransferSample
            audioOnly -> currentStage == "音频流" || currentStage == "原始媒体流"
            // A single-stream callback is emitted only after its CDN/range checkpoint
            // has been resolved, so its first value is authoritative even after a
            // legitimate full restart. Parallel DASH is gated by both stream snapshots.
            else -> currentStage in setOf(
                "视频流",
                "音频流",
                "原始媒体流",
                "并行媒体流"
            )
        }
    }

    private fun phase(stage: String): String? = when {
        stage == "视频流" -> "transfer:video"
        stage == "音频流" -> "transfer:audio"
        stage == "原始媒体流" -> "transfer:raw"
        stage == "并行媒体流" -> "transfer:dash"
        stage.contains("正在封装 MP4") -> "package:mp4"
        stage.contains("正在封装 M4A") -> "package:m4a"
        stage.contains("正在提取并封装 AAC") || stage == "正在提取音频" ->
            "package:aac"
        stage.contains("正在合并旧式 FLV") -> "package:flv"
        stage.contains("正在保存封面") -> "sidecar:cover"
        stage.contains("正在获取弹幕") -> "sidecar:danmaku"
        stage.contains("正在获取字幕") -> "sidecar:subtitle"
        stage.contains("正在保存 M4A") || stage.contains("正在保存音频文件") ->
            "publish:audio"
        stage.contains("正在保存 MP4") || stage.contains("正在保存视频文件") ->
            "publish:video"
        else -> null
    }
}
