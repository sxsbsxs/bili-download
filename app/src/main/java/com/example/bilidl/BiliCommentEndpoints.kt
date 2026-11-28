package com.example.bilidl

/**
 * Bilibili comment endpoints kept separate because top-level comments and
 * nested replies use different pagination contracts.
 *
 * Top-level comments use the documented page-number endpoint. Nested replies
 * use /reply/reply and are also page-number paginated.
 */
internal object BiliCommentEndpoints {
    private const val BASE = "https://api.bilibili.com/x/v2/reply"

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
