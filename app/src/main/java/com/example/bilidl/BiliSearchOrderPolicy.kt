package com.example.bilidl

/** Valid sort keys exposed by Bilibili's video search endpoint. */
internal object BiliSearchOrderPolicy {
    private val supportedOrders = setOf(
        "totalrank",
        "click",
        "pubdate",
        "dm",
        "stow",
        "scores"
    )

    fun normalize(order: String): String =
        order.trim().lowercase().takeIf { it in supportedOrders } ?: "totalrank"
}
