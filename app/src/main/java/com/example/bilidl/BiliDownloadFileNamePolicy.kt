package com.example.bilidl

import java.nio.charset.StandardCharsets

/**
 * BVD-style filename templates for media and sidecar resources.
 * Keep the token set small, documented, and stable for saved preferences.
 */
internal object BiliDownloadFileNamePolicy {
    const val VIDEO_NAME_TOKEN = "{VideoName}"
    const val PART_NAME_TOKEN = "{PartName}"
    const val BVID_TOKEN = "{BVID}"
    const val UP_NAME_TOKEN = "{UPName}"
    const val PAGE_TOKEN = "{Page}"
    const val AID_TOKEN = "{AID}"
    private const val VIDEO_NAME_TOKEN_ZH = "{视频标题}"
    private const val PART_NAME_TOKEN_ZH = "{分P标题}"
    private const val BVID_TOKEN_ZH = "{视频编号}"
    private const val UP_NAME_TOKEN_ZH = "{UP主名称}"
    private const val PAGE_TOKEN_ZH = "{分P序号}"
    private const val AID_TOKEN_ZH = "{AV号}"

    const val KEY_VIDEO_TEMPLATE = "file_name_template_video"
    const val KEY_AUDIO_TEMPLATE = "file_name_template_audio"
    const val KEY_MIXED_TEMPLATE = "file_name_template_mixed"
    const val KEY_DUPLICATE_FILE_POLICY = "duplicate_file_policy"

    const val DUPLICATE_APPEND_SUFFIX = 0
    const val DUPLICATE_KEEP_NAME = 1

    const val DEFAULT_VIDEO_TEMPLATE = "AV{AID}-{VideoName}-{Page}"
    const val DEFAULT_AUDIO_TEMPLATE = "AV{AID}-{VideoName}-音频-{Page}"
    const val DEFAULT_MIXED_TEMPLATE = "AV{AID}-{VideoName}-{Page}"

    const val TEMPLATE_HINT =
        "默认格式：AV号-视频标题。也可插入：{AV号}、{视频标题}、{分P标题}、{UP主名称}、{视频编号}、{分P序号}。例如：AV{AV号}-{视频标题}"

    private const val MAX_BASE_NAME_BYTES = 200
    private val tokenPattern = Regex("""\{([^{}]+)\}""")
    private val illegalChars = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val whitespace = Regex("""\s+""")
    private val duplicateUnderscores = Regex("""_+""")
    private val underscoreBeforeDash = Regex("""_-""")
    private val underscoreAfterDash = Regex("""-_""")
    private val allowedTokens = setOf(
        VIDEO_NAME_TOKEN.removeSurrounding("{", "}"),
        PART_NAME_TOKEN.removeSurrounding("{", "}"),
        BVID_TOKEN.removeSurrounding("{", "}"),
        UP_NAME_TOKEN.removeSurrounding("{", "}"),
        PAGE_TOKEN.removeSurrounding("{", "}"),
        AID_TOKEN.removeSurrounding("{", "}"),
        VIDEO_NAME_TOKEN_ZH.removeSurrounding("{", "}"),
        PART_NAME_TOKEN_ZH.removeSurrounding("{", "}"),
        BVID_TOKEN_ZH.removeSurrounding("{", "}"),
        UP_NAME_TOKEN_ZH.removeSurrounding("{", "}"),
        PAGE_TOKEN_ZH.removeSurrounding("{", "}"),
        AID_TOKEN_ZH.removeSurrounding("{", "}")
    )

    fun validateTemplate(template: String): String? {
        if (template.isBlank()) return null
        val matches = tokenPattern.findAll(template).toList()
        val remainder = tokenPattern.replace(template, "")
        if ('{' in remainder || '}' in remainder) {
            return "命名模板中的变量括号不完整"
        }
        val unknown = matches
            .map { it.groupValues[1] }
            .firstOrNull { it !in allowedTokens }
        return unknown?.let { "不支持的命名变量：{$it}" }
    }

    fun render(
        template: String?,
        defaultTemplate: String,
        videoName: String,
        partName: String,
        bvid: String = "",
        upName: String = "",
        page: String = "",
        aid: String = ""
    ): String {
        val requested = template.orEmpty().trim()
        val selected = requested
            .takeIf { it.isNotBlank() && validateTemplate(it) == null }
            ?: defaultTemplate
        val rendered = selected
            .replace(VIDEO_NAME_TOKEN, videoName)
            .replace(PART_NAME_TOKEN, partName)
            .replace(BVID_TOKEN, bvid)
            .replace(UP_NAME_TOKEN, upName)
            .replace(PAGE_TOKEN, page)
            .replace(AID_TOKEN, aid)
            .replace(VIDEO_NAME_TOKEN_ZH, videoName)
            .replace(PART_NAME_TOKEN_ZH, partName)
            .replace(BVID_TOKEN_ZH, bvid)
            .replace(UP_NAME_TOKEN_ZH, upName)
            .replace(PAGE_TOKEN_ZH, page)
            .replace(AID_TOKEN_ZH, aid)
        return sanitizeBaseName(rendered).ifBlank {
            sanitizeBaseName(videoName).ifBlank { "BiliDl media" }
        }
    }

    /** Accept a user-entered base name with or without one known media extension. */
    fun normalizeOverride(value: String): String {
        val withoutExtension = value.trim().replace(
            Regex("""(?i)\.(flv|mp4|hlv|blv|m4s|avi|wmv|mov|webm|mpeg4|ts|mpg|rm|rmvb|mkv|m4v)$"""),
            ""
        )
        return sanitizeBaseName(withoutExtension)
    }

    fun nameWithSuffix(desiredName: String, suffix: Int): String {
        if (suffix <= 0) return desiredName
        val extensionStart = desiredName.lastIndexOf('.').takeIf { it > 0 }
            ?: return desiredName
        val rawBase = desiredName.substring(0, extensionStart)
        val extension = desiredName.substring(extensionStart)
        // Re-numbering an already suffixed candidate must not stack suffixes:
        // "Video (1).mp4" with suffix=2 becomes "Video (2).mp4".
        val base = rawBase.replace(Regex(""" \(\d+\)$"""), "")
        return "$base ($suffix)$extension"
    }

    fun sanitizeBaseName(value: String, maxBytes: Int = MAX_BASE_NAME_BYTES): String {
        val normalized = value
            .replace(illegalChars, "_")
            .replace(duplicateUnderscores, "_")
            .replace(underscoreBeforeDash, "-")
            .replace(underscoreAfterDash, "-")
            .replace(whitespace, " ")
            .trim { it <= ' ' || it == '.' || it == '-' || it == '_' }
        return truncateUtf8(normalized, maxBytes).trim { it <= ' ' || it == '.' || it == '-' || it == '_' }
    }

    private fun truncateUtf8(value: String, maxBytes: Int): String {
        val safeLimit = maxBytes.coerceAtLeast(1)
        val result = StringBuilder()
        var bytes = 0
        var index = 0
        while (index < value.length) {
            val codePoint = value.codePointAt(index)
            val chars = String(Character.toChars(codePoint))
            val length = chars.toByteArray(StandardCharsets.UTF_8).size
            if (bytes + length > safeLimit) break
            result.append(chars)
            bytes += length
            index += Character.charCount(codePoint)
        }
        return result.toString()
    }
}
