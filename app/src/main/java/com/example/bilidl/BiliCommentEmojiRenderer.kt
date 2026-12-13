package com.example.bilidl

import android.graphics.Bitmap
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ImageSpan
import android.util.LruCache
import android.widget.TextView

/**
 * 把 B 站评论正文里的 `[表情名]` 渲染成 20dp 的表情图。
 *
 * 表情图按 URL 缓存在 [LruCache] 里，滚动或重绘不会重复请求；图片未下载完成时
 * 先保留原始占位文本，下载完成后再重绘对应 TextView，排版不会因为空 ImageSpan 塌陷。
 */
internal class BiliCommentEmojiRenderer(
    private val emoteSizePx: Int,
    private val loadBitmap: (url: String, callback: (Bitmap?) -> Unit) -> Unit
) {
    private val cache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val loading = HashSet<String>()
    private val tokenRegex = Regex("""\[[^\[\]]{1,24}]""")

    fun render(
        view: TextView,
        message: CharSequence,
        emotes: Map<String, String>,
        tag: Any? = message.toString()
    ) {
        view.tag = tag
        view.text = build(view, message, emotes)
    }

    private fun build(view: TextView, message: CharSequence, emotes: Map<String, String>): CharSequence {
        // 以 SpannableStringBuilder 承载，保留调用方已有的 @ / 颜色 / 字号 span。
        val builder = SpannableStringBuilder(message)
        val normalized = stripHtmlTags(message.toString())
        if (normalized.length != builder.length || normalized != message.toString()) {
            builder.replace(0, builder.length, normalized)
        }
        if (emotes.isEmpty()) return builder
        // 从后往前替换，避免前面的替换导致后面匹配的索引位移。
        tokenRegex.findAll(normalized).toList().asReversed().forEach { match ->
            val token = match.value
            val url = emotes[token]
                ?: emotes[token.removePrefix("[").removeSuffix("]")]
                ?: return@forEach
            val bitmap = cache.get(url)
            if (bitmap == null) {
                requestBitmap(url, view, message, emotes)
                return@forEach
            }
            builder.replace(match.range.first, match.range.last + 1, EMOJI_PLACEHOLDER)
            builder.setSpan(
                ImageSpan(view.context, scale(bitmap), ImageSpan.ALIGN_BASELINE),
                match.range.first,
                match.range.first + EMOJI_PLACEHOLDER.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return builder
    }

    private fun requestBitmap(
        url: String,
        view: TextView,
        message: CharSequence,
        emotes: Map<String, String>
    ) {
        synchronized(loading) {
            if (cache.get(url) != null || !loading.add(url)) return
        }
        loadBitmap(url) { bitmap ->
            synchronized(loading) { loading.remove(url) }
            val usable = bitmap?.takeIf { it.width > 0 && it.height > 0 }
            if (usable != null) cache.put(url, usable)
            val tag = view.tag
            view.post {
                if (tag != null && view.tag == tag) {
                    view.text = build(view, message, emotes)
                }
            }
        }
    }

    private fun scale(bitmap: Bitmap): Bitmap {
        val height = emoteSizePx.coerceAtLeast(1)
        if (bitmap.height == height) return bitmap
        val width = (bitmap.width.toFloat() * height / bitmap.height).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }

    private fun stripHtmlTags(message: String): String {
        if (!message.contains("<img", ignoreCase = true)) return message
        return message.replace(Regex("""<img[^>]*>""", RegexOption.IGNORE_CASE)) { match ->
            // `<img class="emoji">` 是 B 站 web 表情标签，占位文本通常已经在正文里；
            // 普通配图则保留一个「[图片]」文字占位，至少不会把排版撑坏。
            if (match.value.contains("emoji", ignoreCase = true)) "" else "[图片]"
        }
    }

    private companion object {
        const val EMOJI_PLACEHOLDER = "\uFFFC"
    }
}
