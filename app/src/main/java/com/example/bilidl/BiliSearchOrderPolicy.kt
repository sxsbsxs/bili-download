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

    /** Bare IDs stay in search mode; the aggregate endpoint can return related matches. */
    fun isBareVideoIdentifier(query: String): Boolean {
        val value = query.trim()
        return Regex("""(?i)^(?:BV[0-9A-Za-z]{10}|av[0-9]{1,20})$""").matches(value)
    }
}
