package com.example.bilidl

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import com.sxsbsxs.bilivdl.ui.BiliVdlAccount
import com.sxsbsxs.bilivdl.ui.BiliVdlDownloadTask
import com.sxsbsxs.bilivdl.ui.BiliVdlSettings
import com.sxsbsxs.bilivdl.ui.BiliVdlUiHost
import com.sxsbsxs.bilivdl.ui.BiliVdlVideo
import org.json.JSONArray
import org.json.JSONObject

/**
 * The app's visible tab shell. HTML owns navigation, layout and interaction;
 * the existing host continues to own Bilibili APIs, downloads, account and media.
 */
@androidx.media3.common.util.UnstableApi
class HtmlAppFragment : Fragment() {
    private var webView: WebView? = null
    private var pageReady = false
    private var pendingTab: Int? = null
    private var pendingSharedLink: String? = null
    @Volatile private var searchExpanded = false

    private val host: BiliVdlUiHost
        get() = requireActivity() as? BiliVdlUiHost
            ?: error("Host Activity must implement BiliVdlUiHost")

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreateView(
        inflater: android.view.LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): android.view.View {
        val view = WebView(requireContext())
        webView = view
        val isNightMode = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        view.setBackgroundColor(
            if (isNightMode) android.graphics.Color.rgb(21, 22, 25)
            else android.graphics.Color.rgb(245, 246, 248)
        )
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = 100
        }
        view.addJavascriptInterface(HtmlBridge(this), "BiliHost")
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val uri = request.url
                if (uri.scheme == "file" && uri.host == null) return false
                if (uri.scheme == "https" &&
                    (uri.host == "bilibili.com" || uri.host?.endsWith(".bilibili.com") == true ||
                        uri.host == "b23.tv" || uri.host == "bili2233.cn")
                ) {
                    host.openVideo(
                        BiliVdlVideo(
                            title = uri.toString(),
                            cover = "",
                            author = "",
                            play = "",
                            duration = "",
                            bvid = "",
                            aid = 0L,
                            targetUrl = uri.toString()
                        )
                    )
                    return true
                }
                if (uri.scheme == "https") {
                    startActivity(Intent(Intent.ACTION_VIEW, uri))
                    return true
                }
                return true
            }

            /** Use the same Bilibili image-CDN Referer policy as the personal-space WebView. */
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? {
                val uri = request.url
                val host = uri.host.orEmpty().lowercase()
                val isBiliImageCdn = host == "hdslb.com" ||
                    host.endsWith(".hdslb.com") ||
                    host == "biliimg.com" ||
                    host.endsWith(".biliimg.com")
                val accept = request.requestHeaders["Accept"].orEmpty()
                if (uri.scheme != "https" || request.method != "GET" ||
                    request.isForMainFrame || !isBiliImageCdn ||
                    !accept.contains("image", ignoreCase = true)
                ) {
                    return super.shouldInterceptRequest(view, request)
                }

                val connection = runCatching {
                    (URL(uri.toString()).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 8_000
                        readTimeout = 12_000
                        useCaches = true
                        setRequestProperty("Referer", "https://www.bilibili.com/")
                        setRequestProperty(
                            "User-Agent",
                            request.requestHeaders["User-Agent"]
                                ?: "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
                        )
                        setRequestProperty(
                            "Accept",
                            accept
                        )
                        setRequestProperty("Accept-Encoding", "identity")
                    }
                }.getOrNull() ?: return null

                return runCatching {
                    val status = connection.responseCode
                    val input = if (status in 200..299) connection.inputStream else connection.errorStream
                    if (input == null) {
                        connection.disconnect()
                        null
                    } else {
                        val headers = connection.headerFields.mapNotNull { (key, values) ->
                            if (key.isNullOrBlank() || values.isNullOrEmpty()) null
                            else key to values.joinToString(", ")
                        }.toMap()
                        val managedStream = object : FilterInputStream(input) {
                            override fun close() {
                                try {
                                    super.close()
                                } finally {
                                    connection.disconnect()
                                }
                            }
                        }
                        WebResourceResponse(
                            connection.contentType?.substringBefore(';') ?: "image/*",
                            "UTF-8",
                            status,
                            connection.responseMessage?.takeIf { it.isNotBlank() } ?: "OK",
                            headers,
                            managedStream
                        )
                    }
                }.getOrElse {
                    connection.disconnect()
                    null
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                pageReady = true
                pendingTab?.let {
                    selectTab(it)
                    pendingTab = null
                }
                pendingSharedLink?.let {
                    submitSharedLink(it)
                    pendingSharedLink = null
                }
            }
        }
        view.loadUrl("file:///android_asset/web/app.html")
        return view
    }

    fun selectTab(index: Int) {
        val safe = index.coerceIn(0, 2)
        val current = webView
        if (!pageReady || current == null) {
            pendingTab = safe
            return
        }
        current.evaluateJavascript("window.BiliHtmlSelectTab && window.BiliHtmlSelectTab($safe);", null)
    }

    fun openSearch() {
        webView?.evaluateJavascript("window.BiliHtmlOpenSearch && window.BiliHtmlOpenSearch();", null)
    }

    fun refreshProfile() {
        webView?.evaluateJavascript("window.BiliHtmlRefreshProfile && window.BiliHtmlRefreshProfile();", null)
    }

    fun refreshTasks() {
        webView?.evaluateJavascript("window.BiliHtmlRefreshDownloads && window.BiliHtmlRefreshDownloads();", null)
    }

    fun submitSharedLink(value: String) {
        val clean = value.trim()
        if (clean.isEmpty()) return
        if (!pageReady || webView == null) {
            pendingSharedLink = clean
            return
        }
        webView?.evaluateJavascript(
            "window.BiliHtmlSubmitSharedLink && window.BiliHtmlSubmitSharedLink(${JSONObject.quote(clean)});",
            null
        )
    }

    fun collapseSearchIfExpanded(): Boolean {
        if (!searchExpanded) return false
        searchExpanded = false
        webView?.evaluateJavascript("window.BiliHtmlCloseSearch && window.BiliHtmlCloseSearch();", null)
        return true
    }

    private fun markSearchExpanded(expanded: Boolean) {
        searchExpanded = expanded
    }

    override fun onDestroyView() {
        pageReady = false
        searchExpanded = false
        webView?.apply {
            removeJavascriptInterface("BiliHost")
            stopLoading()
            loadUrl("about:blank")
            clearHistory()
            destroy()
        }
        webView = null
        super.onDestroyView()
    }

    private fun receive(requestId: String, result: JSONObject? = null, error: String? = null) {
        val view = webView ?: return
        val json = (result ?: JSONObject()).toString()
        val script = if (error == null) {
            "window.BiliHtmlReceive && window.BiliHtmlReceive(${JSONObject.quote(requestId)}, ${JSONObject.quote(json)});"
        } else {
            "window.BiliHtmlError && window.BiliHtmlError(${JSONObject.quote(requestId)}, ${JSONObject.quote(error)});"
        }
        view.post { if (webView === view) view.evaluateJavascript(script, null) }
    }

    inner class HtmlBridge(private val fragment: HtmlAppFragment) {
        @JavascriptInterface
        fun setSearchExpanded(expanded: Boolean) {
            fragment.markSearchExpanded(expanded)
        }

        @JavascriptInterface
        fun request(requestId: String, action: String, payload: String) {
            val args = runCatching { JSONObject(payload.ifBlank { "{}" }) }
                .getOrDefault(JSONObject())
            val activity = fragment.activity ?: return
            activity.runOnUiThread {
                if (!fragment.isAdded) return@runOnUiThread
                runCatching {
                    when (action) {
                        "tab_selected" -> {
                            (activity as? MainActivity)?.persistHtmlTabSelection(
                                args.optInt("index", 0).coerceIn(0, 2)
                            )
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "home" -> loadHome(requestId, args)
                        "search" -> search(requestId, args)
                        "downloads" -> loadDownloads(requestId)
                        "read_clipboard" -> {
                            val clipboard = activity.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                as? android.content.ClipboardManager
                            val clip = clipboard?.primaryClip
                            val text = if (clip != null && clip.itemCount > 0) {
                                clip.getItemAt(0).coerceToText(activity)?.toString().orEmpty()
                            } else ""
                            receive(requestId, JSONObject().put("text", text))
                        }
                        "search_history" -> host.loadSearchHistory { history ->
                            receive(requestId, JSONObject().put("items", JSONArray(history)))
                        }
                        "save_search_history" -> {
                            val query = args.optString("query").trim()
                            if (query.isNotBlank()) host.saveSearchHistory(query)
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "clear_search_history" -> {
                            host.clearSearchHistory()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "account" -> loadAccount(requestId)
                        "setting" -> updateSetting(requestId, args)
                        "open_video" -> {
                            host.openVideo(videoFromJson(args))
                            receive(requestId, JSONObject().put("opened", true))
                        }
                        "task_action" -> taskAction(requestId, args)
                        "clear_completed" -> {
                            host.clearCompletedDownloads()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "retry_failed" -> {
                            host.retryFailedDownloads()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "clear_history" -> {
                            host.clearDownloadHistory()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "login" -> {
                            host.requestLogin()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "logout" -> {
                            host.requestLogout()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "account_center" -> {
                            host.openAccountCenter()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "choose_directory" -> {
                            host.chooseDownloadDirectory()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "repository" -> {
                            host.openRepository()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "check_updates" -> {
                            host.checkForUpdates()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "clear_cache" -> {
                            host.clearTemporaryCache()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "local_resources" -> {
                            host.openLocalResourceCenter()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        "open_search" -> {
                            host.openSearchPage()
                            receive(requestId, JSONObject().put("ok", true))
                        }
                        else -> receive(requestId, error = "不支持的操作：$action")
                    }
                }.onFailure {
                    receive(requestId, error = it.message ?: "操作失败")
                }
            }
        }

        private fun loadHome(requestId: String, args: JSONObject) {
            val page = args.optInt("page", 1).coerceAtLeast(1)
            val channel = args.optString("channel", "recommend")
            val callback: (Result<List<BiliVdlVideo>>) -> Unit = { outcome ->
                outcome.fold(
                    onSuccess = { videos ->
                        receive(requestId, JSONObject().apply {
                            put("videos", JSONArray().apply { videos.forEach { put(videoJson(it)) } })
                            put("page", page)
                            put("channel", channel)
                            put("hasMore", (channel == "recommend" || channel == "popular") && videos.size >= 20)
                        })
                    },
                    onFailure = { receive(requestId, error = it.message ?: "视频加载失败") }
                )
            }
            when (channel) {
                "popular" -> host.loadPopular(page, callback)
                "recommend" -> host.loadRecommend(page, callback)
                else -> {
                    val rid = channel.removePrefix("rid:").toIntOrNull()
                    if (rid == null || rid <= 0) {
                        receive(requestId, error = "视频分区无效")
                    } else {
                        host.loadRanking(rid, callback)
                    }
                }
            }
        }

        private fun search(requestId: String, args: JSONObject) {
            val query = args.optString("query").trim()
            if (query.isEmpty()) {
                receive(requestId, error = "请输入搜索内容")
                return
            }
            host.searchVideos(
                query,
                args.optInt("page", 1).coerceAtLeast(1),
                args.optString("category", "video"),
                args.optString("order", "totalrank"),
                args.optInt("duration", 0).coerceIn(0, 4)
            ) { outcome ->
                outcome.fold(
                    onSuccess = { videos ->
                        receive(requestId, JSONObject().apply {
                            put("videos", JSONArray().apply { videos.forEach { put(videoJson(it)) } })
                            put("page", args.optInt("page", 1))
                            put("hasMore", videos.size >= 20)
                        })
                    },
                    onFailure = { receive(requestId, error = it.message ?: "搜索失败") }
                )
            }
        }

        private fun loadDownloads(requestId: String) {
            host.loadDownloadTasks { tasks ->
                receive(requestId, JSONObject().put("tasks", JSONArray().apply {
                    tasks.forEach { put(taskJson(it)) }
                }))
            }
        }

        private fun loadAccount(requestId: String) {
            host.loadAccount { account ->
                host.loadSettings { settings ->
                    receive(requestId, JSONObject().apply {
                        put("account", accountJson(account))
                        put("settings", settingsJson(settings))
                    })
                }
            }
        }

        private fun updateSetting(requestId: String, args: JSONObject) {
            val key = args.optString("key")
            if (key.isBlank() || !args.has("value")) {
                receive(requestId, error = "设置参数不完整")
                return
            }
            val raw = args.opt("value")
            val value: Any = when (raw) {
                is Boolean -> raw
                is Int -> raw
                is Long -> raw.toInt()
                is Double -> raw.toInt()
                is String -> raw
                else -> {
                    receive(requestId, error = "不支持的设置值")
                    return
                }
            }
            host.updateSetting(key, value)
            receive(requestId, JSONObject().put("ok", true).put("key", key).put("value", value))
        }

        private fun taskAction(requestId: String, args: JSONObject) {
            val id = args.optString("id")
            val action = args.optString("action")
            if (id.isBlank()) {
                receive(requestId, error = "下载任务 ID 无效")
                return
            }
            when (action) {
                "pause" -> host.pauseDownload(id)
                "resume" -> host.resumeDownload(id)
                "cancel" -> host.cancelDownload(id)
                "delete" -> host.deleteDownload(id, args.optBoolean("deleteFile", false))
                "open" -> host.openDownloadedTask(id)
                "share" -> host.shareDownloadedTask(id)
                "details" -> host.openDownloadDetails(id)
                "reparse" -> host.reparseDownload(id)
                else -> {
                    receive(requestId, error = "未知下载任务操作")
                    return
                }
            }
            receive(requestId, JSONObject().put("ok", true))
        }
    }

    private fun videoFromJson(json: JSONObject) = BiliVdlVideo(
        title = json.optString("title", "Bilibili 视频"),
        cover = json.optString("cover"),
        author = json.optString("author"),
        play = json.optString("play"),
        duration = json.optString("duration"),
        bvid = json.optString("bvid"),
        aid = json.optLong("aid"),
        description = json.optString("description"),
        authorMid = json.optLong("authorMid"),
        targetUrl = json.optString("targetUrl").takeIf { it.isNotBlank() },
        kindLabel = json.optString("kindLabel", "视频")
    )

    private fun videoJson(video: BiliVdlVideo) = JSONObject().apply {
        put("title", video.title)
        put("cover", video.cover)
        put("author", video.author)
        put("play", video.play)
        put("duration", video.duration)
        put("bvid", video.bvid)
        put("aid", video.aid)
        put("description", video.description)
        put("authorMid", video.authorMid)
        put("authorAvatarUrl", video.authorAvatarUrl.orEmpty())
        put("targetUrl", video.targetUrl.orEmpty())
        put("kindLabel", video.kindLabel)
        put("danmaku", video.danmaku)
        put("viewCount", video.viewCountText)
        put("danmakuCount", video.danmakuCountText)
        put("likeCount", video.likeCountText)
        put("publishTime", video.publishTimeText)
    }

    private fun taskJson(task: BiliVdlDownloadTask) = JSONObject().apply {
        put("id", task.id)
        put("title", task.title)
        put("quality", task.quality)
        put("status", task.status)
        put("progress", task.progress)
        put("detail", task.detail)
        put("cover", task.coverUrl.orEmpty())
        put("uploader", task.uploader)
        put("durationSeconds", task.durationSeconds)
        put("size", task.sizeText)
        put("mimeType", task.mimeType)
        put("speed", task.speedBytesPerSec)
        put("downloadedBytes", task.downloadedBytes)
        put("totalBytes", task.totalBytes)
        put("outputBytes", task.outputSizeBytes)
        put("completedAt", task.completedAtMillis)
        put("saved", !task.savedUri.isNullOrBlank())
    }

    private fun accountJson(account: BiliVdlAccount) = JSONObject().apply {
        put("name", account.name)
        put("status", account.status)
        put("loggedIn", account.loggedIn)
        put("avatar", account.avatarUrl.orEmpty())
        put("signature", account.signature)
        put("mid", account.mid)
    }

    private fun settingsJson(settings: BiliVdlSettings) = JSONObject().apply {
        put("qualityIndex", settings.qualityIndex)
        put("wifiOnly", settings.wifiOnly)
        put("downloadPath", settings.downloadPath)
        put("concurrencyIndex", settings.concurrencyIndex)
        put("autoCheckUpdate", settings.autoCheckUpdate)
        put("batchQualityMismatchIndex", settings.batchQualityMismatchIndex)
        put("downloadSourceMode", settings.downloadSourceMode)
        put("downloadSourceHost", settings.downloadSourceHost)
        put("downloadSourcePresets", JSONArray(settings.downloadSourcePresets))
        put("autoRefreshExpiredUrls", settings.autoRefreshExpiredUrls)
        put("downloadRetryCount", settings.downloadRetryCount)
        put("videoNameTemplate", settings.videoNameTemplate)
        put("audioNameTemplate", settings.audioNameTemplate)
        put("mixedNameTemplate", settings.mixedNameTemplate)
        put("duplicateFilePolicyIndex", settings.duplicateFilePolicyIndex)
        put("preferredVideoCodecIndex", settings.preferredVideoCodecIndex)
        put("defaultDownloadCover", settings.defaultDownloadCover)
        put("defaultDownloadDanmaku", settings.defaultDownloadDanmaku)
        put("defaultDownloadSubtitles", settings.defaultDownloadSubtitles)
        put("mp4OutputExtension", settings.mp4OutputExtension)
        put("flvOutputExtension", settings.flvOutputExtension)
    }
}
