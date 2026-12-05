package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BiliDownloadOutputFormatPolicyTest {
    @Test
    fun flvContainerOffersOnlyKnownFlvAliases() {
        val format = BiliDownloadOutputFormatPolicy.resolve("flv", "video/x-flv")
        assertNotNull(format)
        assertEquals(listOf("flv", "blv", "hlv"), format!!.allowedExtensions)
        assertEquals("flv", format.defaultExtension)
    }

    @Test
    fun formatQualitySuffixesStillResolveToActualContainer() {
        assertEquals("flv", BiliDownloadOutputFormatPolicy.resolve("flv720", "")?.family)
        assertEquals("flv", BiliDownloadOutputFormatPolicy.resolve("blv-legacy", "")?.family)
        assertEquals("flv", BiliDownloadOutputFormatPolicy.resolve("hlv_cache", "")?.family)
        assertEquals("mp4", BiliDownloadOutputFormatPolicy.resolve("mp4-hd", "")?.family)
    }

    @Test
    fun mimeTypeCanIdentifyContainerWhenFormatIsMissing() {
        assertEquals("flv", BiliDownloadOutputFormatPolicy.resolve("", "video/x-flv")?.family)
        assertEquals("mp4", BiliDownloadOutputFormatPolicy.resolve("", "video/mp4")?.family)
    }

    @Test
    fun mp4ContainerOffersMpeg4AliasesWithoutClaimingConversion() {
        val format = BiliDownloadOutputFormatPolicy.resolve("mp4", "video/mp4")
        assertNotNull(format)
        assertEquals(listOf("mp4", "m4v", "mpeg4"), format!!.allowedExtensions)
        assertEquals("m4v", BiliDownloadOutputFormatPolicy.resolveOutputExtension(format, ".m4v"))
    }

    @Test
    fun configuredDefaultExtensionIsScopedToTheReturnedContainerFamily() {
        val flv = BiliDownloadOutputFormatPolicy.resolve("flv", "video/x-flv")!!
        val mp4 = BiliDownloadOutputFormatPolicy.resolve("dash", "video/mp4", isDash = true)!!
        val webm = BiliDownloadOutputFormatPolicy.resolve("webm", "video/webm")!!

        assertEquals("blv", BiliDownloadOutputFormatPolicy.configuredDefaultExtension(flv, "m4v", "blv"))
        assertEquals("m4v", BiliDownloadOutputFormatPolicy.configuredDefaultExtension(mp4, "m4v", "hlv"))
        assertEquals("webm", BiliDownloadOutputFormatPolicy.configuredDefaultExtension(webm, "m4v", "hlv"))
        assertEquals("flv", BiliDownloadOutputFormatPolicy.configuredDefaultExtension(flv, "m4v", "unknown"))
        assertEquals("mp4", BiliDownloadOutputFormatPolicy.configuredDefaultExtension(mp4, "unknown", "hlv"))
    }

    @Test
    fun dashM4sTracksAreMuxedAndNotPublishedAsFinalM4sVideo() {
        val format = BiliDownloadOutputFormatPolicy.resolve("dash", "video/mp4", isDash = true)
        assertNotNull(format)
        assertEquals("m4s", format!!.sourceExtension)
        assertEquals(listOf("mp4", "m4v", "mpeg4"), format.allowedExtensions)
        assertFalse(format.allowedExtensions.contains("m4s"))
    }

    @Test
    fun requestedExtensionCannotChangeContainerFamily() {
        val format = BiliDownloadOutputFormatPolicy.resolve("flv", "video/x-flv")!!
        val error = runCatching {
            BiliDownloadOutputFormatPolicy.resolveOutputExtension(format, "mp4")
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun actualMimeCanIdentifyAdditionalPassthroughContainers() {
        assertEquals("webm", BiliDownloadOutputFormatPolicy.resolve("", "video/webm")?.defaultExtension)
        assertEquals("avi", BiliDownloadOutputFormatPolicy.resolve("", "video/x-msvideo")?.defaultExtension)
        assertEquals("mkv", BiliDownloadOutputFormatPolicy.resolve("", "video/x-matroska")?.defaultExtension)
        assertEquals("ts", BiliDownloadOutputFormatPolicy.resolve("", "video/mp2t")?.defaultExtension)
        assertEquals("rm", BiliDownloadOutputFormatPolicy.resolve("", "video/vnd.rn-realmedia")?.defaultExtension)
    }

    @Test
    fun standaloneM4sIsNotTreatedAsACompleteMp4Video() {
        assertNull(BiliDownloadOutputFormatPolicy.resolve("m4s", "video/iso.segment"))
    }

    @Test
    fun unknownOrUnverifiedContainerIsNotGuessedAsMp4() {
        assertNull(BiliDownloadOutputFormatPolicy.resolve("unknown-format", "application/octet-stream"))
    }

    @Test
    fun rejectsTruncatedAndEmptyFilesBeforeContainerValidation() {
        val file = File.createTempFile("bilidl-short-header", ".tmp")
        try {
            file.writeBytes(byteArrayOf(0x46, 0x4c, 0x56))
            assertFalse(BiliDownloadOutputFormatPolicy.hasValidContainerHeader(file, "flv"))
            file.writeBytes(byteArrayOf())
            assertFalse(BiliDownloadOutputFormatPolicy.hasValidContainerHeader(file, "mp4"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun flvSignatureAllowsBlvAndHlvAliasesWithoutChangingBytes() {
        val file = File.createTempFile("bilidl-format", ".tmp")
        try {
            file.writeBytes(byteArrayOf('F'.code.toByte(), 'L'.code.toByte(), 'V'.code.toByte(), 1, 1, 0, 0, 0))
            assertTrue(BiliDownloadOutputFormatPolicy.hasValidContainerHeader(file, "flv"))
            assertEquals(
                "video/x-flv",
                BiliDownloadOutputFormatPolicy.mimeTypeForExtension("blv", "application/octet-stream")
            )
        } finally {
            file.delete()
        }
    }
}
