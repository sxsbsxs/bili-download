package com.example.bilidl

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
    fun dualStreamCheckpointWaitsForBothValidatedInitialSnapshots() {
        val previouslyStoredLegacyStage =
            "视频 71% · 4.2 MB/s  |  音频 73% · 3.8 MB/s"
        assertFalse(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 67,
                restoredStage = previouslyStoredLegacyStage,
                audioOnly = false,
                currentProgress = 67,
                currentDetail = "正在校验双流断点 · 视频 74%  |  音频 0%"
            )
        )
        assertTrue(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 67,
                restoredStage = previouslyStoredLegacyStage,
                audioOnly = false,
                currentProgress = 72,
                currentDetail = "并行媒体流 · 视频 80% · 4.1 MB/s  |  音频 76% · 3.9 MB/s"
            )
        )
    }

    @Test
    fun legacyPausedFlvTaskCanValidateAtItsFirstMergePhase() {
        assertTrue(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 94,
                restoredStage = "已暂停",
                audioOnly = false,
                currentProgress = 90,
                currentDetail = "正在合并旧式 FLV 分段 · 0%"
            )
        )
    }

    @Test
    fun legacyPausedSingleStreamCanAdoptARealCdnRestartPercentage() {
        assertTrue(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 76,
                restoredStage = "已暂停",
                audioOnly = false,
                currentProgress = 3,
                currentDetail = "视频流 · 正在重新接收"
            )
        )
    }

    @Test
    fun legacyPausedDualStreamTaskCanValidateAfterBothSnapshotsArrive() {
        assertTrue(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 72,
                restoredStage = "已暂停",
                audioOnly = false,
                currentProgress = 70,
                currentDetail = "并行媒体流 · 视频 80% · 4.1 MB/s  |  音频 76% · 3.9 MB/s"
            )
        )
    }

    @Test
    fun audioOnlyTaskCannotAcceptDualTrackDashCheckpoint() {
        assertFalse(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 40,
                restoredStage = "已暂停",
                audioOnly = true,
                currentProgress = 40,
                currentDetail = "并行媒体流 · 视频 40% | 音频 40%"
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
    fun legacyPausedRecordsWaitUntilARecognizedPipelinePhase() {
        assertFalse(
            DownloadResumeCheckpointPolicy.hasReachedSavedCheckpoint(
                restoredProgress = 32,
                restoredStage = "已暂停",
                audioOnly = false,
                currentProgress = 30,
                currentDetail = "正在准备下载"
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
