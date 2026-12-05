package com.example.bilidl

/**
 * Mirrors BVD's working Bilibili player request contract:
 * qn omitted for DASH discovery, fnval=4048, BVID addressing and the
 * browser request profile used specifically by /x/player/playurl.
 */
internal object BiliPlayUrlPolicy {
    const val PLAYER_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36 Edg/124.0.0.0"
    const val PLAYBACK_ORIGIN = "https://m.bilibili.com"
    const val PLAYBACK_REFERER = "https://m.bilibili.com"

    fun videoReferer(aid: Long): String = "https://www.bilibili.com/av$aid"

    /** Headers for media CDN requests only; account credentials stay on Bilibili API calls. */
    fun mediaRequestHeaders(aid: Long): Map<String, String> = linkedMapOf(
        "Referer" to videoReferer(aid),
        "User-Agent" to PLAYER_USER_AGENT
    )

    fun hasPlayableStream(dashVideoCount: Int, durlCount: Int): Boolean =
        dashVideoCount > 0 || durlCount > 0

    /**
     * BVD's BiliApiService requestPlayStream contract. It uses bvid + cid,
     * leaves qn empty for enumeration, and requests the full DASH flag set.
     * Explicit legacy-task quality requests are capped for anonymous users.
     */
    fun publicPlayUrlParameters(
        aid: Long,
        cid: Long,
        quality: Int?,
        bvid: String? = null,
        hasSessionCookie: Boolean = true
    ): LinkedHashMap<String, String> = linkedMapOf<String, String>().apply {
        if (!bvid.isNullOrBlank()) {
            put("bvid", bvid)
        } else {
            put("avid", aid.toString())
        }
        put("cid", cid.toString())
        quality?.takeIf { it > 0 }?.let {
            put(
                "qn",
                if (hasSessionCookie) it.toString()
                else it.coerceAtMost(BiliAvailableQualityPolicy.ANONYMOUS_MAX_QUALITY_ID).toString()
            )
        }
        put("fnval", "4048")
        put("fnver", "0")
        put("fourk", "1")
        if (!hasSessionCookie) {
            put("try_look", "1")
        }
    }

    /** Used only by the WBI fallback, not by BVD's public DASH enumeration request. */
    fun applyTryLook(
        parameters: MutableMap<String, String>,
        hasSessionCookie: Boolean
    ) {
        if (hasSessionCookie) {
            parameters.remove("try_look")
        } else {
            parameters["try_look"] = "1"
        }
    }
}

/** Extracts visitor cookies from Set-Cookie and merges them with saved cookies. */
internal object BiliGuestCookiePolicy {
    fun fromSetCookieHeaders(headers: List<String>): String? {
        val values = linkedMapOf<String, String>()
        headers.forEach { header ->
            val pair = header.substringBefore(';').trim()
            val separator = pair.indexOf('=')
            if (separator <= 0) return@forEach
            val name = pair.substring(0, separator).trim()
            if (name.isNotBlank()) values[name] = pair
        }
        return values.values.takeIf { it.isNotEmpty() }?.joinToString("; ")
    }

    fun buvidHeader(cookieHeader: String?): String? =
        SecureCookieStore.cookieValue(cookieHeader.orEmpty(), "buvid3")
            .takeIf { it.isNotBlank() }

    /** Current app cookies win on duplicate names; guest identifiers fill gaps. */
    fun merge(guestCookie: String?, currentCookie: String?): String? {
        val values = linkedMapOf<String, String>()
        fun append(raw: String?) {
            raw.orEmpty().split(';').forEach { item ->
                val pair = item.trim()
                val separator = pair.indexOf('=')
                if (separator <= 0) return@forEach
                val name = pair.substring(0, separator).trim()
                if (name.isNotBlank()) values[name] = pair
            }
        }
        append(guestCookie)
        append(currentCookie)
        return values.values.takeIf { it.isNotEmpty() }?.joinToString("; ")
    }
}
