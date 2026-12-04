package com.example.bilidl

/**
 * Selects the default video representation without silently lowering the
 * requested quality. Codec preference only breaks ties within the best
 * playable quality returned by Bilibili.
 */
internal object BiliVideoCodecPreferencePolicy {
    const val AUTO = 0
    const val AVC = 1
    const val HEVC = 2
    const val AV1 = 3

    const val PREF_KEY = "preferred_video_codec"

    fun preferredIndex(
        choices: List<BiliStreamChoice>,
        requestedQuality: Int,
        preference: Int
    ): Int? {
        if (choices.isEmpty()) return null

        val eligible = choices.indices.filter { index ->
            requestedQuality <= 0 || choices[index].id <= requestedQuality
        }
        if (eligible.isEmpty()) return null

        val highestEligibleQuality = eligible.maxOf { choices[it].id }
        val sameQuality = eligible.filter { choices[it].id == highestEligibleQuality }
        val preferredFamily = when (preference) {
            AVC -> "avc"
            HEVC -> "hevc"
            AV1 -> "av1"
            else -> null
        }

        val preferred = preferredFamily?.let { family ->
            sameQuality.filter { choices[it].codecFamily() == family }
        }.orEmpty()

        // The preference never trades resolution for codec. When the requested
        // codec is absent at the best quality, keep the API's highest-bandwidth
        // representation at that same quality.
        val candidates = preferred.ifEmpty { sameQuality }
        return candidates.maxByOrNull { choices[it].bandwidth }
    }
}
