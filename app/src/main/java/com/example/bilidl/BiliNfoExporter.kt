package com.example.bilidl

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Produces a Kodi-compatible movie NFO sidecar for a Bilibili video.
 *
 * The exporter is deliberately pure and offline: it only serializes metadata
 * already returned by Bilibili's public video-detail response.
 */
internal object BiliNfoExporter {
    fun toKodiMovie(video: BiliVideo): String {
        val bvid = video.bvid.orEmpty()
        val date = video.publishTime.takeIf { it > 0L }?.let {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it * 1000L))
        }.orEmpty()
        val year = date.take(4).toIntOrNull()?.takeIf { it > 0 }?.toString().orEmpty()
        val tags = video.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

        return buildString {
            appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            appendLine("<movie>")
            element("title", video.title)
            element("originaltitle", video.title)
            element("sorttitle", video.title)
            element("plot", video.description)
            element("outline", video.description.lineSequence().firstOrNull().orEmpty())
            element("studio", "哔哩哔哩")
            element("director", video.uploader)
            element("premiered", date)
            element("year", year)
            element("runtime", (video.durationSeconds.coerceAtLeast(0) / 60).toString())
            if (video.categoryName.isNotBlank()) element("genre", video.categoryName)
            element("uniqueid", bvid, """ type="bvid" default="true"""")
            if (video.aid > 0L) element("uniqueid", video.aid.toString(), """ type="aid"""")
            if (video.cid > 0L) element("uniqueid", video.cid.toString(), """ type="cid"""")
            tags.forEach { element("tag", it) }
            if (video.uploader.isNotBlank()) {
                appendLine("  <actor>")
                element("name", video.uploader, indent = "    ")
                appendLine("  </actor>")
            }
            appendLine("</movie>")
        }
    }

    private fun StringBuilder.element(name: String, value: String, attributes: String = "", indent: String = "  ") {
        if (value.isBlank()) return
        append(indent).append('<').append(name).append(attributes).append('>')
            .append(escapeXml(value))
            .append("</").append(name).appendLine('>')
    }

    private fun escapeXml(value: String): String = buildString(value.length) {
        value.forEach { character ->
            when (character) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (
                    character == '\t' || character == '\n' || character == '\r' ||
                    character.code >= 0x20
                ) append(character)
            }
        }
    }
}
