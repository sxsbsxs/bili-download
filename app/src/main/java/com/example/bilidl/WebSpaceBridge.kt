package com.example.bilidl

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * HTML 界面的数据桥：JS 只负责渲染，B站接口、Cookie、风控全部留在 Kotlin 侧。
 * 调用约定：
 *   BiliHost.request(requestId, action, payloadJson)
 * 结果回到：
 *   window.BiliAppReceive(requestId, json)
 *   window.BiliAppError(requestId, message)
 */
internal class WebSpaceBridge(
    private val activity: WebSpaceActivity,
    private val repository: BiliRepository
) {
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var cachedMid = 0L

    @JavascriptInterface
    fun request(requestId: String, action: String, payload: String) {
        worker.execute {
            val outcome = runCatching { handle(action, payload) }
            main.post {
                if (activity.isFinishing) return@post
                outcome.fold(
                    onSuccess = { activity.deliverResult(requestId, it) },
                    onFailure = { activity.deliverError(requestId, it.message ?: "请求失败") }
                )
            }
        }
    }

    private fun handle(action: String, payload: String): String {
        val args = runCatching { JSONObject(payload.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        return when (action) {
            "account" -> accountPayload()
            "home" -> homePayload(midOf(args))
            "section" -> sectionPayload(midOf(args), args.optString("key"))
            "folder" -> folderPayload(args.optLong("fid"))
            "open" -> {
                activity.openInApp(args.optString("url"))
                "{}"
            }
            "bangumi" -> {
                activity.openBangumi(args.optLong("seasonId"), args.optLong("epId"))
                "{}"
            }
            "logout" -> {
                activity.confirmLogoutFromWeb()
                "{}"
            }
            "media" -> mediaPayload(args.optString("url"))
            else -> throw IllegalArgumentException("未知请求：$action")
        }
    }

    private fun midOf(args: JSONObject): Long {
        val mid = args.optLong("mid")
        if (mid > 0L) return mid
        if (cachedMid > 0L) return cachedMid
        val account = repository.getMyAccountProfile()
        cachedMid = account.mid
        return cachedMid
    }

    /** 账号资料：头像、头图、三列数据、等级、签名。 */
    private fun accountPayload(): String {
        val account = repository.getMyAccountProfile()
        cachedMid = account.mid
        val space = runCatching { repository.getUserSpaceProfile(account.mid, enrich = true) }.getOrNull()
        return JSONObject().apply {
            put("mid", account.mid)
            put("name", account.username.ifBlank { "B站用户" })
            put("vip", account.vip)
            put("avatarUrl", space?.avatarUrl ?: account.faceUrl ?: account.avatarUrl.orEmpty())
            put("coverUrl", space?.coverUrl.orEmpty())
            put("signature", space?.signature.orEmpty().ifBlank { account.signature })
            put("level", space?.level ?: 0)
            put("vipLabel", space?.vipLabel.orEmpty())
            put("officialTitle", space?.officialTitle.orEmpty())
            put("followerCount", space?.followerCount ?: 0L)
            put("followingCount", space?.followingCount ?: 0L)
            put("likeCount", space?.likeCount ?: 0L)
        }.toString()
    }

    /** 主页分段：收藏 / 追番 / 最近投币 / 最近点赞 / 视频。 */
    private fun homePayload(mid: Long): String {
        val sections = runCatching { repository.fetchSpaceHomeSections(mid) }.getOrDefault(emptyList())
        return JSONObject().apply {
            put("mid", mid)
            put("sections", JSONArray().apply {
                sections.forEach { put(sectionJson(it)) }
            })
        }.toString()
    }

    private fun sectionPayload(mid: Long, key: String): String {
        val cards = runCatching { repository.fetchSpaceSectionCards(mid, key) }.getOrDefault(emptyList())
        return JSONObject().apply {
            put("key", key)
            put("cards", JSONArray().apply { cards.forEach { put(cardJson(it)) } })
        }.toString()
    }

    private fun folderPayload(fid: Long): String {
        if (fid <= 0L) throw IllegalArgumentException("收藏夹 ID 无效")
        val cards = runCatching { repository.fetchFavoriteFolderContents(fid) }.getOrDefault(emptyList())
        return JSONObject().apply {
            put("fid", fid)
            put("cards", JSONArray().apply { cards.forEach { put(cardJson(it)) } })
        }.toString()
    }

    /** 视频详情：标题、简介、UP 主，用于 HTML 详情页。 */
    private fun mediaPayload(url: String): String {
        if (url.isBlank()) throw IllegalArgumentException("链接为空")
        val video = repository.inspect(url)
        return JSONObject().apply {
            put("bvid", video.bvid.orEmpty())
            put("aid", video.aid)
            put("title", video.title)
            put("coverUrl", video.coverUrl.orEmpty())
            put("desc", video.description)
            put("uploader", video.uploader)
            put("uploaderMid", video.ownerMid)
            put("durationSeconds", video.durationSeconds)
            put("viewCount", video.viewCount)
            put("danmakuCount", video.danmakuCount)
            put("likeCount", video.likeCount)
            put("coinCount", video.coinCount)
            put("favoriteCount", video.favoriteCount)
            put("shareCount", video.shareCount)
            put("tags", JSONArray().apply { video.tags.forEach { put(it) } })
            put("pages", JSONArray().apply {
                video.pages.forEach { page ->
                    put(JSONObject().apply {
                        put("page", page.pageNumber)
                        put("title", page.part)
                        put("cid", page.cid)
                        put("durationSeconds", page.durationSeconds)
                    })
                }
            })
        }.toString()
    }

    private fun sectionJson(section: BiliSpaceSectionData): JSONObject = JSONObject().apply {
        put("key", section.key)
        put("title", section.title)
        put("total", section.total)
        put("cards", JSONArray().apply { section.cards.forEach { put(cardJson(it)) } })
    }

    private fun cardJson(card: BiliSpaceCard): JSONObject = JSONObject().apply {
        put("title", card.title)
        put("subtitle", card.subtitle)
        put("coverUrl", card.coverUrl.orEmpty())
        put("url", card.url)
        put("badge", card.badge)
        put("poster", card.poster)
    }
}
