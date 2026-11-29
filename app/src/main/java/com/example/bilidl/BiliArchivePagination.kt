package com.example.bilidl

/**
 * Normalizes pagination using the effective values returned by Bilibili.
 * Some endpoints silently cap the requested page size; using only the
 * requested value can skip remaining creator uploads or collection entries.
 */
internal object BiliArchivePagination {
    fun create(
        videos: List<BiliSearchVideo>,
        requestedPage: Int,
        requestedPageSize: Int,
        serverPageValues: List<Int>,
        serverPageSizeValues: List<Int>,
        serverTotalValues: List<Long>,
        fallbackTotal: Long? = null
    ): BiliArchivePage {
        val page = serverPageValues.firstOrNull { it > 0 }
            ?: requestedPage.coerceAtLeast(1)
        val pageSize = serverPageSizeValues.firstOrNull { it > 0 }
            ?: requestedPageSize.coerceAtLeast(1)
        val total = (serverTotalValues + listOfNotNull(fallbackTotal))
            .firstOrNull { it > 0L }
            ?: videos.size.toLong()
        return BiliArchivePage(
            videos = videos,
            page = page,
            pageSize = pageSize,
            total = total
        )
    }
}
