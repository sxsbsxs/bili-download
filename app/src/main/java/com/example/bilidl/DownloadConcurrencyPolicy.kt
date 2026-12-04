package com.example.bilidl

/**
 * HTTP range connections used by one media stream.
 *
 * Eight is an opt-in upper preset. The default remains two because a higher
 * connection count cannot exceed the CDN/network limit and can trigger throttling.
 */
internal object DownloadConcurrencyPolicy {
    const val DEFAULT_INDEX = 1

    private val connections = intArrayOf(1, 2, 3, 5, 8)

    fun connectionsForIndex(index: Int): Int =
        connections[index.coerceIn(0, connections.lastIndex)]
}
