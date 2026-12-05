package com.sxsbsxs.bilivdl.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadTaskProgressPolicyTest {
    @Test
    fun parsesMediaStoreAndSafCopyProgress() {
        assertEquals(37, DownloadTaskProgressPolicy.copyPercent("正在保存 MP4 文件 · 37%"))
        assertEquals(0, DownloadTaskProgressPolicy.copyPercent("正在保存音频文件 · 0%"))
        assertEquals(100, DownloadTaskProgressPolicy.copyPercent("正在保存 MP4 文件 · 100%"))
    }

    @Test
    fun doesNotTreatMuxProgressAsFileCopyProgress() {
        assertNull(DownloadTaskProgressPolicy.copyPercent("正在封装 MP4 · 媒体样本处理 2/4"))
        assertNull(DownloadTaskProgressPolicy.copyPercent("正在下载视频流 · 37%"))
    }

    @Test
    fun parsesDanmakuAndSubtitleSegmentProgress() {
        assertEquals(50, DownloadTaskProgressPolicy.sidecarPercent("正在获取弹幕 3/6"))
        assertEquals(100, DownloadTaskProgressPolicy.sidecarPercent("正在获取字幕 2/2"))
        assertEquals(0, DownloadTaskProgressPolicy.sidecarPercent("正在获取弹幕 0/8"))
    }

    @Test
    fun rejectsMissingOrInvalidSidecarTotals() {
        assertNull(DownloadTaskProgressPolicy.sidecarPercent("正在获取字幕"))
        assertNull(DownloadTaskProgressPolicy.sidecarPercent("正在获取字幕 0/0"))
        assertNull(DownloadTaskProgressPolicy.sidecarPercent("正在下载视频流 3/6"))
    }
}
