package com.example.bilidl

/**
 * HTTP range connections used by one media stream.
 *
 * Sixteen is an opt-in upper preset. Eight is the default; users can lower it
 * on constrained networks or raise it when the CDN and device can sustain it.
 */
internal object DownloadConcurrencyPolicy {
    const val DEFAULT_INDEX = 4

    private val connections = intArrayOf(1, 2, 3, 5, 8, 16, 32, 64, 128, 256)

    fun connectionsForIndex(index: Int): Int =
        connections[index.coerceIn(0, connections.lastIndex)]
}
