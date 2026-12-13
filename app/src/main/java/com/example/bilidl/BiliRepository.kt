package com.example.bilidl

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import com.example.bilidl.common.content.BiliDanmaku
import com.example.bilidl.common.content.BiliDanmakuProtoParser
import com.example.bilidl.common.content.BiliSubtitleCue
import com.example.bilidl.common.content.BiliSubtitleTrack
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ThreadLocalRandom

internal class BiliSessionExpiredException(message: String) : IOException(message)

internal fun isConfirmedBiliSessionExpired(error: Throwable): Boolean {
    var current: Throwable? = error
    val visited = HashSet<Throwable>()
    while (current != null && visited.add(current)) {
        if (current is BiliSessionExpiredException) return true
        current = current.cause
    }
    return false
}

data class BiliReplyEmote(
    val id: Long,
    val text: String,
    val url: String,
    val packageName: String = ""
)

internal data class BiliEmoteInsertion(val text: String, val cursor: Int)

internal object BiliReplyEmoteTextPolicy {
    fun insert(source: String, selectionStart: Int, selectionEnd: Int, token: String): BiliEmoteInsertion {
        if (token.isEmpty()) return BiliEmoteInsertion(source, selectionStart.coerceIn(0, source.length))
        val start = minOf(selectionStart, selectionEnd).coerceIn(0, source.length)
        val end = maxOf(selectionStart, selectionEnd).coerceIn(start, source.length)
        val updated = source.substring(0, start) + token + source.substring(end)
        return BiliEmoteInsertion(updated, start + token.length)
    }
}

internal object BiliCommentReplyMessagePolicy {
    fun compose(message: String, rootId: Long, parentId: Long, parentName: String): String {
        val text = message.trim()
        if (text.isBlank() || rootId <= 0L || parentId <= 0L) return text
        return if (parentId != rootId) {
            val name = parentName.trim().ifBlank { "B站用户" }
            "回复 @$name :$text"
        } else {
            text
        }
    }
}

internal object BiliRelationRequestPolicy {
    fun modifyParameters(mid: Long, follow: Boolean, csrf: String): List<Pair<String, String>> {
        require(mid > 0L) { "B站用户 UID 无效" }
        require(csrf.isNotBlank()) { "B站 CSRF 凭据缺失" }
        return listOf(
            "fid" to mid.toString(),
            "act" to if (follow) "1" else "2",
            "csrf" to csrf,
            "csrf_token" to csrf
        )
    }

    fun deleteCommentParameters(aid: Long, rpid: Long, csrf: String): List<Pair<String, String>> {
        require(aid > 0L) { "视频 AV 号无效" }
        require(rpid > 0L) { "评论 ID 无效" }
        require(csrf.isNotBlank()) { "B站 CSRF 凭据缺失" }
        return listOf(
            "type" to "1",
            "oid" to aid.toString(),
            "rpid" to rpid.toString(),
            "csrf" to csrf,
            "csrf_token" to csrf
        )
    }
}

/**
 * Preserve complete cookie headers (including anonymous buvid3-only headers).
 * A bare token is treated as SESSDATA only when it has no cookie name/value pair.
 */
internal fun normalizeBiliCookieHeader(rawCookie: String?): String? {
    val value = rawCookie?.trim().orEmpty()
    if (value.isBlank()) return null
    return when {
        value.contains(Regex("""(?:^|;\s*)SESSDATA=""")) -> value
        value.contains('=') -> value
        else -> "SESSDATA=$value"
    }
}


/**
 * Turn Bilibili API codes into actionable messages without mislabelling risk
 * control as an authentication failure.
 */
internal fun formatBiliApiError(code: Int, message: String, fallback: String): String {
    val detail = message.ifBlank { "未知错误" }
    return when (code) {
        -352 -> "$fallback：B站风控校验失败（-352）。这不等同于未登录；请稍后重试，或减少短时间内的重复请求。原始提示：$detail"
        -102 -> "$fallback：B站账号当前受限或被封停（-102），请检查账号状态。原始提示：$detail"
        -101 -> "$fallback：B站账号未登录（-101），请点击账号区域登录后重试。原始提示：$detail"
        -111 -> "$fallback：B站 CSRF 校验失败（-111），请重新扫码授权后重试。原始提示：$detail"
        -400 -> "$fallback：B站认为请求参数无效（-400），请更新应用或稍后重试。原始提示：$detail"
        -403 -> "$fallback：B站拒绝了当前操作（-403），可能是账号权限或风控限制。原始提示：$detail"
        -404 -> "$fallback：B站没有找到对应内容（-404），该用户或内容可能已删除。原始提示：$detail"
        -500 -> "$fallback：B站服务器暂时异常（-500），请稍后重试。原始提示：$detail"
        -509 -> "$fallback：B站请求过于频繁（-509），请稍后再试。原始提示：$detail"
        12002 -> "$fallback：该评论区已关闭（12002）。原始提示：$detail"
        12006 -> "$fallback：没有找到这条评论（12006），可能已被删除。原始提示：$detail"
        12008 -> "$fallback：你已经举报过这条评论（12008）。原始提示：$detail"
        12009 -> "$fallback：评论区类型不匹配（12009）。原始提示：$detail"
        12019 -> "$fallback：举报过于频繁（12019），请稍后再试。原始提示：$detail"
        12077 -> "$fallback：补充说明长度不符合 B站要求（12077），请调整内容后重试。原始提示：$detail"
        else -> "$fallback：$detail（$code）"
    }
}

internal object BiliGuestCookieCache {
    @Volatile private var cachedCookie: String? = null

    fun getOrLoad(loader: () -> String?): String? {
        cachedCookie?.let { return it }
        return synchronized(this) {
            cachedCookie ?: loader()?.also { cachedCookie = it }
        }
    }
}

internal object BiliSpaceVisitorIdentity {
    @Volatile
    private var value: String? = null

    fun getOrCreate(): String = synchronized(this) {
        value ?: generate().also { value = it }
    }

    /** Reads and writes app-persisted Buvid data without exposing any user cookie. */
    fun getOrCreate(
        loadSaved: () -> String?,
        save: (String) -> Unit
    ): String = synchronized(this) {
        val saved = loadSaved()?.trim()?.takeIf(::isValid)
        if (saved != null) {
            value = saved
            saved
        } else {
            (value ?: generate().also { value = it }).also(save)
        }
    }

    private fun generate(): String {
        val entropy = java.util.UUID.randomUUID().toString().replace("-", "") +
            java.util.UUID.randomUUID().toString().replace("-", "")
        return "XY" + entropy.take(35).uppercase(Locale.US)
    }

    private fun isValid(value: String): Boolean =
        value.length == 37 && value.startsWith("XY") &&
            value.drop(2).all { it in '0'..'9' || it in 'A'..'F' }
}

data class BiliQuality(val id: Int, val label: String)

data class BiliPage(
    val pageNumber: Int,
    val cid: Long,
    val part: String,
    val durationSeconds: Int
)

data class BiliVideo(
    val bvid: String?,
    val aid: Long,
    val cid: Long,
    val page: Int,
    val title: String,
    val uploader: String,
    val durationSeconds: Int,
    val coverUrl: String?,
    val cover: Bitmap?,
    val qualities: List<BiliQuality>,
    val pages: List<BiliPage> = emptyList(),
    val description: String = "",
    val viewCount: Long = 0L,
    val danmakuCount: Long = 0L,
    val likeCount: Long = 0L,
    val coinCount: Long = 0L,
    val favoriteCount: Long = 0L,
    val shareCount: Long = 0L,
    val commentCount: Long = 0L,
    val publishTime: Long = 0L,
    val categoryName: String = "",
    val categoryId: Int = 0,
    val copyright: Int = 0,
    val ownerMid: Long = 0L,
    val userLiked: Boolean = false,
    val userCoin: Int = 0,
    val userFavorited: Boolean = false,
    val ownerAvatarUrl: String? = null,
    val tags: List<String> = emptyList(),
    val pageCount: Int = pages.size
)

data class BiliStreamChoice(
    val id: Int,
    val codecs: String,
    val bandwidth: Long,
    val width: Int = 0,
    val height: Int = 0,
    val frameRate: String = "",
    val codecId: Long = 0L
) {
    val label: String
        get() {
            val codec = when {
                codecs.startsWith("avc1", true) -> "AVC"
                codecs.startsWith("hev1", true) || codecs.startsWith("hvc1", true) -> "HEVC"
                codecs.startsWith("av01", true) -> "AV1"
                codecs.contains("mp4a", true) -> "AAC"
                else -> codecs.ifBlank { "未知编码" }
            }
            val rate = if (codecs.contains("mp4a", true)) {
                "${(bandwidth / 1000L).coerceAtLeast(1)} kbps"
            } else {
                "${"%.2f".format(java.util.Locale.US, bandwidth / 1_000_000.0)} Mbps"
            }
            val resolution = if (height > 0) " · ${height}P" else ""
            val fps = frameRate.takeIf { it.isNotBlank() }?.let { " · ${it}fps" }.orEmpty()
            return if (codecs.contains("mp4a", true)) "$codec · $rate" else "$resolution · $codec · $rate$fps".trimStart(' ', '·')
        }

    /** Normalize concrete codec strings to the codec family BVD uses for compatibility. */
    fun codecFamily(): String = when {
        codecs.startsWith("avc1", true) -> "avc"
        codecs.startsWith("hev1", true) || codecs.startsWith("hvc1", true) -> "hevc"
        codecs.startsWith("av01", true) -> "av1"
        codecs.contains("mp4a", true) -> "aac"
        codecs.contains("flac", true) -> "flac"
        codecs.contains("ec-3", true) || codecs.contains("eac3", true) -> "dolby"
        else -> codecs.substringBefore('.').lowercase(Locale.ROOT)
    }

    fun sameCodecAs(other: BiliStreamChoice): Boolean =
        if (codecId > 0L && other.codecId > 0L) codecId == other.codecId
        else codecFamily() == other.codecFamily()

    fun toStorage(): String = JSONObject()
        .put("id", id)
        .put("codecId", codecId)
        .put("codecs", codecs)
        .put("bandwidth", bandwidth)
        .put("width", width)
        .put("height", height)
        .put("frameRate", frameRate)
        .toString()

    companion object {
        fun fromStorage(raw: String?): BiliStreamChoice? = runCatching {
            if (raw.isNullOrBlank()) return null
            val json = JSONObject(raw)
            BiliStreamChoice(
                id = json.optInt("id"),
                codecId = json.optLong("codecId"),
                codecs = json.optString("codecs"),
                bandwidth = json.optLong("bandwidth"),
                width = json.optInt("width"),
                height = json.optInt("height"),
                frameRate = json.optString("frameRate")
            )
        }.getOrNull()
    }
}

data class BiliDownloadStreamOptions(
    val videoChoices: List<BiliStreamChoice>,
    val audioChoices: List<BiliStreamChoice>,
    val direct: Boolean = false,
    val directFormat: String = "",
    val directMimeType: String = ""
)

data class BiliAccountProfile(
    val mid: Long,
    val name: String,
    val vip: Boolean,
    val avatarUrl: String?,
    val signature: String,
    val username: String = name,
    val faceUrl: String? = avatarUrl,
    val sign: String = signature
)

data class BiliUserSpaceProfile(
    val mid: Long,
    val name: String,
    val avatarUrl: String?,
    val signature: String,
    val level: Int,
    val vipLabel: String,
    val officialTitle: String,
    val followerCount: Long,
    val followingCount: Long,
    val likeCount: Long = 0L,
    val coverUrl: String? = null,
    val isFollowed: Boolean,
    val isSelf: Boolean = false
)

/** 个人空间「主页」里一段横滑卡片（视频 / 收藏 / 追番 / 投币 / 点赞）。 */
data class BiliSpaceCard(
    val title: String,
    val subtitle: String,
    val coverUrl: String?,
    val url: String,
    val badge: String = "",
    val poster: Boolean = false
)

data class BiliSpaceSectionData(
    val key: String,
    val title: String,
    val total: Int,
    val cards: List<BiliSpaceCard>
)

/**
 * 收藏夹封面来自「最后一个收藏的视频」，每个文件夹一次轻量请求，5 分钟内复用。
 * 缓存空结果同样视为有效，避免风控时反复打接口。
 */
internal object BiliFavoriteCoverCache {
    private const val TTL_MS = 5 * 60 * 1000L
    private data class Entry(val expiresAt: Long, val url: String?)
    private val entries = HashMap<Long, Entry>()

    fun has(fid: Long): Boolean = synchronized(entries) {
        entries[fid]?.let { it.expiresAt > System.currentTimeMillis() } == true
    }

    fun get(fid: Long): String? = synchronized(entries) {
        entries[fid]?.takeIf { it.expiresAt > System.currentTimeMillis() }?.url
    }

    fun put(fid: Long, url: String?) {
        synchronized(entries) {
            val now = System.currentTimeMillis()
            entries[fid] = Entry(now + TTL_MS, url)
            if (entries.size > 200) {
                entries.entries.removeAll { it.value.expiresAt <= now }
            }
        }
    }
}

data class BiliArchivePage(
    val videos: List<BiliSearchVideo>,
    val page: Int,
    val pageSize: Int,
    val total: Long
) {
    val hasMore: Boolean get() = page.toLong() * pageSize < total && videos.isNotEmpty()
}

data class BiliCreatorCollection(
    val id: Long,
    val title: String,
    val description: String,
    val coverUrl: String?,
    val videoCount: Long,
    val isSeries: Boolean
)

data class BiliUserSpaceVideoPage(
    val videos: List<BiliSearchVideo>,
    val page: Int,
    val pageSize: Int,
    val totalCount: Long,
    val hasMore: Boolean,
    val nextCursor: String = ""
)

data class BiliPlaySource(
    val videoUrls: List<String>,
    val audioUrls: List<String>,
    val directUrls: List<String>,
    val format: String,
    val videoMime: String,
    val audioMime: String,
    val videoInitializationRange: String? = null,
    val videoIndexRange: String? = null,
    val audioInitializationRange: String? = null,
    val audioIndexRange: String? = null,
    val videoBandwidth: Long = 0L,
    val audioBandwidth: Long = 0L,
    val videoCodecs: String = "",
    val audioCodecs: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val frameRate: String = "",
    val qualityId: Int? = null,
    val directSegments: List<BiliDirectSegment> = emptyList()
)

data class BiliSearchVideo(
    val bvid: String,
    val aid: Long,
    val title: String,
    val author: String,
    val coverUrl: String?,
    val duration: String,
    val viewCount: Long,
    val danmakuCount: Long,
    val likeCount: Long,
    val favoriteCount: Long,
    val commentCount: Long,
    val publishTime: Long,
    val description: String,
    val tags: List<String>,
    val authorMid: Long = 0L,
    val authorAvatarUrl: String? = null
)

data class BiliComment(
    val id: Long,
    val userName: String,
    val avatarUrl: String?,
    val message: String,
    val likeCount: Long,
    val replyCount: Long,
    val createTime: Long,
    val likedByMe: Boolean,
    val userMid: Long = 0L,
    val floor: Long = 0L,
    val location: String = "",
    val isPinned: Boolean = false,
    /** 评论正文里的 B 站表情：占位文本（如 `[doge]`）到图片地址的映射。 */
    val emotes: Map<String, String> = emptyMap()
)

data class BiliBangumiEpisode(
    val id: Long,
    val title: String,
    val longTitle: String,
    val coverUrl: String?,
    val aid: Long,
    val bvid: String,
    val cid: Long,
    val url: String
)

data class BiliBangumiDetail(
    val seasonId: Long,
    val title: String,
    val coverUrl: String?,
    val evaluate: String,
    val subtitle: String,
    val views: Long,
    val episodes: List<BiliBangumiEpisode>
)

data class BiliFavoriteFolder(
    val id: Long,
    val title: String,
    val mediaCount: Long,
    val favState: Boolean = false,
    val coverUrl: String? = null
)

data class BiliVideoRelationState(
    val liked: Boolean,
    val coinCount: Int,
    val favorited: Boolean
)

data class BiliCommentPage(
    val comments: List<BiliComment>,
    val totalCount: Long,
    val nextPage: Int,
    val hasMore: Boolean,
    val nextCursor: String? = null
)

class BiliRepository(
    private val visitorIdProvider: () -> String = { BiliSpaceVisitorIdentity.getOrCreate() },
    private val cookieProvider: () -> String? = { null }
) {
    private val httpTransport = BiliHttpTransport.shared
    private val userAgent =
        "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    private var mixinKeyCache: String? = null
    private var mixinKeyExpiresAt = 0L
    private val guestPlaybackFallbackMarker = "_bilidl_guest_playback_fallback"
    @Volatile private var cookieUpdater: ((String) -> Unit)? = null

    fun setCookieUpdater(updater: ((String) -> Unit)?) {
        cookieUpdater = updater
    }

    /** Enriches an authenticated cookie before storing it for future web mutations. */
    fun prepareCookieForMutations(rawCookie: String): String =
        mutationCookieHeader(rawCookie)

    private fun mutationCookieHeader(rawCookie: String? = cookieProvider()): String {
        val cookie = cookieHeader(rawCookie)
            ?: throw IOException("请先登录 B 站账号")
        if (!BiliMutationCookiePolicy.needsBuvid3(cookie)) return cookie

        synchronized(BiliVisitorCookieCache.lock) {
            if (!BiliMutationCookiePolicy.needsBuvid3(cookie)) return cookie
            val cachedBuvid3 = BiliVisitorCookieCache.buvid3
            if (!cachedBuvid3.isNullOrBlank()) {
                val enrichedCookie = BiliMutationCookiePolicy.mergeVisitorCookies(
                    cookie, cachedBuvid3, BiliVisitorCookieCache.buvid4
                )
                runCatching { cookieUpdater?.invoke(enrichedCookie) }
                return enrichedCookie
            }

            val fingerprint = runCatching {
                checkedData(
                    requestJson(
                        "https://api.bilibili.com/x/frontend/finger/spi",
                        cookieOverride = cookie,
                        referer = "https://www.bilibili.com/"
                    )
                )
            }.getOrNull()
            var buvid3 = fingerprint?.optString("b_3").orEmpty()
            val buvid4 = fingerprint?.optString("b_4").orEmpty()

            if (buvid3.isBlank()) {
                buvid3 = runCatching {
                    checkedData(
                        requestJson(
                            "https://api.bilibili.com/x/web-frontend/getbuvid",
                            cookieOverride = cookie,
                            referer = "https://www.bilibili.com/"
                        )
                    ).optString("buvid")
                }.getOrDefault("")
            }
            if (buvid3.isBlank()) {
                throw IOException("B站没有返回设备访客标识（buvid3），互动操作暂不可用，请检查网络后重试")
            }

            BiliVisitorCookieCache.buvid3 = buvid3
            BiliVisitorCookieCache.buvid4 = buvid4.takeIf { it.isNotBlank() }
            val enrichedCookie = BiliMutationCookiePolicy.mergeVisitorCookies(cookie, buvid3, buvid4)
            // Upgrade older saved login records as well; persistence failures must not
            // block the current interaction because this request already has the cookie.
            runCatching { cookieUpdater?.invoke(enrichedCookie) }
            return enrichedCookie
        }
    }

    fun verifyCookie(rawCookie: String): Pair<String, Boolean> {
        val profile = getAccountProfile(rawCookie)
        return profile.name to profile.vip
    }

    /**
     * Verifies the local Bilibili session and reads the account card data.
     * Signature lookup is optional: a valid nav session stays logged in if the
     * optional space-profile endpoint is unavailable.
     */
    fun getAccountProfile(rawCookie: String): BiliAccountProfile {
        val cookie = SecureCookieStore.normalizeCookieHeader(rawCookie)
        val nav = checkedData(requestJson("https://api.bilibili.com/x/web-interface/nav", cookie))
        if (!nav.optBoolean("isLogin", false)) {
            throw BiliSessionExpiredException("SESSDATA 无效或已过期，请重新授权")
        }
        val mid = nav.optLong("mid")
        val profile = if (mid > 0L) runCatching {
            val signed = signWbi(mapOf("mid" to mid.toString()))
            checkedData(
                requestJson("https://api.bilibili.com/x/space/wbi/acc/info?$signed", cookie)
            )
        }.getOrNull() else null
        return BiliAccountProfile(
            mid = mid,
            name = nav.optString("uname").ifBlank { "B站用户" },
            vip = nav.optInt("vipStatus", 0) == 1,
            avatarUrl = nav.optString("face").takeIf { it.startsWith("http") },
            signature = profile?.optString("sign").orEmpty()
        )
    }

    /**
     * Fetch public user-space details using BiliMiao's Android-app endpoint.
     * The app visitor header and the user's cookie jar are kept separate.
     */
    fun getUserSpaceProfile(mid: Long, enrich: Boolean = false): BiliUserSpaceProfile {
        require(mid > 0L) { "B站用户 UID 无效" }
        val requestCookie = cookieHeader(cookieProvider())
        val requestBuvid = visitorIdProvider()
        val profileQuery = BiliSpaceAppSigner.signedQuery(
            listOf("vmid" to mid.toString()),
            System.currentTimeMillis() / 1000L
        )
        val data = checkedData(
            requestJson(
                "https://app.bilibili.com/x/v2/space?$profileQuery",
                cookieOverride = requestCookie,
                requestUserAgent = spaceAppUserAgent,
                requestBuvidHeader = requestBuvid
            )
        )
        val card = data.optJSONObject("card")
            ?: throw IOException("B站没有返回用户资料卡片")
        val level = card.optJSONObject("level_info")
        val official = card.optJSONObject("official_verify")
        val vip = card.optJSONObject("vip")
        val relation = card.optJSONObject("relation")
        val profileMid = card.optString("mid").toLongOrNull()?.takeIf { it > 0L } ?: mid
        val viewerMid = SecureCookieStore.cookieValue(requestCookie.orEmpty(), "DedeUserID")
            .toLongOrNull() ?: 0L
        val vipLabel = vip?.optJSONObject("label")?.optString("text")
            ?.takeIf { it.isNotBlank() }
            ?: if ((vip?.optInt("status") ?: 0) > 0) "大会员" else ""
        val officialTitle = official?.optString("title")
            ?.takeIf { it.isNotBlank() && it != "0" } ?: ""
        // 空间头图与获赞数：空降接口把它们放在 data.space 与 data.likes 里，
        // 旧版本也可能放在 card 上，两处都读一遍。
        val spaceInfo = data.optJSONObject("space")
        val coverRaw = listOf(
            spaceInfo?.optString("l_img").orEmpty(),
            spaceInfo?.optString("s_img").orEmpty(),
            card.optString("cover"),
            card.optString("top_photo")
        ).firstOrNull { it.isNotBlank() }
        val likeCount = listOf(
            data.optLong("likes"),
            spaceInfo?.optLong("likes") ?: 0L,
            card.optLong("likes")
        ).firstOrNull { it > 0L } ?: 0L
        // 有些账号的 app 空间接口不返回头图和获赞，用网页接口补一次。
        val enrichedCover = if (!enrich) coverRaw else coverRaw ?: runCatching {
            val query = signWbi(
                linkedMapOf(
                    "mid" to profileMid.toString(),
                    "platform" to "web",
                    "web_location" to "1550101",
                    // 这三个是网页端风控指纹参数，缺了会被判 -352。
                    "dm_img_list" to "[]",
                    "dm_img_str" to "V2ViR0wgMS4wIChPcGVuR0wgRVMgMi4wIENocm9taXVtKQ",
                    "dm_cover_img_str" to "QU5HTEUgKEludGVsLCBJbnRlbChSKSBVSEQgR3JhcGhpY3MgNjMwICgweDAwMDAzRTlCKSBEaXJlY3QzRDExIHZzXzVfMCBwc181XzApLCBvciBzaW1pbGFy",
                    "dm_img_inter" to "{\"ds\":[],\"wh\":[0,0,0],\"of\":[0,0,1]}"
                )
            )
            checkedData(
                requestJson("https://api.bilibili.com/x/space/wbi/acc/info?$query")
            ).optString("top_photo").takeIf { it.isNotBlank() }
        }.getOrNull()
        // 网页 acc/info 常被风控，用 vc 用户名片接口再兜底一次头图。
        val cardCover = if (enrichedCover == null) runCatching {
            val root = requestJson("https://api.vc.bilibili.com/account/v1/user/cards?uids=$profileMid")
            val data = root.optJSONObject("data")
            val items = data?.optJSONArray("items") ?: root.optJSONArray("data")
            items?.optJSONObject(0)?.optString("top_photo")?.takeIf { it.isNotBlank() }
        }.getOrNull() else null
        val enrichedLikes = if (!enrich || likeCount > 0L) {
            likeCount
        } else {
            runCatching {
                checkedData(
                    requestJson(
                        "https://api.bilibili.com/x/space/upstat?mid=$profileMid",
                        cookieOverride = cookieHeader(cookieProvider())
                    )
                ).optLong("likes")
            }.getOrDefault(0L)
        }
        return BiliUserSpaceProfile(
            mid = profileMid,
            name = cleanSearchText(card.optString("name")).ifBlank { "B站用户" },
            avatarUrl = secureBiliImageUrl(card.optString("face")),
            signature = cleanSearchText(card.optString("sign")),
            level = level?.optInt("current_level")?.coerceIn(0, 6) ?: 0,
            vipLabel = vipLabel,
            officialTitle = cleanSearchText(officialTitle),
            followerCount = card.optLong("fans").coerceAtLeast(0L),
            followingCount = card.optLong("attention").coerceAtLeast(0L),
            likeCount = enrichedLikes.coerceAtLeast(0L),
            coverUrl = (enrichedCover ?: cardCover)?.let { secureBiliImageUrl(it) },
            isFollowed = relation?.optInt("is_follow") == 1,
            isSelf = viewerMid > 0L && viewerMid == profileMid
        )
    }

    /**
     * BiliMiao 式个人空间主页：视频 / 收藏 / 追番 / 最近投币 / 最近点赞 五段，
     * 每段只取第一页卡片，失败的那一段直接跳过，不影响其它段。
     */
    fun fetchSpaceHomeSections(mid: Long): List<BiliSpaceSectionData> {
        require(mid > 0L) { "B站用户 UID 无效" }
        val sections = mutableListOf<BiliSpaceSectionData>()
        runCatching { fetchSpaceFavoriteSection(mid) }.getOrNull()?.let(sections::add)
        runCatching { fetchSpaceBangumiSection(mid) }.getOrNull()?.let(sections::add)
        runCatching { fetchSpaceCoinSection(mid) }.getOrNull()?.let(sections::add)
        runCatching { fetchSpaceLikeSection(mid) }.getOrNull()?.let(sections::add)
        // 投稿列表最慢（要 WBI 签名），放最后，前面几段先拿到。
        runCatching { fetchSpaceVideoSection(mid) }.getOrNull()?.let(sections::add)
        return sections
    }

    /** 主页分段点开后的卡片列表。 */
    fun fetchSpaceSectionCards(mid: Long, key: String): List<BiliSpaceCard> = when (key) {
        "favorite" -> fetchSpaceFavoriteSection(mid).cards
        "bangumi" -> fetchSpaceBangumiSection(mid).cards
        "coin" -> fetchSpaceCoinSection(mid).cards
        "like" -> fetchSpaceLikeSection(mid).cards
        "video" -> fetchSpaceVideoSection(mid).cards
        else -> emptyList()
    }

    /** 收藏夹内的内容。 */
    fun fetchFavoriteFolderContents(fid: Long): List<BiliSpaceCard> {
        require(fid > 0L) { "收藏夹 ID 无效" }
        val data = checkedData(
            requestJson(
                "https://api.bilibili.com/x/v3/fav/resource/list?media_id=$fid&pn=1&ps=30&platform=web&order=mtime&type=0",
                referer = "https://space.bilibili.com/favlist?fid=$fid",
                requestBuvidHeader = visitorIdProvider()
            )
        )
        val list = data.optJSONArray("medias") ?: JSONArray()
        return (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val bvid = item.optString("bvid").takeIf { it.matches(Regex("""BV[0-9A-Za-z]{10}""")) }
            val aid = item.optLong("id").takeIf { it > 0L } ?: 0L
            if (bvid == null && aid <= 0L) return@mapNotNull null
            BiliSpaceCard(
                title = cleanSearchText(item.optString("title")).ifBlank { "B站视频" },
                subtitle = item.optJSONObject("upper")?.optString("name").orEmpty(),
                coverUrl = secureBiliImageUrl(item.optString("cover")),
                url = if (bvid != null) {
                    "https://www.bilibili.com/video/$bvid"
                } else {
                    "https://www.bilibili.com/video/av$aid"
                },
                badge = formatSearchDuration(item.optInt("duration"))
            )
        }
    }

    /**
     * 番剧 / 影视详情。优先按 season_id 查询，没有季 ID 时退回 ep_id。
     * PGC 接口的风控码（-352 等）会转成可读错误，界面不能只显示空白。
     */
    fun getBangumiDetail(seasonId: Long = 0L, epId: Long = 0L): BiliBangumiDetail {
        if (seasonId <= 0L && epId <= 0L) throw IOException("番剧 ID 无效，无法读取详情")
        val query = if (seasonId > 0L) "season_id=$seasonId" else "ep_id=$epId"
        val referer = if (seasonId > 0L) {
            "https://www.bilibili.com/bangumi/play/ss$seasonId"
        } else {
            "https://www.bilibili.com/bangumi/play/ep$epId"
        }
        val root = requestJson(
            "https://api.bilibili.com/pgc/view/web/season?$query",
            referer = referer,
            requestBuvidHeader = visitorIdProvider()
        )
        val code = root.optInt("code", 0)
        val result = root.optJSONObject("result")
        if (code != 0 || result == null) {
            throw IOException(formatBiliApiError(code, root.optString("message"), "番剧详情读取失败"))
        }
        val episodesArray = result.optJSONArray("episodes") ?: JSONArray()
        val episodes = (0 until episodesArray.length()).mapNotNull { index ->
            val item = episodesArray.optJSONObject(index) ?: return@mapNotNull null
            val episodeId = item.optLong("id").takeIf { it > 0L } ?: item.optLong("ep_id")
            val aid = item.optLong("aid")
            val bvid = item.optString("bvid")
                .takeIf { it.matches(Regex("""BV[0-9A-Za-z]{10}""")) }
            val url = when {
                bvid != null -> "https://www.bilibili.com/video/$bvid"
                aid > 0L -> "https://www.bilibili.com/video/av$aid"
                episodeId > 0L -> "https://www.bilibili.com/bangumi/play/ep$episodeId"
                else -> return@mapNotNull null
            }
            BiliBangumiEpisode(
                id = episodeId,
                title = cleanSearchText(item.optString("title")).ifBlank { "第 1 话" },
                longTitle = cleanSearchText(item.optString("long_title")),
                coverUrl = secureBiliImageUrl(item.optString("cover")),
                aid = aid,
                bvid = bvid.orEmpty(),
                cid = item.optLong("cid"),
                url = url
            )
        }
        val stat = result.optJSONObject("stat")
        return BiliBangumiDetail(
            seasonId = result.optLong("season_id").takeIf { it > 0L } ?: seasonId,
            title = cleanSearchText(result.optString("title")).ifBlank { "番剧详情" },
            coverUrl = secureBiliImageUrl(result.optString("cover")),
            evaluate = cleanSearchText(result.optString("evaluate")),
            subtitle = cleanSearchText(result.optString("subtitle")),
            views = stat?.optLong("views")?.takeIf { it > 0L } ?: stat?.optLong("view") ?: 0L,
            episodes = episodes
        )
    }

    private fun spaceJson(url: String, mid: Long): JSONObject = requestJson(
        url,
        referer = "https://space.bilibili.com/$mid/",
        requestBuvidHeader = visitorIdProvider()
    )

    private fun fetchSpaceVideoSection(mid: Long): BiliSpaceSectionData {
        val page = fetchAccountPage(BiliAccountSection.SUBMISSIONS, mid, 1)
        return BiliSpaceSectionData(
            key = "video",
            title = "视频",
            total = page.items.size,
            cards = page.items.take(12).map {
                BiliSpaceCard(it.title, it.author, it.coverUrl, it.url, it.detail)
            }
        )
    }

    private fun fetchSpaceFavoriteSection(mid: Long): BiliSpaceSectionData {
        val data = checkedData(
            spaceJson("https://api.bilibili.com/x/v3/fav/folder/created/list-all?up_mid=$mid&web_location=333.1387", mid)
        )
        val list = data.optJSONArray("list") ?: JSONArray()
        val folders = (0 until list.length()).mapNotNull { index ->
            val folder = list.optJSONObject(index) ?: return@mapNotNull null
            val fid = folder.optLong("id").takeIf { it > 0L } ?: folder.optLong("fid")
            if (fid <= 0L) return@mapNotNull null
            fid to folder
        }
        val covers = resolveFavoriteFolderCovers(folders.take(12).map { it.first })
        val cards = folders.map { (fid, folder) ->
            val title = cleanSearchText(folder.optString("title")).ifBlank { "收藏夹" }
            val count = folder.optInt("media_count")
            BiliSpaceCard(
                title = title,
                subtitle = count.toString() + "个内容",
                // 优先用「最后一个收藏的视频」封面，取不到再退回文件夹自身封面。
                coverUrl = covers[fid] ?: secureBiliImageUrl(folder.optString("cover")),
                url = "https://space.bilibili.com/$mid/favlist?fid=$fid",
                badge = if (folder.optInt("attr") and 1 == 1) "私密" else ""
            )
        }
        return BiliSpaceSectionData(
            key = "favorite",
            title = "收藏",
            total = data.optInt("count", cards.size),
            cards = cards.take(12)
        )
    }

    private fun resolveFavoriteFolderCovers(fids: List<Long>): Map<Long, String?> {
        val valid = fids.filter { it > 0L }.distinct()
        if (valid.isEmpty()) return emptyMap()
        val missing = valid.filterNot(BiliFavoriteCoverCache::has)
        if (missing.isNotEmpty()) {
            // 并行拉取，单个失败静默退回文件夹封面，不影响其它段。
            val futures = missing.map { fid ->
                fid to java.util.concurrent.CompletableFuture.supplyAsync {
                    runCatching { fetchFavoriteFolderCover(fid) }.getOrNull()
                }
            }
            futures.forEach { (_, future) ->
                // 单个封面最多等 2 秒，超时直接退回文件夹自身封面，不拖住其它段。
                runCatching { future.get(2, java.util.concurrent.TimeUnit.SECONDS) }
            }
        }
        return valid.associateWith { BiliFavoriteCoverCache.get(it) }
    }

    private fun fetchFavoriteFolderCover(fid: Long): String? {
        if (fid <= 0L) return null
        if (BiliFavoriteCoverCache.has(fid)) return BiliFavoriteCoverCache.get(fid)
        val cover = runCatching {
            val data = checkedData(
                requestJson(
                    "https://api.bilibili.com/x/v3/fav/resource/list?media_id=$fid&pn=1&ps=1&order=mtime&platform=web&type=0",
                    referer = "https://space.bilibili.com/favlist?fid=$fid",
                    requestBuvidHeader = visitorIdProvider()
                )
            )
            secureBiliImageUrl(data.optJSONArray("medias")?.optJSONObject(0)?.optString("cover"))
        }.getOrNull()
        BiliFavoriteCoverCache.put(fid, cover)
        return cover
    }

    private fun fetchSpaceBangumiSection(mid: Long): BiliSpaceSectionData {
        val data = checkedData(
            spaceJson(
                "https://api.bilibili.com/x/space/bangumi/follow/list?type=1&follow_status=0&pn=1&ps=12&vmid=$mid",
                mid
            )
        )
        val list = data.optJSONArray("list") ?: JSONArray()
        val cards = (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val seasonId = item.optLong("season_id").takeIf { it > 0L }
                ?: item.optLong("seasonId").takeIf { it > 0L }
                ?: return@mapNotNull null
            val ep = item.optJSONObject("new_ep")?.optString("index_show").orEmpty()
            val totalEp = item.optInt("total_count")
            BiliSpaceCard(
                title = cleanSearchText(item.optString("title")).ifBlank { "追番" },
                subtitle = "",
                coverUrl = secureBiliImageUrl(item.optString("cover")),
                url = "https://www.bilibili.com/bangumi/play/ss$seasonId",
                badge = ep.ifBlank { if (totalEp > 0) "全" + totalEp + "话" else "" },
                poster = true
            )
        }
        return BiliSpaceSectionData(
            key = "bangumi",
            title = "追番",
            total = data.optInt("total", cards.size),
            cards = cards
        )
    }

    private fun fetchSpaceCoinSection(mid: Long): BiliSpaceSectionData {
        val data = checkedData(
            spaceJson("https://api.bilibili.com/x/space/coin/video?vmid=$mid&pn=1&ps=20", mid)
        )
        val list = data.optJSONArray("list") ?: JSONArray()
        return BiliSpaceSectionData(
            key = "coin",
            title = "最近投币",
            total = list.length(),
            cards = parseSpaceArchiveCards(list).take(12)
        )
    }

    private fun fetchSpaceLikeSection(mid: Long): BiliSpaceSectionData {
        val data = checkedData(
            spaceJson("https://api.bilibili.com/x/space/like/video?vmid=$mid&pn=1&ps=20", mid)
        )
        val list = data.optJSONArray("list") ?: JSONArray()
        return BiliSpaceSectionData(
            key = "like",
            title = "最近点赞",
            total = list.length(),
            cards = parseSpaceArchiveCards(list).take(12)
        )
    }

    private fun parseSpaceArchiveCards(list: JSONArray): List<BiliSpaceCard> =
        (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val bvid = item.optString("bvid")
                .takeIf { it.matches(Regex("""BV[0-9A-Za-z]{10}""")) }
            val aid = item.optLong("aid").takeIf { it > 0L } ?: 0L
            if (bvid == null && aid <= 0L) return@mapNotNull null
            val url = if (bvid != null) {
                "https://www.bilibili.com/video/$bvid"
            } else {
                "https://www.bilibili.com/video/av$aid"
            }
            BiliSpaceCard(
                title = cleanSearchText(item.optString("title")).ifBlank { "B站视频" },
                subtitle = item.optJSONObject("owner")?.optString("name").orEmpty(),
                coverUrl = secureBiliImageUrl(item.optString("pic")),
                url = url,
                badge = formatSearchDuration(item.optInt("duration"))
            )
        }

    /** Read the current user's public following/follower names for the account center. */
    fun getUserRelationNames(mid: Long, followers: Boolean, page: Int = 1): List<String> {
        require(mid > 0L) { "B站用户 UID 无效" }
        val endpoint = if (followers) "followers" else "followings"
        val orderType = if (followers) "" else "&order_type=attention"
        val url = "https://api.bilibili.com/x/relation/$endpoint?vmid=$mid&pn=${page.coerceAtLeast(1)}&ps=50&order=desc$orderType"
        val data = checkedData(requestJson(url, cookieOverride = cookieHeader(cookieProvider())))
        val users = data.optJSONArray("list") ?: JSONArray()
        return (0 until users.length()).mapNotNull { index ->
            val user = users.optJSONObject(index) ?: return@mapNotNull null
            val name = cleanSearchText(user.optString("uname")).ifBlank { return@mapNotNull null }
            val sign = cleanSearchText(user.optString("sign"))
            if (sign.isBlank()) name else "$name  ·  $sign"
        }
    }

    /** Follow or unfollow a creator from their profile page. */
    fun modifyUserRelation(mid: Long, follow: Boolean) {
        val csrf = requireCsrf()
        val root = requestSignedBiliFormJson(
            "x/relation/modify",
            BiliRelationRequestPolicy.modifyParameters(mid, follow, csrf)
        )
        ensureMutationSuccess(root, if (follow) "关注失败" else "取消关注失败")
    }

    /**
     * Follow BiliMiao's public Android-app cursor endpoint for UP submissions.
     * Using the cursor returned by the last item avoids offset paging gaps and
     * keeps the same request shape as the reference implementation.
     */
    fun getUserSpaceVideos(
        mid: Long,
        cursor: String = "",
        page: Int = 1,
        pageSize: Int = 20,
        order: String = "pubdate"
    ): BiliUserSpaceVideoPage {
        require(mid > 0L) { "B站用户 UID 无效" }
        val currentPage = page.coerceAtLeast(1)
        val size = pageSize.coerceIn(1, 50)
        val safeOrder = order.takeIf { it in setOf("pubdate", "click", "stow") } ?: "pubdate"
        val requestCookie = cookieHeader(cookieProvider())
        val requestBuvid = visitorIdProvider()
        val archiveQuery = BiliSpaceAppSigner.signedQuery(
            listOf(
                "vmid" to mid.toString(),
                "aid" to cursor,
                "ps" to size.toString(),
                "keyword" to "",
                "order" to safeOrder
            ),
            System.currentTimeMillis() / 1000L
        )
        val data = checkedData(
            requestJson(
                "https://app.bilibili.com/x/v2/space/archive/cursor?$archiveQuery",
                cookieOverride = requestCookie,
                requestUserAgent = spaceAppUserAgent,
                requestBuvidHeader = requestBuvid
            )
        )
        val items = data.optJSONArray("item") ?: JSONArray()
        val videos = parseSpaceCursorArchives(items, mid)
        val total = data.optLong("count").coerceAtLeast(videos.size.toLong())
        val nextCursor = items.optJSONObject(items.length() - 1)
            ?.optString("param")
            ?.takeIf { it.isNotBlank() }
            .orEmpty()
        val hasMore = BiliUserSpaceCursorPolicy.canContinue(
            hasNext = data.optBoolean("has_next", false),
            returnedVideoCount = videos.size,
            currentCursor = cursor,
            nextCursor = nextCursor
        )
        return BiliUserSpaceVideoPage(
            videos = videos,
            page = currentPage,
            pageSize = size,
            totalCount = total,
            hasMore = hasMore,
            nextCursor = nextCursor
        )
    }

    private fun parseSpaceCursorArchives(items: JSONArray, spaceMid: Long): List<BiliSearchVideo> {
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val aid = item.optString("param").toLongOrNull()
                ?: item.optLong("aid").takeIf { it > 0L }
                ?: return@mapNotNull null
            val bvid = item.optString("bvid").ifBlank { "av$aid" }
            BiliSearchVideo(
                bvid = bvid,
                aid = aid,
                title = cleanSearchText(item.optString("title")).ifBlank { "B站视频" },
                author = cleanSearchText(item.optString("author")).ifBlank { "B站用户" },
                coverUrl = secureBiliImageUrl(item.optString("cover")),
                duration = item.optString("length").ifBlank { item.optString("duration") },
                viewCount = searchCount(item.opt("play")),
                danmakuCount = searchCount(item.opt("danmaku")),
                likeCount = searchCount(item.opt("like")),
                favoriteCount = searchCount(item.opt("favorite")),
                commentCount = searchCount(item.opt("comment")),
                publishTime = item.optLong("ctime"),
                description = cleanSearchText(item.optString("description")),
                tags = emptyList(),
                authorMid = item.optLong("mid").takeIf { it > 0L } ?: spaceMid,
                authorAvatarUrl = secureBiliImageUrl(item.optString("face"))
            )
        }.distinctBy { it.bvid }
    }


    fun getUploaderVideos(mid: Long, page: Int = 1, pageSize: Int = 30): BiliArchivePage {
        require(mid > 0L) { "UP 主 UID 无效" }
        val currentPage = page.coerceAtLeast(1)
        val size = pageSize.coerceIn(1, 50)
        val referer = "https://space.bilibili.com/$mid/upload/video"
        val parameters = linkedMapOf(
            "mid" to mid.toString(),
            "pn" to currentPage.toString(),
            "ps" to size.toString(),
            "order" to "pubdate",
            "tid" to "0",
            "keyword" to "",
            "platform" to "web",
            "web_location" to "1550101",
            "order_avoided" to "true"
        )

        val wbiResult = runCatching {
            val root = requestJson(
                "https://api.bilibili.com/x/space/wbi/arc/search?" + signWbi(parameters),
                referer = referer
            )
            val data = checkedData(root)
            val list = data.optJSONObject("list")
                ?: throw IOException("B站没有返回 UP 主投稿列表")
            val pageInfo = data.optJSONObject("page") ?: list.optJSONObject("page")
            val videos = parseVideoItems(list.optJSONArray("vlist") ?: JSONArray())
            createArchivePage(
                videos = videos,
                pageInfo = pageInfo,
                requestedPage = currentPage,
                requestedPageSize = size
            )
        }
        if (wbiResult.isSuccess) return wbiResult.getOrThrow()

        val wbiError = wbiResult.exceptionOrNull() ?: IOException("UP 主投稿请求失败")
        if (!BiliUploaderApiPolicy.shouldFallbackFromWbi(wbiError.message.orEmpty())) {
            throw wbiError
        }

        // Public fallback avoids the WBI space-search route when it is rate-limited.
        // It keeps the same pagination contract and still parses each BV separately
        // before queueing, so per-video qualities are not guessed from list metadata.
        val fallbackParameters = linkedMapOf(
            "mid" to mid.toString(),
            "keywords" to "",
            "ps" to size.toString(),
            "pn" to currentPage.toString(),
            "orderby" to "pubdate"
        )
        val fallbackQuery = fallbackParameters.entries.joinToString("&") {
            encode(it.key) + "=" + encode(it.value)
        }
        val fallbackRoot = requestJson(
            "https://api.bilibili.com/x/series/recArchivesByKeywords?$fallbackQuery",
            referer = referer
        )
        val fallbackData = checkedData(fallbackRoot)
        val fallbackVideos = parseVideoItems(
            fallbackData.optJSONArray("archives") ?: JSONArray()
        )
        return createArchivePage(
            videos = fallbackVideos,
            pageInfo = fallbackData.optJSONObject("page"),
            requestedPage = currentPage,
            requestedPageSize = size
        )
    }

    private fun createArchivePage(
        videos: List<BiliSearchVideo>,
        pageInfo: JSONObject?,
        requestedPage: Int,
        requestedPageSize: Int,
        fallbackTotal: Long? = null
    ): BiliArchivePage = BiliArchivePagination.create(
        videos = videos,
        requestedPage = requestedPage,
        requestedPageSize = requestedPageSize,
        serverPageValues = listOf(
            pageInfo?.optInt("pn", 0) ?: 0,
            pageInfo?.optInt("num", 0) ?: 0,
            pageInfo?.optInt("page_num", 0) ?: 0
        ),
        serverPageSizeValues = listOf(
            pageInfo?.optInt("ps", 0) ?: 0,
            pageInfo?.optInt("size", 0) ?: 0,
            pageInfo?.optInt("page_size", 0) ?: 0
        ),
        serverTotalValues = listOf(
            pageInfo?.optLong("count", 0L) ?: 0L,
            pageInfo?.optLong("total", 0L) ?: 0L
        ),
        fallbackTotal = fallbackTotal
    )

    /**
     * Lists both Season (合集) and Series (视频列表) owned by a creator.
     * These public metadata endpoints accept a normal browser User-Agent and Referer.
     */
    fun getUploaderCollections(mid: Long, page: Int = 1, pageSize: Int = 20): List<BiliCreatorCollection> {
        require(mid > 0L) { "UP 主 UID 无效" }
        val currentPage = page.coerceAtLeast(1)
        val size = pageSize.coerceIn(1, 50)
        val parameters = linkedMapOf(
            "mid" to mid.toString(),
            "page_num" to currentPage.toString(),
            "page_size" to size.toString()
        )
        val root = requestJson(
            "https://api.bilibili.com/x/polymer/web-space/seasons_series_list?" +
                parameters.entries.joinToString("&") { encode(it.key) + "=" + encode(it.value) },
            referer = "https://space.bilibili.com/$mid/lists"
        )
        val items = checkedData(root).optJSONObject("items_lists")
            ?: throw IOException("B站没有返回 UP 主合集列表")
        val result = ArrayList<BiliCreatorCollection>()
        fun append(itemsArray: JSONArray?, isSeries: Boolean) {
            for (index in 0 until (itemsArray?.length() ?: 0)) {
                val row = itemsArray?.optJSONObject(index) ?: continue
                val meta = row.optJSONObject("meta") ?: row
                val id = if (isSeries) {
                    meta.optLong("series_id", row.optLong("series_id"))
                } else {
                    meta.optLong("season_id", row.optLong("season_id"))
                }
                if (id <= 0L) continue
                result += BiliCreatorCollection(
                    id = id,
                    title = meta.optString("name").ifBlank {
                        if (isSeries) "视频列表 $id" else "合集 $id"
                    },
                    description = meta.optString("description"),
                    coverUrl = meta.optString("cover").takeIf { it.startsWith("http") || it.startsWith("//") }
                        ?.let { if (it.startsWith("//")) "https:$it" else it },
                    videoCount = meta.optLong("total", row.optLong("total")),
                    isSeries = isSeries
                )
            }
        }
        append(items.optJSONArray("seasons_list"), false)
        append(items.optJSONArray("series_list"), true)
        if (result.isEmpty()) {
            throw IOException("这个 UP 主暂时没有公开的合集或视频列表")
        }
        return result.distinctBy { it.id to it.isSeries }
    }

    /**
     * Loads one page of a creator's Season collection or Series playlist.
     */
    fun getCollectionVideos(
        mid: Long,
        collectionId: Long,
        isSeries: Boolean,
        page: Int = 1,
        pageSize: Int = 30
    ): BiliArchivePage {
        require(mid > 0L && collectionId > 0L) { "合集或 UP 主编号无效" }
        val currentPage = page.coerceAtLeast(1)
        val size = pageSize.coerceIn(1, 100)
        val endpoint: String
        val query: Map<String, String>
        if (isSeries) {
            endpoint = "https://api.bilibili.com/x/series/archives"
            query = linkedMapOf(
                "mid" to mid.toString(),
                "series_id" to collectionId.toString(),
                "only_normal" to "true",
                "sort" to "desc",
                "pn" to currentPage.toString(),
                "ps" to size.toString()
            )
        } else {
            endpoint = "https://api.bilibili.com/x/polymer/web-space/seasons_archives_list"
            query = linkedMapOf(
                "mid" to mid.toString(),
                "season_id" to collectionId.toString(),
                "sort_reverse" to "false",
                "page_num" to currentPage.toString(),
                "page_size" to size.toString()
            )
        }
        val queryString = query.entries.joinToString("&") {
            encode(it.key) + "=" + encode(it.value)
        }
        val data = checkedData(
            requestJson(
                "$endpoint?$queryString",
                referer = "https://space.bilibili.com/$mid/lists"
            )
        )
        val videos = parseVideoItems(data.optJSONArray("archives") ?: JSONArray())
        return createArchivePage(
            videos = videos,
            pageInfo = data.optJSONObject("page"),
            requestedPage = currentPage,
            requestedPageSize = size,
            fallbackTotal = data.optJSONArray("aids")?.length()?.toLong()
        )
    }

    private fun cookieValue(rawCookie: String?, name: String): String? =
        rawCookie?.split(';')
            ?.map { it.trim() }
            ?.firstOrNull { it.substringBefore('=').trim().equals(name, ignoreCase = true) }
            ?.substringAfter('=', "")
            ?.takeIf { it.isNotBlank() }

    private fun secureBiliImageUrl(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        return when {
            value.isBlank() -> null
            value.startsWith("//") -> "https:$value"
            value.startsWith("http://", ignoreCase = true) -> "https://" + value.substringAfter("://")
            value.startsWith("https://", ignoreCase = true) -> value
            else -> null
        }
    }

    /** BVD's passport sign-out flow. The caller clears local credentials only on success. */
    fun logout() {
        val csrf = requireCsrf()
        val response = requestFormJson(
            "https://passport.bilibili.com/login/exit/v2",
            mapOf("biliCSRF" to csrf)
        )
        ensureMutationSuccess(response, "B站退出登录失败")
    }

    /**
     * Public hot-video feed used as the initial home timeline.
     * The popular endpoint does not require a logged-in account.
     */
    fun getPopularVideos(page: Int = 1, pageSize: Int = 20): List<BiliSearchVideo> {
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceIn(1, 50)
        val root = requestJson(
            "https://api.bilibili.com/x/web-interface/popular?ps=" +
                safeSize + "&pn=" + safePage
        )
        val data = checkedData(root)
        val list = data.optJSONArray("list") ?: data.optJSONArray("archives") ?: JSONArray()
        val results = parseVideoItems(list)
        if (results.isEmpty()) throw IOException("B站暂时没有返回热门视频，请稍后重试")
        return results
    }

    /**
     * Public per-region ranking used by the home channel tabs
     * (番剧 / 影视 / 动画 / 游戏 / 音乐 ...). One request returns the whole list,
     * so the caller should treat it as a single page.
     */
    fun getRankingVideos(rid: Int): List<BiliSearchVideo> {
        val safeRid = rid.coerceAtLeast(0)
        // 旧版分区排行不需要签名、响应快，先试它；切分区不再等 WBI 握手。
        val legacy = runCatching {
            val root = requestJson(
                "https://api.bilibili.com/x/web-interface/ranking/region?rid=" + safeRid + "&day=3",
                requestBuvidHeader = visitorIdProvider()
            )
            parseVideoItems(checkedData(root).optJSONArray("result") ?: JSONArray())
        }.getOrDefault(emptyList())
        if (legacy.isNotEmpty()) return legacy

        // ranking/v2 现在是 WBI 接口，不签名一律 -400。
        val signed = runCatching {
            signWbi(
                linkedMapOf(
                    "rid" to safeRid.toString(),
                    "type" to "all"
                )
            )
        }.getOrNull()
        if (signed != null) {
            val modern = runCatching {
                val root = requestJson(
                    "https://api.bilibili.com/x/web-interface/ranking/v2?" + signed,
                    requestBuvidHeader = visitorIdProvider()
                )
                parseVideoItems(checkedData(root).optJSONArray("list") ?: JSONArray())
            }.getOrDefault(emptyList())
            if (modern.isNotEmpty()) return modern
        }

        throw IOException("B站暂时没有返回该分区内容，请稍后重试")
    }

    /** Fetch Bilibili's public keyword suggestions for the inline search box. */    fun getSearchSuggestions(keyword: String): List<String> {
        val query = keyword.trim()
        if (query.isEmpty() || query.length > 100) return emptyList()
        val endpoint = "https://s.search.bilibili.com/main/suggest" +
            "?suggest_type=accurate&sub_type=tag&main_ver=v1&term=" + encode(query)
        val root = requestJson(
            endpoint,
            cookieOverride = null,
            referer = "https://www.bilibili.com/",
            includeBiliAppHeaders = false
        )
        val tags = root.optJSONObject("result")?.optJSONArray("tag") ?: return emptyList()
        return (0 until tags.length()).mapNotNull { index ->
            val item = tags.optJSONObject(index) ?: return@mapNotNull null
            cleanSearchText(item.optString("value")).trim()
                .takeIf { it.isNotBlank() && it.length <= 100 }
        }.distinct().take(8)
    }

    /**
     * Search public Bilibili videos. Keep one endpoint's ranking intact per page:
     * merging aggregate and type-search results mixes different ranking systems.
     */
    fun searchVideos(
        keyword: String,
        page: Int = 1,
        order: String = "totalrank",
        duration: Int = 0
    ): List<BiliSearchVideo> {
        val query = keyword.trim()
        if (query.isEmpty()) throw IOException("请输入搜索关键词")
        if (query.length > 100) throw IOException("搜索关键词不能超过 100 个字符")
        val pageNumber = page.coerceAtLeast(1)
        val safeOrder = BiliSearchOrderPolicy.normalize(order)
        val parameters = linkedMapOf(
            "search_type" to "video",
            "keyword" to query,
            "page" to pageNumber.toString(),
            "order" to safeOrder,
            "duration" to duration.coerceIn(0, 4).toString(),
            "tids" to "0",
            "page_size" to "20",
            "web_location" to "1430650"
        )

        val aggregateParameters = "keyword=" + encode(query) +
            "&page=" + pageNumber + "&pagesize=20"
        val identifierAggregateAttempt = if (
            safeOrder == "totalrank" && BiliSearchOrderPolicy.isBareVideoIdentifier(query)
        ) {
            runCatching {
                parseVideoSearchResults(
                    requestJson(
                        "https://api.bilibili.com/x/web-interface/search/all/v2?$aggregateParameters"
                    )
                )
            }
        } else null
        identifierAggregateAttempt?.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }

        // The video-only type endpoint preserves explicit click/pubdate/dm/stow
        // sorting. Use a single ranked source per page instead of blending lists.
        val wbiAttempt = runCatching {
            parseVideoSearchResults(
                requestJson(
                    "https://api.bilibili.com/x/web-interface/wbi/search/type?" + signWbi(parameters)
                )
            )
        }
        wbiAttempt.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }

        // Older type search is a compatible fallback and preserves the requested order.
        val legacyQuery = parameters.entries.joinToString("&") {
            encode(it.key) + "=" + encode(it.value)
        }
        val legacyAttempt = runCatching {
            parseVideoSearchResults(
                requestJson("https://api.bilibili.com/x/web-interface/search/type?$legacyQuery")
            )
        }
        legacyAttempt.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }

        // The aggregate endpoint has no equivalent explicit sort key. Use it only
        // for comprehensive ranking (including identifier queries), never to
        // silently label a comprehensive page as "most played" or "latest".
        val aggregateFallbackAttempt = if (
            safeOrder == "totalrank" && identifierAggregateAttempt == null
        ) {
            runCatching {
                parseVideoSearchResults(
                    requestJson(
                        "https://api.bilibili.com/x/web-interface/search/all/v2?$aggregateParameters"
                    )
                )
            }
        } else null
        aggregateFallbackAttempt?.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }

        val failures = listOfNotNull(
            identifierAggregateAttempt?.exceptionOrNull(),
            wbiAttempt.exceptionOrNull(),
            legacyAttempt.exceptionOrNull(),
            aggregateFallbackAttempt?.exceptionOrNull()
        )
        if (failures.isNotEmpty()) {
            throw IOException(
                "B站搜索接口暂不可用：" + (failures.last().message ?: "请求被限制，请稍后重试"),
                failures.last()
            )
        }
        throw IOException("没有找到相关视频，请更换关键词后重试")
    }

    private fun parseVideoSearchResults(root: JSONObject): List<BiliSearchVideo> {
        val data = checkedData(root)
        val groups = data.optJSONArray("result") ?: return emptyList()
        val directVideos = JSONArray()
        for (index in 0 until groups.length()) {
            val group = groups.optJSONObject(index) ?: continue
            if (group.optString("result_type") == "video") {
                val nested = group.optJSONArray("data") ?: continue
                for (nestedIndex in 0 until nested.length()) {
                    nested.optJSONObject(nestedIndex)?.let(directVideos::put)
                }
            } else if (
                group.optString("type") == "video" ||
                group.has("bvid") ||
                group.has("aid") && group.has("pic")
            ) {
                directVideos.put(group)
            }
        }
        return parseVideoItems(directVideos)
    }

    private fun parseVideoItems(items: JSONArray): List<BiliSearchVideo> {
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val bvid = item.optString("bvid").trim()
            val aid = item.optLong("aid", item.optLong("id"))
            if (bvid.isBlank() && aid <= 0L) return@mapNotNull null
            val rawCover = item.optString("pic").takeIf { it.isNotBlank() }
            val cover = when {
                rawCover == null -> null
                rawCover.startsWith("//") -> "https:$rawCover"
                rawCover.startsWith("http://", true) || rawCover.startsWith("https://", true) -> rawCover
                else -> null
            }
            val owner = item.optJSONObject("owner")
            val rawOwnerFace = owner?.optString("face")?.takeIf { it.isNotBlank() }
                ?: item.optString("face").takeIf { it.isNotBlank() }
                ?: item.optString("upic").takeIf { it.isNotBlank() }
            val ownerFace = when {
                rawOwnerFace.isNullOrBlank() -> null
                rawOwnerFace.startsWith("//") -> "https:$rawOwnerFace"
                rawOwnerFace.startsWith("http://", true) ->
                    "https://" + rawOwnerFace.substringAfter("://")
                rawOwnerFace.startsWith("https://", true) -> rawOwnerFace
                else -> null
            }
            val stat = item.optJSONObject("stat")
            val tagText = item.optString("tag")
            BiliSearchVideo(
                bvid = bvid.ifBlank { "av$aid" },
                aid = aid,
                title = cleanSearchText(item.optString("title")).ifBlank { "B站视频" },
                author = cleanSearchText(
                    item.optString("author").ifBlank { owner?.optString("name").orEmpty() }
                ).ifBlank { "未知 UP 主" },
                coverUrl = cover,
                duration = item.optString("duration"),
                viewCount = searchCount(item.opt("play") ?: stat?.opt("view")),
                danmakuCount = searchCount(item.opt("video_review") ?: stat?.opt("danmaku")),
                likeCount = searchCount(item.opt("like") ?: stat?.opt("like")),
                favoriteCount = searchCount(item.opt("favorites") ?: stat?.opt("favorite")),
                commentCount = searchCount(item.opt("review") ?: stat?.opt("reply")),
                publishTime = item.optLong("pubdate"),
                description = cleanSearchText(
                    item.optString("description").ifBlank { item.optString("desc") }
                ),
                tags = tagText.split(",").map { cleanSearchText(it) }.filter { it.isNotBlank() }.take(8),
                authorMid = owner?.optLong("mid")?.takeIf { it > 0L }
                    ?: item.optLong("mid").takeIf { it > 0L } ?: 0L,
                authorAvatarUrl = ownerFace
            )
        }.distinctBy { it.bvid }.take(50)
    }

    private fun cleanSearchText(value: String): String {
        return android.text.Html.fromHtml(value, android.text.Html.FROM_HTML_MODE_LEGACY)
            .toString()
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /** `content.emote` 形如 `{"[doge]": {"text": "[doge]", "url": "https://..."}}`。 */
    private fun parseCommentEmotes(content: JSONObject?): Map<String, String> {
        val emoteObject = content?.optJSONObject("emote") ?: return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (key in emoteObject.keys()) {
            val item = emoteObject.optJSONObject(key) ?: continue
            val url = secureBiliImageUrl(item.optString("url")) ?: continue
            result[key] = url
            val text = item.optString("text")
            if (text.isNotBlank() && text != key) result[text] = url
        }
        return result
    }

    private fun searchCount(value: Any?): Long {
        if (value is Number) return value.toLong().coerceAtLeast(0L)
        val raw = value?.toString()?.replace(",", "")?.trim().orEmpty()
        if (raw.isBlank()) return 0L
        val multiplier = when {
            raw.endsWith("亿") -> 100_000_000.0
            raw.endsWith("万") -> 10_000.0
            else -> 1.0
        }
        val number = raw.removeSuffix("亿").removeSuffix("万").toDoubleOrNull() ?: return 0L
        return (number * multiplier).toLong().coerceAtLeast(0L)
    }

    fun loadCoverImage(url: String?): Bitmap? = downloadCover(url)

    fun inspect(rawInput: String): BiliVideo {
        val normalized = BiliLinkParser.normalize(rawInput)
            ?: throw IOException("不是有效的 B站链接或 BV / av / ep / ss 编号")
        val resolved = resolveRedirect(normalized)
        val uri = Uri.parse(resolved)
        val path = uri.path.orEmpty()

        val episodeId = Regex("""(?:^|/)(ep\d+)(?:/|$)""", RegexOption.IGNORE_CASE)
            .find(path)?.groupValues?.get(1)
        val seasonId = Regex("""(?:^|/)(ss\d+)(?:/|$)""", RegexOption.IGNORE_CASE)
            .find(path)?.groupValues?.get(1)

        val result = if (episodeId != null || seasonId != null) {
            inspectBangumi(episodeId, seasonId)
        } else {
            inspectVideo(uri)
        }
        return result.copy(cover = downloadCover(result.coverUrl))
    }

    private fun inspectVideo(uri: Uri): BiliVideo {
        val path = uri.path.orEmpty()
        val bvid = Regex("""BV[0-9A-Za-z]{10}""", RegexOption.IGNORE_CASE)
            .find(path)?.value
        val avidText = Regex("""av(\d+)""", RegexOption.IGNORE_CASE).find(path)?.groupValues?.get(1)
            ?: uri.getQueryParameter("aid")
        if (bvid == null && avidText == null) {
            throw IOException("短链接没有跳转到可识别的视频地址")
        }

        val query = if (bvid != null) {
            "bvid=" + encode(bvid)
        } else {
            "aid=" + encode(avidText!!)
        }
        val root = requestJson("https://api.bilibili.com/x/web-interface/view?" + query)
        val data = checkedData(root)
        val aid = data.optLong("aid", avidText?.toLongOrNull() ?: 0L)
        val actualBvid = data.optString("bvid").takeIf { it.isNotBlank() } ?: bvid
        val pages = data.optJSONArray("pages") ?: JSONArray()
        val requestedPage = (uri.getQueryParameter("p")?.toIntOrNull() ?: 1).coerceAtLeast(1)
        val pageIndex = (requestedPage - 1).coerceAtMost((pages.length() - 1).coerceAtLeast(0))
        val availablePages = (0 until pages.length()).mapNotNull { index ->
            val item = pages.optJSONObject(index) ?: return@mapNotNull null
            val pageCid = item.optLong("cid")
            if (pageCid <= 0L) return@mapNotNull null
            BiliPage(
                pageNumber = item.optInt("page", index + 1),
                cid = pageCid,
                part = item.optString("part").ifBlank { "P" + (index + 1) },
                durationSeconds = item.optInt("duration")
            )
        }
        val page = pages.optJSONObject(pageIndex)
        val cid = page?.optLong("cid") ?: data.optLong("cid")
        if (cid <= 0L) throw IOException("无法获取视频 CID")

        val baseTitle = data.optString("title").ifBlank { "B站视频" }
        val part = page?.optString("part").orEmpty()
        val title = if (pages.length() > 1 && part.isNotBlank()) baseTitle + " - " + part else baseTitle
        val owner = data.optJSONObject("owner")?.optString("name").orEmpty().ifBlank { "未知 UP 主" }
        val duration = page?.optInt("duration") ?: data.optInt("duration")
        val coverUrl = data.optString("pic").takeIf { it.startsWith("http") }
        val stat = data.optJSONObject("stat")
        val play = getPlayInfo(actualBvid, aid, cid, null)
        val qualities = parseQualities(
            play,
            hasSessionCookie = hasActivePlaybackSession(play)
        )
        val reqUser = data.optJSONObject("req_user")
        val relationState = if (!cookieProvider().isNullOrBlank()) {
            runCatching { getVideoRelationState(aid) }.getOrNull()
        } else null
        return BiliVideo(
            actualBvid, aid, cid, pageIndex + 1, title, owner, duration,
            coverUrl, null, qualities, availablePages,
            description = data.optString("desc"),
            viewCount = stat?.optLong("view") ?: 0L,
            danmakuCount = stat?.optLong("danmaku") ?: 0L,
            likeCount = stat?.optLong("like") ?: 0L,
            coinCount = stat?.optLong("coin") ?: 0L,
            favoriteCount = stat?.optLong("favorite") ?: 0L,
            shareCount = stat?.optLong("share") ?: 0L,
            commentCount = stat?.optLong("reply") ?: 0L,
            publishTime = data.optLong("pubdate"),
            categoryName = data.optString("tname"),
            categoryId = data.optInt("tid"),
            copyright = data.optInt("copyright"),
            ownerMid = data.optJSONObject("owner")?.optLong("mid") ?: 0L,
            userLiked = relationState?.liked ?: (reqUser?.optInt("like") == 1),
            userCoin = relationState?.coinCount ?: (reqUser?.optInt("coin") ?: 0),
            userFavorited = relationState?.favorited ?: (reqUser?.optInt("favorite") == 1),
            ownerAvatarUrl = data.optJSONObject("owner")?.optString("face")
                ?.takeIf { it.startsWith("http") },
            tags = getVideoTags(aid, actualBvid)
        )
    }

    private fun inspectBangumi(episodeId: String?, seasonId: String?): BiliVideo {
        val key = if (episodeId != null) "ep_id=" + episodeId.removePrefix("ep")
            else "season_id=" + seasonId!!.removePrefix("ss")
        val root = requestJson("https://api.bilibili.com/pgc/view/web/season?" + key)
        val result = checkedData(root, "result")
        val episodes = result.optJSONArray("episodes") ?: JSONArray()
        val selected = if (episodeId != null) {
            (0 until episodes.length()).mapNotNull { episodes.optJSONObject(it) }
                .firstOrNull { it.optLong("id") == episodeId.removePrefix("ep").toLongOrNull() }
        } else {
            episodes.optJSONObject(0)
        } ?: throw IOException("没有找到这个番剧剧集")
        val bvid = selected.optString("bvid").takeIf { it.isNotBlank() }
        val aid = selected.optLong("aid")
        val cid = selected.optLong("cid")
        if (cid <= 0L) throw IOException("番剧接口没有返回 CID")
        val seasonTitle = result.optString("title").ifBlank { "B站番剧" }
        val episodeTitle = selected.optString("long_title").ifBlank { selected.optString("title") }
        val title = (seasonTitle + " - " + episodeTitle).trimEnd(' ', '-')
        val coverUrl = selected.optString("cover")
            .takeIf { it.startsWith("http") }
            ?: result.optString("cover").takeIf { it.startsWith("http") }
        val play = getPlayInfo(bvid, aid, cid, null)
        return BiliVideo(
            bvid, aid, cid, 1, title,
            result.optJSONObject("up_info")?.optString("uname") ?: "番剧",
            selected.optInt("duration"), coverUrl, null,
            parseQualities(
                play,
                hasSessionCookie = hasActivePlaybackSession(play)
            )
        )
    }

    /**
     * Load the exact stream representations exposed for this video and quality.
     * DASH video and audio are presented separately so the user can choose both,
     * as in BVD, instead of the downloader silently picking one rendition.
     */
    fun getDownloadStreamOptions(
        video: BiliVideo,
        requestedQuality: Int
    ): BiliDownloadStreamOptions {
        val playInfo = getPlayInfo(video.bvid, video.aid, video.cid, requestedQuality)
        val data = checkedData(playInfo)
        val dash = data.optJSONObject("dash")
        if (dash == null) {
            val direct = data.optJSONArray("durl")
            val hasDirectUrl = direct?.let { urls ->
                (0 until urls.length()).any { index ->
                    urls.optJSONObject(index)?.optString("url")?.isNotBlank() == true
                }
            } == true
            val sourceFormat = data.optString("format").ifBlank {
                if (hasDirectUrl) "mp4" else ""
            }
            return BiliDownloadStreamOptions(
                videoChoices = emptyList(),
                audioChoices = emptyList(),
                direct = hasDirectUrl,
                directFormat = sourceFormat,
                directMimeType = data.optString("mime_type").ifBlank {
                    BiliDownloadOutputFormatPolicy.resolve(
                        sourceFormat,
                        "",
                        isDash = false
                    )?.let {
                        BiliDownloadOutputFormatPolicy.mimeTypeForExtension(it.defaultExtension, "")
                    }.orEmpty()
                }
            )
        }
        val videos = dash.optJSONArray("video") ?: JSONArray()
        val audios = dash.optJSONArray("audio") ?: JSONArray()
        val hasSessionCookie = hasActivePlaybackSession(playInfo)
        val maxQualityId = BiliAvailableQualityPolicy.maxQualityId(hasSessionCookie)
        val videoChoices = (0 until videos.length()).mapNotNull { index ->
            val item = videos.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optInt("id")
            if (id <= 0 || (maxQualityId != null && id > maxQualityId) ||
                streamUrls(item).isEmpty()
            ) return@mapNotNull null
            BiliStreamChoice(
                id = id,
                codecs = item.optString("codecs"),
                bandwidth = item.optLong("bandwidth"),
                width = item.optInt("width"),
                codecId = item.optLong("codecid"),
                height = item.optInt("height"),
                frameRate = item.optString("frameRate")
            )
        }.distinctBy { Triple(it.id, it.codecs, it.bandwidth) }
            .sortedWith(compareByDescending<BiliStreamChoice> { it.id }.thenByDescending { it.bandwidth })
        val audioChoices = (0 until audios.length()).mapNotNull { index ->
            val item = audios.optJSONObject(index) ?: return@mapNotNull null
            val codecs = item.optString("codecs")
            if (!codecs.contains("mp4a", ignoreCase = true) || streamUrls(item).isEmpty()) {
                return@mapNotNull null
            }
            BiliStreamChoice(
                id = item.optInt("id"),
                codecs = codecs,
                bandwidth = item.optLong("bandwidth"),
                codecId = item.optLong("codecid")
            )
        }.distinctBy { Triple(it.id, it.codecs, it.bandwidth) }
            .sortedByDescending { it.bandwidth }
        val sourceVideoMime = videos.optJSONObject(0)?.optString("mimeType").orEmpty()
        return BiliDownloadStreamOptions(
            videoChoices,
            audioChoices,
            direct = false,
            directFormat = "dash",
            directMimeType = sourceVideoMime.ifBlank { "video/mp4" }
        )
    }

    fun searchBilibili(
        keyword: String,
        page: Int = 1,
        category: BiliSearchCategory = BiliSearchCategory.VIDEO,
        order: String = "totalrank",
        duration: Int = 0
    ): List<BiliSearchResult> {
        val cleanKeyword = keyword.trim()
        require(cleanKeyword.isNotEmpty()) { "请输入搜索关键词" }
        require(page >= 1) { "搜索页码无效" }

        if (category == BiliSearchCategory.ALL) {
            val aggregateQuery = "keyword=" + encode(cleanKeyword) +
                "&page=" + page + "&pagesize=20"
            return parseBiliAggregateSearchResults(
                requestJson(
                    "https://api.bilibili.com/x/web-interface/search/all/v2?$aggregateQuery"
                )
            )
        }

        if (category == BiliSearchCategory.VIDEO) {
            return searchVideos(cleanKeyword, page, order, duration).map { video ->
                BiliSearchResult(
                    url = if (video.bvid.isNotBlank()) {
                        "https://www.bilibili.com/video/${video.bvid}"
                    } else {
                        "https://www.bilibili.com/video/av${video.aid}"
                    },
                    title = video.title,
                    author = video.author,
                    coverUrl = video.coverUrl,
                    detail = buildList {
                        video.duration.takeIf { it.isNotBlank() }?.let(::add)
                        if (video.viewCount > 0L) add("播放 ${video.viewCount}")
                        if (video.danmakuCount > 0L) add("弹幕 ${video.danmakuCount}")
                    }.joinToString(" · "),
                    kindLabel = "视频",
                    authorMid = video.authorMid
                )
            }
        }

        val isMediaCategory = category == BiliSearchCategory.ANIME ||
            category == BiliSearchCategory.FILM_TV
        val parameters = linkedMapOf(
            "search_type" to category.apiType,
            "keyword" to cleanKeyword,
            "page" to page.toString()
        )
        // 番剧/影视没有 totalrank 这类视频排序，带上去会被 B站判成非法参数。
        if (!isMediaCategory) {
            parameters["order"] = BiliSearchOrderPolicy.normalize(order)
        }
        val parseItems: (JSONArray) -> List<BiliSearchResult> = if (
            category == BiliSearchCategory.USER
        ) {
            ::parseBiliUserItems
        } else {
            { items -> parseBiliSearchItems(items, category) }
        }
        // 搜索接口没有 buvid3 cookie 时很容易 412，匿名状态下也补一个。
        val searchCookie = listOfNotNull(
            cookieHeader(cookieProvider()),
            "buvid3=" + visitorIdProvider()
        ).joinToString("; ")
        // 不带 w_rid 的公开接口先试一次：只要带上 buvid 头通常就能过风控，
        // 而且返回的条数比「综合搜索」里的分类块多得多。
        val plainAttempt = runCatching {
            val root = requestJson(
                "https://api.bilibili.com/x/web-interface/search/type?" +
                    parameters.entries.joinToString("&") { encode(it.key) + "=" + encode(it.value) },
                cookieOverride = searchCookie,
                requestBuvidHeader = visitorIdProvider()
            )
            parseItems(checkedData(root).optJSONArray("result") ?: JSONArray())
        }
        val wbiAttempt = runCatching {
            val root = requestJson(
                "https://api.bilibili.com/x/web-interface/wbi/search/type?" + signWbi(parameters),
                cookieOverride = searchCookie,
                requestBuvidHeader = visitorIdProvider()
            )
            val items = checkedData(root).optJSONArray("result") ?: JSONArray()
            parseItems(items)
        }

        // If a WBI category search is gated or returns no items, read only the
        // matching category from the public aggregate endpoint.
        val aggregateAttempt = runCatching {
            val aggregateQuery = "keyword=" + encode(cleanKeyword) +
                "&page=" + page + "&pagesize=20"
            parseBiliAggregateCategoryResults(
                requestJson(
                    "https://api.bilibili.com/x/web-interface/search/all/v2?$aggregateQuery",
                    cookieOverride = searchCookie,
                    requestBuvidHeader = visitorIdProvider()
                ),
                category
            )
        }

        // 三个来源合并去重：分类搜索经常只返回一两条，综合搜索里的分类块
        // 也只给少量结果，合起来才够一屏。
        val merged = buildList {
            addAll(plainAttempt.getOrDefault(emptyList()))
            addAll(wbiAttempt.getOrDefault(emptyList()))
            addAll(aggregateAttempt.getOrDefault(emptyList()))
        }.distinctBy { it.url }
        // 只要有一个来源正常返回，就以它为准；空结果代表「真的没有」，
        // 不能因为另一个来源被风控就报错。
        val attempts = listOf(plainAttempt, wbiAttempt, aggregateAttempt)
        if (merged.isNotEmpty() || attempts.any { it.isSuccess }) return merged

        val failure = attempts.firstNotNullOfOrNull { it.exceptionOrNull() }
        throw IOException(
            "B站${category.displayName}搜索暂不可用：" +
                (failure?.message ?: "请求被限制，请稍后重试"),
            failure
        )
    }

    private fun parseBiliAggregateSearchResults(root: JSONObject): List<BiliSearchResult> {
        val groups = checkedData(root).optJSONArray("result") ?: return emptyList()
        val results = mutableListOf<BiliSearchResult>()
        for (index in 0 until groups.length()) {
            val group = groups.optJSONObject(index) ?: continue
            val items = group.optJSONArray("data") ?: continue
            val parsed = when (group.optString("result_type")) {
                "video" -> parseBiliSearchItems(items, BiliSearchCategory.VIDEO)
                "media_bangumi" -> parseBiliSearchItems(items, BiliSearchCategory.ANIME)
                "media_ft" -> parseBiliSearchItems(items, BiliSearchCategory.FILM_TV)
                "bili_user" -> parseBiliUserItems(items)
                else -> emptyList()
            }
            results += parsed
        }
        return results.distinctBy { it.url }.take(50)
    }

    private fun parseBiliAggregateCategoryResults(
        root: JSONObject,
        category: BiliSearchCategory
    ): List<BiliSearchResult> {
        val groups = checkedData(root).optJSONArray("result") ?: return emptyList()
        val group = (0 until groups.length())
            .asSequence()
            .mapNotNull { groups.optJSONObject(it) }
            .firstOrNull { it.optString("result_type") == category.apiType }
            ?: return emptyList()
        val items = group.optJSONArray("data") ?: JSONArray()
        return if (category == BiliSearchCategory.USER) {
            parseBiliUserItems(items)
        } else {
            parseBiliSearchItems(items, category)
        }
    }

    private fun parseBiliSearchItems(
        items: JSONArray,
        category: BiliSearchCategory
    ): List<BiliSearchResult> {
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val bvid = item.optString("bvid").takeIf { it.isNotBlank() }
            val aid = item.optLong("aid")
            val seasonId = item.optLong("season_id")
            val episodeId = item.optLong("ep_id")
            val mediaId = item.optLong("media_id")
            val suppliedUrl = item.optString("url").trim()
            val resultUrl = when {
                suppliedUrl.startsWith("https://", true) -> suppliedUrl
                suppliedUrl.startsWith("http://", true) -> "https://" + suppliedUrl.substringAfter("://")
                suppliedUrl.startsWith("//") -> "https:$suppliedUrl"
                !bvid.isNullOrBlank() -> "https://www.bilibili.com/video/$bvid"
                seasonId > 0L -> "https://www.bilibili.com/bangumi/play/ss$seasonId"
                episodeId > 0L -> "https://www.bilibili.com/bangumi/play/ep$episodeId"
                mediaId > 0L -> "https://www.bilibili.com/bangumi/media/md$mediaId"
                aid > 0L -> "https://www.bilibili.com/video/av$aid"
                else -> null
            } ?: return@mapNotNull null

            val title = android.text.Html.fromHtml(
                item.optString("title").ifBlank { "B站内容" },
                android.text.Html.FROM_HTML_MODE_LEGACY
            ).toString().replace(Regex("\\s+"), " ").trim()
            val author = item.optString("author")
                .ifBlank { item.optString("uname") }
                .ifBlank { item.optString("up_name") }
                .ifBlank { item.optString("styles") }
                .ifBlank { "B站创作者" }
            val owner = item.optJSONObject("owner")
            val authorMid = owner?.optLong("mid")?.takeIf { it > 0L }
                ?: item.optLong("mid").takeIf { it > 0L } ?: 0L
            val coverUrl = BiliCoverUrlPolicy.normalize(
                item.optString("pic").ifBlank { item.optString("cover") }
            )
            val detail = when (category) {
                BiliSearchCategory.VIDEO -> buildList {
                    item.optString("duration").takeIf { it.isNotBlank() }?.let(::add)
                    item.opt("play")?.toString()?.takeIf {
                        it.isNotBlank() && it != "0" && it != "null"
                    }?.let { add("播放 $it") }
                    item.opt("video_review")?.toString()?.takeIf {
                        it.isNotBlank() && it != "0" && it != "null"
                    }?.let { add("弹幕 $it") }
                }.joinToString(" · ")
                else -> listOf(
                    item.optString("index_show"),
                    item.optString("styles"),
                    item.optString("areas")
                ).filter { it.isNotBlank() }.distinct().joinToString(" · ")
            }
            BiliSearchResult(
                url = resultUrl,
                title = title,
                author = author,
                coverUrl = coverUrl,
                detail = detail,
                kindLabel = category.displayName,
                authorMid = authorMid
            )
        }.distinctBy { it.url }
    }

    private fun parseBiliUserItems(items: JSONArray): List<BiliSearchResult> {
        return (0 until items.length()).mapNotNull { index ->
            val item = items.optJSONObject(index) ?: return@mapNotNull null
            val mid = item.optLong("mid", item.optLong("uid"))
            if (mid <= 0L) return@mapNotNull null
            val name = cleanSearchText(
                item.optString("uname")
                    .ifBlank { item.optString("name") }
                    .ifBlank { item.optString("title") }
            ).ifBlank { "B站用户" }
            val cover = BiliCoverUrlPolicy.normalize(
                item.optString("upic")
                    .ifBlank { item.optString("face") }
                    .ifBlank { item.optString("cover") }
            )
            val detail = buildList {
                item.opt("fans")?.toString()?.takeIf { it.isNotBlank() && it != "0" && it != "null" }
                    ?.let { add("粉丝 $it") }
                item.opt("videos")?.toString()?.takeIf { it.isNotBlank() && it != "0" && it != "null" }
                    ?.let { add("投稿 $it") }
            }.joinToString(" · ")
            BiliSearchResult(
                url = "https://space.bilibili.com/$mid",
                title = name,
                author = name,
                coverUrl = cover,
                detail = detail,
                kindLabel = "UP主",
                authorMid = mid
            )
        }.distinctBy { it.authorMid }
    }


    /** Read the signed-in Bilibili profile used by the BVD personal center. */

    fun getMyAccountProfile(): BiliAccountProfile {
        val data = checkedData(requestJson("https://api.bilibili.com/x/web-interface/nav"))
        if (!data.optBoolean("isLogin", false)) {
            throw IOException("请先登录 B站账号后查看个人内容")
        }
        val mid = data.optLong("mid")
        if (mid <= 0L) throw IOException("B站没有返回有效账号信息")
        val username = data.optString("uname").ifBlank { "B站用户" }
        val faceUrl = BiliCoverUrlPolicy.normalize(data.optString("face"))
        val sign = data.optString("sign")
        return BiliAccountProfile(
            mid = mid,
            name = username,
            vip = data.optInt("vipStatus", 0) == 1,
            avatarUrl = faceUrl,
            signature = sign,
            username = username,
            faceUrl = faceUrl,
            sign = sign
        )
    }

    /**
     * Fetch Bilibili's homepage recommendation or global popular feed.
     * Recommendation uses the current WBI feed endpoint; hot videos are public.
     * Non-video cards (live rooms, ads, OGV) are filtered out before returning.
     */

    fun fetchHomeFeed(
        type: BiliHomeFeedType,
        page: Int = 1
    ): BiliHomeFeedPage {
        require(page >= 1) { "页码无效" }
        val rows: JSONArray
        val hasMore: Boolean
        when (type) {
            BiliHomeFeedType.RECOMMEND -> {
                // 推荐流需要 WBI 签名；未登录或风控时签名/请求都可能失败，
                // 这时直接退回公开热门流，首页不能一打开就空着。
                // 未登录时推荐流必定 -101，别浪费一次签名+请求，
                // 直接走公开热门流，首页秒开。
                val loggedIn = cookieValue(cookieProvider(), "SESSDATA")?.isNotBlank() == true
                val recommended = if (!loggedIn) null else runCatching {
                    val pageIndex = page.coerceAtMost(200)
                    val query = signWbi(
                        mapOf(
                            "fresh_type" to "4",
                            "ps" to "20",
                            "fresh_idx" to pageIndex.toString(),
                            "fresh_idx_1h" to pageIndex.toString(),
                            "brush" to pageIndex.toString(),
                            "fetch_row" to (1 + (pageIndex - 1) * 20).toString(),
                            "web_location" to "1430650",
                            "feed_version" to "V8",
                            "homepage_ver" to "1"
                        )
                    )
                    checkedData(
                        requestJson(
                            "https://api.bilibili.com/x/web-interface/wbi/index/top/feed/rcmd?$query"
                        )
                    ).optJSONArray("item") ?: JSONArray()
                }.getOrNull()
                if (recommended != null && recommended.length() > 0) {
                    rows = recommended
                    hasMore = recommended.length() >= 10
                } else {
                    val data = checkedData(
                        requestJson("https://api.bilibili.com/x/web-interface/popular?pn=$page&ps=20")
                    )
                    rows = data.optJSONArray("list") ?: JSONArray()
                    hasMore = !data.optBoolean("no_more", rows.length() < 20) && rows.length() > 0
                }
            }
            BiliHomeFeedType.POPULAR -> {
                val data = checkedData(
                    requestJson("https://api.bilibili.com/x/web-interface/popular?pn=$page&ps=20")
                )
                rows = data.optJSONArray("list") ?: JSONArray()
                hasMore = !data.optBoolean("no_more", rows.length() < 20) && rows.length() > 0
            }
        }

        val items = (0 until rows.length()).mapNotNull { index ->
            val item = rows.optJSONObject(index) ?: return@mapNotNull null
            if (type == BiliHomeFeedType.RECOMMEND) {
                val goto = item.optString("goto")
                if (goto.isNotBlank() && goto != "av") return@mapNotNull null
                if (item.optJSONObject("business_info") != null) return@mapNotNull null
            }
            val bvid = item.optString("bvid").takeIf {
                it.matches(Regex("""BV[0-9A-Za-z]{10}"""))
            }
            val aid = item.optLong("aid").takeIf { it > 0L }
                ?: item.optLong("id").takeIf { it > 0L }
                ?: 0L
            if (bvid == null && aid <= 0L) return@mapNotNull null
            val url = if (bvid != null) {
                "https://www.bilibili.com/video/$bvid"
            } else {
                "https://www.bilibili.com/video/av$aid"
            }
            val owner = item.optJSONObject("owner") ?: JSONObject()
            val stat = item.optJSONObject("stat") ?: JSONObject()
            val title = android.text.Html.fromHtml(
                item.optString("title").ifBlank { "B站视频" },
                android.text.Html.FROM_HTML_MODE_LEGACY
            ).toString().replace(Regex("\\s+"), " ").trim()
            val durationValue = item.opt("duration")
            val duration = when (durationValue) {
                is Number -> formatSearchDuration(durationValue.toInt())
                else -> durationValue?.toString()?.takeIf { it.isNotBlank() && it != "null" }.orEmpty()
            }
            val reason = item.optJSONObject("rcmd_reason")?.optString("content").orEmpty()
            BiliHomeFeedItem(
                url = url,
                bvid = bvid,
                aid = aid,
                title = title.ifBlank { "B站视频" },
                uploader = owner.optString("name").ifBlank { "B站创作者" },
                coverUrl = BiliCoverUrlPolicy.normalize(item.optString("pic")),
                duration = duration,
                viewCount = stat.optLong("view"),
                danmakuCount = stat.optLong("danmaku"),
                likeCount = stat.optLong("like"),
                reason = reason
            )
        }.distinctBy { it.bvid ?: it.aid.toString() }

        return BiliHomeFeedPage(
            items = items,
            hasMore = hasMore && items.isNotEmpty()
        )
    }

    /**
     * Load the account pages exposed by BVD: submissions, viewing history,
     * watch-later, recent likes and favorite folders / folder contents.
     */

    fun fetchAccountPage(
        section: BiliAccountSection,
        mid: Long,
        page: Int = 1,
        historyCursor: BiliHistoryCursorState? = null,
        favoriteFolderId: Long = 0L,
        submissionOrder: BiliSubmissionOrder = BiliSubmissionOrder.LATEST,
        submissionTid: Long = 0L,
        submissionKeyword: String = "",
        collectionId: Long = 0L,
        collectionIsSeries: Boolean = false
    ): BiliAccountLibraryPage {
        require(mid > 0L) { "账号 ID 无效" }
        require(page >= 1) { "页码无效" }

        return when (section) {
            BiliAccountSection.SUBMISSIONS -> {
                // Match BVD's space search: sort, partition, keyword and page are WBI-signed.
                val parameters = BiliSubmissionQueryPolicy.buildParameters(
                    mid = mid,
                    page = page,
                    order = submissionOrder,
                    tid = submissionTid,
                    keyword = submissionKeyword
                )
                val query = signWbi(parameters)
                val url = "https://api.bilibili.com/x/space/wbi/arc/search?$query"
                val request: () -> JSONObject = {
                    checkedData(
                        requestJson(
                            url,
                            referer = "https://space.bilibili.com/$mid/video",
                            requestBuvidHeader = visitorIdProvider()
                        )
                    )
                }
                val data = runCatching(request).getOrElse { error ->
                    // 412 多数是短时间请求过多，歇一下重试一次。
                    if (BiliDownloadRetryPolicy.httpStatus(error) == 412) {
                        Thread.sleep(1200)
                        request()
                    } else {
                        throw error
                    }
                }
                val list = data.optJSONObject("list") ?: JSONObject()
                val rows = list.optJSONArray("vlist") ?: JSONArray()
                val count = data.optJSONObject("page")?.optLong("count") ?: rows.length().toLong()
                val partitionJson = list.optJSONObject("tlist") ?: JSONObject()
                val partitions = buildList {
                    val keys = partitionJson.keys()
                    while (keys.hasNext()) {
                        val item = partitionJson.optJSONObject(keys.next()) ?: continue
                        val tid = item.optLong("tid")
                        val name = item.optString("name")
                        if (tid > 0L && name.isNotBlank()) {
                            add(BiliSubmissionPartition(tid, name, item.optInt("count")))
                        }
                    }
                }.sortedBy { it.name }
                BiliAccountLibraryPage(
                    items = parseAccountItems(rows, "投稿"),
                    partitions = partitions,
                    hasMore = (page * 20L) < count && rows.length() > 0
                )
            }

            BiliAccountSection.HISTORY -> {
                // BVD preserves all three cursor fields; max alone can repeat or skip history rows.
                val query = BiliHistoryCursorPolicy.buildQuery(historyCursor)
                val data = checkedData(
                    requestJson("https://api.bilibili.com/x/web-interface/history/cursor?$query")
                )
                val rows = data.optJSONArray("list") ?: JSONArray()
                val responseCursor = data.optJSONObject("cursor")
                val nextCursor = responseCursor?.let {
                    BiliHistoryCursorState(
                        max = it.optLong("max"),
                        viewAt = it.optLong("view_at"),
                        business = it.optString("business")
                    )
                }
                BiliAccountLibraryPage(
                    items = parseAccountItems(rows, "观看历史"),
                    nextHistoryCursor = nextCursor,
                    hasMore = rows.length() > 0 && nextCursor != null && nextCursor != historyCursor
                )
            }

            BiliAccountSection.WATCH_LATER -> {
                val data = checkedData(requestJson("https://api.bilibili.com/x/v2/history/toview"))
                val rows = data.optJSONArray("list") ?: JSONArray()
                BiliAccountLibraryPage(items = parseAccountItems(rows, "稍后再看"))
            }

            BiliAccountSection.RECENT_LIKES -> {
                val data = checkedData(
                    requestJson("https://api.bilibili.com/x/space/like/video?vmid=$mid")
                )
                val rows = data.optJSONArray("list") ?: JSONArray()
                BiliAccountLibraryPage(items = parseAccountItems(rows, "最近点赞"))
            }

            BiliAccountSection.COINED -> {
                val data = checkedData(
                    requestJson(
                        "https://api.bilibili.com/x/space/coin/video?vmid=$mid&pn=$page&ps=20"
                    )
                )
                val rows = data.optJSONArray("list") ?: JSONArray()
                val count = data.optLong("count", rows.length().toLong())
                BiliAccountLibraryPage(
                    items = parseAccountItems(rows, "已投币"),
                    hasMore = (page * 20L) < count && rows.length() > 0
                )
            }

            BiliAccountSection.COLLECTIONS -> {
                if (collectionId <= 0L) {
                    val collections = getUploaderCollections(mid, page, 20)
                    BiliAccountLibraryPage(
                        collections = collections,
                        hasMore = collections.size >= 20
                    )
                } else {
                    val archivePage = getCollectionVideos(mid, collectionId, collectionIsSeries, page, 30)
                    BiliAccountLibraryPage(
                        items = archivePage.videos.map { video ->
                            BiliAccountLibraryItem(
                                url = "https://www.bilibili.com/video/${video.bvid}",
                                title = video.title,
                                author = video.author,
                                coverUrl = video.coverUrl,
                                detail = video.duration
                            )
                        },
                        hasMore = archivePage.hasMore
                    )
                }
            }

            BiliAccountSection.BANGUMI -> {
                val bangumi = fetchSpaceBangumiSection(mid)
                BiliAccountLibraryPage(
                    items = bangumi.cards.map {
                        BiliAccountLibraryItem(
                            title = it.title,
                            author = "番剧",
                            detail = it.badge,
                            coverUrl = it.coverUrl,
                            url = it.url
                        )
                    },
                    hasMore = false
                )
            }

            BiliAccountSection.FAVORITES -> {
                if (favoriteFolderId <= 0L) {
                    val data = checkedData(
                        requestJson(
                            "https://api.bilibili.com/x/v3/fav/folder/created/list-all" +
                                "?up_mid=$mid&type=2"
                        )
                    )
                    val rows = data.optJSONArray("list") ?: JSONArray()
                    val folders = (0 until rows.length()).mapNotNull { index ->
                        val item = rows.optJSONObject(index) ?: return@mapNotNull null
                        val id = item.optLong("id")
                        if (id <= 0L) return@mapNotNull null
                        BiliFavoriteFolder(
                            id = id,
                            title = item.optString("title").ifBlank { "收藏夹" },
                            mediaCount = item.optInt("media_count").toLong(),
                            coverUrl = BiliCoverUrlPolicy.normalize(item.optString("cover"))
                        )
                    }
                    BiliAccountLibraryPage(folders = folders)
                } else {
                    val url = "https://api.bilibili.com/x/v3/fav/resource/list" +
                        "?media_id=$favoriteFolderId&pn=$page&ps=20"
                    val data = checkedData(requestJson(url))
                    val rows = data.optJSONArray("medias") ?: JSONArray()
                    val count = data.optJSONObject("info")?.optInt("media_count") ?: rows.length()
                    BiliAccountLibraryPage(
                        items = parseAccountItems(rows, "收藏"),
                        hasMore = (page * 20) < count && rows.length() > 0
                    )
                }
            }
        }
    }

    private fun parseAccountItems(rows: JSONArray, fallbackDetail: String): List<BiliAccountLibraryItem> =
        (0 until rows.length()).mapNotNull { index ->
            val item = rows.optJSONObject(index) ?: return@mapNotNull null
            val history = item.optJSONObject("history") ?: JSONObject()
            val bvid = item.optString("bvid").takeIf { it.isNotBlank() }
                ?: history.optString("bvid").takeIf { it.isNotBlank() }
            val aid = item.optLong("aid").takeIf { it > 0L }
                ?: item.optLong("id").takeIf { it > 0L }
                ?: history.optLong("oid").takeIf { it > 0L }
            val episodeId = history.optLong("epid").takeIf { it > 0L }
            val originalUri = item.optString("uri").takeIf {
                it.startsWith("https://", ignoreCase = true) &&
                    (it.contains("bilibili.com", ignoreCase = true) ||
                        it.contains("b23.tv", ignoreCase = true))
            }
            val url = when {
                !bvid.isNullOrBlank() -> "https://www.bilibili.com/video/$bvid"
                episodeId != null -> "https://www.bilibili.com/bangumi/play/ep$episodeId"
                originalUri != null -> originalUri
                aid != null -> "https://www.bilibili.com/video/av$aid"
                else -> null
            } ?: return@mapNotNull null

            val title = android.text.Html.fromHtml(
                item.optString("title").ifBlank { "B站视频" },
                android.text.Html.FROM_HTML_MODE_LEGACY
            ).toString().replace(Regex("\\s+"), " ").trim()
            val owner = item.optJSONObject("owner")
                ?: item.optJSONObject("upper")
                ?: JSONObject()
            val author = item.optString("author")
                .ifBlank { item.optString("author_name") }
                .ifBlank { owner.optString("name") }
                .ifBlank { fallbackDetail }
            val cover = item.optString("pic")
                .ifBlank { item.optString("cover") }
                .ifBlank { item.optString("cover_url") }
            val duration = item.optLong("duration")
            val durationText = item.optString("length").takeIf { it.isNotBlank() }
            val detail = when {
                item.optString("index_show").isNotBlank() -> item.optString("index_show")
                item.optString("show_title").isNotBlank() -> item.optString("show_title")
                durationText != null -> durationText
                duration > 0L -> formatSearchDuration(duration.toInt())
                else -> fallbackDetail
            }
            BiliAccountLibraryItem(
                url = url,
                title = title.ifBlank { "B站视频" },
                author = author,
                coverUrl = BiliCoverUrlPolicy.normalize(cover),
                detail = detail
            )
        }

    private fun formatSearchDuration(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        return "%02d:%02d:%02d".format(
            Locale.US,
            safe / 3600,
            safe % 3600 / 60,
            safe % 60
        )
    }

    /** Fetch a public cover image for search result cards. */

    fun fetchCover(url: String?): Bitmap? = downloadCover(url)

    fun getPlaySource(
        video: BiliVideo,
        requestedQuality: Int,
        videoChoice: BiliStreamChoice? = null,
        audioChoice: BiliStreamChoice? = null,
        includeAudio: Boolean = true,
        audioOnly: Boolean = false
    ): BiliPlaySource {
        val qualityToRequest = if (audioOnly) null else videoChoice?.id ?: requestedQuality
        val root = getPlayInfo(video.bvid, video.aid, video.cid, qualityToRequest)
        val data = checkedData(root)
        val dash = data.optJSONObject("dash")
        if (dash != null) {
            val videos = dash.optJSONArray("video") ?: JSONArray()
            val audios = dash.optJSONArray("audio") ?: JSONArray()
            val hasSessionCookie = hasActivePlaybackSession(root)
            val maxQualityId = BiliAvailableQualityPolicy.maxQualityId(hasSessionCookie)
            val videoCandidates = (0 until videos.length()).mapNotNull { index ->
                val item = videos.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optInt("id")
                if (id <= 0 || (maxQualityId != null && id > maxQualityId) ||
                    streamUrls(item).isEmpty()
                ) return@mapNotNull null
                item
            }
            val selectedIndex = if (audioOnly) {
                -1
            } else {
                BiliQualitySelector.chooseIndex(
                    videoCandidates.map { it.optInt("id") },
                    videoCandidates.map { it.optString("codecs") },
                    requestedQuality
                ) ?: throw IOException(
                    "B站没有返回所选画质或更低画质，已停止下载以避免超出你的画质选择"
                )
            }
            val videoItem = if (audioOnly) {
                null
            } else if (videoChoice == null) {
                videoCandidates[selectedIndex]
            } else {
                videoCandidates.firstOrNull {
                    it.optInt("id") == videoChoice.id &&
                        BiliStreamChoice(
                            id = it.optInt("id"),
                            codecs = it.optString("codecs"),
                            bandwidth = it.optLong("bandwidth"),
                            codecId = it.optLong("codecid")
                        ).sameCodecAs(videoChoice)
                } ?: if (root.optBoolean(guestPlaybackFallbackMarker)) {
                    videoCandidates.getOrNull(selectedIndex)
                } else {
                    throw IOException("所选视频流已变化，请重新打开下载选项并选择规格")
                }
            }
            val audioCandidates = (0 until audios.length()).mapNotNull { index ->
                val item = audios.optJSONObject(index) ?: return@mapNotNull null
                if (streamUrls(item).isEmpty()) return@mapNotNull null
                item
            }
            val compatibleAudio = audioCandidates.filter {
                it.optString("codecs").contains("mp4a", ignoreCase = true)
            }
            val audioItem = if (!includeAudio) {
                null
            } else if (audioChoice == null) {
                compatibleAudio.maxByOrNull { it.optLong("bandwidth") }
            } else {
                compatibleAudio.firstOrNull {
                    it.optInt("id") == audioChoice.id &&
                        BiliStreamChoice(
                            id = it.optInt("id"),
                            codecs = it.optString("codecs"),
                            bandwidth = it.optLong("bandwidth"),
                            codecId = it.optLong("codecid")
                        ).sameCodecAs(audioChoice)
                } ?: if (root.optBoolean(guestPlaybackFallbackMarker)) {
                    compatibleAudio.maxByOrNull { it.optLong("bandwidth") }
                } else {
                    throw IOException("所选音频流已变化，请重新打开下载选项并选择规格")
                }
            }
            if (includeAudio && audioCandidates.isNotEmpty() && compatibleAudio.isEmpty()) {
                val codecs = audioCandidates.map { it.optString("codecs").ifBlank { "未知编码" } }
                    .distinct()
                    .joinToString("、")
                throw IOException(
                    "B站当前只返回非 AAC 音频编码（$codecs）。当前 Android 无损封装器不能保证合并成功，已停止下载以避免生成无声或损坏文件"
                )
            }

            val videoUrls = videoItem?.let { streamUrls(it) }.orEmpty()
            val audioUrls = audioItem?.let { streamUrls(it) }.orEmpty()
            if (videoUrls.isNotEmpty() || audioUrls.isNotEmpty()) {
                val videoSegmentBase = videoItem?.optJSONObject("SegmentBase")
                    ?: videoItem?.optJSONObject("segment_base")
                val audioSegmentBase = audioItem?.optJSONObject("SegmentBase")
                    ?: audioItem?.optJSONObject("segment_base")
                return BiliPlaySource(
                    videoUrls = videoUrls,
                    audioUrls = audioUrls,
                    directUrls = emptyList(),
                    format = "dash",
                    videoMime = videoItem?.optString("mimeType").orEmpty(),
                    audioMime = audioItem?.optString("mimeType").orEmpty(),
                    videoInitializationRange = videoSegmentBase?.let { it.optString("Initialization").ifBlank { it.optString("initialization") } },
                    videoIndexRange = videoSegmentBase?.let { it.optString("indexRange").ifBlank { it.optString("index_range") } },
                    audioInitializationRange = audioSegmentBase?.let { it.optString("Initialization").ifBlank { it.optString("initialization") } },
                    audioIndexRange = audioSegmentBase?.let { it.optString("indexRange").ifBlank { it.optString("index_range") } },
                    videoBandwidth = videoItem?.optLong("bandwidth") ?: 0L,
                    audioBandwidth = audioItem?.optLong("bandwidth") ?: 0L,
                    videoCodecs = videoItem?.optString("codecs").orEmpty(),
                    audioCodecs = audioItem?.optString("codecs").orEmpty(),
                    width = videoItem?.optInt("width") ?: 0,
                    height = videoItem?.optInt("height") ?: 0,
                    frameRate = videoItem?.optString("frameRate").orEmpty(),
                    qualityId = videoItem?.optInt("id")?.takeIf { it > 0 }
                )
            }
        }

        val durl = data.optJSONArray("durl") ?: JSONArray()
        val directSegments = BiliDurlParser.parse(durl)
        if (directSegments.isNotEmpty()) {
            if (videoChoice != null || audioChoice != null) {
                throw IOException("该视频使用单流格式，无法应用 DASH 音视频规格选择；请重新选择自动规格")
            }
            val returnedQuality = data.optInt("quality", 0)
            if (!BiliDirectQualityPolicy.canUse(requestedQuality, returnedQuality)) {
                throw IOException("B站返回的直连画质高于你的选择，已停止下载以避免超出画质限制")
            }
            return BiliPlaySource(
                videoUrls = emptyList(),
                audioUrls = emptyList(),
                directUrls = directSegments.firstOrNull()?.urls.orEmpty(),
                format = data.optString("format").ifBlank { "mp4" },
                videoMime = BiliDownloadOutputFormatPolicy.resolve(
                    data.optString("format").ifBlank { "mp4" },
                    data.optString("mime_type"),
                    isDash = false
                )?.let {
                    BiliDownloadOutputFormatPolicy.mimeTypeForExtension(it.defaultExtension, "video/mp4")
                } ?: data.optString("mime_type").ifBlank { "video/mp4" },
                audioMime = "",
                qualityId = returnedQuality.takeIf { it > 0 },
                directSegments = directSegments
            )
        }
        throw IOException("B站没有返回可下载的音视频流；可能需要登录或该视频限制下载")
    }

    /**
     * 获取当前分P可用字幕。字幕列表由 B站 player/wbi/v2 返回。
     */
    fun getSubtitleTracks(video: BiliVideo): List<BiliSubtitleTrack> {
        val parameters = linkedMapOf<String, String>()
        if (!video.bvid.isNullOrBlank()) {
            parameters["bvid"] = video.bvid
        } else {
            parameters["aid"] = video.aid.toString()
        }
        parameters["cid"] = video.cid.toString()
        val root = requestJson(
            "https://api.bilibili.com/x/player/wbi/v2?" + signWbi(parameters)
        )
        val subtitleArray = checkedData(root)
            .optJSONObject("subtitle")
            ?.optJSONArray("subtitles")
            ?: return emptyList()

        return (0 until subtitleArray.length()).mapNotNull { index ->
            val item = subtitleArray.optJSONObject(index) ?: return@mapNotNull null
            val subtitleUrl = item.optString("subtitle_url").takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            BiliSubtitleTrack(
                id = item.optLong("id"),
                language = item.optString("lan").ifBlank { "und" },
                languageName = item.optString("lan_doc")
                    .ifBlank { item.optString("lan").ifBlank { "字幕" } },
                url = normalizeSubtitleUrl(subtitleUrl)
            )
        }.distinctBy { it.url }
    }

    /**
     * 下载并解析一条 BCC JSON 字幕轨道。
     */
    fun getSubtitleCues(track: BiliSubtitleTrack): List<BiliSubtitleCue> {
        val root = JSONObject(requestText(normalizeSubtitleUrl(track.url)))
        val body = root.optJSONArray("body") ?: return emptyList()
        return (0 until body.length()).mapNotNull { index ->
            val item = body.optJSONObject(index) ?: return@mapNotNull null
            val from = item.optDouble("from", Double.NaN)
            val to = item.optDouble("to", Double.NaN)
            val text = item.optString("content").trim()
            if (!from.isFinite() || !to.isFinite() || from < 0.0 || to <= from || text.isBlank()) {
                return@mapNotNull null
            }
            BiliSubtitleCue(from, to, text)
        }
    }

    /**
     * 获取一个 6 分钟分段的弹幕 protobuf。调用方按视频时长计算 segment_index。
     */
    fun getDanmakuSegment(cid: Long, segmentIndex: Int): ByteArray {
        require(cid > 0L) { "视频 CID 无效" }
        require(segmentIndex > 0) { "弹幕分段编号无效" }
        val url = "https://api.bilibili.com/x/v2/dm/web/seg.so" +
            "?type=1&oid=" + cid + "&segment_index=" + segmentIndex
        return requestBytes(url)
    }

    /**
     * B站 XML 弹幕源。时间戳按播放器进度同步渲染。
     */
    /**
     * Load six-minute protobuf danmaku segments using Bilibili's modern web player API.
     * A failed later segment does not discard valid segments that were already received.
     */
    fun getVideoDanmaku(video: BiliVideo): List<BiliDanmaku> {
        require(video.cid > 0L) { "视频 CID 无效" }
        val segmentCount = ((video.durationSeconds.coerceAtLeast(1) + 359) / 360)
            .coerceIn(1, 120)
        val result = ArrayList<BiliDanmaku>()
        var firstError: Exception? = null
        for (segmentIndex in 1..segmentCount) {
            try {
                val bytes = getDanmakuSegment(video.cid, segmentIndex)
                result += BiliDanmakuProtoParser.parse(bytes)
            } catch (error: Exception) {
                if (segmentIndex == 1) firstError = error
            }
        }
        if (result.isEmpty() && firstError != null) {
            throw IOException("读取弹幕失败：" + (firstError.message ?: "B站弹幕接口不可用"))
        }
        return result.sortedBy { it.progressMs }
    }

    fun getVideoRelationState(aid: Long): BiliVideoRelationState {
        require(aid > 0L) { "视频 AV 号无效" }
        val data = checkedData(
            requestJson(
                "https://api.bilibili.com/x/web-interface/archive/relation?aid=$aid",
                cookieOverride = mutationCookieHeader()
            )
        )
        fun flag(name: String): Boolean = when (val value = data.opt(name)) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            else -> value?.toString() == "1" || value?.toString()?.equals("true", ignoreCase = true) == true
        }
        return BiliVideoRelationState(
            liked = flag("like"),
            coinCount = data.optInt("coin").coerceIn(0, 2),
            favorited = flag("favorite")
        )
    }

    private fun getVideoTags(aid: Long, bvid: String?): List<String> {
        val query = if (!bvid.isNullOrBlank()) {
            "bvid=" + encode(bvid)
        } else {
            "aid=" + aid
        }
        return runCatching {
            val root = requestJson("https://api.bilibili.com/x/tag/archive/tags?$query")
            if (root.optInt("code", -1) != 0) return@runCatching emptyList()
            val items = root.optJSONArray("data") ?: JSONArray()
            (0 until items.length()).mapNotNull { index ->
                items.optJSONObject(index)?.optString("tag_name")
                    ?.trim()?.takeIf { it.isNotBlank() }
            }.distinct().take(20)
        }.getOrDefault(emptyList())
    }

    fun getDanmakuXml(cid: Long): String {
        require(cid > 0L) { "视频 CID 无效" }
        return requestText("https://comment.bilibili.com/" + cid + ".xml")
    }

    fun sendDanmaku(
        video: BiliVideo,
        text: String,
        progressMs: Long,
        color: Int = 0xFFFFFF,
        fontSize: Int = 25,
        mode: Int = 1
    ) {
        val message = text.trim().replace(Regex("\\s+"), " ")
        if (message.isBlank()) throw IOException("请输入弹幕内容")
        if (message.codePointCount(0, message.length) > 50) throw IOException("弹幕最多 50 个字符")
        if (mode !in setOf(1, 4, 5)) throw IOException("暂不支持这种弹幕类型")
        val csrf = requireCsrf()
        // Current web danmaku API expects csrf + WBI signature on the URL,
        // while the message/timing/style fields remain in the form body.
        val signedQuery = signWbi(BiliDanmakuRequestPolicy.urlParameters(csrf))
        val rnd = ThreadLocalRandom.current()
            .nextLong(1_000_000_000_000_000L, 10_000_000_000_000_000L).toString()
        val form = BiliDanmakuRequestPolicy.formParameters(
            aid = video.aid,
            cid = video.cid,
            message = message,
            progressMs = progressMs,
            color = color,
            fontSize = fontSize,
            mode = mode,
            rnd = rnd
        )
        val root = requestFormJson(
            "https://api.bilibili.com/x/v2/dm/post?$signedQuery",
            form
        )
        ensureMutationSuccess(root, "弹幕发送失败")
    }

    fun setVideoLike(aid: Long, liked: Boolean) {
        val csrf = requireCsrf()
        val root = requestFormJson(
            "https://api.bilibili.com/x/web-interface/archive/like",
            mapOf(
                "aid" to aid.toString(),
                "like" to if (liked) "1" else "0",
                "csrf" to csrf
            )
        )
        ensureMutationSuccess(root, if (liked) "点赞失败" else "取消点赞失败")
    }

    fun setVideoDislike(aid: Long) {
        val csrf = requireCsrf()
        val root = requestFormJson(
            "https://api.bilibili.com/x/web-interface/archive/like",
            mapOf(
                "aid" to aid.toString(),
                "like" to "2",
                "csrf" to csrf
            )
        )
        ensureMutationSuccess(root, "不喜欢反馈失败")
    }

    fun addVideoCoin(aid: Long, count: Int = 1, alsoLike: Boolean = false) {
        val csrf = requireCsrf()
        val root = requestFormJson(
            "https://api.bilibili.com/x/web-interface/coin/add",
            mapOf(
                "aid" to aid.toString(),
                "multiply" to count.coerceIn(1, 2).toString(),
                "select_like" to if (alsoLike) "1" else "0",
                "csrf" to csrf
            )
        )
        ensureMutationSuccess(root, "投币失败")
    }

    fun getFavoriteFolders(aid: Long, ownerMid: Long = 0L): List<BiliFavoriteFolder> {
        val mid = if (ownerMid > 0L) ownerMid else getCurrentMid()
        val root = requestJson(
            "https://api.bilibili.com/medialist/gateway/base/created?up_mid=" + mid +
                "&rid=" + aid + "&type=2&pn=1&ps=100"
        )
        val data = checkedData(root)
        val list = data.optJSONArray("list") ?: JSONArray()
        return (0 until list.length()).mapNotNull { index ->
            val item = list.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optLong("id").takeIf { it > 0L } ?: return@mapNotNull null
            BiliFavoriteFolder(
                id = id,
                title = item.optString("title").ifBlank { "收藏夹 " + id },
                mediaCount = item.optLong("media_count"),
                favState = item.optInt("fav_state") == 1
            )
        }
    }

    fun addVideoToFavorite(aid: Long, folderId: Long) {
        updateVideoFavoriteFolders(aid, listOf(folderId), emptyList())
    }

    fun updateVideoFavoriteFolders(
        aid: Long,
        addFolderIds: List<Long>,
        removeFolderIds: List<Long>
    ) {
        require(addFolderIds.all { it > 0L } && removeFolderIds.all { it > 0L }) {
            "收藏夹 ID 无效"
        }
        val csrf = requireCsrf()
        val root = requestFormJson(
            "https://api.bilibili.com/medialist/gateway/coll/resource/deal",
            mapOf(
                "rid" to aid.toString(),
                "type" to "2",
                "add_media_ids" to addFolderIds.distinct().joinToString(","),
                "del_media_ids" to removeFolderIds.distinct().joinToString(","),
                "csrf" to csrf,
                "csrf_token" to csrf
            )
        )
        ensureMutationSuccess(root, "收藏夹更新失败")
    }

    /** Load the current account's Bilibili reply-emote packages. */
    fun getReplyEmotes(cookieOverride: String? = cookieProvider()): List<BiliReplyEmote> {
        val root = requestSignedBiliJson(
            path = "x/emote/user/panel",
            parameters = listOf("business" to "reply"),
            cookieOverride = cookieOverride
        )
        val data = checkedData(root)
        val packages = data.optJSONArray("packages") ?: JSONArray()
        val result = ArrayList<BiliReplyEmote>()
        for (packageIndex in 0 until packages.length()) {
            val pack = packages.optJSONObject(packageIndex) ?: continue
            val packageName = pack.optString("text")
            val emotes = pack.optJSONArray("emote") ?: continue
            for (emoteIndex in 0 until emotes.length()) {
                val item = emotes.optJSONObject(emoteIndex) ?: continue
                val text = item.optString("text").trim()
                val url = item.optString("url").trim()
                if (text.isBlank() || url.isBlank() || !url.startsWith("https://")) continue
                result += BiliReplyEmote(
                    id = item.optLong("id"),
                    text = text,
                    url = url,
                    packageName = packageName
                )
            }
        }
        return result.distinctBy { it.text }.take(360)
    }

    fun getVideoComments(
        aid: Long,
        page: Int = 1,
        pageSize: Int = 20,
        sort: Int = 2,
        cursor: String? = null
    ): BiliCommentPage {
        require(aid > 0L) { "视频 aid 无效" }
        val currentPage = page.coerceAtLeast(1)
        runCatching {
            BiliMiaoCommentGrpc.main(
                aid = aid,
                sort = sort,
                cursor = cursor,
                rawCookie = cookieProvider(),
                buvid = visitorIdProvider()
            )
        }.getOrNull()?.let { return it }

        val size = pageSize.coerceIn(1, 20)
        val mode = BiliCommentEndpoints.modeForSort(sort)
        val parameters = mutableListOf(
            "oid" to aid.toString(),
            "plat" to "1",
            "web_location" to "1315875",
            "mode" to mode.toString(),
            "ps" to size.toString(),
            "type" to "1"
        )
        parameters.add(
            "pagination_str" to JSONObject().put("offset", cursor.orEmpty()).toString()
        )

        // Comment reads are public data. A stale cookie must never invalidate or
        // erase the user's saved account session just because this endpoint refuses it.
        val data = try {
            checkedData(
                requestSignedBiliJson(
                    path = "x/v2/reply/wbi/main",
                    parameters = parameters
                )
            )
        } catch (sessionError: Exception) {
            if (!isPublicReadAuthorizationRejection(sessionError)) throw sessionError
            try {
                checkedData(
                    requestSignedBiliJson(
                        path = "x/v2/reply/wbi/main",
                        parameters = parameters,
                        cookieOverride = null
                    )
                )
            } catch (anonymousWbiError: Exception) {
                if (!isPublicReadAuthorizationRejection(anonymousWbiError)) throw anonymousWbiError
                try {
                    checkedData(
                        requestJson(
                            url = BiliCommentEndpoints.main(aid, currentPage, size, sort),
                            cookieOverride = null,
                            referer = "https://www.bilibili.com/video/av$aid",
                            requestOrigin = "https://www.bilibili.com",
                            includeBiliAppHeaders = false
                        )
                    )
                } catch (anonymousLegacyError: Exception) {
                    if (!isPublicReadAuthorizationRejection(anonymousLegacyError)) throw anonymousLegacyError
                    throw publicCommentReadDenied("评论", anonymousLegacyError)
                }
            }
        }
        // 置顶评论在 top_replies 里，replies 中可能再出现一次，按 id 去重后放在最前。
        fun parseReply(item: JSONObject?, isPinned: Boolean): BiliComment? {
            if (item == null) return null
            val content = item.optJSONObject("content")
            val member = item.optJSONObject("member")
            val control = item.optJSONObject("reply_control")
            val message = content?.optString("message").orEmpty().trim()
            val id = item.optLong("rpid")
            if (id <= 0L || message.isBlank()) return null
            return BiliComment(
                id = id,
                userName = member?.optString("uname").orEmpty().ifBlank { "B站用户" },
                avatarUrl = member?.optString("avatar")?.takeIf { it.startsWith("http") },
                message = message,
                likeCount = item.optLong("like"),
                replyCount = item.optLong("rcount"),
                createTime = item.optLong("ctime"),
                likedByMe = item.optInt("action") == 1,
                userMid = member?.optLong("mid") ?: 0L,
                floor = item.optLong("floor"),
                location = control?.optString("location").orEmpty(),
                isPinned = isPinned || item.optBoolean("is_top") || item.optInt("is_top") == 1,
                emotes = parseCommentEmotes(content)
            )
        }
        val topReplies = data.optJSONArray("top_replies") ?: JSONArray()
        val replies = data.optJSONArray("replies") ?: JSONArray()
        val comments = buildList {
            for (index in 0 until topReplies.length()) {
                parseReply(topReplies.optJSONObject(index), true)?.let { add(it) }
            }
            val pinnedIds = mapTo(HashSet()) { it.id }
            for (index in 0 until replies.length()) {
                val item = parseReply(replies.optJSONObject(index), false) ?: continue
                if (item.id in pinnedIds) continue
                add(item)
            }
        }
        val cursorInfo = data.optJSONObject("cursor")
        val paginationReply = cursorInfo?.opt("pagination_reply")
        val nextCursor = when (paginationReply) {
            is JSONObject -> paginationReply.optString("next_offset")
            is String -> runCatching {
                JSONObject(paginationReply).optString("next_offset")
            }.getOrDefault("")
            else -> ""
        }.takeIf { it.isNotBlank() && it != "null" }
        val pageInfo = data.optJSONObject("page")
        val total = cursorInfo?.optLong("all_count", -1L)
            ?.takeIf { it >= 0L }
            ?: pageInfo?.optLong("count", -1L)?.takeIf { it >= 0L }
            ?: -1L
        val hasMore = if (cursorInfo != null) {
            !cursorInfo.optBoolean("is_end", false) &&
                !nextCursor.isNullOrBlank() &&
                comments.isNotEmpty()
        } else if (total >= 0L) {
            currentPage.toLong() * size < total && comments.isNotEmpty()
        } else {
            replies.length() >= size
        }
        return BiliCommentPage(
            comments = comments,
            totalCount = total,
            nextPage = currentPage + 1,
            hasMore = hasMore,
            nextCursor = nextCursor
        )
    }

    fun sendVideoComment(
        aid: Long,
        message: String,
        rootId: Long? = null,
        parentId: Long? = null
    ) {
        val text = message.trim()
        if (text.isBlank()) throw IOException("请输入评论内容")
        if (text.length > 1000) throw IOException("评论内容过长")
        val csrf = requireCsrf()
        val form = linkedMapOf(
            "type" to "1",
            "oid" to aid.toString(),
            "message" to text,
            "plat" to "2",
            "csrf" to csrf,
            "csrf_token" to csrf
        )
        rootId?.takeIf { it > 0L }?.let { form["root"] = it.toString() }
        parentId?.takeIf { it > 0L }?.let { form["parent"] = it.toString() }
        val root = requestSignedBiliFormJson("x/v2/reply/add", form.toList())
        ensureMutationSuccess(root, "评论发送失败")
    }

    fun getVideoCommentReplies(
        aid: Long,
        rootId: Long,
        page: Int = 1,
        pageSize: Int = 20,
        cursor: String? = null
    ): BiliCommentPage {
        require(aid > 0L) { "视频 aid 无效" }
        require(rootId > 0L) { "根评论 ID 无效" }
        val currentPage = page.coerceAtLeast(1)
        runCatching {
            BiliMiaoCommentGrpc.replies(
                aid = aid,
                rootId = rootId,
                page = currentPage,
                cursor = cursor,
                rawCookie = cookieProvider(),
                buvid = visitorIdProvider()
            )
        }.getOrNull()?.let { return it }
        val size = pageSize.coerceIn(1, 20)
        val parameters = listOf(
            "oid" to aid.toString(),
            "plat" to "2",
            "root" to rootId.toString(),
            "type" to "1",
            "pn" to currentPage.toString(),
            "ps" to size.toString()
        )
        val data = try {
            checkedData(
                requestSignedBiliJson(
                    path = "x/v2/reply/reply",
                    parameters = parameters
                )
            )
        } catch (sessionError: Exception) {
            if (!isPublicReadAuthorizationRejection(sessionError)) throw sessionError
            try {
                checkedData(
                    requestJson(
                        url = BiliCommentEndpoints.replies(aid, rootId, currentPage, size),
                        cookieOverride = null,
                        referer = "https://www.bilibili.com/video/av$aid",
                        requestOrigin = "https://www.bilibili.com",
                        includeBiliAppHeaders = false
                    )
                )
            } catch (anonymousSessionError: Exception) {
                if (!isPublicReadAuthorizationRejection(anonymousSessionError)) throw anonymousSessionError
                throw publicCommentReadDenied("评论回复", anonymousSessionError)
            }
        }
        // 置顶评论在 top_replies 里，replies 中可能再出现一次，按 id 去重后放在最前。
        fun parseReply(item: JSONObject?, isPinned: Boolean): BiliComment? {
            if (item == null) return null
            val content = item.optJSONObject("content")
            val member = item.optJSONObject("member")
            val control = item.optJSONObject("reply_control")
            val message = content?.optString("message").orEmpty().trim()
            val id = item.optLong("rpid")
            if (id <= 0L || message.isBlank()) return null
            return BiliComment(
                id = id,
                userName = member?.optString("uname").orEmpty().ifBlank { "B站用户" },
                avatarUrl = member?.optString("avatar")?.takeIf { it.startsWith("http") },
                message = message,
                likeCount = item.optLong("like"),
                replyCount = item.optLong("rcount"),
                createTime = item.optLong("ctime"),
                likedByMe = item.optInt("action") == 1,
                userMid = member?.optLong("mid") ?: 0L,
                floor = item.optLong("floor"),
                location = control?.optString("location").orEmpty(),
                isPinned = isPinned || item.optBoolean("is_top") || item.optInt("is_top") == 1,
                emotes = parseCommentEmotes(content)
            )
        }
        val topReplies = data.optJSONArray("top_replies") ?: JSONArray()
        val replies = data.optJSONArray("replies") ?: JSONArray()
        val comments = buildList {
            for (index in 0 until topReplies.length()) {
                parseReply(topReplies.optJSONObject(index), true)?.let { add(it) }
            }
            val pinnedIds = mapTo(HashSet()) { it.id }
            for (index in 0 until replies.length()) {
                val item = parseReply(replies.optJSONObject(index), false) ?: continue
                if (item.id in pinnedIds) continue
                add(item)
            }
        }
        val total = data.optJSONObject("page")?.optLong("count") ?: comments.size.toLong()
        return BiliCommentPage(
            comments = comments,
            totalCount = total,
            nextPage = currentPage + 1,
            hasMore = currentPage * size < total && comments.isNotEmpty()
        )
    }

    private fun isPublicReadAuthorizationRejection(error: Throwable): Boolean {
        val visited = HashSet<Throwable>()
        var current: Throwable? = error
        while (current != null && visited.add(current)) {
            if (current is BiliSessionExpiredException) return true
            if (current is BiliHttpException && current.statusCode in setOf(401, 403)) return true
            current = current.cause
        }
        return false
    }

    private fun publicCommentReadDenied(kind: String, error: Throwable): IOException {
        val status = generateSequence(error) { it.cause }
            .filterIsInstance<BiliHttpException>()
            .firstOrNull()
            ?.statusCode
        val reason = status?.let { "HTTP $it" } ?: "-101"
        return IOException(
            "B站当前拒绝免登录读取$kind（$reason）。这不代表本机保存的登录会话已失效；应用未清除登录凭据。原始信息：${error.message.orEmpty()}",
            error
        )
    }

    fun likeVideoComment(aid: Long, rpid: Long, liked: Boolean) {
        val csrf = requireCsrf()
        val root = requestSignedBiliFormJson(
            "x/v2/reply/action",
            listOf(
                "type" to "1",
                "oid" to aid.toString(),
                "rpid" to rpid.toString(),
                "action" to if (liked) "1" else "0",
                "csrf" to csrf,
                "csrf_token" to csrf
            )
        )
        ensureMutationSuccess(root, "评论互动失败")
    }

    /** Delete a comment or reply owned by the current account. */
    fun deleteVideoComment(aid: Long, rpid: Long) {
        val csrf = requireCsrf()
        val root = requestSignedBiliFormJson(
            "x/v2/reply/del",
            BiliRelationRequestPolicy.deleteCommentParameters(aid, rpid, csrf)
        )
        ensureMutationSuccess(root, "删除评论失败")
    }

    /**
     * Report a comment or reply using Bilibili's official reply/report endpoint.
     * Reason 0 accepts an optional free-text note.
     */
    fun reportVideoComment(
        aid: Long,
        rpid: Long,
        reason: Int,
        content: String = ""
    ) {
        require(aid > 0L) { "视频 AV 号无效" }
        require(rpid > 0L) { "评论 ID 无效" }
        require(reason in 0..17) { "请选择有效的举报原因" }
        val detail = content.trim()
        val csrf = requireCsrf()
        val form = linkedMapOf(
            "oid" to aid.toString(),
            "type" to "1",
            "rpid" to rpid.toString(),
            "reason" to reason.toString(),
            "csrf" to csrf,
            "csrf_token" to csrf
        )
        if (reason == 0 && detail.isNotBlank()) form["content"] = detail
        val response = requestSignedBiliFormJson(
            "x/v2/reply/report",
            form.toList()
        )
        ensureMutationSuccess(response, "评论举报失败")
    }

    fun getRelatedVideos(aid: Long): List<BiliSearchVideo> {
        val root = requestJson("https://api.bilibili.com/x/web-interface/archive/related?aid=" + aid)
        // archive/related returns data as a JSON array, unlike most Bilibili APIs
        // whose data field is an object. Do not route this response through checkedData().
        return parseVideoItems(checkedArrayData(root))
    }

    private fun getCurrentMid(): Long {
        val root = requestJson("https://api.bilibili.com/x/web-interface/nav")
        return checkedData(root).optLong("mid").takeIf { it > 0L }
            ?: throw IOException("无法获取当前 B 站账号 ID")
    }

    private fun requireCsrf(): String {
        val cookie = cookieHeader(cookieProvider()).orEmpty()
        val csrf = SecureCookieStore.cookieValue(cookie, "bili_jct")
        if (csrf.isBlank()) {
            throw IOException(
                "登录凭据缺少 bili_jct。请重新扫码登录，或粘贴包含 bili_jct 的完整 Cookie"
            )
        }
        return csrf
    }

    private fun ensureMutationSuccess(root: JSONObject, fallback: String) {
        val code = root.optInt("code", -1)
        if (code != 0) {
            val message = root.optString("message").ifBlank { fallback }
            val formatted = formatBiliApiError(code, message, fallback)
            if (code == -101) throw BiliSessionExpiredException(formatted)
            throw IOException(formatted)
        }
    }

    /**
     * Read the legacy reply API with the same signed Android HD request profile
     * used by BiliMiao. This avoids mixing the unsigned desktop/web request
     * profile with an endpoint that BiliMiao calls through BiliApiService.
     */
    private fun requestSignedBiliJson(
        path: String,
        parameters: List<Pair<String, String>>,
        cookieOverride: String? = cookieProvider()
    ): JSONObject {
        // The top-level endpoint explicitly requires WBI (w_rid) signing.
        // Android-HD app signing is only used by the legacy nested-reply endpoint;
        // mixing the two signatures makes /reply/wbi/main return HTTP 403.
        if (path == "x/v2/reply/wbi/main") {
            val query = signWbi(parameters.toMap())
            val aid = parameters.firstOrNull { it.first == "oid" }?.second
            val referer = aid?.let { "https://www.bilibili.com/video/av$it" }
                ?: "https://www.bilibili.com/"
            return requestJson(
                url = "https://api.bilibili.com/$path?$query",
                cookieOverride = cookieOverride,
                referer = referer,
                includeBiliAppHeaders = false
            )
        }

        val query = BiliSpaceAppSigner.signedQuery(
            parameters,
            System.currentTimeMillis() / 1000L
        )
        return requestJson(
            url = "https://api.bilibili.com/$path?$query",
            cookieOverride = cookieOverride,
            requestUserAgent = spaceAppUserAgent,
            requestBuvidHeader = visitorIdProvider()
        )
    }

    /**
     * BiliMiao signs both the BiliApiService URL query and the POST form body
     * with Android HD defaults. Keep the two signatures separate, as in its
     * MiaoHttp + ApiHelper pipeline.
     */
    private fun requestSignedBiliFormJson(
        path: String,
        formParameters: List<Pair<String, String>>,
        cookieOverride: String? = cookieProvider()
    ): JSONObject {
        val cookie = cookieHeader(cookieOverride)
            ?: throw IOException("请先登录 B 站账号")
        val urlQuery = BiliSpaceAppSigner.signedQuery(
            emptyList(),
            System.currentTimeMillis() / 1000L
        )
        val bodyQuery = BiliSpaceAppSigner.signedQuery(
            formParameters,
            System.currentTimeMillis() / 1000L
        )
        val headers = linkedMapOf(
            "User-Agent" to spaceAppUserAgent,
            "Referer" to "https://www.bilibili.com/",
            "buvid" to visitorIdProvider(),
            "env" to "prod",
            "app-key" to "android_hd",
            "Accept" to "application/json, text/plain, */*",
            "Accept-Encoding" to "identity",
            "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
            "Cookie" to cookie
        )
        cookieValue(cookie, "DedeUserID")?.let { headers["x-bili-mid"] = it }
        val response = httpTransport.execute(
            url = "https://api.bilibili.com/$path?$urlQuery",
            method = "POST",
            headers = headers,
            body = bodyQuery.toByteArray(Charsets.UTF_8)
        )
        val responseText = response.bodyText()
        if (response.statusCode !in 200..299) {
            throw BiliHttpException(response.statusCode, "B站评论互动请求", responseText.take(160))
        }
        return JSONObject(responseText)
    }

    private fun requestFormJson(url: String, form: Map<String, String>): JSONObject {
        // Web mutations require visitor cookies in addition to SESSDATA + bili_jct.
        val cookie = mutationCookieHeader()
        val archiveId = form["aid"] ?: form["oid"] ?: form["rid"]
        val referer = archiveId?.takeIf { it.toLongOrNull() != null }
            ?.let { "https://www.bilibili.com/video/av$it" }
            ?: "https://www.bilibili.com/"
        val body = form.entries.joinToString("&") { encode(it.key) + "=" + encode(it.value) }
        val response = httpTransport.execute(
            url = url,
            method = "POST",
            headers = mapOf(
                "User-Agent" to userAgent,
                "Referer" to referer,
                "Origin" to "https://www.bilibili.com",
                "Accept" to "application/json, text/plain, */*",
                "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
                "Cookie" to cookie
            ),
            body = body.toByteArray(Charsets.UTF_8)
        )
        val responseText = response.bodyText()
        if (response.statusCode !in 200..299) {
            throw BiliHttpException(response.statusCode, "B站互动请求", responseText.take(160))
        }
        return JSONObject(responseText)
    }

    private fun normalizeSubtitleUrl(value: String): String = when {
        value.startsWith("//") -> "https:$value"
        value.startsWith("http://", ignoreCase = true) ||
            value.startsWith("https://", ignoreCase = true) -> value
        value.startsWith("/") -> "https://aisubtitle.hdslb.com$value"
        else -> "https://aisubtitle.hdslb.com/$value"
    }

    private fun requestText(url: String, cookieOverride: String? = cookieProvider()): String {
        val response = httpTransport.execute(
            url = url,
            headers = buildMap {
                put("User-Agent", userAgent)
                put("Referer", "https://www.bilibili.com/")
                put("Origin", "https://www.bilibili.com")
                put("Accept", "application/json, text/plain, */*")
                put("Accept-Encoding", "identity")
                cookieHeader(cookieOverride)?.let { put("Cookie", it) }
            }
        )
        if (response.statusCode !in 200..299) {
            throw BiliHttpException(
                response.statusCode,
                "B站字幕请求",
                response.bodyText().take(160)
            )
        }
        val decoded = if (response.contentEncoding.equals("gzip", ignoreCase = true)) {
            java.util.zip.GZIPInputStream(response.body.inputStream()).use { it.readBytes() }
        } else {
            response.body
        }
        return String(decoded, Charsets.UTF_8)
    }

    private fun requestBytes(url: String, cookieOverride: String? = cookieProvider()): ByteArray {
        val response = httpTransport.execute(
            url = url,
            headers = buildMap {
                put("User-Agent", userAgent)
                put("Referer", "https://www.bilibili.com/")
                put("Origin", "https://www.bilibili.com")
                put("Accept", "application/octet-stream, */*")
                put("Accept-Encoding", "identity")
                cookieHeader(cookieOverride)?.let { put("Cookie", it) }
            },
            maxBytes = BiliHttpTransport.DANMAKU_MAX_RESPONSE_BYTES
        )
        if (response.statusCode !in 200..299) {
            throw BiliHttpException(
                response.statusCode,
                "B站弹幕请求",
                response.bodyText().take(160)
            )
        }
        return response.body
    }

    private fun getPlayInfo(bvid: String?, aid: Long, cid: Long, quality: Int?): JSONObject {
        val storedCookie = cookieHeader(cookieProvider())
        val hasSessionCookie = SecureCookieStore.cookieValue(
            storedCookie.orEmpty(), "SESSDATA"
        ).isNotBlank()
        val playbackCookie = resolvePlaybackCookie(storedCookie)
        val playbackBuvid = BiliGuestCookiePolicy.buvidHeader(playbackCookie)
        val targetQuality = BiliPlayUrlRequestPolicy.effectiveRequestedQuality(
            quality, hasSessionCookie
        )

        val publicParameters = BiliPlayUrlPolicy.publicPlayUrlParameters(
            aid = aid,
            cid = cid,
            quality = targetQuality,
            bvid = bvid,
            hasSessionCookie = hasSessionCookie
        )
        val publicQuery = publicParameters.entries.joinToString("&") {
            encode(it.key) + "=" + encode(it.value)
        }
        val publicAttempt = runCatching {
            requestJson(
                "https://api.bilibili.com/x/player/playurl?$publicQuery",
                cookieOverride = playbackCookie,
                referer = BiliPlayUrlPolicy.PLAYBACK_REFERER,
                requestUserAgent = BiliPlayUrlPolicy.PLAYER_USER_AGENT,
                requestBuvidHeader = playbackBuvid,
                requestOrigin = BiliPlayUrlPolicy.PLAYBACK_ORIGIN,
                includeBiliAppHeaders = false
            )
        }
        val publicResponse = publicAttempt.getOrNull()
        val publicQuality = publicResponse
            ?.takeIf(::hasPlayablePlayInfo)
            ?.let(::highestPlayableQuality) ?: 0

        if (publicResponse != null &&
            hasPlayablePlayInfo(publicResponse) &&
            (targetQuality == null || publicQuality >= targetQuality)
        ) {
            return publicResponse
        }

        var bestResponse = publicResponse?.takeIf(::hasPlayablePlayInfo)
        var bestQuality = publicQuality
        var sawExpiredSession =
            publicResponse?.optInt("code") == -101 ||
                publicAttempt.exceptionOrNull()?.let(::isPublicReadAuthorizationRejection) == true
        var signedFailure = publicAttempt.exceptionOrNull()?.message
            ?: publicResponse?.let(::describePlayUrlFailure)
            ?: "公开播放接口没有返回响应"

        val fallbackQualities = targetQuality?.let(BiliPlayUrlRequestPolicy::qualityFallbacks)
            ?: listOf(0)
        for (fallbackQuality in fallbackQualities) {
            val parameters = BiliPlayUrlRequestPolicy.createParameters(
                bvid = bvid,
                aid = aid,
                cid = cid,
                quality = fallbackQuality,
                hasSessionCookie = hasSessionCookie
            )
            val signedAttempt = runCatching {
                val signedQuery = signWbi(parameters)
                requestJson(
                    "https://api.bilibili.com/x/player/wbi/playurl?$signedQuery",
                    cookieOverride = playbackCookie,
                    referer = BiliPlayUrlPolicy.PLAYBACK_REFERER,
                    requestUserAgent = BiliPlayUrlPolicy.PLAYER_USER_AGENT,
                    requestBuvidHeader = playbackBuvid,
                    requestOrigin = BiliPlayUrlPolicy.PLAYBACK_ORIGIN,
                    includeBiliAppHeaders = false
                )
            }
            val signedResponse = signedAttempt.getOrNull()
            if (signedResponse?.optInt("code") == -101 ||
                signedAttempt.exceptionOrNull()?.let(::isPublicReadAuthorizationRejection) == true
            ) {
                sawExpiredSession = true
            }
            if (signedResponse != null && hasPlayablePlayInfo(signedResponse)) {
                val signedQuality = highestPlayableQuality(signedResponse)
                if (signedQuality > bestQuality) {
                    bestResponse = signedResponse
                    bestQuality = signedQuality
                }
                if (targetQuality == null || signedQuality >= targetQuality) {
                    return signedResponse
                }
                if (fallbackQuality <= bestQuality) break
            } else {
                signedFailure = signedAttempt.exceptionOrNull()?.message
                    ?: signedResponse?.let(::describePlayUrlFailure)
                    ?: "WBI 备用接口没有返回响应"
            }
        }

        bestResponse?.let { return it }
        if (hasSessionCookie && sawExpiredSession) {
            return getGuestPlayInfo(
                bvid = bvid,
                aid = aid,
                cid = cid,
                quality = quality,
                previousFailure = signedFailure
            )
        }
        throw IOException(
            "B站播放地址获取失败。公开接口：" + signedFailure +
                "；WBI 备用接口没有返回可播放的视频流"
        )
    }

    /**
     * A stale SESSDATA must not block public playback. Retry the read-only player
     * endpoints with visitor cookies only, preserve the saved account cookie, and
     * mark the response so quality filtering reflects guest entitlement.
     */
    private fun getGuestPlayInfo(
        bvid: String?,
        aid: Long,
        cid: Long,
        quality: Int?,
        previousFailure: String
    ): JSONObject {
        val guestCookie = resolvePlaybackCookie(null)
        val guestBuvid = BiliGuestCookiePolicy.buvidHeader(guestCookie)
        val targetQuality = BiliPlayUrlRequestPolicy.effectiveRequestedQuality(
            quality, hasSessionCookie = false
        )
        val publicParameters = BiliPlayUrlPolicy.publicPlayUrlParameters(
            aid = aid,
            cid = cid,
            quality = targetQuality,
            bvid = bvid,
            hasSessionCookie = false
        )
        val publicQuery = publicParameters.entries.joinToString("&") {
            encode(it.key) + "=" + encode(it.value)
        }
        val publicAttempt = runCatching {
            requestJson(
                "https://api.bilibili.com/x/player/playurl?$publicQuery",
                cookieOverride = guestCookie,
                referer = BiliPlayUrlPolicy.PLAYBACK_REFERER,
                requestUserAgent = BiliPlayUrlPolicy.PLAYER_USER_AGENT,
                requestBuvidHeader = guestBuvid,
                requestOrigin = BiliPlayUrlPolicy.PLAYBACK_ORIGIN,
                includeBiliAppHeaders = false
            )
        }
        val publicResponse = publicAttempt.getOrNull()
        val publicQuality = publicResponse
            ?.takeIf(::hasPlayablePlayInfo)
            ?.let(::highestPlayableQuality) ?: 0
        if (publicResponse != null &&
            hasPlayablePlayInfo(publicResponse) &&
            (targetQuality == null || publicQuality >= targetQuality)
        ) {
            return publicResponse.put(guestPlaybackFallbackMarker, true)
        }

        var bestResponse = publicResponse?.takeIf(::hasPlayablePlayInfo)
        var bestQuality = publicQuality
        var guestFailure = publicAttempt.exceptionOrNull()?.message
            ?: publicResponse?.let(::describePlayUrlFailure)
            ?: "游客态公开播放接口没有返回响应"
        val fallbackQualities = targetQuality?.let(BiliPlayUrlRequestPolicy::qualityFallbacks)
            ?: listOf(0)
        for (fallbackQuality in fallbackQualities) {
            val parameters = BiliPlayUrlRequestPolicy.createParameters(
                bvid = bvid,
                aid = aid,
                cid = cid,
                quality = fallbackQuality,
                hasSessionCookie = false
            )
            val signedAttempt = runCatching {
                val signedQuery = signWbi(parameters)
                requestJson(
                    "https://api.bilibili.com/x/player/wbi/playurl?$signedQuery",
                    cookieOverride = guestCookie,
                    referer = BiliPlayUrlPolicy.PLAYBACK_REFERER,
                    requestUserAgent = BiliPlayUrlPolicy.PLAYER_USER_AGENT,
                    requestBuvidHeader = guestBuvid,
                    requestOrigin = BiliPlayUrlPolicy.PLAYBACK_ORIGIN,
                    includeBiliAppHeaders = false
                )
            }
            val signedResponse = signedAttempt.getOrNull()
            if (signedResponse != null && hasPlayablePlayInfo(signedResponse)) {
                val signedQuality = highestPlayableQuality(signedResponse)
                if (signedQuality > bestQuality) {
                    bestResponse = signedResponse
                    bestQuality = signedQuality
                }
                if (targetQuality == null || signedQuality >= targetQuality) {
                    return signedResponse.put(guestPlaybackFallbackMarker, true)
                }
                if (fallbackQuality <= bestQuality) break
            } else {
                guestFailure = signedAttempt.exceptionOrNull()?.message
                    ?: signedResponse?.let(::describePlayUrlFailure)
                    ?: "游客态 WBI 备用接口没有返回响应"
            }
        }

        bestResponse?.let { return it.put(guestPlaybackFallbackMarker, true) }
        throw IOException(
            "B站拒绝了已保存的登录 Cookie（-101）。应用保留了本机登录凭据，并已切换免登录播放地址请求；" +
                "但游客态仍未返回可播放流。原账号态接口详情：$previousFailure；游客态接口详情：$guestFailure"
        )
    }

    private fun hasActivePlaybackSession(playInfo: JSONObject): Boolean =
        !playInfo.optBoolean(guestPlaybackFallbackMarker) &&
            SecureCookieStore.cookieValue(
                cookieHeader(cookieProvider()).orEmpty(), "SESSDATA"
            ).isNotBlank()
    private fun resolvePlaybackCookie(storedCookie: String?): String? {
        if (BiliGuestCookiePolicy.buvidHeader(storedCookie).isNullOrBlank()) {
            val guestCookie = BiliGuestCookieCache.getOrLoad(::fetchDefaultVisitorCookie)
            return BiliGuestCookiePolicy.merge(guestCookie, storedCookie)
        }
        return storedCookie
    }

    /** Fill missing visitor identity cookies from the Bilibili web player. */
    private fun fetchDefaultVisitorCookie(): String? {
        val connection = (URL(BiliPlayUrlPolicy.PLAYBACK_REFERER).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", BiliPlayUrlPolicy.PLAYER_USER_AGENT)
            setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,image/apng,*/*;q=0.8,application/signed-exchange;v=b3;q=0.7")
            setRequestProperty("Accept-Language", "zh-CN,zh-Hans;q=0.9")
            setRequestProperty("Accept-Encoding", "gzip, deflate, br")
            setRequestProperty("Origin", BiliPlayUrlPolicy.PLAYBACK_ORIGIN)
            setRequestProperty("Referer", BiliPlayUrlPolicy.PLAYBACK_REFERER)
        }
        try {
            val status = connection.responseCode
            if (status !in 200..399) return null
            val setCookies = connection.headerFields.entries
                .firstOrNull { it.key.equals("Set-Cookie", ignoreCase = true) }
                ?.value.orEmpty()
            return BiliGuestCookiePolicy.fromSetCookieHeaders(setCookies)
        } catch (_: Exception) {
            return null
        } finally {
            connection.disconnect()
        }
    }
    private fun describePlayUrlFailure(root: JSONObject): String {
        val code = root.optInt("code", Int.MIN_VALUE)
        val message = root.optString("message")
            .ifBlank { root.optString("msg") }
            .ifBlank { "没有返回可播放的视频流" }
        return if (code == Int.MIN_VALUE) message else "code=" + code + "，" + message
    }

    private fun hasPlayablePlayInfo(root: JSONObject): Boolean {
        if (root.optInt("code", -1) != 0) return false
        val data = root.optJSONObject("data") ?: return false
        val dashVideo = data.optJSONObject("dash")?.optJSONArray("video") ?: JSONArray()
        val hasDashUrl = (0 until dashVideo.length()).any { index ->
            dashVideo.optJSONObject(index)?.let { streamUrls(it).isNotEmpty() } == true
        }
        val durl = data.optJSONArray("durl") ?: JSONArray()
        val hasDirectUrl = (0 until durl.length()).any { index ->
            val item = durl.optJSONObject(index) ?: return@any false
            item.optString("url").isNotBlank() ||
                item.optJSONArray("backup_url")?.let { backups ->
                    (0 until backups.length()).any { backups.optString(it).isNotBlank() }
                } == true
        }
        return hasDashUrl || hasDirectUrl
    }

    /**
     * Returns the highest quality represented by an actual playable URL in this
     * response. accept_quality/support_formats are account capability metadata
     * and must not be used to claim a stream that was not returned.
     */
    private fun highestPlayableQuality(root: JSONObject): Int {
        if (root.optInt("code", -1) != 0) return 0
        val data = root.optJSONObject("data") ?: return 0
        val dash = data.optJSONObject("dash")?.optJSONArray("video") ?: JSONArray()
        val actualDashIds = (0 until dash.length()).mapNotNull { index ->
            val representation = dash.optJSONObject(index) ?: return@mapNotNull null
            representation.optInt("id").takeIf {
                it > 0 && streamUrls(representation).isNotEmpty()
            }
        }
        val durl = data.optJSONArray("durl") ?: JSONArray()
        val hasDirectUrl = (0 until durl.length()).any { index ->
            val item = durl.optJSONObject(index) ?: return@any false
            item.optString("url").isNotBlank() ||
                item.optJSONArray("backup_url")?.let { backups ->
                    (0 until backups.length()).any { backups.optString(it).isNotBlank() }
                } == true
        }
        val directQuality = if (hasDirectUrl) {
            data.optInt("quality").takeIf { it > 0 }
        } else {
            null
        }
        return BiliAvailableQualityPolicy.highestPlayableQuality(
            dashQualityIds = actualDashIds,
            directQualityId = directQuality
        ) ?: 0
    }

    private fun parseQualities(
        play: JSONObject,
        hasSessionCookie: Boolean
    ): List<BiliQuality> {
        val data = checkedData(play)
        val labels = linkedMapOf<Int, String>()
        val support = data.optJSONArray("support_formats") ?: JSONArray()
        for (i in 0 until support.length()) {
            val item = support.optJSONObject(i) ?: continue
            val id = item.optInt("quality")
            val label = item.optString("new_description")
                .ifBlank { item.optString("display_desc") }
            if (id > 0 && label.isNotBlank()) labels[id] = label
        }

        val accepted = data.optJSONArray("accept_quality") ?: JSONArray()
        val descriptions = data.optJSONArray("accept_description") ?: JSONArray()
        for (i in 0 until accepted.length()) {
            val id = accepted.optInt(i)
            val label = descriptions.optString(i).ifBlank { qualityLabel(id) }
            if (id > 0) labels.putIfAbsent(id, label)
        }

        // accept_quality/support_formats describe what the account or endpoint
        // may accept; they do not prove that this response contains that stream.
        // Only list representations actually returned by DASH or durl.
        val dash = data.optJSONObject("dash")?.optJSONArray("video") ?: JSONArray()
        val actualDashIds = (0 until dash.length()).mapNotNull { index ->
            val representation = dash.optJSONObject(index) ?: return@mapNotNull null
            representation.optInt("id").takeIf {
                it > 0 && streamUrls(representation).isNotEmpty()
            }
        }
        val durl = data.optJSONArray("durl") ?: JSONArray()
        val hasDirectUrl = (0 until durl.length()).any { index ->
            val item = durl.optJSONObject(index) ?: return@any false
            item.optString("url").isNotBlank() ||
                item.optJSONArray("backup_url")?.let { backups ->
                    (0 until backups.length()).any { backups.optString(it).isNotBlank() }
                } == true
        }
        val directQuality = if (hasDirectUrl) {
            data.optInt("quality").takeIf { it > 0 }
        } else null
        return BiliAvailableQualityPolicy.fromPlayableStreams(
            dashQualityIds = actualDashIds,
            directQualityId = directQuality,
            labels = labels,
            maxQualityId = BiliAvailableQualityPolicy.maxQualityId(hasSessionCookie)
        )
    }

    private fun qualityLabel(id: Int): String = when (id) {
        127 -> "8K"
        126 -> "杜比视界"
        125 -> "HDR"
        120 -> "4K"
        116 -> "1080P 60帧"
        112 -> "1080P+"
        80 -> "1080P"
        74 -> "720P 60帧"
        64 -> "720P"
        32 -> "480P"
        16 -> "360P"
        6 -> "240P"
        else -> "画质 " + id
    }

    private fun streamUrls(item: JSONObject): List<String> {
        val result = ArrayList<String>()
        val primary = item.optString("baseUrl").ifBlank { item.optString("base_url") }
        if (primary.isNotBlank()) result.add(primary)
        val backup = item.optJSONArray("backupUrl") ?: item.optJSONArray("backup_url")
        for (i in 0 until (backup?.length() ?: 0)) {
            backup?.optString(i)?.takeIf { it.isNotBlank() }?.let(result::add)
        }
        return result.distinct()
    }

    private fun signWbi(input: Map<String, String>): String {
        val key = getMixinKey()
        val params = input.toMutableMap()
        params["wts"] = (System.currentTimeMillis() / 1000L).toString()
        val cleaned = params.toSortedMap().mapValues { entry ->
            entry.value.replace(Regex("[!'()*]"), "")
        }
        val canonical = cleaned.entries.joinToString("&") {
            encode(it.key) + "=" + encode(it.value)
        }
        val sign = md5(canonical + key)
        return canonical + "&w_rid=" + sign
    }

    private fun getMixinKey(): String {
        if (mixinKeyCache != null && System.currentTimeMillis() < mixinKeyExpiresAt) {
            return mixinKeyCache!!
        }
        val root = requestJson("https://api.bilibili.com/x/web-interface/nav")
        // 未登录时 nav 返回 -101，但 data.wbi_img 依然存在；
        // 这里不能走 checkedData，否则匿名用户永远拿不到签名密钥。
        val data = root.optJSONObject("data")
            ?: throw IOException(formatBiliApiError(root.optInt("code", 0), root.optString("message"), "B站接口错误"))
        val image = data.optJSONObject("wbi_img") ?: throw IOException("B站未返回 WBI 图片密钥")
        val imgKey = image.optString("img_url").substringAfterLast('/').substringBefore('.')
        val subKey = image.optString("sub_url").substringAfterLast('/').substringBefore('.')
        val raw = imgKey + subKey
        val permutation = intArrayOf(
            46,47,18,2,53,8,23,32,15,50,10,31,58,3,45,35,
            27,43,5,49,33,9,42,19,29,28,14,39,12,38,41,13,
            37,48,7,16,24,55,40,61,26,17,0,1,60,51,30,4,
            22,25,54,21,56,59,6,63,57,62,11,36,20,34,44,52
        )
        mixinKeyCache = buildString {
            permutation.forEach { index ->
                if (index in raw.indices) append(raw[index])
            }
        }.take(32)
        if (mixinKeyCache!!.length != 32) throw IOException("B站 WBI 密钥格式异常")
        mixinKeyExpiresAt = System.currentTimeMillis() + 60L * 60L * 1000L
        return mixinKeyCache!!
    }

    private fun md5(text: String): String {
        val bytes = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(Locale.US, it.toInt() and 0xff) }
    }

    private fun checkedData(root: JSONObject, key: String = "data"): JSONObject {
        val code = root.optInt("code", 0)
        if (code != 0) {
            val message = root.optString("message").ifBlank { "未知错误" }
            val formatted = formatBiliApiError(code, message, "B站接口错误")
            if (code == -101) throw BiliSessionExpiredException(formatted)
            throw IOException(formatted)
        }
        return root.optJSONObject(key) ?: throw IOException("B站返回内容不完整")
    }

    private fun checkedArrayData(root: JSONObject, key: String = "data"): JSONArray {
        val code = root.optInt("code", 0)
        if (code != 0) {
            val message = root.optString("message").ifBlank { "未知错误" }
            val formatted = formatBiliApiError(code, message, "B站接口错误")
            if (code == -101) throw BiliSessionExpiredException(formatted)
            throw IOException(formatted)
        }
        return root.optJSONArray(key) ?: throw IOException("B站返回的相关推荐列表格式异常")
    }

    private fun resolveRedirect(input: String): String {
        val host = Uri.parse(input).host?.lowercase(Locale.ROOT)
        if (host !in setOf("b23.tv", "www.b23.tv", "bili2233.cn", "www.bili2233.cn")) return input
        val connection = (URL(input).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Referer", "https://www.bilibili.com/")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..399) throw IOException("B站短链接跳转失败（HTTP " + code + "）")
            return connection.url.toString()
        } finally {
            connection.disconnect()
        }
    }

    private fun downloadCover(url: String?): Bitmap? {
        if (url.isNullOrBlank()) return null
        val secureUrl = when {
            url.startsWith("//") -> "https:$url"
            url.startsWith("http://", ignoreCase = true) -> "https://" + url.substringAfter("://")
            else -> url
        }
        return try {
            val connection = URL(secureUrl).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                connection.instanceFollowRedirects = true
                connection.setRequestProperty("User-Agent", userAgent)
                connection.setRequestProperty("Referer", "https://www.bilibili.com/")
                connection.inputStream.use { BitmapFactory.decodeStream(it) }
            } finally {
                connection.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }

    private val spaceAppUserAgent: String
        get() = listOf(
            "Mozilla/5.0",
            "BiliDroid/1.45.0 (bbcallen@gmail.com)",
            "os/android",
            "model/${Build.MODEL}",
            "mobi_app/android_hd",
            "build/1450000",
            "channel/bili",
            "innerVer/1450000",
            "osVer/${Build.VERSION.RELEASE}",
            "network/2"
        ).joinToString(" ")

    private fun requestJson(
        url: String,
        cookieOverride: String? = cookieProvider(),
        referer: String = "https://www.bilibili.com/",
        requestUserAgent: String = userAgent,
        requestBuvidHeader: String? = null,
        requestOrigin: String? = null,
        includeBiliAppHeaders: Boolean = true
    ): JSONObject {
        val headers = linkedMapOf(
            "User-Agent" to requestUserAgent,
            "Referer" to referer,
            "Accept" to "application/json, text/plain, */*",
            "Accept-Language" to "zh-CN,zh-Hans;q=0.9",
            "Accept-Encoding" to "identity"
        )
        if (requestOrigin != null) {
            headers["Origin"] = requestOrigin
        } else if (!url.contains("bilibili.com", ignoreCase = true)) {
            headers["Origin"] = "https://www.bilibili.com"
        }
        if (url.contains("bilibili.com", ignoreCase = true) && includeBiliAppHeaders) {
            headers["env"] = "prod"
            headers["app-key"] = "android_hd"
            cookieValue(cookieOverride, "DedeUserID")?.let { headers["x-bili-mid"] = it }
        }
        requestBuvidHeader?.takeIf { it.isNotBlank() }?.let { headers["buvid"] = it }
        cookieHeader(cookieOverride)?.let { headers["Cookie"] = it }

        val response = httpTransport.execute(url = url, headers = headers)
        val body = response.bodyText()
        if (response.statusCode !in 200..299) {
            throw BiliHttpException(response.statusCode, "B站接口请求", body.take(160))
        }
        return JSONObject(body)
    }

    private fun cookieHeader(rawCookie: String?): String? =
        normalizeBiliCookieHeader(rawCookie)

    private fun encode(text: String): String = URLEncoder.encode(text, "UTF-8")
}
