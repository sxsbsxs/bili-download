package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadResumeCheckpointPolicyTest {

    @Test
    fun savedAudioCheckpointDoesNotValidateDuringEarlierVideoPhase() {
        assertFalse(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 72,
                restoredStage = "音频流 · 6.4 MiB/s",
                audioOnly = false,
                currentProgress = 41,
                currentDetail = "视频流 · 8.1 MiB/s"
            )
        )
        assertTrue(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 72,
                restoredStage = "音频流 · 6.4 MiB/s",
                audioOnly = false,
                currentProgress = 53,
                currentDetail = "音频流 · 7.2 MiB/s"
            )
        )
    }

    @Test
    fun packagingCheckpointMatchesTheSamePackagingPhase() {
        assertFalse(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 95,
                restoredStage = "正在封装 MP4 · 媒体样本处理 2/4",
                audioOnly = false,
                currentProgress = 53,
                currentDetail = "音频流 · 7.2 MiB/s"
            )
        )
        assertTrue(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 95,
                restoredStage = "正在封装 MP4 · 媒体样本处理 2/4",
                audioOnly = false,
                currentProgress = 93,
                currentDetail = "正在封装 MP4 · 媒体样本处理 0/4"
            )
        )
    }

    @Test
    fun mediaPublishingLabelsAreNormalizedToOnePhase() {
        assertEquals(
            "publish:video",
            DownloadResumeCheckpointPolicy.run {
                phaseForTest("正在保存 MP4")
            }
        )
        assertTrue(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 98,
                restoredStage = "正在保存 MP4",
                audioOnly = false,
                currentProgress = 98,
                currentDetail = "正在保存视频文件 · 26%"
            )
        )
    }

    @Test
    fun legacyPausedRecordsFallBackToTheFirstRealTransferSample() {
        assertFalse(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 32,
                restoredStage = "已暂停",
                audioOnly = false,
                currentProgress = 30,
                currentDetail = "正在封装 MP4"
            )
        )
        assertTrue(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 32,
                restoredStage = "已暂停",
                audioOnly = false,
                currentProgress = 3,
                currentDetail = "视频流 · 1.8 MiB/s"
            )
        )
    }
}
