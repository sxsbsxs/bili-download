package com.happycola233.bilitools.core

import android.content.Context
import com.happycola233.bilitools.data.model.DownloadItem
import com.happycola233.bilitools.data.model.DownloadMediaParams
import com.happycola233.bilitools.data.model.DownloadMessage
import com.happycola233.bilitools.data.model.DownloadMessageCode

/** Narrow compatibility layer for BiliTools' transplanted download presentation. */
internal fun DownloadMessage.resolve(context: Context): String {
    val arguments: Array<out Any> = if (countArguments.isNotEmpty()) {
        countArguments.toTypedArray()
    } else {
        textArguments.toTypedArray()
    }
    return context.getString(code.resourceId, *arguments)
}

internal fun DownloadItem.localizedStatusDetail(context: Context): String? =
    statusMessage?.resolve(context) ?: statusDetail

internal fun DownloadItem.localizedErrorMessage(context: Context): String? =
    failureMessage?.resolve(context) ?: errorMessage

internal fun DownloadItem.localizedEmbedWarning(
    context: Context,
    excludedCodes: Set<DownloadMessageCode> = emptySet()
): String? =
    embeddingMessages.filterNot { it.code in excludedCodes }
        .takeIf { it.isNotEmpty() }?.joinToString(" · ") { it.resolve(context) }
        ?.takeIf(String::isNotBlank) ?: embedWarning

internal fun DownloadMediaParams.localized(context: Context): DownloadMediaParams = this

internal fun Context.formatByteCount(bytes: Long): String {
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.coerceAtLeast(0L).toDouble()
    var index = 0
    while (value >= 1024.0 && index < units.lastIndex) {
        value /= 1024.0
        index++
    }
    return String.format(java.util.Locale.getDefault(), "%.1f %s", value, units[index])
}

internal fun Context.formatEstimatedTime(totalSeconds: Long): String {
    val seconds = totalSeconds.coerceAtLeast(0L)
    val hours = seconds / 3600
    val minutes = seconds % 3600 / 60
    val remaining = seconds % 60
    return when {
        hours > 0 -> "${hours}小时 ${minutes}分钟"
        minutes > 0 -> "${minutes}分钟 ${remaining}秒"
        else -> "${remaining}秒"
    }
}
