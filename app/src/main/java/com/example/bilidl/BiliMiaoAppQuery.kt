package com.example.bilidl

import java.net.URLEncoder

/**
 * Mirrors BiliMiao's BiliApiService.biliApp URL construction:
 * URL-encode parameters in insertion order and omit blank values.
 * These public space endpoints do not use the separately signed mutation API.
 */
internal object BiliMiaoAppQuery {
    fun encode(parameters: List<Pair<String, String>>): String =
        parameters
            .filter { (key, value) -> key.isNotBlank() && value.isNotBlank() }
            .joinToString("&") { (key, value) ->
                "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
            }
}
