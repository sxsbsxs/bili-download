package com.example.bilidl

import java.util.Calendar
import java.util.Locale

/** Kodi-compatible NFO metadata for a downloaded Bilibili video. */
internal object BiliNfoExporter {
    fun toXml(video: BiliVideo): String {
        val id = video.bvid?.takeIf { it.isNotBlank() } ?: video.aid.toString()
        val year = if (video.publishTime > 0L) {
            Calendar.getInstance().apply { timeInMillis = video.publishTime * 1000L }
                .get(Calendar.YEAR).toString()
        } else ""
        return buildString {
            appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
            appendLine("<movie>")
            element("title", video.title)
            element("originaltitle", video.title)
            element("sorttitle", video.title)
            element("plot", video.description)
            element("outline", video.description.take(500))
            element("year", year)
            element("runtime", ((video.durationSeconds + 30) / 60).toString())
            element("studio", video.uploader)
            element("premiered", if (year.isNotBlank()) year else "")
            element("uniqueid", id, " type=\"bilibili\" default=\"true\"")
            element("id", id)
            element("tag", "Bilibili")
            if (video.categoryName.isNotBlank()) element("genre", video.categoryName)
            video.tags.filter { it.isNotBlank() }.distinct().forEach { element("tag", it) }
            video.coverUrl?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                ?.let { element("thumb", it) }
            if (video.bvid != null) element("website", "https://www.bilibili.com/video/${video.bvid}")
            else if (video.aid > 0L) element("website", "https://www.bilibili.com/video/av${video.aid}")
            element("playcount", video.viewCount.toString())
            element("criticrating", video.likeCount.toString())
            appendLine("</movie>")
        }
    }

    private fun StringBuilder.element(name: String, value: String, attributes: String = "") {
        if (value.isBlank()) return
        append('<').append(name).append(attributes).append('>')
        append(escape(value))
        append("</").append(name).appendLine(">")
    }

    private fun escape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
