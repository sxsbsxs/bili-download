package com.example.bilidl

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity

/**
 * Bilibili-hosted account login. The Activity returns a cookie header only after
 * the WebView reaches a trusted Bilibili first-party page and both SESSDATA and
 * bili_jct are present. MainActivity still verifies the account before saving.
 */
class BiliWebLoginActivity : ComponentActivity() {
    companion object {
        const val EXTRA_COOKIE_HEADER = "bilibili_web_login_cookie_header"
    }

    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar
    private lateinit var status: TextView
    private var completed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(16), 0)
        }
        toolbar.addView(TextView(this).apply {
            text = "‹"
            textSize = 32f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#1F2329"))
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(42), dp(54)))
        toolbar.addView(TextView(this).apply {
            text = "B站账号登录"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#1F2329"))
        }, LinearLayout.LayoutParams(0, dp(54), 1f))
        root.addView(toolbar, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(54)
        ))

        status = TextView(this).apply {
            text = "正在打开 B 站官方登录页面…"
            textSize = 12f
            setTextColor(Color.parseColor("#697386"))
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        root.addView(status, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        progress = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
        }
        root.addView(progress, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(2)
        ))

        webView = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                mediaPlaybackRequiresUserGesture = true
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    safeBrowsingEnabled = true
                }
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    this@BiliWebLoginActivity.progress.progress = newProgress
                    this@BiliWebLoginActivity.progress.visibility =
                        if (newProgress >= 100) View.GONE else View.VISIBLE
                }
            }
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    if (!request.isForMainFrame) return false
                    val url = request.url.toString()
                    if (!url.startsWith("https://", ignoreCase = true)) return true
                    return tryCompleteFromTrustedPage(url)
                }

                @Suppress("DEPRECATION")
                override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                    if (!url.startsWith("https://", ignoreCase = true)) return true
                    return tryCompleteFromTrustedPage(url)
                }

                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    tryCompleteFromTrustedPage(url)
                }

                override fun onReceivedError(
                    view: WebView,
                    request: WebResourceRequest,
                    error: WebResourceError
                ) {
                    super.onReceivedError(view, request, error)
                    if (request.isForMainFrame && !completed) {
                        status.text = "登录页面加载失败，请检查网络后返回重试"
                    }
                }
            }
            loadUrl(BiliWebLoginPolicy.LOGIN_URL)
        }
        root.addView(webView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))
        setContentView(root)
    }

    /**
     * Only a first-party HTTPS landing page may trigger cookie handoff.
     * Cookie values are never displayed, logged, or copied to the clipboard.
     */
    private fun tryCompleteFromTrustedPage(url: String): Boolean {
        if (completed || !BiliWebLoginPolicy.isTrustedCompletionUrl(url)) return false

        val manager = CookieManager.getInstance()
        manager.flush()
        val cookieHeader = BiliWebLoginPolicy.mergeCookieHeaders(
            listOf(
                manager.getCookie("https://www.bilibili.com/"),
                manager.getCookie("https://m.bilibili.com/"),
                manager.getCookie("https://passport.bilibili.com/")
            )
        )
        if (!BiliWebLoginPolicy.hasRequiredLoginCookies(cookieHeader)) {
            status.text = "已返回 B 站页面，请完成登录确认；成功后会自动返回应用"
            return false
        }

        completed = true
        status.text = "登录凭据已取得，正在安全返回应用…"
        // The cookie header now lives only in this Activity result and is
        // encrypted by SecureCookieStore after MainActivity verifies /nav.
        // Remove the duplicate WebView cookie jar so it is not left on disk.
        manager.removeAllCookies {
            manager.flush()
            setResult(
                Activity.RESULT_OK,
                android.content.Intent().putExtra(EXTRA_COOKIE_HEADER, cookieHeader)
            )
            finish()
        }
        return true
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            if (!completed) {
                // A cancelled login must not leave a partial Bilibili session in WebView.
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
            }
            webView.clearHistory()
            webView.clearCache(true)
            webView.clearFormData()
            webView.webChromeClient = null
            webView.webViewClient = WebViewClient()
            (webView.parent as? android.view.ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
