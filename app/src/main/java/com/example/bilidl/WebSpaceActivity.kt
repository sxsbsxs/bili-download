package com.example.bilidl

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import org.json.JSONObject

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
        view.setBackgroundColor(0xFFFFFFFF.toInt())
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
