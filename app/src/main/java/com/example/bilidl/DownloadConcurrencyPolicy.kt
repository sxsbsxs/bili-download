package com.example.bilidl

/**
 * HTTP range connections used by one media stream.
 *
 * Sixty-four is the default. Higher presets are opt-in; the downloader ramps up gradually
 * and backs off when the CDN starts throttling.
 */
internal object DownloadConcurrencyPolicy {
    const val DEFAULT_INDEX = 7
    const val MAX_INDEX = 9

    private val connections = intArrayOf(1, 2, 3, 5, 8, 16, 32, 64, 128, 256)

    fun connectionsForIndex(index: Int): Int =
        connections[index.coerceIn(0, MAX_INDEX)]
}
