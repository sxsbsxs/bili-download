package com.example.bilidl

import java.net.URLDecoder

sealed class BiliLinkTarget {
    data class Video(val url: String) : BiliLinkTarget()
    data class Uploader(val mid: Long) : BiliLinkTarget()
    data class Collection(val mid: Long, val id: Long, val isSeries: Boolean) : BiliLinkTarget()
}

/**
 * Recognizes video, creator-space, Season collection and Series playlist links.
 * Short b23.tv links remain video targets and are resolved by BiliRepository.
 */
object BiliLinkParser {
    private val acceptedUrl = Regex(
        """https?://(?:(?:www|m|space)\\.)?bilibili\\.com/[^\\s<>\\"']+|https?://b23\\.tv/[^\\s<>\\"']+""",
        RegexOption.IGNORE_CASE
    )
    private val anyUrl = Regex("""https?://[^\\s<>\\"']+""", RegexOption.IGNORE_CASE)
    private val bvidPattern = Regex("""\\bBV[0-9A-Za-z]{10}\\b""", RegexOption.IGNORE_CASE)
    private val avidPattern = Regex("""\\bav\\d+\\b""", RegexOption.IGNORE_CASE)
    private val epPattern = Regex("""\\bep\\d+\\b""", RegexOption.IGNORE_CASE)
    private val ssPattern = Regex("""\\bss\\d+\\b""", RegexOption.IGNORE_CASE)
    private val spacePattern = Regex(
        """^https?://space\\.bilibili\\.com/(\\d+)(?:/([^?#]*))?(?:\\?([^#]*))?""",
        RegexOption.IGNORE_CASE
    )

    fun parseTarget(raw: String): BiliLinkTarget? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        val found = acceptedUrl.find(text)?.value
            ?.trimEnd('.', ',', ';', '，', '。', ')', '）', ']', '】')
        if (!found.isNullOrBlank()) {
            val match = spacePattern.find(found)
            if (match != null) {
                val mid = match.groupValues[1].toLongOrNull()?.takeIf { it > 0L } ?: return null
                val path = match.groupValues.getOrNull(2).orEmpty()
                val query = parseQuery(match.groupValues.getOrNull(3).orEmpty())
                val seriesId = query["series_id"]?.toLongOrNull()
                val seasonId = query["season_id"]?.toLongOrNull()
                val queryId = seriesId ?: seasonId ?: query["sid"]?.toLongOrNull()
                val pathCollectionId = Regex("""(?:^|/)(?:lists|channel/collectiondetail|channel/seriesdetail)/(\\d+)""")
                    .find(path)?.groupValues?.get(1)?.toLongOrNull()
                val collectionId = queryId ?: pathCollectionId
                if (collectionId != null && collectionId > 0L) {
                    val isSeries = query["type"].equals("series", true) ||
                        query["type"].equals("2", true) ||
                        seriesId != null ||
                        path.contains("seriesdetail", ignoreCase = true)
                    return BiliLinkTarget.Collection(mid, collectionId, isSeries)
                }
                return BiliLinkTarget.Uploader(mid)
            }
            return BiliLinkTarget.Video(found)
        }

        if (anyUrl.containsMatchIn(text)) return null
        bvidPattern.find(text)?.value?.let {
            return BiliLinkTarget.Video("https://www.bilibili.com/video/$it")
        }
        avidPattern.find(text)?.value?.let {
            return BiliLinkTarget.Video("https://www.bilibili.com/video/$it")
        }
        epPattern.find(text)?.value?.let {
            return BiliLinkTarget.Video("https://www.bilibili.com/bangumi/play/$it")
        }
        ssPattern.find(text)?.value?.let {
            return BiliLinkTarget.Video("https://www.bilibili.com/bangumi/play/$it")
        }
        return null
    }

    fun normalize(raw: String): String? =
        (parseTarget(raw) as? BiliLinkTarget.Video)?.url

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return raw.split('&').mapNotNull { item ->
            val parts = item.split('=', limit = 2)
            val key = runCatching { URLDecoder.decode(parts[0], "UTF-8") }.getOrDefault(parts[0])
            val value = runCatching {
                URLDecoder.decode(parts.getOrElse(1) { "" }, "UTF-8")
            }.getOrDefault(parts.getOrElse(1) { "" })
            key to value
        }.toMap()
    }
}
