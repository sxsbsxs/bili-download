package com.example.bilidl

import java.io.File
import java.io.FileInputStream
import java.util.Locale

/**
 * Keeps the published filename extension aligned with the actual container.
 *
 * The extension choices are aliases for the same returned container, not
 * conversion targets. DASH's .m4s tracks are muxed into an MP4-family output.
 */
internal data class BiliDownloadOutputFormat(
    val family: String,
    val sourceExtension: String,
    val sourceDescription: String,
    val allowedExtensions: List<String>,
    val defaultExtension: String
)

internal object BiliDownloadOutputFormatPolicy {
    private val mp4Extensions = listOf("mp4", "m4v", "mpeg4")
    private val flvExtensions = listOf("flv", "blv", "hlv")

    fun resolve(
        format: String,
        mimeType: String,
        isDash: Boolean = false
    ): BiliDownloadOutputFormat? {
        if (isDash || format.equals("dash", ignoreCase = true)) {
            return BiliDownloadOutputFormat(
                family = "mp4",
                sourceExtension = "m4s",
                sourceDescription = "DASH 分轨（视频/音频源均为 .m4s，完成后封装为 MP4）",
                allowedExtensions = mp4Extensions,
                defaultExtension = "mp4"
            )
        }

        val normalized = format.trim().lowercase(Locale.ROOT)
            .substringBefore('-')
            .substringBefore('_')
        val byFormat = when {
            normalized == "flv" || normalized.startsWith("flv") -> flv("flv")
            normalized == "blv" || normalized.startsWith("blv") -> flv("blv")
            normalized == "hlv" || normalized.startsWith("hlv") -> flv("hlv")
            normalized == "mp4" || normalized.startsWith("mp4") -> mp4("mp4")
            normalized == "m4v" -> mp4("m4v")
            normalized == "mpeg4" -> mp4("mpeg4")
            normalized in setOf("mov", "quicktime") ->
                single("mov", "video/quicktime", "QuickTime / MOV")
            normalized == "avi" -> single("avi", "video/x-msvideo", "AVI")
            normalized in setOf("wmv", "asf") ->
                single("wmv", "video/x-ms-wmv", "Windows Media / WMV")
            normalized == "webm" -> single("webm", "video/webm", "WebM")
            normalized in setOf("mkv", "matroska") ->
                single("mkv", "video/x-matroska", "Matroska / MKV")
            normalized in setOf("ts", "mpegts", "mp2t") ->
                single("ts", "video/mp2t", "MPEG Transport Stream")
            normalized in setOf("mpg", "mpeg", "mpegps", "mp2p") ->
                single("mpg", "video/mpeg", "MPEG Program Stream")
            normalized == "rm" -> single("rm", "video/vnd.rn-realmedia", "RealMedia")
            normalized == "rmvb" ->
                single("rmvb", "video/vnd.rn-realmedia", "RealMedia Variable Bitrate")
            else -> null
        }
        if (byFormat != null) return byFormat

        val mime = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
        return when (mime) {
            "video/x-flv", "video/flv" -> flv("flv")
            "video/mp4", "video/mpeg4" -> mp4("mp4")
            "video/quicktime" -> single("mov", mime, "QuickTime / MOV")
            "video/x-msvideo", "video/avi" -> single("avi", mime, "AVI")
            "video/x-ms-wmv", "video/x-ms-asf" -> single("wmv", mime, "Windows Media / WMV")
            "video/webm" -> single("webm", mime, "WebM")
            "video/x-matroska", "video/matroska" -> single("mkv", mime, "Matroska / MKV")
            "video/mp2t", "video/mp2ts" -> single("ts", mime, "MPEG Transport Stream")
            "video/mpeg", "video/mp2p" -> single("mpg", mime, "MPEG")
            "video/vnd.rn-realmedia", "video/x-pn-realvideo" -> single("rm", mime, "RealMedia")
            else -> null
        }
    }

    fun configuredDefaultExtension(
        format: BiliDownloadOutputFormat,
        mp4Preference: String?,
        flvPreference: String?
    ): String {
        val preferred = when (format.family) {
            "mp4" -> mp4Preference
            "flv" -> flvPreference
            else -> null
        }
        val normalized = preferred.orEmpty().trim().removePrefix(".").lowercase(Locale.ROOT)
        return normalized.takeIf { it in format.allowedExtensions } ?: format.defaultExtension
    }

    fun resolveOutputExtension(
        format: BiliDownloadOutputFormat,
        requestedExtension: String?
    ): String {
        val requested = requestedExtension.orEmpty()
            .trim()
            .removePrefix(".")
            .lowercase(Locale.ROOT)
        if (requested.isBlank() || requested == "auto") return format.defaultExtension
        if (requested !in format.allowedExtensions) {
            throw IllegalArgumentException(
                "当前 B 站源容器为 ${format.sourceDescription}，不能仅靠改后缀转换为 .$requested"
            )
        }
        return requested
    }

    fun mimeTypeForExtension(extension: String, fallback: String): String =
        when (extension.lowercase(Locale.ROOT).removePrefix(".")) {
            "flv", "blv", "hlv" -> "video/x-flv"
            "mp4", "m4v", "mpeg4" -> "video/mp4"
            "mov" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "wmv" -> "video/x-ms-wmv"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "ts" -> "video/mp2t"
            "mpg" -> "video/mpeg"
            "rm", "rmvb" -> "video/vnd.rn-realmedia"
            else -> fallback
        }

    /** Lightweight container signature check before a pass-through file is published. */
    fun hasValidContainerHeader(file: File, family: String): Boolean {
        if (!file.isFile || file.length() < 8L) return false
        val header = ByteArray(minOf(file.length(), 4096L).toInt())
        val read = runCatching {
            FileInputStream(file).use { input ->
                var offset = 0
                while (offset < header.size) {
                    val count = input.read(header, offset, header.size - offset)
                    if (count <= 0) break
                    offset += count
                }
                offset
            }
        }.getOrDefault(0)
        if (read < 8) return false
        fun ascii(offset: Int, length: Int) =
            if (offset + length <= read) String(header, offset, length, Charsets.US_ASCII) else ""
        fun byte(index: Int) = header.getOrNull(index)?.toInt()?.and(0xff) ?: -1

        return when (family) {
            "flv" -> ascii(0, 3) == "FLV"
            "mp4" -> ascii(4, 4) == "ftyp"
            "avi" -> ascii(0, 4) == "RIFF" && ascii(8, 4) == "AVI "
            "wmv" -> header.take(16).map { it.toInt() and 0xff } == listOf(
                0x30, 0x26, 0xB2, 0x75, 0x8E, 0x66, 0xCF, 0x11,
                0xA6, 0xD9, 0x00, 0xAA, 0x00, 0x62, 0xCE, 0x6C
            )
            "webm", "mkv" -> ascii(0, 4) == "\u001aE\u001f\u0003" &&
                (ascii(0, read).contains("webm") || ascii(0, read).contains("matroska"))
            "ts" -> (0 until minOf(188, read - 1)).any { offset ->
                byte(offset) == 0x47 &&
                    (offset + 188 >= read || byte(offset + 188) == 0x47) &&
                    (offset + 376 >= read || byte(offset + 376) == 0x47)
            }
            "mpg" -> ascii(0, 4) in setOf("\u0000\u0000\u0001\u00ba", "\u0000\u0000\u0001\u00b3")
            "rm", "rmvb" -> ascii(0, 4) == ".RMF"
            "mov" -> ascii(4, 4) == "ftyp" &&
                (ascii(8, 4) == "qt  " || ascii(0, read).contains("qt  "))
            else -> false
        }
    }

    private fun flv(sourceExtension: String) = BiliDownloadOutputFormat(
        family = "flv",
        sourceExtension = sourceExtension,
        sourceDescription = "FLV 容器",
        allowedExtensions = flvExtensions,
        defaultExtension = sourceExtension.takeIf { it in flvExtensions } ?: "flv"
    )

    private fun mp4(sourceExtension: String) = BiliDownloadOutputFormat(
        family = "mp4",
        sourceExtension = sourceExtension,
        sourceDescription = "ISO Base Media / MP4 容器",
        allowedExtensions = mp4Extensions,
        defaultExtension = sourceExtension.takeIf { it in mp4Extensions } ?: "mp4"
    )

    private fun single(extension: String, mime: String, description: String) =
        BiliDownloadOutputFormat(
            family = extension,
            sourceExtension = extension,
            sourceDescription = description,
            allowedExtensions = listOf(extension),
            defaultExtension = extension
        )
}
