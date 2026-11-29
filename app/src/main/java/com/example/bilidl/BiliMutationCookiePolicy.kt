package com.example.bilidl

/** Adds the visitor identifiers Bilibili checks on web write endpoints. */
internal object BiliMutationCookiePolicy {
    fun needsBuvid3(cookieHeader: String?): Boolean =
        SecureCookieStore.cookieValue(cookieHeader.orEmpty(), "buvid3").isBlank()

    fun mergeVisitorCookies(
        cookieHeader: String?,
        buvid3: String,
        buvid4: String? = null
    ): String {
        val normalized = normalizeBiliCookieHeader(cookieHeader).orEmpty()
        val currentBuvid3 = SecureCookieStore.cookieValue(normalized, "buvid3")
        val currentBuvid4 = SecureCookieStore.cookieValue(normalized, "buvid4")
        val resolvedBuvid3 = currentBuvid3.ifBlank { buvid3.trim() }
        require(resolvedBuvid3.isNotBlank()) { "B站没有返回有效的 buvid3" }

        val values = linkedMapOf<String, String>()
        normalized.split(';').forEach { entry ->
            val name = entry.substringBefore('=').trim()
            val value = entry.substringAfter('=', "").trim()
            if (name.isNotBlank() && value.isNotBlank()) values[name] = value
        }
        values["buvid3"] = resolvedBuvid3
        if (currentBuvid4.isBlank() && !buvid4.isNullOrBlank()) {
            values["buvid4"] = buvid4.trim()
        }
        return values.entries.joinToString("; ") { (name, value) -> "$name=$value" }
    }
}

/** Process-wide cache so repeated like/coin requests do not re-bootstrap visitor identity. */
internal object BiliVisitorCookieCache {
    val lock = Any()

    @Volatile
    var buvid3: String? = null

    @Volatile
    var buvid4: String? = null
}
