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
        preference: Int,
        supportsAv1Muxing: Boolean = true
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
            AV1 -> "av1".takeIf { supportsAv1Muxing }
            else -> null
        }

        val preferred = preferredFamily?.let { family ->
            sameQuality.filter { choices[it].codecFamily() == family }
        }.orEmpty()

        // "Auto" favours AVC when it exists at the best quality. On older
        // Android releases AV1 is not accepted by the platform MP4 muxer, so
        // it is excluded from the automatic fallback as well.
        val candidates = when {
            preferred.isNotEmpty() -> preferred
            preference == AUTO || (preference == AV1 && !supportsAv1Muxing) -> {
                val avc = sameQuality.filter { choices[it].codecFamily() == "avc" }
                avc.ifEmpty {
                    sameQuality.filterNot {
                        !supportsAv1Muxing && choices[it].codecFamily() == "av1"
                    }.ifEmpty { sameQuality }
                }
            }
            else -> sameQuality
        }
        return candidates.maxByOrNull { choices[it].bandwidth }
    }
}
