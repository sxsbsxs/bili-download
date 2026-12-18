package com.example.bilidl

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import org.json.JSONObject
import java.io.FilterInputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * HTML 版「我的 B 站」：页面渲染交给 assets/web，数据仍由 [BiliRepository] 提供。
 * 这样排版可以完全按 bilimiao / B站 的样式写，而下载、播放、登录态继续复用原生实现。
 */
@SuppressLint("SetJavaScriptEnabled")
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class WebSpaceActivity : ComponentActivity() {
    private lateinit var webView: WebView

    private val repository by lazy { BiliRepository { SecureCookieStore.load(applicationContext) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = WebView(this)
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
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
            setSupportZoom(false)
            builtInZoomControls = false
            textZoom = 100
        }
        view.addJavascriptInterface(WebSpaceBridge(this, repository), "BiliHost")
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val url = request.url.toString()
                if (url.startsWith("file://")) return false
                openInApp(url)
                return true
            }

            /**
             * Bilibili 图片 CDN 对 WebView 的直接图片请求可能缺少 Referer。
             * 仅代理已知图片域名的 HTTPS 图片 GET 请求，页面/API 仍走 WebView 原生网络栈。
             */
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
                val acceptsImage = request.requestHeaders["Accept"]
                    ?.contains("image", ignoreCase = true) == true
                if (uri.scheme != "https" || request.method != "GET" ||
                    request.isForMainFrame || !isBiliImageCdn || !acceptsImage
                ) {
                    return super.shouldInterceptRequest(view, request)
                }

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
                        setRequestProperty(
                            "Accept",
                            request.requestHeaders["Accept"] ?: "image/avif,image/webp,image/*,*/*;q=0.8"
                        )
                    }
                }.getOrNull() ?: return null

                return runCatching {
                    val status = connection.responseCode
                    val input = if (status in 200..299) {
                        connection.inputStream
                    } else {
                        connection.errorStream
                    }
                    if (input == null) {
                        connection.disconnect()
                        null
                    } else {
                        val responseHeaders = connection.headerFields
                            .mapNotNull { (key, value) ->
                                if (key.isNullOrBlank() || value.isNullOrEmpty()) null
                                else key to value.joinToString(", ")
                            }
                            .toMap()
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
                            responseHeaders,
                            managedStream
                        )
                    }
                }.getOrElse {
                    connection.disconnect()
                    null
                }
            }
        }
        setContentView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        view.loadUrl("file:///android_asset/web/index.html")
    }

    fun deliverResult(requestId: String, json: String) {
        val script = "window.BiliAppReceive && window.BiliAppReceive(" +
            "${JSONObject.quote(requestId)}, ${JSONObject.quote(json)});"
        webView.evaluateJavascript(script, null)
    }

    fun deliverError(requestId: String, message: String) {
        val script = "window.BiliAppError && window.BiliAppError(" +
            "${JSONObject.quote(requestId)}, ${JSONObject.quote(message)});"
        webView.evaluateJavascript(script, null)
    }

    fun openInApp(url: String) {
        if (url.isBlank()) return
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(url)
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        startActivity(intent)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    fun openBangumi(seasonId: Long, epId: Long) {
        if (seasonId <= 0L && epId <= 0L) return
        startActivity(
            Intent(this, BangumiDetailActivity::class.java)
                .putExtra(BangumiDetailActivity.EXTRA_SEASON_ID, seasonId)
                .putExtra(BangumiDetailActivity.EXTRA_EP_ID, epId)
        )
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    fun confirmLogoutFromWeb() {
        setResult(
            RESULT_OK,
            Intent().putExtra(AccountCenterActivity.EXTRA_LOGOUT, true)
        )
        finish()
    }

    @Deprecated("WebView 需要自己处理返回栈")
    override fun onBackPressed() {
        webView.evaluateJavascript(
            "(function(){try{return window.BiliHandleBack?window.BiliHandleBack():false}" +
                "catch(e){return false}})()"
        ) { value ->
            if (value == "true") return@evaluateJavascript
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        webView.removeJavascriptInterface("BiliHost")
        webView.destroy()
        super.onDestroy()
    }
}
