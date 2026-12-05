package com.sxsbsxs.bilivdl.ui

/** Parses phase-specific progress from the worker's human-readable detail field. */
internal object DownloadTaskProgressPolicy {
    private val copyPercentPattern = Regex("""保存[^·]*·\s*(\d{1,3})%""")
    private val sidecarProgressPattern = Regex("""(?:获取弹幕|获取字幕)\s*(\d+)/(\d+)""")

    fun copyPercent(detail: String): Int? =
        copyPercentPattern.find(detail)
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?.coerceIn(0, 100)

    fun sidecarPercent(detail: String): Int? {
        val match = sidecarProgressPattern.find(detail) ?: return null
        val completed = match.groupValues[1].toLongOrNull() ?: return null
        val total = match.groupValues[2].toLongOrNull()?.takeIf { it > 0L } ?: return null
        return ((completed * 100L) / total).coerceIn(0L, 100L).toInt()
    }
}
