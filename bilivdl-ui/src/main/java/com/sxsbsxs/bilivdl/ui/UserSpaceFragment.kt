package com.sxsbsxs.bilivdl.ui

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.fragment.app.Fragment
import java.io.FilterInputStream
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/** HTML-rendered Bilibili creator space; profile, follow and archive APIs remain native. */
class UserSpaceFragment : Fragment() {
    private var webView: WebView? = null
    private var requestToken = 0
    private var page = 0
    private var cursor = ""
    private var hasMore = true
    private var duplicatePageStreak = 0
    private var loading = false
    private var profileLoaded = false
    private var currentProfile: BiliVdlUserSpace? = null
    private var followPending = false
    private var profileAvatarUrl: String? = null
    private val videos = mutableListOf<BiliVdlVideo>()
    private val knownVideoIds = hashSetOf<String>()
    private var statusMessage = ""
    private var statusError = false
    private var toastMessage = ""

    private val host: BiliVdlUiHost
        get() = requireActivity() as? BiliVdlUiHost
            ?: error("Host Activity must implement BiliVdlUiHost")

    private val userMid: Long
        get() = arguments?.getLong(ARG_MID, 0L) ?: 0L

    override fun onCreateView(
        inflater: android.view.LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val view = WebView(requireContext()).apply {
            setBackgroundColor(android.graphics.Color.rgb(246, 247, 248))
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.allowFileAccess = true
            settings.allowContentAccess = false
            settings.setSupportZoom(false)
            settings.builtInZoomControls = false
            settings.displayZoomControls = false
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            addJavascriptInterface(UserSpaceBridge(), "BiliUserSpaceHost")
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView,
                    request: WebResourceRequest
                ): WebResourceResponse? = interceptImageRequest(request)

                override fun onPageFinished(view: WebView, url: String?) {
                    sendState()
                }
            }
        }
        webView = view
        view.loadUrl("file:///android_asset/web/user-space.html")
        return view
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (userMid <= 0L) {
            statusMessage = "用户 UID 无效，无法打开主页"
            statusError = true
            sendState()
        } else {
            refresh()
        }
    }

    fun refreshProfile() = refresh()

    private fun refresh() {
        if (userMid <= 0L) return
        requestToken++
        val token = requestToken
        page = 0
        cursor = ""
        hasMore = true
        duplicatePageStreak = 0
        loading = false
        profileLoaded = false
        profileAvatarUrl = null
        currentProfile = null
        followPending = false
        videos.clear()
        knownVideoIds.clear()
        statusMessage = "正在加载用户资料…"
        statusError = false
        toastMessage = ""
        sendState()

        host.loadUserSpace(userMid) { outcome ->
            if (token != requestToken || webView == null) return@loadUserSpace
            outcome.fold(
                onSuccess = { profile ->
                    profileLoaded = true
                    currentProfile = profile
                    profileAvatarUrl = profile.avatarUrl
                    statusMessage = ""
                    statusError = false
                    sendState()
                    loadVideos(1, token)
                },
                onFailure = { error ->
                    loading = false
                    statusMessage = "用户资料加载失败：${error.message ?: "网络异常"}"
                    statusError = true
                    sendState()
                }
            )
        }
    }

    private fun loadVideos(targetPage: Int, token: Int) {
        if (loading || !hasMore || targetPage <= 0) return
        loading = true
        statusMessage = if (videos.isEmpty()) "正在加载投稿…" else "正在加载更多投稿…"
        statusError = false
        sendState()

        host.loadUserSpaceVideos(userMid, cursor, targetPage) { outcome ->
            if (token != requestToken || webView == null) return@loadUserSpaceVideos
            loading = false
            outcome.fold(
                onSuccess = { result ->
                    val fresh = result.videos.filter { video ->
                        video.bvid.isNotBlank() && knownVideoIds.add(video.bvid)
                    }.map { video ->
                        if (video.authorAvatarUrl.isNullOrBlank() && !profileAvatarUrl.isNullOrBlank()) {
                            video.copy(authorAvatarUrl = profileAvatarUrl)
                        } else video
                    }
                    videos.addAll(fresh)
                    duplicatePageStreak = if (fresh.isEmpty()) duplicatePageStreak + 1 else 0
                    page = result.page
                    cursor = result.nextCursor
                    hasMore = result.hasMore &&
                        cursor.isNotBlank() &&
                        duplicatePageStreak < MAX_DUPLICATE_PAGE_STREAK
                    statusMessage = when {
                        videos.isEmpty() -> "这个用户还没有公开投稿"
                        result.hasMore && duplicatePageStreak >= MAX_DUPLICATE_PAGE_STREAK ->
                            "连续收到重复投稿，已暂停分页；可刷新重试"
                        else -> ""
                    }
                    statusError = false
                    sendState()
                },
                onFailure = { error ->
                    statusMessage = if (videos.isEmpty()) {
                        "投稿加载失败：${error.message ?: "网络异常"}"
                    } else {
                        "加载更多失败：${error.message ?: "网络异常"}"
                    }
                    statusError = true
                    sendState()
                }
            )
        }
    }

    private fun onFollowClicked() {
        val profile = currentProfile ?: return
        if (profile.isSelf || followPending) return
        if (!host.isInteractionReady()) {
            host.requestLogin()
            return
        }
        val follow = !profile.isFollowed
        val token = requestToken
        val targetMid = profile.mid
        followPending = true
        sendState()
        host.modifyUserRelation(targetMid, follow) { result ->
            if (token != requestToken || currentProfile?.mid != targetMid || webView == null) {
                return@modifyUserRelation
            }
            followPending = false
            result.fold(
                onSuccess = {
                    val latest = currentProfile ?: return@fold
                    currentProfile = latest.copy(
                        isFollowed = follow,
                        followerCount = (latest.followerCount + if (follow) 1L else -1L).coerceAtLeast(0L)
                    )
                    toastMessage = if (follow) "已关注 ${profile.name}" else "已取消关注 ${profile.name}"
                    sendState()
                },
                onFailure = { error ->
                    toastMessage = "操作失败：${error.message ?: "请稍后重试"}"
                    sendState()
                }
            )
        }
    }

    private fun sendState() {
        val view = webView ?: return
        val profile = currentProfile
        val profileJson = profile?.let {
            JSONObject().apply {
                put("mid", it.mid.toString())
                put("name", it.name)
                put("avatarUrl", it.avatarUrl.orEmpty())
                put("coverUrl", it.coverUrl.orEmpty())
                put("signature", it.signature)
                put("level", it.level.coerceIn(0, 6))
                put("vipLabel", it.vipLabel)
                put("officialTitle", it.officialTitle)
                put("followerCount", it.followerCount)
                put("followingCount", it.followingCount)
                put("likeCount", it.likeCount)
                put("isFollowed", it.isFollowed)
                put("isSelf", it.isSelf)
            }
        } ?: JSONObject()
        val videosJson = JSONArray()
        videos.forEachIndexed { index, item ->
            videosJson.put(JSONObject().apply {
                put("index", index)
                put("title", item.title)
                put("cover", item.cover)
                put("author", item.author)
                put("duration", item.duration)
                put("bvid", item.bvid)
                put("aid", item.aid)
                put("play", item.play)
                put("danmaku", item.danmaku)
                put("publishTimeText", item.publishTimeText)
            })
        }
        val payload = JSONObject().apply {
            put("profile", profileJson)
            put("videos", videosJson)
            put("status", statusMessage)
            put("statusError", statusError)
            put("loading", loading)
            put("profileLoaded", profileLoaded)
            put("hasMore", hasMore)
            put("followPending", followPending)
            put("loggedIn", host.isInteractionReady())
            put("toast", toastMessage)
        }
        toastMessage = ""
        val script = "window.BiliUserSpace&&window.BiliUserSpace.update(JSON.parse(" +
            JSONObject.quote(payload.toString()) + "));"
        view.post {
            if (webView === view) view.evaluateJavascript(script, null)
        }
    }

    private inner class UserSpaceBridge {
        @JavascriptInterface
        fun action(name: String, value: String) {
            runOnUiThreadSafe {
                when (name) {
                    "back" -> parentFragmentManager.popBackStack()
                    "refresh" -> refresh()
                    "load-more" -> if (!loading && hasMore) loadVideos(page + 1, requestToken)
                    "follow" -> onFollowClicked()
                    "batch-actions" -> currentProfile?.let { host.openUploaderActions(it.mid, it.name) }
                    "open-video" -> {
                        val index = value.toIntOrNull() ?: -1
                        videos.getOrNull(index)?.let(host::openVideo)
                    }
                    "open-login" -> host.requestLogin()
                    else -> Unit
                }
            }
        }
    }

    private fun runOnUiThreadSafe(action: () -> Unit) {
        val activity = activity ?: return
        activity.runOnUiThread {
            if (isAdded && webView != null) action()
        }
    }

    private fun interceptImageRequest(request: WebResourceRequest): WebResourceResponse? {
        val uri = request.url
        val hostName = uri.host.orEmpty().lowercase()
        val isBiliImage = hostName == "hdslb.com" || hostName.endsWith(".hdslb.com") ||
            hostName == "biliimg.com" || hostName.endsWith(".biliimg.com")
        val accept = request.requestHeaders["Accept"].orEmpty()
        if (uri.scheme != "https" || request.method != "GET" || request.isForMainFrame ||
            !isBiliImage || !accept.contains("image", ignoreCase = true)
        ) return null
        val connection = runCatching {
            (URL(uri.toString()).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 8_000
                readTimeout = 12_000
                useCaches = true
                setRequestProperty("Referer", "https://space.bilibili.com/")
                setRequestProperty(
                    "User-Agent",
                    request.requestHeaders["User-Agent"]
                        ?: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
                )
                setRequestProperty("Accept", accept)
                setRequestProperty("Accept-Encoding", "identity")
            }
        }.getOrNull() ?: return null
        return runCatching {
            val statusCode = connection.responseCode
            val input = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            if (input == null) {
                connection.disconnect()
                null
            } else {
                val headers = connection.headerFields.mapNotNull { (key, values) ->
                    if (key.isNullOrBlank() || values.isNullOrEmpty()) null
                    else key to values.joinToString(", ")
                }.toMap()
                val stream = object : FilterInputStream(input) {
                    override fun close() {
                        try { super.close() } finally { connection.disconnect() }
                    }
                }
                WebResourceResponse(
                    connection.contentType?.substringBefore(';') ?: "image/*",
                    "UTF-8",
                    statusCode,
                    connection.responseMessage?.takeIf { it.isNotBlank() } ?: "OK",
                    headers,
                    stream
                )
            }
        }.getOrElse {
            connection.disconnect()
            null
        }
    }

    override fun onDestroyView() {
        requestToken++
        loading = false
        webView?.let { view ->
            view.removeJavascriptInterface("BiliUserSpaceHost")
            view.stopLoading()
            view.loadUrl("about:blank")
            view.destroy()
        }
        webView = null
        videos.clear()
        knownVideoIds.clear()
        currentProfile = null
        followPending = false
        super.onDestroyView()
    }

    companion object {
        private const val ARG_MID = "user_space_mid"
        private const val MAX_DUPLICATE_PAGE_STREAK = 3

        fun newInstance(mid: Long): UserSpaceFragment =
            UserSpaceFragment().apply {
                arguments = Bundle().apply { putLong(ARG_MID, mid) }
            }
    }
}
