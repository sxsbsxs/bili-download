package com.example.bilidl

/**
 * Builds the quality menu from concrete playable representations, not from
 * Bilibili's broader account/codec capability list.
 */
internal object BiliAvailableQualityPolicy {
    // Bilibili qn=80 is the standard 1080P rendition.
    const val ANONYMOUS_MAX_QUALITY_ID = 80

    fun maxQualityId(hasSessionCookie: Boolean): Int? =
        if (hasSessionCookie) null else ANONYMOUS_MAX_QUALITY_ID

    fun highestPlayableQuality(dashQualityIds: List<Int>, directQualityId: Int?): Int? {
        val candidates = if (dashQualityIds.any { it > 0 }) {
            dashQualityIds
        } else {
            listOfNotNull(directQualityId?.takeIf { it > 0 })
        }
        return candidates.filter { it > 0 }.maxOrNull()
    }

    fun fromPlayableStreams(
        dashQualityIds: List<Int>,
        directQualityId: Int?,
        labels: Map<Int, String>,
        maxQualityId: Int? = null
    ): List<BiliQuality> {
        val actualIds = if (dashQualityIds.any { it > 0 }) {
            dashQualityIds
        } else {
            listOfNotNull(directQualityId?.takeIf { it > 0 })
        }
        return actualIds.asSequence()
            .filter { id -> maxQualityId == null || id <= maxQualityId }
            .distinct()
            .sortedDescending()
            .map { id ->
                BiliQuality(id, labels[id]?.takeIf { it.isNotBlank() } ?: qualityLabel(id))
            }
            .toList()
    }

    private fun qualityLabel(id: Int): String = when (id) {
        127 -> "8K"
        126 -> "杜比视界"
        125 -> "HDR"
        120 -> "4K"
        116 -> "1080P 60帧"
        112 -> "1080P+"
        80 -> "1080P"
        74 -> "720P 60帧"
        64 -> "720P"
        32 -> "480P"
        16 -> "360P"
        6 -> "240P"
        else -> "画质 $id"
    }
}
