package com.example.bilidl

internal object BiliApiErrors {
    fun messageFor(code: Int, serverMessage: String): String {
        val message = serverMessage.ifBlank { "未知错误" }
        return when (code) {
            -101 -> "B站要求账号登录（-101）：请登录 B 站账号后重试。普通公开视频仍可免登录浏览。"
            -104 -> "B站账号状态异常（-104）：请检查账号状态后重试。"
            -111 -> "B站账号权限不足（-111）：当前账号无法访问该内容。"
            else -> "B站接口错误 $code：$message"
        }
    }

    fun requiresLogin(message: String): Boolean {
        val normalized = message.lowercase()
        return normalized.contains("-101") ||
            normalized.contains("账号未登录") ||
            normalized.contains("要求账号登录") ||
            normalized.contains("sign in to confirm")
    }
}
