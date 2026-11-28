package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Test

class BiliDownloadFolderTest {
    @Test
    fun emptyFolderNameUsesDefault() {
        assertEquals(BiliDownloadFolder.DEFAULT, BiliDownloadFolder.sanitize("  "))
    }

    @Test
    fun folderNameCannotEscapeDownloadsDirectory() {
        assertEquals(".._my_video", BiliDownloadFolder.sanitize("../my/video"))
    }

    @Test
    fun whitespaceIsNormalizedAndNameIsBounded() {
        assertEquals("My Videos", BiliDownloadFolder.sanitize("  My   Videos  "))
        assertEquals(40, BiliDownloadFolder.sanitize("x".repeat(100)).length)
    }

    @Test
    fun relativePathAlwaysStaysUnderDownloadsRoot() {
        assertEquals(
            "Download/My Videos",
            BiliDownloadFolder.relativePath("Download", "My Videos")
        )
    }
}
