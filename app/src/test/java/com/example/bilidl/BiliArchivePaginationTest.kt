package com.example.bilidl

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiliArchivePaginationTest {
    @Test
    fun usesEffectivePageSizeWhenServerSilentlyCapsTheRequestedSize() {
        val firstPage = BiliArchivePagination.create(
            videos = emptyList(),
            requestedPage = 1,
            requestedPageSize = 30,
            serverPageValues = listOf(1),
            serverPageSizeValues = listOf(10),
            serverTotalValues = listOf(37L)
        )

        assertEquals(10, firstPage.pageSize)
        assertTrue(firstPage.hasMore)

        val fourthPage = BiliArchivePagination.create(
            videos = emptyList(),
            requestedPage = 4,
            requestedPageSize = 30,
            serverPageValues = listOf(4),
            serverPageSizeValues = listOf(10),
            serverTotalValues = listOf(37L)
        )
        assertFalse(fourthPage.hasMore)
    }

    @Test
    fun supportsDifferentFieldNamesForUploaderSeasonAndSeriesPagination() {
        val uploader = BiliArchivePagination.create(
            emptyList(), 2, 30,
            serverPageValues = listOf(2, 0),
            serverPageSizeValues = listOf(10, 30),
            serverTotalValues = listOf(55L)
        )
        val season = BiliArchivePagination.create(
            emptyList(), 1, 30,
            serverPageValues = listOf(0, 1),
            serverPageSizeValues = listOf(0, 20),
            serverTotalValues = listOf(0L),
            fallbackTotal = 45L
        )
        val series = BiliArchivePagination.create(
            emptyList(), 1, 30,
            serverPageValues = listOf(0, 1),
            serverPageSizeValues = listOf(0, 16),
            serverTotalValues = listOf(25L)
        )

        assertEquals(10, uploader.pageSize)
        assertEquals(45L, season.total)
        assertTrue(season.hasMore)
        assertEquals(16, series.pageSize)
        assertTrue(series.hasMore)
    }

    @Test
    fun fallsBackToRequestedValuesWhenServerOmitsPaginationMetadata() {
        val page = BiliArchivePagination.create(
            videos = emptyList(),
            requestedPage = 3,
            requestedPageSize = 20,
            serverPageValues = emptyList(),
            serverPageSizeValues = emptyList(),
            serverTotalValues = emptyList()
        )

        assertEquals(3, page.page)
        assertEquals(20, page.pageSize)
        assertFalse(page.hasMore)
    }
}
