package com.example.bilidl

/**
 * Routing policy for public creator-archive APIs.
 *
 * The WBI space archive endpoint can be rate-limited independently of public
 * collection/archive endpoints. Only known anti-risk failures should trigger
 * the unsigned public archive fallback; account/permission errors must remain
 * visible to the caller.
 */
internal object BiliUploaderApiPolicy {
    fun shouldFallbackFromWbi(errorMessage: String): Boolean {
        val message = errorMessage.lowercase()
        return message.contains("-352") ||
            message.contains("http 412") ||
            message.contains("http 429") ||
            message.contains("风控") ||
            message.contains("voucher")
    }
}
