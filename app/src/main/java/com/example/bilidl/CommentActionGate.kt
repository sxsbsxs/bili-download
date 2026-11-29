package com.example.bilidl

/** Prevents duplicate in-flight mutations for the same comment. */
internal class CommentActionGate {
    private val inFlightIds = HashSet<Long>()

    @Synchronized
    fun tryBegin(commentId: Long): Boolean = commentId > 0L && inFlightIds.add(commentId)

    @Synchronized
    fun finish(commentId: Long) {
        inFlightIds.remove(commentId)
    }

    @Synchronized
    fun isInFlight(commentId: Long): Boolean = commentId in inFlightIds
}
