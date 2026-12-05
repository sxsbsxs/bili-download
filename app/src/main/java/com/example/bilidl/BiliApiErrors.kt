package com.example.bilidl

internal object BiliApiErrors {
    fun messageFor(code: Int, serverMessage: String): String {
        val message = serverMessage.ifBlank { "未知错误" }
        return when (code) {
            -101 -> "B站要求账号登录（-101）：请登录 B 站账号后重试。普通公开视频仍可免登录浏览。"
            -104 -> "B站账号状态异常（-104）：请检查账号状态后重试。"
            -111 -> "B站 CSRF 校验失败（-111）：请刷新登录凭据后重试。"
            -352 -> "B站风控校验失败（-352）：这不等同于未登录，请稍后重试并减少短时间内的重复请求。原始提示：$message"
            -403 -> "B站拒绝了当前请求（-403）：可能是内容权限或风控限制，请检查访问权限。原始提示：$message"
            -509 -> "B站请求过于频繁（-509）：请等待一段时间后再试。原始提示：$message"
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
