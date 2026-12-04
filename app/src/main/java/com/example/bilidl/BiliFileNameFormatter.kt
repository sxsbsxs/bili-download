package com.example.bilidl

internal object BiliFileNameFormatter {
    const val DEFAULT_TEMPLATE = "{title}"
    private val tokenPattern = Regex("\\{([A-Za-z][A-Za-z0-9]*)}")
    private val illegalCharacters = Regex("""[\\/:*?"<>|]""")
    private val whitespace = Regex("""\\s+""")

    fun format(template: String, video: BiliVideo, qualityId: Int): String {
        val source = template.takeIf { it.isNotBlank() } ?: DEFAULT_TEMPLATE
        val quality = when (qualityId) {
            127 -> "8K"
            126 -> "杜比视界"
            125 -> "HDR"
            120 -> "4K"
            116 -> "1080P60"
            112 -> "1080P+"
            80 -> "1080P"
            74 -> "720P60"
            64 -> "720P"
            32 -> "480P"
            16 -> "360P"
            else -> qualityId.toString()
        }
        val values = mapOf(
            "title" to video.title,
            "uploader" to video.uploader,
            "bvid" to video.bvid.orEmpty(),
            "aid" to video.aid.takeIf { it > 0L }?.toString().orEmpty(),
            "cid" to video.cid.takeIf { it > 0L }?.toString().orEmpty(),
            "page" to video.page.takeIf { it > 0 }?.let { "%02d".format(it) }.orEmpty(),
            "quality" to quality
        )
        val rendered = tokenPattern.replace(source) { match ->
            values[match.groupValues[1]] ?: match.value
        }
        val safe = rendered.replace(illegalCharacters, "_")
            .replace(whitespace, " ").trim().trimEnd('.').take(160).trim()
        return safe.ifBlank {
            video.title.replace(illegalCharacters, "_").trim().ifBlank { "bilibili_video" }
        }
    }
}
