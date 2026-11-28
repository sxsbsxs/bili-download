package com.example.bilidl

/** Prevents cursor pagination loops when Bilibili repeats the last archive cursor. */
internal object BiliUserSpaceCursorPolicy {
    fun canContinue(
        hasNext: Boolean,
        returnedVideoCount: Int,
        currentCursor: String,
        nextCursor: String
    ): Boolean =
        hasNext &&
            returnedVideoCount > 0 &&
            nextCursor.isNotBlank() &&
            nextCursor != currentCursor
}
