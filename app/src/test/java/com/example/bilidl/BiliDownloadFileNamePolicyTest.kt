package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliDownloadFileNamePolicyTest {
    @Test
    fun replacesVideoAndPartTokensAndSanitizesIllegalCharacters() {
        val name = BiliDownloadFileNamePolicy.render(
            "{VideoName}-{PartName}",
            BiliDownloadFileNamePolicy.DEFAULT_MIXED_TEMPLATE,
            "Video/Name:*?",
            "第二集|特别篇"
        )
        assertEquals("Video_Name-第二集_特别篇", name)
    }

    @Test
    fun replacesBvidUploaderAndPageTokens() {
        val name = BiliDownloadFileNamePolicy.render(
            "{UPName}-{VideoName}-{Page}-{BVID}",
            BiliDownloadFileNamePolicy.DEFAULT_MIXED_TEMPLATE,
            "标题",
            "",
            bvid = "BV1xx411c7mD",
            upName = "UP 主",
            page = "2"
        )
        assertEquals("UP 主-标题-2-BV1xx411c7mD", name)
    }

    @Test
    fun blankTemplateUsesAvNumberAndVideoTitleByDefault() {
        val name = BiliDownloadFileNamePolicy.render(
            " ",
            BiliDownloadFileNamePolicy.DEFAULT_MIXED_TEMPLATE,
            "Sample",
            "P2",
            aid = "123456"
        )
        assertEquals("AV123456-Sample", name)
    }

    @Test
    fun defaultAvFilenameAddsPageNumberOnlyForMultipartVideos() {
        val singlePart = BiliDownloadFileNamePolicy.render(
            " ",
            BiliDownloadFileNamePolicy.DEFAULT_MIXED_TEMPLATE,
            "Sample",
            "",
            aid = "123456"
        )
        val secondPart = BiliDownloadFileNamePolicy.render(
            " ",
            BiliDownloadFileNamePolicy.DEFAULT_MIXED_TEMPLATE,
            "Sample",
            "",
            page = "2",
            aid = "123456"
        )
        assertEquals("AV123456-Sample", singlePart)
        assertEquals("AV123456-Sample-2", secondPart)
    }

    @Test
    fun supportsAvNumberTokenInCustomTemplates() {
        val name = BiliDownloadFileNamePolicy.render(
            "AV{AV号}-{视频标题}",
            BiliDownloadFileNamePolicy.DEFAULT_MIXED_TEMPLATE,
            "标题",
            "",
            aid = "98765"
        )
        assertEquals("AV98765-标题", name)
    }

    @Test
    fun acceptsPlainChineseFilenameTokens() {
        val name = BiliDownloadFileNamePolicy.render(
            "{视频标题}-{分P标题}-{UP主名称}-{视频编号}-{分P序号}",
            BiliDownloadFileNamePolicy.DEFAULT_MIXED_TEMPLATE,
            "视频标题",
            "第二集",
            bvid = "BV1xx411c7mD",
            upName = "UP 主",
            page = "2"
        )
        assertEquals("视频标题-第二集-UP 主-BV1xx411c7mD-2", name)
    }

    @Test
    fun blankPartNameDoesNotLeaveTrailingSeparators() {
        val name = BiliDownloadFileNamePolicy.render(
            "{VideoName}-{PartName}",
            BiliDownloadFileNamePolicy.DEFAULT_MIXED_TEMPLATE,
            "Sample",
            ""
        )
        assertEquals("Sample", name)
    }

    @Test
    fun truncatesByUtf8BytesWithoutSplittingCodePoints() {
        val name = BiliDownloadFileNamePolicy.sanitizeBaseName("测".repeat(120), 180)
        assertTrue(name.toByteArray(Charsets.UTF_8).size <= 180)
        assertTrue(name.all { it == '测' })
    }

    @Test
    fun appendsNumberBeforeExtensionWithoutChangingOriginalName() {
        assertEquals("Video (1).mp4", BiliDownloadFileNamePolicy.nameWithSuffix("Video.mp4", 1))
        assertEquals("Video (2).mp4", BiliDownloadFileNamePolicy.nameWithSuffix("Video (1).mp4", 2))
        assertEquals("Video", BiliDownloadFileNamePolicy.nameWithSuffix("Video", 1))
        assertEquals("档案 (1).m4a", BiliDownloadFileNamePolicy.nameWithSuffix("档案.m4a", 1))
    }

    @Test
    fun normalizesTaskFilenameOverrideAndStripsKnownMediaSuffix() {
        assertEquals("My video", BiliDownloadFileNamePolicy.normalizeOverride("My video.mp4"))
        assertEquals("原片", BiliDownloadFileNamePolicy.normalizeOverride("原片.mkv"))
        assertEquals("Clip", BiliDownloadFileNamePolicy.normalizeOverride("Clip"))
        assertEquals("Safe_Name", BiliDownloadFileNamePolicy.normalizeOverride("Safe/Name.flv"))
    }

    @Test
    fun rejectsUnknownAndIncompleteTokens() {
        assertEquals(
            "不支持的命名变量：{Unknown}",
            BiliDownloadFileNamePolicy.validateTemplate("{VideoName}-{Unknown}")
        )
        assertEquals(
            "命名模板中的变量括号不完整",
            BiliDownloadFileNamePolicy.validateTemplate("{VideoName}-{PartName")
        )
        assertEquals(null, BiliDownloadFileNamePolicy.validateTemplate("{VideoName}-{BVID}-{AID}"))
    }
}
