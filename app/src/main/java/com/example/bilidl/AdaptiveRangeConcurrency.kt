package com.example.bilidl

/**
 * Controls the number of active HTTP range workers.
 *
 * It starts with a thirty-two-connection window, grows quickly while ranges complete cleanly,
 * and holds a reduced limit for several successful ranges after CDN throttling.
 */
internal class AdaptiveRangeConcurrency(maxConnections: Int) {
    private val maximum = maxConnections.coerceIn(1, 256)

    @Volatile
    private var active = minOf(32, maximum)

    private var throttleCooldown = 0

    fun currentLimit(): Int = active

    @Synchronized
    fun onSuccess() {
        if (throttleCooldown > 0) {
            throttleCooldown--
            return
        }
        if (active >= maximum) return
        active = if (active < 8) minOf(maximum, active * 2) else minOf(maximum, active + 8)
    }

    @Synchronized
    fun onThrottle() {
        active = maxOf(1, active / 2)
        throttleCooldown = 8
    }
}
