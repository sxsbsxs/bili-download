package com.example.bilidl

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.sxsbsxs.bilivdl.ui.BiliVdlUiKit
import java.util.Locale
import java.util.concurrent.Executors

/**
 * 「我的 B站 - 追番」点开后的极简详情页：封面、标题、数据、简介、分集列表。
 * 单集点击复用主界面的 ACTION_VIEW 解析入口，不额外复制一套播放逻辑。
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class BangumiDetailActivity : ComponentActivity() {
    private val dataExecutor = Executors.newSingleThreadExecutor()
    private val imageExecutor = Executors.newFixedThreadPool(2)
    private val repository by lazy { BiliRepository { SecureCookieStore.load(applicationContext) } }

    private lateinit var toolbar: com.google.android.material.appbar.MaterialToolbar
    private lateinit var body: LinearLayout
    private lateinit var statusText: TextView
    private var loadToken = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val seasonId = intent.getLongExtra(EXTRA_SEASON_ID, 0L)
        val epId = intent.getLongExtra(EXTRA_EP_ID, 0L)
        val titleHint = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        setContentView(buildContent(titleHint))
        loadDetail(seasonId, epId)
    }

    private fun buildContent(titleHint: String): View {
        val root = BiliVdlUiKit.pageRoot(this)
        toolbar = BiliVdlUiKit.toolbar(
            context = this,
            title = titleHint.ifBlank { "番剧详情" },
            onBack = { finish() }
        )
        root.addView(toolbar)

        statusText = TextView(this).apply {
            text = "正在读取番剧详情…"
            textSize = 13f
            setTextColor(color(com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        root.addView(statusText, LinearLayout.LayoutParams(-1, -2))

        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, dp(16), dp(24))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            addView(body, FrameLayout.LayoutParams(-1, -2))
        }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        return root
    }

    private fun loadDetail(seasonId: Long, epId: Long) {
        val token = ++loadToken
        statusText.text = "正在读取番剧详情…"
        statusText.setOnClickListener(null)
        dataExecutor.execute {
            val result = runCatching { repository.getBangumiDetail(seasonId = seasonId, epId = epId) }
            runOnUiThread {
                if (token != loadToken || isFinishing || isDestroyed) return@runOnUiThread
                val detail = result.getOrNull()
                if (detail == null) {
                    val message = result.exceptionOrNull()?.message ?: "网络异常"
                    statusText.text = "番剧详情读取失败：\n$message\n点击这里重试"
                    statusText.setOnClickListener { loadDetail(seasonId, epId) }
                    return@runOnUiThread
                }
                renderDetail(detail)
            }
        }
    }

    private fun renderDetail(detail: BiliBangumiDetail) {
        statusText.visibility = View.GONE
        body.removeAllViews()
        toolbar.title = detail.title

        val coverBox = FrameLayout(this).apply {
            background = rounded(color(com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 10)
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = detail.title + " 封面"
        }
        coverBox.addView(cover, FrameLayout.LayoutParams(-1, -1))
        body.addView(coverBox, LinearLayout.LayoutParams(-1, dp(180)).apply { topMargin = dp(4) })
        loadImage(cover, detail.coverUrl)

        body.addView(TextView(this).apply {
            text = detail.title
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            setPadding(0, dp(12), 0, 0)
        })

        val meta = buildList {
            detail.subtitle.takeIf { it.isNotBlank() }?.let(::add)
            if (detail.views > 0L) add(formatCount(detail.views) + " 播放")
            add("共 " + detail.episodes.size + " 话")
        }.joinToString("  ·  ")
        body.addView(TextView(this).apply {
            text = meta
            textSize = 12f
            setTextColor(color(com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(0, dp(6), 0, 0)
        })

        if (detail.evaluate.isNotBlank()) {
            body.addView(TextView(this).apply {
                text = "简介"
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(color(com.sxsbsxs.bilivdl.ui.R.color.content_primary))
                setPadding(0, dp(16), 0, 0)
            })
            body.addView(TextView(this).apply {
                text = detail.evaluate
                textSize = 13f
                setTextColor(color(com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                setPadding(0, dp(6), 0, 0)
            })
        }

        body.addView(TextView(this).apply {
            text = "选集"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            setPadding(0, dp(16), 0, dp(6))
        })
        if (detail.episodes.isEmpty()) {
            body.addView(TextView(this).apply {
                text = "B站没有返回可播放的集数，可能是地区限制或接口风控。"
                textSize = 12f
                setTextColor(color(com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                setPadding(0, dp(8), 0, dp(8))
            })
            return
        }
        detail.episodes.forEach { episode -> body.addView(buildEpisodeRow(episode)) }
    }

    private fun buildEpisodeRow(episode: BiliBangumiEpisode): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(color(com.sxsbsxs.bilivdl.ui.R.color.surface), 8)
            isClickable = true
            isFocusable = true
            setOnClickListener { openEpisode(episode) }
        }
        val copy = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        copy.addView(TextView(this).apply {
            text = episode.title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(color(com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (episode.longTitle.isNotBlank()) {
            copy.addView(TextView(this).apply {
                text = episode.longTitle
                textSize = 11f
                setTextColor(color(com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(3), 0, 0)
            })
        }
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = "播放 ›"
            textSize = 12f
            setTextColor(color(com.sxsbsxs.bilivdl.ui.R.color.brand))
        })
        return row.also {
            it.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) }
        }
    }

    private fun openEpisode(episode: BiliBangumiEpisode) {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = android.net.Uri.parse(episode.url)
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        startActivity(intent)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun loadImage(view: ImageView, url: String?) {
        if (url.isNullOrBlank()) return
        imageExecutor.execute {
            val bitmap = runCatching { repository.fetchCover(url) }.getOrNull()
            if (bitmap != null) runOnUiThread {
                if (!isFinishing && !isDestroyed) view.setImageBitmap(bitmap)
            }
        }
    }

    private fun formatCount(value: Long): String = when {
        value >= 100_000_000L -> String.format(Locale.US, "%.1f亿", value / 100_000_000.0)
        value >= 10_000L -> String.format(Locale.US, "%.1f万", value / 10_000.0)
        else -> value.toString()
    }

    private fun color(resId: Int): Int = BiliVdlUiKit.color(this, resId)

    private fun rounded(color: Int, radius: Int): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroy() {
        loadToken++
        dataExecutor.shutdownNow()
        imageExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SEASON_ID = "com.example.bilidl.extra.BANGUMI_SEASON_ID"
        const val EXTRA_EP_ID = "com.example.bilidl.extra.BANGUMI_EP_ID"
        const val EXTRA_TITLE = "com.example.bilidl.extra.BANGUMI_TITLE"

        fun intent(context: Context, seasonId: Long, epId: Long, title: String?): Intent =
            Intent(context, BangumiDetailActivity::class.java).apply {
                putExtra(EXTRA_SEASON_ID, seasonId)
                putExtra(EXTRA_EP_ID, epId)
                putExtra(EXTRA_TITLE, title.orEmpty())
            }
    }
}
