package com.example.bilidl

/**
 * HTTP range connections used by one media stream.
 *
 * 128 is the default: with 2 MiB chunks a typical 1080P video has enough ranges
 * to keep the whole window busy. Higher presets are opt-in; the downloader ramps
 * up gradually and backs off when the CDN starts throttling.
 */
internal object DownloadConcurrencyPolicy {
    const val DEFAULT_INDEX = 8
    const val MAX_INDEX = 9

    private val connections = intArrayOf(1, 2, 3, 5, 8, 16, 32, 64, 128, 256)

    fun connectionsForIndex(index: Int): Int =
        connections[index.coerceIn(0, MAX_INDEX)]
}
