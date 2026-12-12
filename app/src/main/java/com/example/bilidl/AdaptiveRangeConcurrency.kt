package com.example.bilidl

/**
 * Controls the number of active HTTP range workers.
 *
 * 2 MiB ranges finish quickly but the first seconds matter: the window opens at
 * thirty-two connections instead of sixteen, doubles while it is still small,
 * then grows by sixteen per clean range. After CDN throttling it holds a reduced
 * limit for eight successful ranges before growing again.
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
        active = if (active < 32) minOf(maximum, active * 2) else minOf(maximum, active + 16)
    }

    @Synchronized
    fun onThrottle() {
        active = maxOf(1, active / 2)
        throttleCooldown = 8
    }
}
