package com.example.bilidl

/**
 * Bilibili comment endpoints kept separate because top-level comments and
 * nested replies use different pagination contracts.
 *
 * Legacy page-number URL helpers are retained for compatibility tests.
 * Production top-level comments use the WBI cursor endpoint in BiliRepository.
 */
internal object BiliCommentEndpoints {
    private const val BASE = "https://api.bilibili.com/x/v2/reply"

    /** UI sort 0 = time, 2 = hot; WBI main-list mode values are 2/3. */
    fun modeForSort(sort: Int): Int = if (sort == 0) 2 else 3

    fun main(aid: Long, page: Int, pageSize: Int, sort: Int): String {
        require(aid > 0L) { "视频 aid 无效" }
        val safePage = page.coerceAtLeast(1)
        val safePageSize = pageSize.coerceIn(1, 20)
        val safeSort = sort.coerceIn(0, 2)
        return "$BASE?type=1&oid=$aid&pn=$safePage&ps=$safePageSize&sort=$safeSort"
    }

    fun replies(aid: Long, rootId: Long, page: Int, pageSize: Int): String {
        require(aid > 0L) { "视频 aid 无效" }
        require(rootId > 0L) { "根评论 ID 无效" }
        val safePage = page.coerceAtLeast(1)
        // The API accepts ps up to 49, but returns no more than 20 replies.
        val safePageSize = pageSize.coerceIn(1, 20)
        return "$BASE/reply?type=1&oid=$aid&root=$rootId&pn=$safePage&ps=$safePageSize"
    }
}
