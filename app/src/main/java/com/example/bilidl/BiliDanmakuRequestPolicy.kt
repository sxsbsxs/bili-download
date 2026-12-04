package com.example.bilidl

/** Separates current web danmaku WBI URL parameters from its POST form body. */
internal object BiliDanmakuRequestPolicy {
    fun urlParameters(csrf: String): LinkedHashMap<String, String> {
        require(csrf.isNotBlank()) { "B站 CSRF 凭据缺失" }
        return linkedMapOf(
            "csrf" to csrf,
            "web_location" to "1315873"
        )
    }

    fun formParameters(
        aid: Long,
        cid: Long,
        message: String,
        progressMs: Long,
        color: Int,
        fontSize: Int,
        mode: Int,
        rnd: String
    ): LinkedHashMap<String, String> {
        require(aid > 0L) { "视频 AV 号无效" }
        require(cid > 0L) { "视频 CID 无效" }
        require(message.isNotBlank()) { "请输入弹幕内容" }
        require(mode in setOf(1, 4, 5)) { "暂不支持这种弹幕类型" }
        require(rnd.matches(Regex("\\d{16}"))) { "弹幕随机数必须为 16 位数字" }
        return linkedMapOf(
            "type" to "1",
            "oid" to cid.toString(),
            "aid" to aid.toString(),
            "msg" to message,
            "progress" to progressMs.coerceAtLeast(0L).toString(),
            "color" to color.toString(),
            "fontsize" to fontSize.coerceIn(18, 36).toString(),
            "pool" to "0",
            "mode" to mode.toString(),
            "rnd" to rnd
        )
    }
}
