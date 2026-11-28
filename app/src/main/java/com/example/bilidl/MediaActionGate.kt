package com.example.bilidl

/** Prevent duplicate in-flight social mutations per video and action. */
internal class MediaActionGate {
    private data class Key(val aid: Long, val action: String)
    private val inFlight = HashSet<Key>()

    @Synchronized
    fun tryBegin(aid: Long, action: String): Boolean =
        aid > 0L && action.isNotBlank() && inFlight.add(Key(aid, action))

    @Synchronized
    fun finish(aid: Long, action: String) {
        inFlight.remove(Key(aid, action))
    }

    @Synchronized
    fun isInFlight(aid: Long, action: String): Boolean = Key(aid, action) in inFlight
}
