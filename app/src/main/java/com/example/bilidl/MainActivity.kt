package com.example.bilidl

import com.sxsbsxs.bilivdl.ui.biliVdlAlertDialogBuilder
import androidx.fragment.app.FragmentActivity
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.sxsbsxs.bilivdl.ui.BiliVdlUiKit
import com.sxsbsxs.bilivdl.ui.BiliVdlAccount
import com.sxsbsxs.bilivdl.ui.BiliVdlDownloadTask
import com.sxsbsxs.bilivdl.ui.BiliVdlUiHost
import com.sxsbsxs.bilivdl.ui.BiliVdlVideo
import com.sxsbsxs.bilivdl.ui.HomeFragment
import com.sxsbsxs.bilivdl.ui.DownloadsFragment
import com.sxsbsxs.bilivdl.ui.ProfileFragment
import com.sxsbsxs.bilivdl.ui.DiscoverFragment
import com.sxsbsxs.bilivdl.ui.CommentAdapter
import com.sxsbsxs.bilivdl.ui.BiliVdlComment
import com.sxsbsxs.bilivdl.ui.BiliVdlDanmaku
import com.sxsbsxs.bilivdl.ui.BiliVdlSettings
import com.sxsbsxs.bilivdl.ui.BiliVdlUserSpace
import com.sxsbsxs.bilivdl.ui.BiliVdlUserSpaceVideosPage
import com.sxsbsxs.bilivdl.ui.UserSpaceFragment
import com.sxsbsxs.bilivdl.ui.BiliPlayerGestureView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.common.util.UnstableApi
import androidx.appcompat.app.AlertDialog
import android.os.Build
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.documentfile.provider.DocumentFile
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import android.content.ClipboardManager
import android.content.ClipData
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.media.AudioManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.io.IOException
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.bumptech.glide.Glide
import org.json.JSONArray
import org.json.JSONObject
import com.example.bilidl.data.local.entity.DownloadTaskEntity
import com.example.bilidl.data.local.entity.DownloadTaskStatus
import com.example.bilidl.data.repository.DownloadTaskRecoveryAction
import com.example.bilidl.data.repository.DownloadTaskRecoveryPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.FilterInputStream
import java.net.HttpURLConnection
import java.net.URL
import android.util.Base64
import java.io.ByteArrayOutputStream

/*
 * ===== 给后端开发者（GPT）的说明 =====
 * 本文件只负责界面。网络/解析/下载/登录逻辑请写在别的文件里，然后在下面
 * “交给后端实现”区域的函数中调用。所有 public 函数可在任意线程调用。
 * 当前文件仅包含 UI；解析、下载、扫码登录和文件访问仍需由业务层实现。
 *
 * 首页：   showVideo(title, uploader, cover, meta) / showError(msg)
 * 下载页： addDownload(id,title,cover) / updateDownload(id,progress,info)
 *          setDownloadState(id,state,info) / finishDownload(id,sizeText)
 *          failDownload(id,reason) / removeDownload(id)
 *          状态常量 ST_DOWNLOADING / ST_WAITING / ST_PAUSED / ST_FAILED / ST_DONE
 * 登录页： showQrCode(bitmap, session.url, session.key) / setQrStatus(msg,isError) / showQrExpired()
 *          loginSuccess(name,avatar,vip) / loginFailed(msg) / logoutDone()
 * 设置：   值保存在 SharedPreferences("ui")，键：quality(Int 0..4 =自动/1080/720/480/360)
 *          concurrent(Int 0..9 =1/2/3/5/8/16/32/64/128/256) wifi_only danmaku audio_only notify(Boolean)
 *          变化时会回调 onSettingChanged(key, value)
 */
@UnstableApi
class MainActivity : FragmentActivity(), BiliVdlUiHost {

    private val downloadsViewModel: DownloadsViewModel by viewModels()

    companion object {
        private const val DOWNLOAD_TAG = "bilidl-download"
        private const val APP_REPOSITORY_URL = "https://github.com/sxsbsxs/bili-download"
        private const val APP_RELEASES_URL = "https://github.com/sxsbsxs/bili-download/releases"
        private const val PREF_PENDING_UPDATE_FILE = "pending_update_file"
        private const val STATE_SELECTED_TAB = "ui.selected_tab"
        const val ST_DOWNLOADING = DownloadTaskStatus.RUNNING
        const val ST_WAITING = DownloadTaskStatus.QUEUED
        const val ST_PAUSED = DownloadTaskStatus.PAUSED
        const val ST_FAILED = DownloadTaskStatus.FAILED
        const val ST_DONE = DownloadTaskStatus.COMPLETED
    }

    // ===================== 搜索、详情与播放 =====================
    private fun onParseClicked(text: String) {
        searchRequestToken++
        searchLoading = false
        detailLoadToken++
        setBusy(parseBtn, true)
        parseBtn.text = "正在打开…"
        backgroundExecutor.execute {
            try {
                val video = BiliRepository { SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this) }.inspect(text)
                runOnUiThread {
                    setBusy(parseBtn, false)
                    parseBtn.text = "搜索"
                    parsedVideo = video
                    selectedQualityId = preferredQualityId(video.qualities)
                    showVideoDetail(video, null)
                }
            } catch (error: Exception) {
                showError(error.message ?: "打开视频失败，请检查网络后重试")
            }
        }
    }

    private fun runHomeSearch() {
        val query = input.text.toString().trim()
        if (query.isBlank()) {
            say("输入视频标题、UP主或关键词开始搜索", sub)
            input.requestFocus()
            return
        }
        when (val target = BiliLinkParser.parseTarget(query)) {
            is BiliLinkTarget.Video -> onParseClicked(target.url)
            is BiliLinkTarget.Uploader -> showUploaderActions(target.mid, "UP 主")
            is BiliLinkTarget.Collection -> showCollectionBatchPicker(
                target.mid,
                BiliCreatorCollection(
                    id = target.id,
                    title = if (target.isSeries) "系列 ${target.id}" else "合集 ${target.id}",
                    description = "",
                    coverUrl = null,
                    videoCount = 0L,
                    isSeries = target.isSeries
                )
            )
            null -> startVideoSearch(query, true)
        }
    }

    private fun loadHomeFeed(reset: Boolean) {
        if (!reset && searchLoading) return
        if (reset) {
            searchRequestToken++
            searchLoading = false
            setBusy(parseBtn, false)
            parseBtn.text = "搜索"
            searchKeyword = ""
            searchPage = 1
            searchSortContainer.visibility = View.GONE
            feedSectionTitle.text = "热门推荐"
            searchResults.clear()
            canLoadMoreSearch = true
            renderSearchResults()
        } else if (!canLoadMoreSearch) {
            return
        }
        val requestedPage = if (reset) 1 else searchPage + 1
        searchPage = requestedPage
        searchLoading = true
        val requestToken = ++searchRequestToken
        say(if (reset) "正在加载热门视频…" else "正在加载更多热门视频…", sub)
        renderSearchResults()
        backgroundExecutor.execute {
            try {
                val results = BiliRepository { SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this) }
                    .getPopularVideos(requestedPage, 20)
                runOnUiThread {
                    if (requestToken != searchRequestToken || isFinishing) return@runOnUiThread
                    searchLoading = false
                    if (reset) searchResults.clear()
                    val known = searchResults.mapTo(HashSet()) { it.bvid }
                    results.filter { known.add(it.bvid) }.forEach(searchResults::add)
                    canLoadMoreSearch = results.size >= 20
                    renderSearchResults()
                    say("热门视频 · " + searchResults.size + " 个", sub)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (requestToken != searchRequestToken || isFinishing) return@runOnUiThread
                    searchLoading = false
                    canLoadMoreSearch = false
                    say(error.message ?: "热门视频加载失败", err)
                    renderSearchResults()
                }
            }
        }
    }
    private fun startVideoSearch(query: String, reset: Boolean) {
        if (!reset && searchLoading) return
        if (reset) {
            searchRequestToken++
            searchLoading = false
            searchKeyword = query
            searchPage = 1
            searchSortContainer.visibility = View.VISIBLE
            feedSectionTitle.text = "搜索结果"
            searchResults.clear()
            canLoadMoreSearch = true
            renderSearchResults()
        } else if (!canLoadMoreSearch || searchKeyword.isBlank()) {
            return
        }

        val requestedPage = if (reset) 1 else searchPage + 1
        searchPage = requestedPage
        searchLoading = true
        val requestToken = ++searchRequestToken
        setBusy(parseBtn, true)
        parseBtn.text = "搜索中…"
        say(if (reset) "正在搜索 B 站视频…" else "正在加载更多视频…", sub)

        backgroundExecutor.execute {
            try {
                val results = BiliRepository { SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this) }
                    .searchVideos(query, requestedPage, searchOrder)
                runOnUiThread {
                    if (requestToken != searchRequestToken || isFinishing) return@runOnUiThread
                    searchLoading = false
                    setBusy(parseBtn, false)
                    parseBtn.text = "搜索"
                    if (reset) searchResults.clear()
                    val known = searchResults.mapTo(HashSet()) { it.bvid }
                    results.filter { known.add(it.bvid) }.forEach(searchResults::add)
                    canLoadMoreSearch = results.size >= 20
                    renderSearchResults()
                    if (searchResults.isEmpty()) {
                        say("没有找到相关视频，换个关键词试试", sub)
                    } else {
                        say("找到 " + searchResults.size + " 个视频", sub)
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (requestToken != searchRequestToken || isFinishing) return@runOnUiThread
                    searchLoading = false
                    setBusy(parseBtn, false)
                    parseBtn.text = "搜索"
                    canLoadMoreSearch = false
                    say(error.message ?: "搜索失败，请稍后重试", err)
                    renderSearchResults()
                }
            }
        }
    }

    private fun renderSearchResults() {
        if (!::resultGrid.isInitialized) return
        resultGrid.removeAllViews()
        if (searchResults.isEmpty()) {
            resultGrid.addView(TextView(this).apply {
                text = if (searchLoading) "正在加载视频…" else if (searchKeyword.isBlank()) "正在准备热门视频…" else "没有找到视频，换个关键词试试"
                textSize = 14f
                setTextColor(sub)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(32), dp(12), dp(32))
            }, LinearLayout.LayoutParams(match, wrap))
            loadMoreButton.visibility = View.GONE
            return
        }

        searchResults.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
            }
            pair.forEachIndexed { index, item ->
                val params = LinearLayout.LayoutParams(0, wrap, 1f).apply {
                    if (index == 0) rightMargin = dp(8) else leftMargin = dp(8)
                }
                row.addView(buildSearchCard(item), params)
            }
            if (pair.size == 1) {
                row.addView(View(this), LinearLayout.LayoutParams(0, wrap, 1f).apply {
                    leftMargin = dp(8)
                })
            }
            resultGrid.addView(row, LinearLayout.LayoutParams(match, wrap).apply {
                bottomMargin = dp(12)
            })
        }
        loadMoreButton.visibility = if (canLoadMoreSearch) View.VISIBLE else View.GONE
        loadMoreButton.text = if (searchLoading) "正在加载更多…" else "继续上滑，自动加载更多"
        loadMoreButton.isEnabled = false
    }

    private fun buildSearchCard(item: BiliSearchVideo): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 13, BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            clipToOutline = true
            elevation = dp(1).toFloat()
            isFocusable = true
            val ripple = android.util.TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
                foreground = getDrawable(ripple.resourceId)
            }
        }
        val imageFrame = FrameLayout(this)
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = shape(field, 0)
            tag = item.coverUrl
        }
        imageFrame.addView(cover, FrameLayout.LayoutParams(match, dp(100)))
        val duration = TextView(this).apply {
            text = item.duration.ifBlank { "--:--" }
            textSize = 12f
            setTextColor(Color.WHITE)
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = shape(Color.parseColor("#B8000000"), 5)
        }
        imageFrame.addView(duration, FrameLayout.LayoutParams(wrap, wrap, Gravity.END or Gravity.BOTTOM).apply {
            rightMargin = dp(8)
            bottomMargin = dp(8)
        })
        root.addView(imageFrame, LinearLayout.LayoutParams(match, dp(100)))

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(12))
        }
        body.addView(TextView(this).apply {
            text = item.title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.08f)
        }, LinearLayout.LayoutParams(match, wrap))
        val authorRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        val authorAvatar = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = circle(pinkLight)
        }
        Glide.with(this).clear(authorAvatar)
        val authorAvatarUrl = item.authorAvatarUrl?.trim().orEmpty()
        if (authorAvatarUrl.isBlank()) {
            authorAvatar.setImageResource(com.sxsbsxs.bilivdl.ui.R.drawable.ic_account_placeholder)
        } else {
            val normalizedAvatar = when {
                authorAvatarUrl.startsWith("//") -> "https:" + authorAvatarUrl
                authorAvatarUrl.startsWith("http://", true) -> "https://" + authorAvatarUrl.substringAfter("://")
                else -> authorAvatarUrl
            }
            val avatarRequest = com.bumptech.glide.load.model.GlideUrl(
                normalizedAvatar,
                com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://www.bilibili.com/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
                    .build()
            )
            Glide.with(this)
                .load(avatarRequest)
                .circleCrop()
                .placeholder(com.sxsbsxs.bilivdl.ui.R.drawable.ic_account_placeholder)
                .error(com.sxsbsxs.bilivdl.ui.R.drawable.ic_account_placeholder)
                .into(authorAvatar)
        }
        authorAvatar.setOnClickListener { openUserSpacePage(item.authorMid) }
        authorAvatar.isClickable = item.authorMid > 0L
        authorRow.addView(authorAvatar, LinearLayout.LayoutParams(dp(22), dp(22)))
        authorRow.addView(TextView(this).apply {
            text = item.author
            textSize = 12f
            setTextColor(sub)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), 0, 0, 0)
            isClickable = item.authorMid > 0L
            setOnClickListener { openUserSpacePage(item.authorMid) }
        }, LinearLayout.LayoutParams(0, wrap, 1f))
        body.addView(authorRow, LinearLayout.LayoutParams(match, wrap))
        body.addView(TextView(this).apply {
            text = "播放 " + formatCount(item.viewCount) + "  ·  弹幕 " + formatCount(item.danmakuCount)
            textSize = 12f
            setTextColor(sub)
            maxLines = 1
            setPadding(0, dp(4), 0, 0)
        }, LinearLayout.LayoutParams(match, wrap))
        root.addView(body, LinearLayout.LayoutParams(match, wrap))
        root.setOnClickListener { onSearchItemClicked(item) }
        cover.contentDescription = "视频封面"
        cover.setImageResource(com.sxsbsxs.bilivdl.ui.R.drawable.ic_video_placeholder)
        val coverUrl = BiliCoverUrlPolicy.normalize(item.coverUrl)
        if (!coverUrl.isNullOrBlank()) {
            val coverRequest = com.bumptech.glide.load.model.GlideUrl(
                coverUrl,
                com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://www.bilibili.com/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
                    .build()
            )
            Glide.with(this)
                .load(coverRequest)
                .centerCrop()
                .placeholder(com.sxsbsxs.bilivdl.ui.R.drawable.ic_video_placeholder)
                .error(com.sxsbsxs.bilivdl.ui.R.drawable.ic_video_placeholder)
                .into(cover)
        }
        return root
    }

    private fun onSearchItemClicked(item: BiliSearchVideo) {
        searchRequestToken++
        searchLoading = false
        val requestToken = ++detailLoadToken
        say("正在加载视频详情…", sub)
        backgroundExecutor.execute {
            try {
                val target = if (item.bvid.startsWith("av")) {
                    "https://www.bilibili.com/video/" + item.bvid
                } else {
                    "https://www.bilibili.com/video/" + item.bvid
                }
                val video = BiliRepository { SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this) }.inspect(target)
                runOnUiThread {
                    if (requestToken != detailLoadToken || isFinishing) return@runOnUiThread
                    setBusy(parseBtn, false)
                    parseBtn.text = "搜索"
                    showVideoDetail(video, item)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (requestToken != detailLoadToken || isFinishing) return@runOnUiThread
                    setBusy(parseBtn, false)
                    parseBtn.text = "搜索"
                    say(error.message ?: "视频详情加载失败", err)
                }
            }
        }
    }

    private fun showVideoDetail(video: BiliVideo, searchItem: BiliSearchVideo?) {
        say("", sub)
        parsedVideo = video
        detailDanmakuVisible = prefs.getBoolean("danmaku_display_enabled", true)
        selectedQualityId = preferredQualityId(video.qualities)
        detailSearchItem = searchItem
        commentsRequestToken++
        commentsLoading = false
        commentsPage = 1
        commentsNextCursor = null
        commentsHasMore = false
        commentsTotalCount = video.commentCount.takeIf { it > 0L } ?: -1L
        detailComments.clear()
        detailRelatedVideos.clear()
        detailRelatedStatus = "正在加载相关推荐…"
        detailHtmlWebView?.let { oldWebView ->
            oldWebView.removeJavascriptInterface("BiliVideoDetail")
            oldWebView.stopLoading()
            oldWebView.loadUrl("about:blank")
            oldWebView.destroy()
        }
        detailHtmlWebView = null
        detailPlayerOverlayHost = null
        danmakuRequestToken++
        currentPlayer?.release()
        currentPlayer = null
        detailPage?.let { rootFrame.removeView(it) }
        mainContainer.visibility = View.GONE
        val page = buildVideoDetailPage(video, searchItem)
        detailPage = page
        rootFrame.addView(page, FrameLayout.LayoutParams(match, match))
        loadVideoDanmaku(video)
        loadVideoComments(video, true)
        loadRelatedVideos(video)
        val playerView = detailPlayerView
        val statusView = detailPlaybackStatus
        if (playerView != null && statusView != null) {
            startPlayback(video, playerView, statusView, true)
        }
    }

    private fun buildVideoDetailPage(video: BiliVideo, searchItem: BiliSearchVideo?): View {
        val page = FrameLayout(this).apply { setBackgroundColor(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface)) }
        val content = layoutInflater.inflate(
            com.sxsbsxs.bilivdl.ui.R.layout.activity_video_player,
            page,
            false
        )
        val detailWebView = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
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
        }
        page.addView(detailWebView, FrameLayout.LayoutParams(match, match))

        // Keep the playback viewport close to 16:9 across phones, foldables and tablets.
        // Recompute on width changes so unfolding or rotating the device keeps the player balanced.
        val videoContainer = content.findViewById<FrameLayout>(
            com.sxsbsxs.bilivdl.ui.R.id.player_video_container
        )
        videoContainer.addOnLayoutChangeListener(
            object : View.OnLayoutChangeListener {
                override fun onLayoutChange(
                    view: View,
                    left: Int,
                    top: Int,
                    right: Int,
                    bottom: Int,
                    oldLeft: Int,
                    oldTop: Int,
                    oldRight: Int,
                    oldBottom: Int
                ) {
                    val availableWidth = right - left
                    if (availableWidth <= 0) return
                    val targetHeight = (availableWidth * 9f / 16f).toInt()
                        .coerceIn(dp(180), dp(320))
                    val params = view.layoutParams ?: return
                    if (params.height != targetHeight) {
                        params.height = targetHeight
                        view.layoutParams = params
                    }
                }
            }
        )

        val playerView = content.findViewById<PlayerView>(
            com.sxsbsxs.bilivdl.ui.R.id.player_view
        ).apply {
            useController = true
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setBackgroundColor(Color.BLACK)
        }
        detailPlayerView = playerView

        savedPlayerScreenBrightness = window.attributes.screenBrightness
        val gestureSurface = content.findViewById<BiliPlayerGestureView>(
            com.sxsbsxs.bilivdl.ui.R.id.player_gesture_surface
        )
        gestureSurface.post {
            val parentHeight = (gestureSurface.parent as? View)?.height ?: 0
            if (parentHeight > 0) {
                gestureSurface.layoutParams = (gestureSurface.layoutParams as FrameLayout.LayoutParams).apply {
                    height = (parentHeight * 0.58f).toInt()
                    gravity = Gravity.TOP
                }
            }
        }
        gestureSurface.listener = object : BiliPlayerGestureView.Listener {
            override fun currentPositionMs(): Long = currentPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
            override fun durationMs(): Long = currentPlayer?.duration?.takeIf { it > 0L }
                ?: (video.durationSeconds.coerceAtLeast(0) * 1000L)
            override fun currentVolumeLevel(): Float {
                val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                return audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume
            }
            override fun setVolumeLevel(level: Float) {
                val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val target = (level.coerceIn(0f, 1f) * maxVolume).toInt().coerceIn(0, maxVolume)
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            }
            override fun currentBrightnessLevel(): Float =
                window.attributes.screenBrightness.takeIf { it >= 0f } ?: runCatching {
                    Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS)
                        .coerceIn(1, 255) / 255f
                }.getOrDefault(0.5f)
            override fun setBrightnessLevel(level: Float) {
                val params = window.attributes
                params.screenBrightness = level.coerceIn(0.05f, 1f)
                window.attributes = params
            }
            override fun onSingleTap() {
                if (playerView.isControllerFullyVisible) playerView.hideController()
                else playerView.showController()
            }
            override fun onDoubleTap(target: BiliPlayerGestureView.DoubleTapTarget) {
                val player = currentPlayer ?: return
                when (target) {
                    BiliPlayerGestureView.DoubleTapTarget.CENTER -> {
                        val shouldPlay = !player.isPlaying
                        if (shouldPlay) player.play() else player.pause()
                        gestureSurface.showHint(if (shouldPlay) "播放" else "暂停")
                    }
                    BiliPlayerGestureView.DoubleTapTarget.LEFT,
                    BiliPlayerGestureView.DoubleTapTarget.RIGHT -> {
                        val delta = if (target == BiliPlayerGestureView.DoubleTapTarget.LEFT) -10_000L else 10_000L
                        val duration = durationMs().takeIf { it > 0L } ?: Long.MAX_VALUE
                        player.seekTo((player.currentPosition + delta).coerceIn(0L, duration))
                        gestureSurface.showHint(if (delta < 0L) "⏪ 10 秒" else "⏩ 10 秒")
                    }
                }
            }
            override fun onSeekPreview(positionMs: Long) {
                gestureSurface.showHint("定位至 " + BiliPlayerGestureView.formatTime(positionMs))
            }
            override fun onSeekCommit(positionMs: Long) {
                currentPlayer?.seekTo(positionMs)
                gestureSurface.showHint("已定位至 " + BiliPlayerGestureView.formatTime(positionMs))
            }
            override fun onVolumeChanged(level: Float) {
                gestureSurface.showHint("音量 " + (level.coerceIn(0f, 1f) * 100f).toInt() + "%")
            }
            override fun onBrightnessChanged(level: Float) {
                gestureSurface.showHint("亮度 " + (level.coerceIn(0f, 1f) * 100f).toInt() + "%")
            }
        }

        val overlay = content.findViewById<com.sxsbsxs.bilivdl.ui.DanmakuOverlayView>(
            com.sxsbsxs.bilivdl.ui.R.id.danmaku_overlay
        ).apply {
            positionProvider = { currentPlayer?.currentPosition ?: 0L }
            playingProvider = { currentPlayer?.isPlaying == true }
            danmakuEnabled = detailDanmakuVisible
        }.also(::applyDanmakuDisplaySettings)
        detailDanmakuOverlay = overlay

        content.findViewById<TextView>(com.sxsbsxs.bilivdl.ui.R.id.player_title).text = video.title
        content.findViewById<TextView>(com.sxsbsxs.bilivdl.ui.R.id.owner_name).text =
            video.uploader.ifBlank { "B站创作者" }
        val avatar = content.findViewById<ImageView>(
            com.sxsbsxs.bilivdl.ui.R.id.owner_avatar
        )
        val ownerName = content.findViewById<TextView>(com.sxsbsxs.bilivdl.ui.R.id.owner_name)
        val openOwnerSpace = View.OnClickListener { openUserSpacePage(video.ownerMid) }
        ownerName.setOnClickListener(openOwnerSpace)
        ownerName.isClickable = video.ownerMid > 0L
        val avatarUrl = video.ownerAvatarUrl.orEmpty()
        avatar.setOnClickListener(openOwnerSpace)
        avatar.isClickable = video.ownerMid > 0L
        Glide.with(this).clear(avatar)
        if (avatarUrl.isNotBlank()) {
            Glide.with(this)
                .load(avatarUrl)
                .placeholder(com.sxsbsxs.bilivdl.ui.R.drawable.ic_account_placeholder)
                .error(com.sxsbsxs.bilivdl.ui.R.drawable.ic_account_placeholder)
                .circleCrop()
                .into(avatar)
        } else {
            avatar.setImageResource(com.sxsbsxs.bilivdl.ui.R.drawable.ic_account_placeholder)
        }

        content.findViewById<TextView>(com.sxsbsxs.bilivdl.ui.R.id.video_stats).text =
            formatCount(video.viewCount) + " 播放  ·  " +
                formatCount(video.danmakuCount) + " 弹幕  ·  " +
                formatCount(video.likeCount) + " 点赞  ·  " +
                formatCount(video.commentCount) + " 评论"

        val tagsScroll = content.findViewById<HorizontalScrollView>(
            com.sxsbsxs.bilivdl.ui.R.id.video_tags_scroll
        )
        val tagsContainer = content.findViewById<LinearLayout>(
            com.sxsbsxs.bilivdl.ui.R.id.video_tags_container
        )
        tagsContainer.removeAllViews()
        tagsScroll.visibility = if (video.tags.isNotEmpty()) View.VISIBLE else View.GONE
        video.tags.take(12).forEach { tag ->
            tagsContainer.addView(TextView(this).apply {
                text = tag
                textSize = 12f
                setTextColor(ink)
                background = rippleShape(field, 14)
                setPadding(dp(12), dp(4), dp(12), dp(4))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    openExternalPage("https://search.bilibili.com/all?keyword=" + Uri.encode(tag))
                }
            }, LinearLayout.LayoutParams(wrap, wrap).apply { marginEnd = dp(8) })
        }

        val descriptionView = content.findViewById<TextView>(
            com.sxsbsxs.bilivdl.ui.R.id.video_description
        )
        descriptionView.text = buildString {
            if (video.categoryName.isNotBlank()) append("分区：").append(video.categoryName).append('\n')
            val publishTime = if (video.publishTime > 0L) video.publishTime else searchItem?.publishTime ?: 0L
            if (publishTime > 0L) append("投稿：").append(formatPublishDate(publishTime)).append('\n')
            if (video.bvid.isNullOrBlank().not()) append("BV号：").append(video.bvid).append('\n')
            append(video.description.ifBlank { "暂无简介" })
        }
        var descriptionExpanded = false
        descriptionView.setOnClickListener {
            descriptionExpanded = !descriptionExpanded
            descriptionView.maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3
            descriptionView.ellipsize = if (descriptionExpanded) null else android.text.TextUtils.TruncateAt.END
        }

        detailPlaybackStatus = content.findViewById(
            com.sxsbsxs.bilivdl.ui.R.id.player_status
        )
        detailPlaybackStatus?.text = "正在获取播放地址…"

        val qualityButton = content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.quality_button
        )
        detailQualityLabel = qualityButton
        qualityButton.text = qualityLabelForSelection(video)
        qualityButton.setOnClickListener { showAvailableQualities() }

        val speedButton = content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.playback_speed_button
        )
        speedButton.text = "倍速 1.0x"
        speedButton.setOnClickListener {
            val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
            val labels = speeds.map { it.toString() + "x" }.toTypedArray()
            biliVdlAlertDialogBuilder()
                .setTitle("播放速度")
                .setItems(labels.mapIndexed { index, label ->
                    if (index == speeds.indexOf(currentPlayer?.playbackParameters?.speed ?: 1f).coerceAtLeast(0)) "✓  $label" else label
                }.toTypedArray()) { dialog, which ->
                    val speed = speeds[which]
                    currentPlayer?.playbackParameters = PlaybackParameters(speed)
                    speedButton.text = "倍速 " + speed + "x"
                    refreshDetailCompose?.invoke()
                    dialog.dismiss()
                }
                .setNegativeButton("取消", null)
                .show()
        }

        content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.player_download
        ).setOnClickListener { onDownloadClicked() }

        val partButton = content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.part_button
        )
        partButton.visibility = if (video.pages.size > 1) View.VISIBLE else View.GONE
        partButton.text = "全部分P（共 " + video.pages.size + " P）"
        partButton.setOnClickListener { showAvailablePages() }

        val danmakuButton = content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.danmaku_button
        )
        fun updateDanmakuButton() {
            val active = detailDanmakuVisible
            val activeColor = BiliVdlUiKit.color(
                this@MainActivity,
                if (active) com.sxsbsxs.bilivdl.ui.R.color.brand_dark
                else com.sxsbsxs.bilivdl.ui.R.color.outline_subtle
            )
            danmakuButton.text = ""
            danmakuButton.contentDescription = if (active) "关闭弹幕" else "开启弹幕"
            danmakuButton.backgroundTintList = ColorStateList.valueOf(
                BiliVdlUiKit.color(
                    this@MainActivity,
                    if (active) com.sxsbsxs.bilivdl.ui.R.color.brand_tint
                    else com.sxsbsxs.bilivdl.ui.R.color.surface
                )
            )
            danmakuButton.strokeWidth = dp(1)
            danmakuButton.strokeColor = ColorStateList.valueOf(activeColor)
            danmakuButton.setTextColor(
                BiliVdlUiKit.color(
                    this@MainActivity,
                    if (active) com.sxsbsxs.bilivdl.ui.R.color.brand_dark
                    else com.sxsbsxs.bilivdl.ui.R.color.action_secondary_text
                )
            )
            danmakuButton.iconTint = ColorStateList.valueOf(
                BiliVdlUiKit.color(
                    this@MainActivity,
                    if (active) com.sxsbsxs.bilivdl.ui.R.color.brand_dark
                    else com.sxsbsxs.bilivdl.ui.R.color.icon_primary
                )
            )
        }
        updateDanmakuButton()
        danmakuButton.setOnClickListener {
            detailDanmakuVisible = !detailDanmakuVisible
            prefs.edit().putBoolean("danmaku_display_enabled", detailDanmakuVisible).apply()
            detailDanmakuOverlay?.danmakuEnabled = detailDanmakuVisible
            updateDanmakuButton()
            refreshDetailCompose?.invoke()
        }
        danmakuButton.setOnLongClickListener {
            showDanmakuDisplaySettings()
            true
        }

        content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.danmaku_settings_button
        ).setOnClickListener { showDanmakuDisplaySettings() }

        content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.more_actions
        ).setOnClickListener { showVideoMoreActions(video) }

        detailLikeButton = content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.video_like
        )
        detailLikeButton.text = ""
        detailLikeButton.contentDescription = if (video.userLiked) "取消点赞" else "点赞"
        applyDetailToggleStyle(detailLikeButton, video.userLiked)
        detailLikeButton.setOnClickListener {
            parsedVideo?.let { currentVideo -> performVideoLike(currentVideo) }
        }

        content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.video_coin
        ).setOnClickListener { showCoinDialog(video) }

        detailFavoriteButton = content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.video_favorite
        )
        detailFavoriteButton.text = ""
        detailFavoriteButton.contentDescription = if (video.userFavorited) "取消收藏" else "收藏"
        applyDetailToggleStyle(detailFavoriteButton, video.userFavorited)
        detailFavoriteButton.setOnClickListener { showFavoriteFolderPicker(video) }

        content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.video_share
        ).setOnClickListener { showVideoMoreActions(video) }

        content.findViewById<MaterialButton>(
            com.sxsbsxs.bilivdl.ui.R.id.danmaku_send
        ).setOnClickListener { showDanmakuComposer(video) }

        content.findViewById<TextView>(
            com.sxsbsxs.bilivdl.ui.R.id.download_status
        ).visibility = View.GONE

        detailCommentInput = content.findViewById(
            com.sxsbsxs.bilivdl.ui.R.id.comment_input
        )
        detailCommentInput.hint = if (loggedIn) "写下你的评论…" else "登录后参与评论"
        detailCommentSend = content.findViewById(
            com.sxsbsxs.bilivdl.ui.R.id.comment_send
        )
        detailCommentSend.setOnClickListener { sendDetailComment(video) }

        detailCommentsStatus = content.findViewById(
            com.sxsbsxs.bilivdl.ui.R.id.comments_status
        )
        detailCommentsStatus?.apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            isClickable = false
            isFocusable = false
            setOnClickListener(null)
        }
        detailCommentSortButton = content.findViewById(
            com.sxsbsxs.bilivdl.ui.R.id.comment_sort
        )
        detailCommentSortButton?.text = if (commentsSort == 2) "按热度" else "按时间"
        detailCommentSortButton?.setOnClickListener {
            commentsSort = if (commentsSort == 2) 0 else 2
            detailCommentSortButton?.text = if (commentsSort == 2) "按热度" else "按时间"
            loadVideoComments(video, true)
        }

        val relatedSection = buildRelatedSection()

        val commentsList = content.findViewById<RecyclerView>(
            com.sxsbsxs.bilivdl.ui.R.id.comments_list
        )
        detailCommentsList = commentsList
        detailCommentsAdapter = CommentAdapter(
            onReplies = { uiComment ->
                detailComments.firstOrNull { it.id == uiComment.id }?.let { comment ->
                    parsedVideo?.let { currentVideo -> showCommentReplySheet(currentVideo, comment) }
                }
            },
            onLike = { uiComment ->
                detailComments.firstOrNull { it.id == uiComment.id }?.let { comment ->
                    parsedVideo?.let { currentVideo -> performCommentLike(currentVideo, comment) }
                }
            },
            onUserProfile = { uiComment -> openUserSpacePage(uiComment.userMid) },
            onReport = { uiComment ->
                detailComments.firstOrNull { it.id == uiComment.id }?.let { comment ->
                    parsedVideo?.let { currentVideo -> showCommentReportDialog(currentVideo, comment) }
                }            },
            onDelete = { uiComment ->
                detailComments.firstOrNull { it.id == uiComment.id }?.let { comment ->
                    confirmDeleteComment(video, comment) {
                        detailComments.removeAll { it.id == comment.id }
                        commentsTotalCount = commentsTotalCount.takeIf { it >= 0L }?.minus(1L)?.coerceAtLeast(0L) ?: -1L
                        renderDetailComments()
                    }
                }
            }
        )
        commentsList.layoutManager = LinearLayoutManager(this)
        commentsList.isNestedScrollingEnabled = false
        commentsList.adapter = detailCommentsAdapter
        commentsList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                val manager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                if (!commentsLoading && commentsHasMore &&
                    manager.findLastVisibleItemPosition() >= manager.itemCount - 8
                ) {
                    loadVideoComments(video, false)
                }
            }
        })

        val playerSurface = videoContainer
        (playerSurface.parent as? ViewGroup)?.removeView(playerSurface)
        playerSurface.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        val playbackStatusView = detailPlaybackStatus
            ?: TextView(this).apply { text = "正在获取播放地址…" }
        (playbackStatusView.parent as? ViewGroup)?.removeView(playbackStatusView)
        playbackStatusView.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        (commentsList.parent as? ViewGroup)?.removeView(commentsList)
        commentsList.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        (relatedSection.parent as? ViewGroup)?.removeView(relatedSection)
        relatedSection.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )

        val playerOverlayHost = FrameLayout(this).apply {
            clipChildren = true
            clipToPadding = true
            setBackgroundColor(Color.BLACK)
        }
        detailPlayerOverlayHost = playerOverlayHost
        val initialPlayerHeight = (resources.displayMetrics.widthPixels * 9f / 16f).toInt()
            .coerceIn(dp(180), dp(320))
        page.addView(
            playerOverlayHost,
            FrameLayout.LayoutParams(match, initialPlayerHeight).apply {
                gravity = Gravity.TOP
                topMargin = dp(52)
            }
        )
        playerOverlayHost.addView(playerSurface, FrameLayout.LayoutParams(match, match))
        playbackStatusView.apply {
            setTextColor(Color.WHITE)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setBackgroundColor(Color.parseColor("#99000000"))
            isClickable = false
            isFocusable = false
        }
        playerOverlayHost.addView(
            playbackStatusView,
            FrameLayout.LayoutParams(match, wrap, Gravity.BOTTOM)
        )
        detailSpeedButton = speedButton
        detailDanmakuButton = danmakuButton
        detailHtmlWebView = detailWebView
        detailWebView.addJavascriptInterface(VideoDetailBridge(video.aid), "BiliVideoDetail")
        detailWebView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest
            ): WebResourceResponse? = interceptBiliImageRequest(request)

            override fun onPageFinished(view: WebView, url: String?) {
                refreshHtmlVideoDetail()
            }
        }
        detailWebView.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            playerOverlayHost.translationY = -scrollY.toFloat()
        }
        detailRelatedVideos.clear()
        detailRelatedStatus = "正在加载相关推荐…"
        refreshDetailCompose = { refreshHtmlVideoDetail() }
        detailWebView.loadUrl("file:///android_asset/web/video-detail.html")
        page.post {
            val width = page.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val height = (width * 9f / 16f).toInt().coerceIn(dp(180), dp(320))
            playerOverlayHost.layoutParams = playerOverlayHost.layoutParams.apply { this.height = height }
            playerSurface.layoutParams = playerSurface.layoutParams.apply { this.height = height }
        }
        return page
    }


    private fun refreshHtmlVideoDetail() {
        val webView = detailHtmlWebView ?: return
        val video = parsedVideo ?: return
        val commentsJson = JSONArray()
        detailComments.forEach { comment ->
            val emotesJson = JSONObject()
            comment.emotes.forEach { (key, value) -> emotesJson.put(key, value) }
            commentsJson.put(JSONObject().apply {
                put("id", comment.id.toString())
                put("userName", comment.userName)
                put("avatarUrl", comment.avatarUrl.orEmpty())
                put("message", comment.message)
                put("likeCount", comment.likeCount)
                put("replyCount", comment.replyCount)
                put("likedByMe", comment.likedByMe)
                put("userMid", comment.userMid.toString())
                put("floor", comment.floor)
                put("location", comment.location)
                put("isPinned", comment.isPinned)
                put("ownedByMe", currentUserMid > 0L && comment.userMid == currentUserMid)
                put("isUploader", video.ownerMid > 0L && comment.userMid == video.ownerMid)
                put(
                    "timeText",
                    if (comment.createTime > 0L) android.text.format.DateUtils.getRelativeTimeSpanString(
                        comment.createTime * 1000L,
                        System.currentTimeMillis(),
                        android.text.format.DateUtils.MINUTE_IN_MILLIS
                    ).toString() else ""
                )
                put("emotes", emotesJson)
            })
        }
        val relatedJson = JSONArray()
        detailRelatedVideos.forEach { item ->
            relatedJson.put(JSONObject().apply {
                put("aid", item.aid.toString())
                put("bvid", item.bvid)
                put("title", item.title)
                put("author", item.author)
                put("coverUrl", item.coverUrl.orEmpty())
                put("duration", item.duration)
                put("viewCount", item.viewCount)
                put("danmakuCount", item.danmakuCount)
            })
        }
        val pagesJson = JSONArray()
        video.pages.forEach { item ->
            pagesJson.put(JSONObject().apply {
                put("pageNumber", item.pageNumber)
                put("cid", item.cid.toString())
                put("part", item.part)
                put("durationSeconds", item.durationSeconds)
            })
        }
        val commentsStatus = when {
            commentsLoading && detailComments.isEmpty() -> "正在加载评论…"
            detailComments.isEmpty() -> detailCommentsStatus?.text?.toString().orEmpty().ifBlank { "暂无评论" }
            commentsLoading -> "正在加载更多评论…"
            commentsHasMore -> ""
            else -> "已显示全部评论"
        }
        val payload = JSONObject().apply {
            put("aid", video.aid.toString())
            put("bvid", video.bvid.orEmpty())
            put("cid", video.cid.toString())
            put("page", video.page)
            put("title", video.title)
            put("uploader", video.uploader)
            put("ownerMid", video.ownerMid.toString())
            put("ownerAvatarUrl", video.ownerAvatarUrl.orEmpty())
            put("coverUrl", video.coverUrl.orEmpty())
            put("description", video.description)
            put("viewCount", video.viewCount)
            put("danmakuCount", video.danmakuCount)
            put("likeCount", video.likeCount)
            put("coinCount", video.coinCount)
            put("favoriteCount", video.favoriteCount)
            put("commentCount", commentsTotalCount.takeIf { it >= 0L } ?: video.commentCount)
            put("publishDate", if (video.publishTime > 0L) formatPublishDate(video.publishTime) else "")
            put("categoryName", video.categoryName)
            put("tags", JSONArray(video.tags))
            put("pages", pagesJson)
            put("userLiked", video.userLiked)
            put("userFavorited", video.userFavorited)
            put("loggedIn", loggedIn)
            put("qualityLabel", qualityLabelForSelection(video))
            put("speedLabel", (currentPlayer?.playbackParameters?.speed ?: 1f).toString() + "x")
            put("danmakuVisible", detailDanmakuVisible)
            put("commentsSort", if (commentsSort == 2) "按热度" else "按时间")
            put("commentsLoading", commentsLoading)
            put("commentsHasMore", commentsHasMore)
            put("commentsStatus", commentsStatus)
            put("comments", commentsJson)
            put("related", relatedJson)
            put("relatedStatus", detailRelatedStatus)
        }
        val script = "window.BiliDetail&&window.BiliDetail.update(JSON.parse(" +
            JSONObject.quote(payload.toString()) + "));"
        webView.post {
            if (detailHtmlWebView === webView) webView.evaluateJavascript(script, null)
        }
    }

    inner class VideoDetailBridge(private val videoAid: Long) {
        @JavascriptInterface
        fun action(name: String, payload: String) {
            val args = runCatching { JSONObject(payload.ifBlank { "{}" }) }
                .getOrDefault(JSONObject())
            runOnUiThread {
                val video = parsedVideo?.takeIf { it.aid == videoAid } ?: return@runOnUiThread
                runCatching {
                    when (name) {
                        "back" -> closeVideoDetail()
                        "follow" -> {
                            if (video.ownerMid > 0L) modifyUserRelation(video.ownerMid, true) { result ->
                                result.onSuccess {
                                    toast("已关注UP主")
                                    refreshHtmlVideoDetail()
                                }.onFailure { error -> toast(error.message ?: "关注失败") }
                            }
                        }
                        "like" -> performVideoLike(video)
                        "dislike" -> performVideoDislike(video)
                        "coin" -> showCoinDialog(video)
                        "favorite" -> showFavoriteFolderPicker(video)
                        "share", "more" -> showVideoMoreActions(video)
                        "quality" -> showAvailableQualities()
                        "speed" -> detailSpeedButton?.performClick()
                        "download" -> onDownloadClicked()
                        "parts" -> showAvailablePages()
                        "select-page" -> {
                            val selectedPage = video.pages.firstOrNull {
                                it.pageNumber == args.optInt("page", -1)
                            }
                            if (selectedPage != null) onParseClicked(pageUrl(video, selectedPage))
                        }
                        "danmaku" -> detailDanmakuButton?.performClick()
                        "danmaku-settings" -> showDanmakuDisplaySettings()
                        "send-danmaku" -> showDanmakuComposer(video)
                        "comment-draft" -> detailCommentInput.setText(args.optString("text"))
                        "send-comment" -> {
                            detailCommentInput.setText(args.optString("text"))
                            sendDetailComment(video)
                        }
                        "sort-comments" -> {
                            commentsSort = if (commentsSort == 2) 0 else 2
                            loadVideoComments(video, true)
                        }
                        "load-more-comments" -> {
                            if (!commentsLoading && commentsHasMore) loadVideoComments(video, false)
                            else if (!commentsLoading && detailComments.isEmpty()) loadVideoComments(video, true)
                        }
                        "comment-like", "comment-reply", "comment-more" -> {
                            val id = args.optLong("id")
                            val comment = detailComments.firstOrNull { it.id == id } ?: return@runCatching
                            when (name) {
                                "comment-like" -> performCommentLike(video, comment)
                                "comment-reply" -> showCommentReplySheet(video, comment)
                                "comment-more" -> {
                                    if (currentUserMid > 0L && comment.userMid == currentUserMid) {
                                        confirmDeleteComment(video, comment) {
                                            detailComments.removeAll { it.id == comment.id }
                                            commentsTotalCount = commentsTotalCount.takeIf { it >= 0L }
                                                ?.minus(1L)?.coerceAtLeast(0L) ?: -1L
                                            renderDetailComments()
                                        }
                                    } else {
                                        showCommentReportDialog(video, comment)
                                    }
                                }
                            }
                        }
                        "comment-user" -> {
                            val mid = args.optLong("mid")
                            if (mid > 0L) openUserSpacePage(mid)
                        }
                        "related-video" -> {
                            val bvid = args.optString("bvid")
                            val aid = args.optLong("aid")
                            val identity = bvid.takeIf { it.isNotBlank() } ?: "av" + aid
                            if (identity.isNotBlank()) onParseClicked("https://www.bilibili.com/video/" + identity)
                        }
                        "login" -> requestLogin()
                        else -> toast("不支持的操作：" + name)
                    }
                }.onFailure { error -> toast(error.message ?: "操作失败") }
            }
        }
    }

    private fun interceptBiliImageRequest(request: WebResourceRequest): WebResourceResponse? {
        val uri = request.url
        val host = uri.host.orEmpty().lowercase()
        val isImageCdn = host == "hdslb.com" || host.endsWith(".hdslb.com") ||
            host == "biliimg.com" || host.endsWith(".biliimg.com")
        val accept = request.requestHeaders["Accept"].orEmpty()
        if (uri.scheme != "https" || request.method != "GET" || request.isForMainFrame ||
            !isImageCdn || !accept.contains("image", ignoreCase = true)
        ) return null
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
                setRequestProperty("Accept", accept)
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
                        try { super.close() } finally { connection.disconnect() }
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

    private fun showVideoMoreActions(video: BiliVideo) {
        val link = "https://www.bilibili.com/video/" +
            (video.bvid?.takeIf { it.isNotBlank() } ?: ("av" + video.aid))
        val options = arrayOf("复制视频链接", "分享视频链接", "复制 BV / AV 号")
        biliVdlAlertDialogBuilder()
            .setTitle("更多操作")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Bilibili video", link))
                        toast("已复制视频链接")
                    }
                    1 -> {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, link)
                        }
                        startActivity(Intent.createChooser(intent, "分享视频"))
                    }
                    2 -> {
                        val id = video.bvid?.takeIf { it.isNotBlank() } ?: ("av" + video.aid)
                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Bilibili ID", id))
                        toast("已复制视频编号")
                    }
                }
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun buildCommentsSection(video: BiliVideo): View {
        val section = card()
        detailCommentsTitle = TextView(this).apply {
            text = "评论"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
        }
        section.addView(detailCommentsTitle, LinearLayout.LayoutParams(match, wrap))

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(8))
        }
        detailCommentInput = EditText(this).apply {
            hint = if (loggedIn) "说点什么…" else "登录后参与评论"
            setHintTextColor(sub)
            setTextColor(ink)
            textSize = 14f
            minLines = 1
            maxLines = 3
            minHeight = dp(48)
            background = getDrawable(com.sxsbsxs.bilivdl.ui.R.drawable.bg_input_outline)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        detailCommentSend = chip("发送", true)
        detailCommentSend.setOnClickListener { sendDetailComment(video) }
        val emoteButton = chip("表情", false).apply {
            textSize = 12f
            setPadding(dp(8), dp(8), dp(8), dp(8))
            contentDescription = "打开评论表情面板"
            setOnClickListener {
                detailCommentEmotePanel?.let { toggleReplyEmotePanel(video, detailCommentInput, it) }
            }
        }
        composer.addView(detailCommentInput, LinearLayout.LayoutParams(0, wrap, 1f).apply {
            rightMargin = dp(8)
        })
        composer.addView(emoteButton, LinearLayout.LayoutParams(wrap, dp(48)).apply {
            rightMargin = dp(8)
        })
        composer.addView(detailCommentSend, LinearLayout.LayoutParams(wrap, dp(48)))
        section.addView(composer, LinearLayout.LayoutParams(match, wrap))
        detailCommentEmotePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(4), 0, dp(8))
        }
        section.addView(detailCommentEmotePanel, LinearLayout.LayoutParams(match, wrap))

        detailCommentsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        section.addView(detailCommentsContainer, LinearLayout.LayoutParams(match, wrap))
        detailCommentsMore = TextView(this).apply {
            text = "加载更多评论"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(pink)
            setPadding(dp(12), dp(12), dp(12), dp(8))
            visibility = View.GONE
            setOnClickListener {
                if (!commentsLoading && commentsHasMore) loadVideoComments(video, false)
            }
        }
        section.addView(detailCommentsMore, LinearLayout.LayoutParams(match, wrap))
        return section
    }

    private fun buildRelatedSection(): View {
        detailRelatedContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.TRANSPARENT)
        }
        return detailRelatedContainer
    }

    private fun buildRelatedCard(item: BiliSearchVideo): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
            isClickable = true
            isFocusable = true
            val ripple = android.util.TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)) {
                foreground = getDrawable(ripple.resourceId)
            }
        }
        val imageFrame = FrameLayout(this)
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "视频封面"
            setImageResource(com.sxsbsxs.bilivdl.ui.R.drawable.ic_video_placeholder)
        }
        imageFrame.addView(cover, FrameLayout.LayoutParams(dp(160), dp(90)))
        val duration = TextView(this).apply {
            text = item.duration.ifBlank { "--:--" }
            textSize = 10f
            setTextColor(Color.WHITE)
            setPadding(dp(4), dp(3), dp(4), dp(3))
            background = shape(Color.parseColor("#B8000000"), 4)
        }
        imageFrame.addView(duration, FrameLayout.LayoutParams(wrap, wrap, Gravity.END or Gravity.BOTTOM).apply {
            rightMargin = dp(5)
            bottomMargin = dp(5)
        })
        root.addView(imageFrame, LinearLayout.LayoutParams(dp(160), dp(90)))

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(2), 0, dp(2))
        }
        body.addView(TextView(this).apply {
            text = item.title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.08f)
        }, LinearLayout.LayoutParams(match, 0, 1f))
        body.addView(TextView(this).apply {
            text = "UP ${item.author}"
            textSize = 11f
            setTextColor(sub)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        }, LinearLayout.LayoutParams(match, wrap))
        body.addView(TextView(this).apply {
            text = "▶ ${formatCount(item.viewCount)} · 弹幕 ${formatCount(item.danmakuCount)}"
            textSize = 10f
            setTextColor(sub)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        }, LinearLayout.LayoutParams(match, wrap))
        root.addView(body, LinearLayout.LayoutParams(0, dp(90), 1f))

        val normalizedCover = BiliCoverUrlPolicy.normalize(item.coverUrl)
        if (!normalizedCover.isNullOrBlank()) {
            val coverRequest = com.bumptech.glide.load.model.GlideUrl(
                normalizedCover,
                com.bumptech.glide.load.model.LazyHeaders.Builder()
                    .addHeader("Referer", "https://www.bilibili.com/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
                    .build()
            )
            Glide.with(this)
                .load(coverRequest)
                .centerCrop()
                .placeholder(com.sxsbsxs.bilivdl.ui.R.drawable.ic_video_placeholder)
                .error(com.sxsbsxs.bilivdl.ui.R.drawable.ic_video_placeholder)
                .into(cover)
        }
        root.setOnClickListener { onSearchItemClicked(item) }
        return root
    }

    private fun repositoryWithSavedCookie() = BiliRepository(
        cookieProvider = {
            SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
        },
        visitorIdProvider = {
            val networkPrefs = getSharedPreferences("bili_network", Context.MODE_PRIVATE)
            BiliSpaceVisitorIdentity.getOrCreate(
                loadSaved = { networkPrefs.getString("buvid", null) },
                save = { value -> networkPrefs.edit().putString("buvid", value).apply() }
            )
        }
    ).apply {
        setCookieUpdater { updatedCookie ->
            SecureCookieStore.save(this@MainActivity, updatedCookie)
        }
    }

    private fun handleInteractionFailure(error: Throwable, fallback: String) {
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (!isConfirmedBiliSessionExpired(error)) {
                toast(error.message ?: fallback)
                return@runOnUiThread
            }

            val hadSavedSession = loggedIn ||
                !runCatching { SecureCookieStore.loadCookieHeader(this) }.getOrNull().isNullOrBlank() ||
                !runCatching { SecureCookieStore.load(this) }.getOrNull().isNullOrBlank()
            runCatching { SecureCookieStore.clear(this) }
            accountSessionGeneration++
            loggedIn = false
            currentUserMid = 0L
            userName = ""
            userAvatar = null
            userVip = false
            invalidateReplyEmoteCache()
            if (::detailCommentInput.isInitialized) detailCommentInput.hint = "登录后参与评论"
            refreshAccountUi()
            renderDetailComments()
            (supportFragmentManager.findFragmentByTag("bilidl-html-app") as? HtmlAppFragment)?.refreshProfile()
            (supportFragmentManager.findFragmentById(com.sxsbsxs.bilivdl.ui.R.id.fragment_container) as? UserSpaceFragment)?.refreshProfile()
            toast("B站登录会话已失效，请重新扫码授权")
            if (::loginPage.isInitialized) {
                if (loginPage.visibility != View.VISIBLE && hadSavedSession) {
                    showLogin()
                } else if (::qrStatusTv.isInitialized) {
                    setQrStatus("登录状态已失效，请刷新二维码", true)
                }
            }
        }
    }

    private fun invalidateReplyEmoteCache() {
        replyEmoteLoadToken++
        replyEmotes = emptyList()
        replyEmotesLoaded = false
        replyEmotesLoading = false
        replyEmoteWaiters.clear()
        detailCommentEmotePanel?.visibility = View.GONE
    }

    private fun loadReplyEmotes(onLoaded: (Result<List<BiliReplyEmote>>) -> Unit) {
        if (replyEmotesLoaded) {
            onLoaded(Result.success(replyEmotes))
            return
        }
        val cookie = SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
        if (cookie.isNullOrBlank()) {
            onLoaded(Result.failure(IOException("请先完成 B站账号授权")))
            return
        }
        replyEmoteWaiters += onLoaded
        if (replyEmotesLoading) return

        replyEmotesLoading = true
        val requestToken = ++replyEmoteLoadToken
        val sessionGeneration = accountSessionGeneration
        backgroundExecutor.execute {
            val result = runCatching {
                repositoryWithSavedCookie().getReplyEmotes(cookie)
            }
            runOnUiThread {
                if (requestToken != replyEmoteLoadToken ||
                    sessionGeneration != accountSessionGeneration ||
                    isFinishing || isDestroyed
                ) return@runOnUiThread

                replyEmotesLoading = false
                result.onSuccess { loaded ->
                    replyEmotes = loaded
                    replyEmotesLoaded = true
                }
                val waiters = replyEmoteWaiters.toList()
                replyEmoteWaiters.clear()
                waiters.forEach { callback -> callback(result) }
            }
        }
    }

    private fun toggleReplyEmotePanel(
        video: BiliVideo,
        editor: EditText,
        panel: LinearLayout
    ) {
        if (panel.visibility == View.VISIBLE) {
            panel.visibility = View.GONE
            editor.requestFocus()
            (getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
                ?.showSoftInput(editor, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
            return
        }
        if (!requireInteractionLogin()) return
        panel.visibility = View.VISIBLE
        (getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
            ?.hideSoftInputFromWindow(editor.windowToken, 0)
        panel.removeAllViews()
        panel.addView(TextView(this).apply {
            text = "正在加载账号表情…"
            textSize = 12f
            setTextColor(sub)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        })
        loadReplyEmotes { result ->
            if (isFinishing || isDestroyed || panel.windowToken == null || parsedVideo?.aid != video.aid) {
                return@loadReplyEmotes
            }
            result.fold(
                onSuccess = { emotes ->
                    renderReplyEmotePanel(panel, editor, emotes)
                },
                onFailure = { error ->
                    panel.removeAllViews()
                    panel.addView(TextView(this).apply {
                        text = "表情加载失败，点击表情按钮重试"
                        textSize = 12f
                        setTextColor(sub)
                    })
                    android.util.Log.w(
                        "BiliDlComments",
                        "Account reply emotes could not be loaded; comment reading remains available",
                        error
                    )
                }
            )
        }
    }

    private fun renderReplyEmotePanel(
        panel: LinearLayout,
        editor: EditText,
        emotes: List<BiliReplyEmote>
    ) {
        panel.removeAllViews()
        if (emotes.isEmpty()) {
            panel.addView(TextView(this).apply {
                text = "当前账号没有可用的评论表情包"
                textSize = 12f
                setTextColor(sub)
                setPadding(dp(8), dp(8), dp(8), dp(8))
            })
            return
        }
        panel.addView(TextView(this).apply {
            text = "账号表情 · 点选插入"
            textSize = 12f
            setTextColor(sub)
            setPadding(dp(8), dp(4), dp(8), dp(8))
        })
        val grid = GridLayout(this).apply {
            columnCount = 6
            useDefaultMargins = false
            alignmentMode = GridLayout.ALIGN_BOUNDS
        }
        fun appendEmote(emote: BiliReplyEmote) {
            val tile = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(4), dp(4), dp(4))
                background = rippleShape(field, 9)
                contentDescription = "插入表情 ${emote.text}"
                isClickable = true
                isFocusable = true
            }
            val image = ImageView(this).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = emote.text
            }
            Glide.with(this)
                .load(emote.url)
                .override(dp(34), dp(34))
                .centerInside()
                .placeholder(com.sxsbsxs.bilivdl.ui.R.drawable.ic_account_placeholder)
                .error(com.sxsbsxs.bilivdl.ui.R.drawable.ic_account_placeholder)
                .into(image)
            tile.addView(image, LinearLayout.LayoutParams(dp(34), dp(34)))
            tile.addView(TextView(this).apply {
                text = emote.text
                textSize = 12f
                setTextColor(ink)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(match, wrap))
            tile.setOnClickListener {
                val selectionStart = editor.selectionStart.takeIf { it >= 0 } ?: editor.text.length
                val selectionEnd = editor.selectionEnd.takeIf { it >= 0 } ?: selectionStart
                val insertion = BiliReplyEmoteTextPolicy.insert(
                    editor.text.toString(), selectionStart, selectionEnd, emote.text
                )
                editor.setText(insertion.text)
                editor.setSelection(insertion.cursor.coerceIn(0, editor.text.length))
                panel.visibility = View.GONE
                editor.requestFocus()
                editor.post {
                    (getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
                        ?.showSoftInput(editor, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                }
            }
            val params = GridLayout.LayoutParams().apply {
                width = 0
                height = dp(66)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            grid.addView(tile, params)
        }

        val pageSize = 60
        var shownCount = minOf(pageSize, emotes.size)
        emotes.take(shownCount).forEach(::appendEmote)
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
            addView(grid, FrameLayout.LayoutParams(match, wrap))
        }
        panel.addView(scroll, LinearLayout.LayoutParams(match, dp(174)))
        panel.addView(chip("加载更多表情", false).apply {
            textSize = 12f
            visibility = if (shownCount < emotes.size) View.VISIBLE else View.GONE
            setOnClickListener {
                val nextCount = minOf(shownCount + pageSize, emotes.size)
                for (index in shownCount until nextCount) appendEmote(emotes[index])
                shownCount = nextCount
                text = if (shownCount < emotes.size) {
                    "继续加载表情（" + shownCount + "/" + emotes.size + "）"
                } else {
                    "已显示全部表情"
                }
                isEnabled = shownCount < emotes.size
            }
        }, LinearLayout.LayoutParams(match, dp(48)))
    }

    private fun requireInteractionLogin(): Boolean {
        // Avoid a startup race where the account screen has not completed its
        // asynchronous nav check although a valid QR-login cookie is already stored.
        val cookie = SecureCookieStore.loadCookieHeader(this).orEmpty()
        if (!BiliQrLoginProtocol.hasInteractiveCredentials(cookie)) {
            loggedIn = false
            toast(
                if (SecureCookieStore.cookieValue(cookie, "SESSDATA").isNotBlank()) {
                    "当前授权缺少 bili_jct，请重新扫码登录后参与互动"
                } else {
                    "投币、点赞和发送弹幕需要先授权 B 站账号"
                }
            )
            showLogin()
            return false
        }
        loggedIn = true
        if (currentUserMid <= 0L) {
            currentUserMid = SecureCookieStore.cookieValue(cookie, "DedeUserID")
                .toLongOrNull() ?: 0L
        }
        return true
    }

    private fun buildChoiceButton(
        title: String,
        options: List<String>,
        initialIndex: Int = 0,
        onSelected: (Int) -> Unit
    ): MaterialButton {
        val selected = initialIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
        return MaterialButton(
            this,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            tag = selected
            text = options.getOrNull(selected).orEmpty()
            isAllCaps = false
            minHeight = dp(48)
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(12)
            strokeColor = android.content.res.ColorStateList.valueOf(
                BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface)
            )
            setTextColor(ink)
            setOnClickListener {
                if (options.isEmpty()) return@setOnClickListener
                val currentSelection = (tag as? Int)?.coerceIn(options.indices) ?: selected
                biliVdlAlertDialogBuilder()
                    .setTitle(title)
                    .setSingleChoiceItems(options.toTypedArray(), currentSelection) { dialog, which ->
                        if (which in options.indices) {
                            tag = which
                            text = options[which]
                            onSelected(which)
                        }
                        dialog.dismiss()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
        }
    }

    private fun loadVideoDanmaku(video: BiliVideo) {
        val requestToken = ++danmakuRequestToken
        detailDanmakuOverlay?.clear()
        backgroundExecutor.execute {
            try {
                val repository = repositoryWithSavedCookie()
                val items = try {
                    repository.getVideoDanmaku(video)
                } catch (protoError: Exception) {
                    // Retain compatibility with the legacy XML feed if a segment request is rejected.
                    val xml = repository.getDanmakuXml(video.cid)
                    runOnUiThread {
                        if (requestToken == danmakuRequestToken &&
                            detailDanmakuOverlay != null &&
                            parsedVideo?.cid == video.cid
                        ) detailDanmakuOverlay?.setXml(xml)
                    }
                    return@execute
                }
                val xmlFallback = if (items.isEmpty()) {
                    runCatching { repository.getDanmakuXml(video.cid) }.getOrNull()
                } else null
                runOnUiThread {
                    if (requestToken != danmakuRequestToken ||
                        detailDanmakuOverlay == null ||
                        parsedVideo?.cid != video.cid
                    ) return@runOnUiThread
                    when {
                        items.isNotEmpty() -> detailDanmakuOverlay?.setDanmaku(
                            items.map { item ->
                                BiliVdlDanmaku(
                                    text = item.content,
                                    timeMs = item.progressMs,
                                    color = item.color.toInt(),
                                    fontSize = item.fontSize,
                                    mode = item.mode
                                )
                            }
                        )
                        xmlFallback != null -> detailDanmakuOverlay?.setXml(xmlFallback)
                        else -> detailPlaybackStatus?.text = "当前视频暂无可显示的弹幕"
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (requestToken == danmakuRequestToken && parsedVideo?.cid == video.cid) {
                        detailPlaybackStatus?.text = error.message?.let { "弹幕暂不可用：$it" }
                            ?: "弹幕暂不可用"
                    }
                }
            }
        }
    }

    private fun showDanmakuComposer(video: BiliVideo) {
        if (!requireInteractionLogin()) return
        val editor = EditText(this).apply {
            hint = "发送一条弹幕（最多 50 个字）"
            setTextColor(ink)
            setHintTextColor(sub)
            textSize = 16f
            minLines = 2
            maxLines = 3
            minHeight = dp(88)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            filters = arrayOf(android.text.InputFilter.LengthFilter(50))
            background = getDrawable(com.sxsbsxs.bilivdl.ui.R.drawable.bg_input_outline)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val modeOptions = listOf("滚动弹幕", "顶部弹幕", "底部弹幕")
        var selectedModeIndex = 0
        val modeButton = buildChoiceButton("显示方式", modeOptions) {
            selectedModeIndex = it
        }
        val colorChoices = listOf(
            "#FFFFFF" to 0xFFFFFF,
            "#FE0302" to 0xFE0302,
            "#FF7204" to 0xFF7204,
            "#FFAA02" to 0xFFAA02,
            "#FFD302" to 0xFFD302,
            "#FFFF00" to 0xFFFF00,
            "#A0EE00" to 0xA0EE00,
            "#00CD00" to 0x00CD00,
            "#019899" to 0x019899,
            "#4266BE" to 0x4266BE,
            "#89D5FF" to 0x89D5FF,
            "#CC0273" to 0xCC0273,
            "#222222" to 0x222222,
            "#9B9B9B" to 0x9B9B9B
        )
        val fontSizes = listOf(25, 18)
        val fontSizeOptions = listOf("默认字号（25）", "小号（18）")
        var selectedFontSizeIndex = 0
        val fontSizeButton = buildChoiceButton("字体大小", fontSizeOptions) {
            selectedFontSizeIndex = it
        }
        val colorOptions = colorChoices.map { it.first }
        var selectedColorIndex = 0
        val colorButton = buildChoiceButton("弹幕颜色", colorOptions) {
            selectedColorIndex = it
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
            addView(editor, LinearLayout.LayoutParams(match, wrap))
            addView(TextView(this@MainActivity).apply {
                text = "显示方式"
                textSize = 12f
                setTextColor(sub)
                setPadding(0, dp(12), 0, dp(4))
            })
            addView(modeButton, LinearLayout.LayoutParams(match, dp(48)))
            addView(TextView(this@MainActivity).apply {
                text = "弹幕颜色"
                textSize = 12f
                setTextColor(sub)
                setPadding(0, dp(8), 0, dp(4))
            })
            addView(colorButton, LinearLayout.LayoutParams(match, dp(48)))
            addView(TextView(this@MainActivity).apply {
                text = "字体大小"
                textSize = 12f
                setTextColor(sub)
                setPadding(0, dp(8), 0, dp(4))
            })
            addView(fontSizeButton, LinearLayout.LayoutParams(match, dp(48)))
        }
        val dialog = biliVdlAlertDialogBuilder()
            .setTitle("发送弹幕")
            .setView(content)
            .setNegativeButton("取消", null)
            .setPositiveButton("发送", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val message = editor.text?.toString()?.trim().orEmpty()
                if (message.isBlank()) {
                    editor.error = "请输入弹幕内容"
                    return@setOnClickListener
                }
                val modes = listOf(1, 5, 4)
                val selectedMode = modes.getOrElse(selectedModeIndex) { 1 }
                val selectedColor = colorChoices.getOrElse(selectedColorIndex) {
                    colorChoices.first()
                }.second
                val selectedFontSize = fontSizes.getOrElse(selectedFontSizeIndex) { 25 }
                val progressMs = currentPlayer?.currentPosition ?: 0L
                setBusy(dialog.getButton(AlertDialog.BUTTON_POSITIVE), true)
                backgroundExecutor.execute {
                    try {
                        repositoryWithSavedCookie().sendDanmaku(
                            video = video,
                            text = message,
                            progressMs = progressMs,
                            color = selectedColor,
                            fontSize = selectedFontSize,
                            mode = selectedMode
                        )
                        runOnUiThread {
                            if (parsedVideo?.cid == video.cid) {
                                detailDanmakuOverlay?.addLocalDanmaku(
                                    message, selectedColor, selectedMode, progressMs, selectedFontSize
                                )
                            }
                            toast("弹幕发送成功")
                            dialog.dismiss()
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            setBusy(dialog.getButton(AlertDialog.BUTTON_POSITIVE), false)
                            handleInteractionFailure(error, "弹幕发送失败")
                        }
                    }
                }
            }
        }
        dialog.show()
        editor.requestFocus()
    }

    private fun applyDanmakuDisplaySettings(
        overlay: com.sxsbsxs.bilivdl.ui.DanmakuOverlayView
    ) {
        overlay.setDisplaySettings(
            fontScale = prefs.getFloat("danmaku_font_scale", 1f),
            opacity = prefs.getFloat("danmaku_opacity", 1f),
            speed = prefs.getFloat("danmaku_speed", 1f),
            showScrolling = prefs.getBoolean("danmaku_show_scrolling", true),
            showTop = prefs.getBoolean("danmaku_show_top", true),
            showBottom = prefs.getBoolean("danmaku_show_bottom", true),
            showAdvanced = prefs.getBoolean("danmaku_show_advanced", true)
        )
    }

    private fun showDanmakuDisplaySettings() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(content)
        }

        fun addSlider(
            title: String,
            initial: Int,
            max: Int,
            valueText: (Int) -> String,
        ): android.widget.SeekBar {
            val label = TextView(this).apply {
                text = "$title · ${valueText(initial)}"
                textSize = 12f
                setTextColor(sub)
                setPadding(0, dp(12), 0, dp(4))
            }
            val slider = android.widget.SeekBar(this).apply {
                this.max = max
                progress = initial.coerceIn(0, max)
                minHeight = dp(36)
                splitTrack = false
                progressTintList = android.content.res.ColorStateList.valueOf(pink)
                thumbTintList = android.content.res.ColorStateList.valueOf(pink)
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(
                    BiliVdlUiKit.color(
                        this@MainActivity,
                        com.sxsbsxs.bilivdl.ui.R.color.outline_subtle
                    )
                )
                setPadding(dp(8), dp(4), dp(8), dp(4))
            }
            slider.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    seekBar: android.widget.SeekBar?,
                    progress: Int,
                    fromUser: Boolean
                ) {
                    label.text = "$title · ${valueText(progress)}"
                }
                override fun onStartTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: android.widget.SeekBar?) = Unit
            })
            content.addView(label, LinearLayout.LayoutParams(match, wrap))
            content.addView(slider, LinearLayout.LayoutParams(match, wrap))
            return slider
        }

        val fontProgress = ((prefs.getFloat("danmaku_font_scale", 1f) - 0.5f) * 100f)
            .toInt().coerceIn(0, 150)
        val opacityProgress = (prefs.getFloat("danmaku_opacity", 1f) * 100f)
            .toInt().coerceIn(0, 100)
        val speedProgress = ((prefs.getFloat("danmaku_speed", 1f) - 0.1f) * 10f)
            .toInt().coerceIn(0, 19)
        val fontSlider = addSlider("字体大小", fontProgress, 150) { "${(0.5f + it / 100f).toString().take(4)} 倍" }
        val opacitySlider = addSlider("不透明度", opacityProgress, 100) { "$it%" }
        val speedSlider = addSlider("弹幕速度", speedProgress, 19) { "${(0.1f + it / 10f).toString().take(3)} 倍" }

        fun settingCheck(
            key: String,
            title: String
        ): com.google.android.material.checkbox.MaterialCheckBox =
            com.google.android.material.checkbox.MaterialCheckBox(this).apply {
                text = title
                setTextColor(ink)
                isChecked = prefs.getBoolean(key, true)
            }
        val enabled = settingCheck("danmaku_display_enabled", "启用弹幕")
        val rolling = settingCheck("danmaku_show_scrolling", "滚动弹幕")
        val top = settingCheck("danmaku_show_top", "顶部弹幕")
        val bottom = settingCheck("danmaku_show_bottom", "底部弹幕")
        val advanced = settingCheck("danmaku_show_advanced", "高级动画弹幕")
        content.addView(enabled)
        content.addView(rolling)
        content.addView(top)
        content.addView(bottom)
        content.addView(advanced)

        biliVdlAlertDialogBuilder()
            .setTitle("弹幕显示设置")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setPositiveButton("应用") { _, _ ->
                prefs.edit()
                    .putFloat("danmaku_font_scale", 0.5f + fontSlider.progress / 100f)
                    .putFloat("danmaku_opacity", opacitySlider.progress / 100f)
                    .putFloat("danmaku_speed", 0.1f + speedSlider.progress / 10f)
                    .putBoolean("danmaku_display_enabled", enabled.isChecked)
                    .putBoolean("danmaku_show_scrolling", rolling.isChecked)
                    .putBoolean("danmaku_show_top", top.isChecked)
                    .putBoolean("danmaku_show_bottom", bottom.isChecked)
                    .putBoolean("danmaku_show_advanced", advanced.isChecked)
                    .apply()
                detailDanmakuVisible = enabled.isChecked
                detailDanmakuOverlay?.danmakuEnabled = detailDanmakuVisible
                detailDanmakuOverlay?.let(::applyDanmakuDisplaySettings)
                toast("弹幕显示设置已应用")
            }
            .show()
    }

    private fun applyDetailToggleStyle(button: MaterialButton, active: Boolean) {
        val textColor = if (active) {
            com.sxsbsxs.bilivdl.ui.R.color.brand_dark
        } else {
            com.sxsbsxs.bilivdl.ui.R.color.content_primary
        }
        val iconColor = if (active) {
            com.sxsbsxs.bilivdl.ui.R.color.brand
        } else {
            com.sxsbsxs.bilivdl.ui.R.color.icon_primary
        }
        button.setTextColor(getColor(textColor))
        button.iconTint = getColorStateList(iconColor)
    }

    private fun performVideoLike(video: BiliVideo) {
        if (!requireInteractionLogin()) return
        if (!mediaActionRequests.tryBegin(video.aid, "like")) return
        val targetLiked = !video.userLiked
        if (parsedVideo?.aid == video.aid) detailLikeButton.isEnabled = false
        backgroundExecutor.execute {
            val result = runCatching {
                repositoryWithSavedCookie().setVideoLike(video.aid, targetLiked)
            }
            mediaActionRequests.finish(video.aid, "like")
            runOnUiThread {
                if (isFinishing || isDestroyed || detailPage == null || parsedVideo?.aid != video.aid) {
                    return@runOnUiThread
                }
                detailLikeButton.isEnabled = true
                result.onSuccess {
                    val latest = parsedVideo ?: video
                    val nextCount = (latest.likeCount + if (targetLiked) 1L else -1L).coerceAtLeast(0L)
                    parsedVideo = latest.copy(userLiked = targetLiked, likeCount = nextCount)
                    refreshDetailCompose?.invoke()
                    detailLikeButton.text = ""
                    detailLikeButton.contentDescription = if (targetLiked) "取消点赞" else "点赞"
                    applyDetailToggleStyle(detailLikeButton, targetLiked)
                    toast(if (targetLiked) "点赞成功" else "已取消点赞")
                }.onFailure { error -> handleInteractionFailure(error, "点赞失败") }
            }
        }
    }

    private fun performVideoDislike(video: BiliVideo) {
        if (!requireInteractionLogin()) return
        if (!mediaActionRequests.tryBegin(video.aid, "dislike")) return
        backgroundExecutor.execute {
            val result = runCatching {
                repositoryWithSavedCookie().setVideoDislike(video.aid)
            }
            mediaActionRequests.finish(video.aid, "dislike")
            runOnUiThread {
                if (isFinishing || isDestroyed || detailPage == null || parsedVideo?.aid != video.aid) {
                    return@runOnUiThread
                }
                result.onSuccess {
                    val latest = parsedVideo ?: video
                    val nextLikeCount = if (latest.userLiked) (latest.likeCount - 1L).coerceAtLeast(0L) else latest.likeCount
                    parsedVideo = latest.copy(userLiked = false, likeCount = nextLikeCount)
                    refreshDetailCompose?.invoke()
                    detailLikeButton.text = ""
                    detailLikeButton.contentDescription = "点赞"
                    applyDetailToggleStyle(detailLikeButton, false)
                    toast("已反馈不喜欢")
                }.onFailure { error -> handleInteractionFailure(error, "不喜欢反馈失败") }
            }
        }
    }

    private fun showCoinDialog(video: BiliVideo) {
        if (!requireInteractionLogin()) return
        val maxCoins = if (video.copyright == 2) 1 else 2
        val options = if (maxCoins == 1) {
            arrayOf("投 1 个币")
        } else {
            arrayOf("投 1 个币", "投 2 个币")
        }
        biliVdlAlertDialogBuilder()
            .setTitle("给 UP 主投币")
            .setItems(options) { _, index ->
                val coins = index + 1
                if (!mediaActionRequests.tryBegin(video.aid, "coin")) return@setItems
                val coinButton = detailPage?.findViewById<MaterialButton>(
                    com.sxsbsxs.bilivdl.ui.R.id.video_coin
                )
                coinButton?.isEnabled = false
                backgroundExecutor.execute {
                    val result = runCatching {
                        repositoryWithSavedCookie().addVideoCoin(video.aid, coins)
                    }
                    mediaActionRequests.finish(video.aid, "coin")
                    runOnUiThread {
                        if (isFinishing || isDestroyed || detailPage == null || parsedVideo?.aid != video.aid) {
                            return@runOnUiThread
                        }
                        coinButton?.isEnabled = true
                        result.onSuccess {
                            val latest = parsedVideo ?: video
                            parsedVideo = latest.copy(
                                coinCount = latest.coinCount + coins,
                                userCoin = (latest.userCoin + coins).coerceAtMost(2)
                            )
                            refreshDetailCompose?.invoke()
                            toast("投币成功")
                        }.onFailure { error -> handleInteractionFailure(error, "投币失败") }
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showFavoriteFolderPicker(video: BiliVideo) {
        if (!requireInteractionLogin()) return
        if (!mediaActionRequests.tryBegin(video.aid, "favorite_load")) return
        toast("正在读取收藏夹状态…")
        backgroundExecutor.execute {
            val result = runCatching { repositoryWithSavedCookie().getFavoriteFolders(video.aid) }
            mediaActionRequests.finish(video.aid, "favorite_load")
            runOnUiThread {
                if (isFinishing || isDestroyed || detailPage == null || parsedVideo?.aid != video.aid) return@runOnUiThread
                val folders = result.getOrElse { error ->
                    handleInteractionFailure(error, "读取收藏夹失败")
                    return@runOnUiThread
                }
                    if (folders.isEmpty()) {
                        toast("没有可用收藏夹，请先在 B 站创建收藏夹")
                        return@runOnUiThread
                    }
                    val isAlreadyFavorited = folders.any { it.favState }
                    if (parsedVideo?.aid == video.aid) {
                        val latest = parsedVideo ?: video
                        parsedVideo = latest.copy(userFavorited = isAlreadyFavorited)
                        refreshDetailCompose?.invoke()
                        detailFavoriteButton.text = ""
                        detailFavoriteButton.contentDescription = if (isAlreadyFavorited) "取消收藏" else "收藏"
                        applyDetailToggleStyle(detailFavoriteButton, isAlreadyFavorited)
                    }
                    val content = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(16), dp(4), dp(16), dp(4))
                    }
                    content.addView(TextView(this).apply {
                        text = "可同时勾选多个收藏夹；取消勾选已收藏的项目即可移出。"
                        textSize = 12f
                        setTextColor(sub)
                        setPadding(0, 0, 0, dp(8))
                    })
                    val list = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    val checks = folders.map { folder ->
                        com.google.android.material.checkbox.MaterialCheckBox(this).apply {
                            text = folder.title + "  ·  " + folder.mediaCount + " 个视频"
                            textSize = 14f
                            setTextColor(ink)
                            isChecked = folder.favState
                            setPadding(dp(4), dp(4), dp(4), dp(4))
                            list.addView(this, LinearLayout.LayoutParams(match, wrap))
                        }
                    }
                    val scroll = ScrollView(this).apply {
                        isVerticalScrollBarEnabled = true
                        addView(list, FrameLayout.LayoutParams(match, wrap))
                    }
                    content.addView(scroll, LinearLayout.LayoutParams(match, dp(300)))
                    val dialog = biliVdlAlertDialogBuilder()
                        .setTitle("收藏夹")
                        .setView(content)
                        .setNegativeButton("取消", null)
                        .setPositiveButton("保存", null)
                        .create()
                    dialog.setOnShowListener {
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                            val selected = folders.filterIndexed { index, _ ->
                                checks[index].isChecked
                            }
                            val selectedIds = selected.map { it.id }.toSet()
                            val addIds = folders.filter {
                                !it.favState && it.id in selectedIds
                            }.map { it.id }
                            val removeIds = folders.filter {
                                it.favState && it.id !in selectedIds
                            }.map { it.id }
                            if (addIds.isEmpty() && removeIds.isEmpty()) {
                                dialog.dismiss()
                                return@setOnClickListener
                            }
                            val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                            if (!mediaActionRequests.tryBegin(video.aid, "favorite_save")) return@setOnClickListener
                            setBusy(saveButton, true)
                            backgroundExecutor.execute {
                                val result = runCatching {
                                    repositoryWithSavedCookie().updateVideoFavoriteFolders(
                                        video.aid, addIds, removeIds
                                    )
                                }
                                mediaActionRequests.finish(video.aid, "favorite_save")
                                runOnUiThread {
                                    if (isFinishing || isDestroyed || detailPage == null ||
                                        parsedVideo?.aid != video.aid || !dialog.isShowing
                                    ) return@runOnUiThread
                                    result.onSuccess {
                                        val isFavorited = selectedIds.isNotEmpty()
                                        val latest = parsedVideo ?: video
                                        parsedVideo = latest.copy(userFavorited = isFavorited)
                                        refreshDetailCompose?.invoke()
                                        detailFavoriteButton.text = ""
                                        detailFavoriteButton.contentDescription = if (isFavorited) "取消收藏" else "收藏"
                                        applyDetailToggleStyle(detailFavoriteButton, isFavorited)
                                        toast("收藏夹更新成功")
                                        dialog.dismiss()
                                    }.onFailure { error ->
                                        setBusy(saveButton, false)
                                        handleInteractionFailure(error, "收藏夹更新失败")
                                    }
                                }
                            }
                        }
                    }
                    dialog.show()
            }
        }
    }

    private fun sendDetailComment(video: BiliVideo) {
        if (!requireInteractionLogin()) return
        val message = detailCommentInput.text?.toString()?.trim().orEmpty()
        if (message.isBlank()) {
            detailCommentInput.error = "请输入评论内容"
            return
        }
        setBusy(detailCommentSend, true)
        backgroundExecutor.execute {
            try {
                repositoryWithSavedCookie().sendVideoComment(video.aid, message)
                runOnUiThread {
                    setBusy(detailCommentSend, false)
                    detailCommentInput.setText("")
                    toast("评论发送成功")
                    loadVideoComments(video, true)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    setBusy(detailCommentSend, false)
                    handleInteractionFailure(error, "评论发送失败")
                }
            }
        }
    }

    private fun loadVideoComments(video: BiliVideo, reset: Boolean) {
        if (commentsLoading && !reset) return
        if (reset) {
            commentsRequestToken++
            commentsLoading = false
            detailComments.clear()
            commentsPage = 1
            commentsNextCursor = null
            commentsHasMore = true
            detailCommentsAdapter?.submit(emptyList())
            detailCommentsStatus?.apply {
                text = "正在加载评论…"
                isClickable = false
                isFocusable = false
                setOnClickListener(null)
            }
        } else if (!commentsHasMore) {
            return
        }

        val requestToken = ++commentsRequestToken
        val requestedPage = if (reset) 1 else commentsPage
        commentsLoading = true
        detailCommentsStatus?.apply {
            text = if (detailComments.isEmpty()) "正在加载评论…" else "正在加载更多评论…"
            isClickable = false
            isFocusable = false
            setOnClickListener(null)
        }

        refreshDetailCompose?.invoke()
        backgroundExecutor.execute {
            try {
                val result = repositoryWithSavedCookie().getVideoComments(
                    aid = video.aid,
                    page = requestedPage,
                    pageSize = 20,
                    sort = commentsSort,
                    cursor = if (reset) null else commentsNextCursor
                )
                runOnUiThread {
                    if (requestToken != commentsRequestToken ||
                        detailPage == null ||
                        parsedVideo?.aid != video.aid
                    ) return@runOnUiThread

                    commentsLoading = false
                    val known = detailComments.mapTo(HashSet()) { it.id }
                    result.comments.filter { known.add(it.id) }.forEach(detailComments::add)
                    commentsPage = result.nextPage
                    commentsNextCursor = result.nextCursor
                    commentsHasMore = result.hasMore
                    commentsTotalCount = result.totalCount.takeIf { it >= 0L }
                        ?: video.commentCount.takeIf { it > 0L }
                        ?: -1L
                    renderDetailComments()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (requestToken != commentsRequestToken ||
                        detailPage == null ||
                        parsedVideo?.aid != video.aid
                    ) return@runOnUiThread
                    commentsLoading = false
                    detailCommentsStatus?.apply {
                        text = if (detailComments.isEmpty()) {
                            "评论加载失败：${error.message ?: "网络异常"} · 点击重试"
                        } else {
                            "加载更多评论失败，点击重试"
                        }
                        isClickable = true
                        isFocusable = true
                        setOnClickListener {
                            if (!commentsLoading) {
                                loadVideoComments(video, reset = detailComments.isEmpty())
                            }
                        }
                    }
                    // A failed public read is not proof that the saved account session expired.
                    // Keep the cookie jar intact and let the inline error explain/retry the read.
                    if (detailComments.isEmpty()) {
                        android.util.Log.w("BiliDlComments", "Public comments could not be loaded", error)
                    }
                    refreshDetailCompose?.invoke()
                }
            }
        }
    }

    private fun renderDetailComments() {
        val mapped = detailComments.map { comment ->
            BiliVdlComment(
                id = comment.id,
                user = comment.userName,
                text = comment.message,
                likes = comment.likeCount,
                replyCount = comment.replyCount,
                liked = comment.likedByMe,
                avatarUrl = comment.avatarUrl,
                userMid = comment.userMid,
                ownedByMe = currentUserMid > 0L && comment.userMid == currentUserMid,
                timeText = if (comment.createTime > 0L) android.text.format.DateUtils.getRelativeTimeSpanString(comment.createTime * 1000L, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString() else "",
                floor = comment.floor,
                location = comment.location,
                isPinned = comment.isPinned,
                emotes = comment.emotes
            )
        }
        detailCommentsAdapter?.submit(mapped)

        detailCommentsStatus?.apply {
            text = when {
                commentsLoading && detailComments.isEmpty() -> "正在加载评论…"
                detailComments.isEmpty() -> "暂无评论"
                commentsLoading -> "正在加载更多评论…"
                else -> ""
            }
            isClickable = false
            isFocusable = false
            setOnClickListener(null)
        }
        detailCommentSortButton?.text = if (commentsSort == 2) "按热度" else "按时间"
        refreshDetailCompose?.invoke()
    }

    private fun buildCommentIdentityRow(
        name: String,
        avatarUrl: String?,
        userMid: Long,
        meta: String,
        onReport: (() -> Unit)? = null,
        onUserClick: (() -> Unit)? = null,
        onDelete: (() -> Unit)? = null
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val openProfile = onUserClick ?: {
            if (userMid > 0L) openUserSpacePage(userMid)
        }
        val avatar = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = circle(pinkLight)
            contentDescription = if (userMid > 0L) "查看 $name 的主页" else "$name 的头像"
            setOnClickListener { if (userMid > 0L) openProfile() }
            isClickable = userMid > 0L
            isFocusable = userMid > 0L
        }
        Glide.with(this).clear(avatar)
        if (avatarUrl.isNullOrBlank()) {
            avatar.setImageResource(com.sxsbsxs.bilivdl.ui.R.drawable.ic_account_placeholder)
        } else {
            Glide.with(this)
                .load(avatarUrl)
                .circleCrop()
                .placeholder(com.sxsbsxs.bilivdl.ui.R.drawable.ic_account_placeholder)
                .error(com.sxsbsxs.bilivdl.ui.R.drawable.ic_account_placeholder)
                .into(avatar)
        }
        row.addView(avatar, LinearLayout.LayoutParams(dp(34), dp(34)))
        val identity = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), 0, 0, 0)
        }
        identity.addView(TextView(this).apply {
            text = name
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setOnClickListener { if (userMid > 0L) openProfile() }
            isClickable = userMid > 0L
            isFocusable = userMid > 0L
        })
        identity.addView(TextView(this).apply {
            text = meta
            textSize = 12f
            setTextColor(sub)
        }, LinearLayout.LayoutParams(wrap, wrap).apply { topMargin = dp(4) })
        row.addView(identity, LinearLayout.LayoutParams(0, wrap, 1f))
        if (onReport != null) {
            row.addView(chip("举报", false).apply {
                textSize = 12f
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setOnClickListener { onReport() }
            })
        }
        if (onDelete != null) {
            row.addView(chip("删除", false).apply {
                textSize = 12f
                setPadding(dp(12), dp(8), dp(12), dp(8))
                setOnClickListener { onDelete() }
            })
        }
        return row
    }

    private fun showCommentReplySheet(video: BiliVideo, rootComment: BiliComment) {
        var replyPageVisible = true
        var replyRequestToken = 0
        val replySheetHeight = minOf(
            dp(720),
            (resources.displayMetrics.heightPixels * 0.86f).toInt()
        ).coerceAtLeast(dp(420))
        val replyPage = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(112, 18, 22, 28))
            isClickable = true
            isFocusable = true
        }
        fun closeReplyPage() {
            if (!replyPageVisible) return
            replyPageVisible = false
            replyRequestToken++
            (replyPage.parent as? ViewGroup)?.removeView(replyPage)
            activeReplyPageClose = null
        }
        replyPage.setOnClickListener { closeReplyPage() }
        activeReplyPageClose = { closeReplyPage() }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(
                BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                22,
                BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            elevation = dp(18).toFloat()
            isClickable = true
            setOnClickListener { /* Keep taps inside the sheet from dismissing it. */ }
            setPadding(dp(16), dp(7), dp(16), dp(12))
        }
        val dragHandle = View(this).apply {
            background = shape(
                BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_control),
                99
            )
            contentDescription = "回复面板拖拽把手"
        }
        body.addView(dragHandle, LinearLayout.LayoutParams(dp(36), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(6)
        })
        val replyHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(12))
        }
        replyHeader.addView(TextView(this).apply {
            text = "全部回复"
            textSize = 17f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(ink)
        }, LinearLayout.LayoutParams(0, dp(44), 1f))
        replyHeader.addView(TextView(this).apply {
            text = "×"
            textSize = 28f
            gravity = Gravity.CENTER
            contentDescription = "关闭回复面板"
            setTextColor(sub)
            setOnClickListener { closeReplyPage() }
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        body.addView(replyHeader, LinearLayout.LayoutParams(match, wrap))
        body.addView(
            buildCommentIdentityRow(
                name = rootComment.userName,
                avatarUrl = rootComment.avatarUrl,
                userMid = rootComment.userMid,
                meta = formatPublishDate(rootComment.createTime),
                onReport = if (rootComment.userMid > 0L && rootComment.userMid != currentUserMid) {
                    { showCommentReportDialog(video, rootComment) }
                } else null,
                onUserClick = {
                    closeReplyPage()
                    openUserSpacePage(rootComment.userMid)
                },
                onDelete = if (currentUserMid > 0L && rootComment.userMid == currentUserMid) {
                    {
                        confirmDeleteComment(video, rootComment) {
                            closeReplyPage()
                            detailComments.removeAll { it.id == rootComment.id }
                            commentsTotalCount = commentsTotalCount.takeIf { it >= 0L }?.minus(1L)?.coerceAtLeast(0L) ?: -1L
                            renderDetailComments()
                        }
                    }
                } else null
            )
        )
        body.addView(TextView(this).apply {
            textSize = 14f
            setTextColor(ink)
            setPadding(0, dp(8), 0, dp(12))
            commentEmojiRenderer.render(this, rootComment.message, rootComment.emotes, rootComment.id)
        })
        val repliesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            addView(repliesContainer, FrameLayout.LayoutParams(match, wrap))
        }
        body.addView(scroll, LinearLayout.LayoutParams(match, 0, 1f))

        val more = TextView(this).apply {
            text = "加载回复"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(pink)
            setPadding(0, dp(12), 0, dp(8))
        }
        body.addView(more)

        val editor = EditText(this).apply {
            hint = "回复这条评论…"
            textSize = 14f
            setTextColor(ink)
            setHintTextColor(sub)
            minLines = 1
            maxLines = 3
            minHeight = dp(48)
            background = getDrawable(com.sxsbsxs.bilivdl.ui.R.drawable.bg_input_outline)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        body.addView(editor, LinearLayout.LayoutParams(match, wrap).apply {
            topMargin = dp(8)
        })
        val replyComposerTools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        val replyEmotePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, dp(4), 0, dp(4))
        }
        replyComposerTools.addView(chip("表情", false).apply {
            textSize = 12f
            setOnClickListener { toggleReplyEmotePanel(video, editor, replyEmotePanel) }
        }, LinearLayout.LayoutParams(wrap, dp(48)))
        body.addView(replyComposerTools, LinearLayout.LayoutParams(match, wrap))
        body.addView(replyEmotePanel, LinearLayout.LayoutParams(match, wrap))
        var targetParentId = rootComment.id
        var targetParentName = rootComment.userName
        var currentPage = 1
        var replyNextCursor: String? = null
        var hasMore = true
        var loading = false
        val replyItems = ArrayList<BiliComment>()

        fun render() {
            repliesContainer.removeAllViews()
            if (replyItems.isEmpty()) {
                repliesContainer.addView(TextView(this).apply {
                    text = if (loading) "正在加载回复…" else "暂无回复"
                    textSize = 12f
                    setTextColor(sub)
                    setPadding(0, dp(12), 0, dp(12))
                })
            } else {
                replyItems.forEachIndexed { index, reply ->
                    if (index > 0) repliesContainer.addView(View(this).apply {
                        setBackgroundColor(field)
                    }, LinearLayout.LayoutParams(match, dp(1)).apply {
                        topMargin = dp(8)
                        bottomMargin = dp(8)
                    })
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    row.addView(
                        buildCommentIdentityRow(
                            name = reply.userName,
                            avatarUrl = reply.avatarUrl,
                            userMid = reply.userMid,
                            meta = formatPublishDate(reply.createTime),
                            onReport = if (reply.userMid > 0L && reply.userMid != currentUserMid) {
                                { showCommentReportDialog(video, reply) }
                            } else null,
                            onUserClick = {
                                closeReplyPage()
                                openUserSpacePage(reply.userMid)
                            },
                            onDelete = if (currentUserMid > 0L && reply.userMid == currentUserMid) {
                                {
                                    confirmDeleteComment(video, reply) {
                                        replyItems.removeAll { it.id == reply.id }
                                        val rootIndex = detailComments.indexOfFirst { it.id == rootComment.id }
                                        if (rootIndex >= 0) {
                                            val latestRoot = detailComments[rootIndex]
                                            detailComments[rootIndex] = latestRoot.copy(
                                                replyCount = (latestRoot.replyCount - 1L).coerceAtLeast(0L)
                                            )
                                        }
                                        render()
                                        renderDetailComments()
                                    }
                                }
                            } else null
                        )
                    )
                    row.addView(TextView(this).apply {
                        textSize = 14f
                        setTextColor(ink)
                        setPadding(0, dp(4), 0, dp(4))
                        commentEmojiRenderer.render(this, reply.message, reply.emotes, reply.id)
                    })
                    val actions = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    val likeButton = TextView(this).apply {
                        text = formatCount(reply.likeCount)
                        textSize = 12f
                        setTextColor(
                            BiliVdlUiKit.color(
                                this@MainActivity,
                                if (reply.likedByMe) com.sxsbsxs.bilivdl.ui.R.color.brand
                                else com.sxsbsxs.bilivdl.ui.R.color.content_secondary
                            )
                        )
                        val icon = resources.getDrawable(
                            com.sxsbsxs.bilivdl.ui.R.drawable.ic_action_like,
                            theme
                        ).mutate()
                        val tint = BiliVdlUiKit.color(
                            this@MainActivity,
                            if (reply.likedByMe) com.sxsbsxs.bilivdl.ui.R.color.brand
                            else com.sxsbsxs.bilivdl.ui.R.color.content_secondary
                        )
                        icon.setTint(tint)
                        icon.setBounds(0, 0, dp(16), dp(16))
                        setCompoundDrawables(icon, null, null, null)
                        compoundDrawablePadding = dp(4)
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(6), dp(4), dp(6), dp(4))
                    }
                    likeButton.setOnClickListener {
                        if (!requireInteractionLogin()) return@setOnClickListener
                        if (!commentLikeRequests.tryBegin(reply.id)) return@setOnClickListener
                        val targetLiked = !reply.likedByMe
                        setBusy(likeButton, true)
                        backgroundExecutor.execute {
                            val result = runCatching {
                                repositoryWithSavedCookie().likeVideoComment(video.aid, reply.id, targetLiked)
                            }
                            commentLikeRequests.finish(reply.id)
                            runOnUiThread {
                                setBusy(likeButton, false)
                                if (isFinishing || isDestroyed || !replyPageVisible || parsedVideo?.aid != video.aid) {
                                    return@runOnUiThread
                                }
                                result.onSuccess {
                                    val replyIndex = replyItems.indexOfFirst { it.id == reply.id }
                                    if (replyIndex >= 0) {
                                        val latest = replyItems[replyIndex]
                                        replyItems[replyIndex] = latest.copy(
                                            likedByMe = targetLiked,
                                            likeCount = (latest.likeCount + if (targetLiked) 1L else -1L)
                                                .coerceAtLeast(0L)
                                        )
                                        render()
                                    }
                                }.onFailure { error -> handleInteractionFailure(error, "回复点赞失败") }
                            }
                        }
                    }
                    actions.addView(likeButton)
                    actions.addView(TextView(this).apply {
                        text = "回复"
                        textSize = 12f
                        setTextColor(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                        setPadding(dp(10), dp(4), dp(6), dp(4))
                        gravity = Gravity.CENTER_VERTICAL
                        setOnClickListener {
                            targetParentId = reply.id
                            targetParentName = reply.userName
                            editor.hint = "回复 " + reply.userName
                            editor.requestFocus()
                        }
                    })
                    row.addView(actions)
                    repliesContainer.addView(row, LinearLayout.LayoutParams(match, wrap))
                }
            }
            more.visibility = if (hasMore || loading || replyItems.isEmpty()) View.VISIBLE else View.GONE
            more.text = when {
                loading -> "正在加载回复…"
                hasMore -> "加载更多回复"
                replyItems.isEmpty() -> "加载失败，点此重试"
                else -> "已经到底了"
            }
        }

        lateinit var loadReplies: (Boolean) -> Unit
        loadReplies = { reset ->
            if (loading && !reset) {
                Unit
            } else if (!reset && !hasMore) {
                Unit
            } else {
                if (reset) {
                    replyRequestToken++
                    currentPage = 1
                    replyNextCursor = null
                    hasMore = true
                    replyItems.clear()
                }
                loading = true
                render()
                val requestedPage = currentPage
                val requestToken = ++replyRequestToken
                backgroundExecutor.execute {
                    try {
                        val result = repositoryWithSavedCookie().getVideoCommentReplies(
                            video.aid, rootComment.id, requestedPage, cursor = replyNextCursor
                        )
                        runOnUiThread {
                            if (requestToken != replyRequestToken ||
                                !replyPageVisible || parsedVideo?.aid != video.aid
                            ) return@runOnUiThread
                            loading = false
                            val known = replyItems.mapTo(HashSet()) { it.id }
                            result.comments.filter { known.add(it.id) }.forEach(replyItems::add)
                            currentPage = result.nextPage
                            replyNextCursor = result.nextCursor
                            hasMore = result.hasMore
                            render()
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            if (requestToken != replyRequestToken ||
                                !replyPageVisible || parsedVideo?.aid != video.aid
                            ) return@runOnUiThread
                            loading = false
                            hasMore = true
                            render()
                            more.text = "回复加载失败：${error.message ?: "网络异常"} · 点击重试"
                            if (replyItems.isEmpty()) {
                                android.util.Log.w("BiliDlComments", "Public comment replies could not be loaded", error)
                            }
                        }
                    }
                }
            }
        }
        more.setOnClickListener { loadReplies(false) }

        val send = chip("发送回复", true)
        body.addView(send, LinearLayout.LayoutParams(match, dp(48)).apply {
            topMargin = dp(8)
        })
        replyPage.addView(
            body,
            FrameLayout.LayoutParams(match, replySheetHeight, Gravity.BOTTOM)
        )
        dragHandle.setOnTouchListener(object : View.OnTouchListener {
            private var downY = 0f
            private var dragging = false
            override fun onTouch(view: View, event: android.view.MotionEvent): Boolean {
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> {
                        downY = event.rawY
                        dragging = true
                        return true
                    }
                    android.view.MotionEvent.ACTION_MOVE -> {
                        if (!dragging) return false
                        val offset = (event.rawY - downY).coerceAtLeast(0f)
                        body.translationY = offset
                        return true
                    }
                    android.view.MotionEvent.ACTION_UP,
                    android.view.MotionEvent.ACTION_CANCEL -> {
                        if (!dragging) return false
                        dragging = false
                        if (body.translationY > dp(96)) {
                            closeReplyPage()
                        } else {
                            body.animate().translationY(0f).setDuration(180).start()
                        }
                        return true
                    }
                }
                return false
            }
        })

        rootFrame.addView(replyPage, FrameLayout.LayoutParams(match, match))
        replyPage.bringToFront()
        rootFrame.requestLayout()
        send.setOnClickListener {
            if (!replyPageVisible || !requireInteractionLogin()) return@setOnClickListener
            val message = editor.text?.toString()?.trim().orEmpty()
            if (message.isBlank()) {
                editor.error = "请输入回复内容"
                return@setOnClickListener
            }
            setBusy(send, true)
            backgroundExecutor.execute {
                try {
                    repositoryWithSavedCookie().sendVideoComment(
                        aid = video.aid,
                        message = BiliCommentReplyMessagePolicy.compose(
                            message = message,
                            rootId = rootComment.id,
                            parentId = targetParentId,
                            parentName = targetParentName
                        ),
                        rootId = rootComment.id,
                        parentId = targetParentId
                    )
                    runOnUiThread {
                        if (!replyPageVisible) return@runOnUiThread
                        setBusy(send, false)
                        editor.setText("")
                        targetParentId = rootComment.id
                        targetParentName = rootComment.userName
                        editor.hint = "回复这条评论…"
                        toast("回复发送成功")
                        loadReplies(true)
                    }
                } catch (error: Exception) {
                    runOnUiThread {
                        if (!replyPageVisible) return@runOnUiThread
                        setBusy(send, false)
                        handleInteractionFailure(error, "回复发送失败")
                    }
                }            }
        }
        loadReplies(true)
    }

    private fun confirmDeleteComment(
        video: BiliVideo,
        comment: BiliComment,
        onDeleted: () -> Unit
    ) {
        if (!requireInteractionLogin()) return
        if (currentUserMid <= 0L || comment.userMid != currentUserMid) {
            toast("只能删除自己发布的评论")
            return
        }
        biliVdlAlertDialogBuilder()
            .setTitle("删除评论")
            .setMessage("删除后无法恢复，确定继续吗？")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                backgroundExecutor.execute {
                    val result = runCatching {
                        repositoryWithSavedCookie().deleteVideoComment(video.aid, comment.id)
                    }
                    runOnUiThread {
                        result.onSuccess {
                            onDeleted()
                            toast("评论已删除")
                        }.onFailure { error ->
                            handleInteractionFailure(error, "删除评论失败")
                        }
                    }
                }
            }
            .show()
    }

    private fun showCommentReportDialog(video: BiliVideo, comment: BiliComment) {
        if (!requireInteractionLogin()) return
        val reasonCodes = intArrayOf(
            1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 0
        )
        val reasons = arrayOf(
            "垃圾广告", "色情", "刷屏", "引战", "剧透", "政治", "人身攻击",
            "内容不相关", "违法违规", "低俗", "非法网站", "赌博诈骗",
            "传播不实信息", "怂恿教唆", "侵犯隐私", "抢楼", "青少年不良信息",
            "其他原因"
        )
        biliVdlAlertDialogBuilder()
            .setTitle("举报评论 · ${comment.userName}")
            .setItems(reasons) { _, which ->
                val reason = reasonCodes[which]
                if (reason == 0) {
                    val input = EditText(this).apply {
                        hint = "补充说明（可选）"
                        minLines = 2
                        maxLines = 4
                        textSize = 14f
                        minHeight = dp(88)
                        setPadding(dp(12), dp(8), dp(12), dp(8))
                        background = getDrawable(com.sxsbsxs.bilivdl.ui.R.drawable.bg_input_outline)
                    }
                    biliVdlAlertDialogBuilder()
                        .setTitle("其他举报原因")
                        .setView(input)
                        .setNegativeButton("取消", null)
                        .setPositiveButton("提交") { _, _ ->
                            submitCommentReport(video, comment, reason, input.text?.toString().orEmpty())
                        }
                        .show()
                } else {
                    submitCommentReport(video, comment, reason, "")
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun submitCommentReport(
        video: BiliVideo,
        comment: BiliComment,
        reason: Int,
        detail: String
    ) {
        if (!requireInteractionLogin()) return
        backgroundExecutor.execute {
            try {
                repositoryWithSavedCookie().reportVideoComment(
                    aid = video.aid,
                    rpid = comment.id,
                    reason = reason,
                    content = detail
                )
                runOnUiThread { toast("举报已提交，感谢反馈") }
            } catch (error: Exception) {
                runOnUiThread { handleInteractionFailure(error, "举报提交失败") }
            }
        }
    }

    private fun performCommentLike(video: BiliVideo, comment: BiliComment) {
        if (!requireInteractionLogin()) return
        if (!commentLikeRequests.tryBegin(comment.id)) return
        detailCommentsAdapter?.setLikePending(comment.id, true)
        backgroundExecutor.execute {
            val result = runCatching {
                repositoryWithSavedCookie().likeVideoComment(
                    video.aid, comment.id, !comment.likedByMe
                )
            }
            runOnUiThread {
                commentLikeRequests.finish(comment.id)
                detailCommentsAdapter?.setLikePending(comment.id, false)
                if (isFinishing || isDestroyed || parsedVideo?.aid != video.aid) {
                    return@runOnUiThread
                }
                result.onSuccess {
                    loadVideoComments(video, true)
                }.onFailure { error ->
                    handleInteractionFailure(error, "评论点赞失败")
                }
            }
        }
    }

    private fun loadRelatedVideos(video: BiliVideo) {
        if (!::detailRelatedContainer.isInitialized) return
        detailRelatedVideos.clear()
        detailRelatedStatus = "正在加载相关推荐…"
        refreshDetailCompose?.invoke()
        detailRelatedContainer.removeAllViews()
        detailRelatedContainer.addView(TextView(this).apply {
            text = "正在加载相关推荐…"
            textSize = 12f
            setTextColor(sub)
            setPadding(dp(8), dp(12), dp(8), dp(12))
        })
        backgroundExecutor.execute {
            try {
                val related = repositoryWithSavedCookie().getRelatedVideos(video.aid)
                runOnUiThread {
                    if (detailPage == null || parsedVideo?.aid != video.aid) return@runOnUiThread
                    detailRelatedContainer.removeAllViews()
                    val visibleRelated = related.filterNot { it.aid == video.aid }.take(8)
                    detailRelatedVideos.clear()
                    detailRelatedVideos.addAll(visibleRelated)
                    detailRelatedStatus = if (visibleRelated.isEmpty()) "暂无相关推荐" else ""
                    visibleRelated.forEach { item ->
                        detailRelatedContainer.addView(
                            buildRelatedCard(item),
                            LinearLayout.LayoutParams(match, wrap).apply {
                                bottomMargin = dp(7)
                            }
                        )
                    }
                    if (visibleRelated.isEmpty()) {
                        detailRelatedContainer.addView(createRelatedRetryView("暂无相关推荐 · 点击重试", video))
                    }
                    refreshDetailCompose?.invoke()
                }
            } catch (_: Exception) {
                runOnUiThread {
                    if (detailPage != null && parsedVideo?.aid == video.aid) {
                        detailRelatedContainer.removeAllViews()
                        detailRelatedVideos.clear()
                        detailRelatedStatus = "相关推荐暂不可用 · 点击可重试"
                        detailRelatedContainer.addView(createRelatedRetryView("相关推荐暂不可用 · 点击重试", video))
                        refreshDetailCompose?.invoke()
                    }
                }
            }
        }
    }

    private fun createRelatedRetryView(label: String, video: BiliVideo): View =
        TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(sub)
            isClickable = true
            isFocusable = true
            setPadding(dp(8), dp(12), dp(8), dp(12))
            setBackgroundResource(android.R.drawable.list_selector_background)
            setOnClickListener { loadRelatedVideos(video) }
        }

    private fun xmlEscape(value: String): String {
        return value.replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }

    private fun createDashManifestFile(source: BiliPlaySource, durationSeconds: Int): File? {
        val videoUrl = source.videoUrls.firstOrNull() ?: return null
        val videoInit = source.videoInitializationRange?.takeIf { it.isNotBlank() } ?: return null
        val videoIndex = source.videoIndexRange?.takeIf { it.isNotBlank() } ?: return null
        val audioUrl = source.audioUrls.firstOrNull()
        val audioInit = source.audioInitializationRange?.takeIf { it.isNotBlank() }
        val audioIndex = source.audioIndexRange?.takeIf { it.isNotBlank() }
        if (!audioUrl.isNullOrBlank() && (audioInit == null || audioIndex == null)) return null
        val duration = durationSeconds.coerceAtLeast(1)
        val xml = StringBuilder()
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        xml.append("<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" type=\"static\" profiles=\"urn:mpeg:dash:profile:isoff-on-demand:2011\" minBufferTime=\"PT1.5S\" mediaPresentationDuration=\"PT")
            .append(duration).append("S\">")
        xml.append("<Period duration=\"PT").append(duration).append("S\">")
        xml.append("<AdaptationSet id=\"1\" contentType=\"video\" mimeType=\"video/mp4\" segmentAlignment=\"true\">")
        xml.append("<Representation id=\"video\" bandwidth=\"").append(source.videoBandwidth.coerceAtLeast(1L))
            .append("\" codecs=\"").append(xmlEscape(source.videoCodecs)).append("\"")
        if (source.width > 0) xml.append(" width=\"").append(source.width).append("\"")
        if (source.height > 0) xml.append(" height=\"").append(source.height).append("\"")
        if (source.frameRate.isNotBlank()) xml.append(" frameRate=\"").append(xmlEscape(source.frameRate)).append("\"")
        xml.append(">")
        xml.append("<BaseURL>").append(xmlEscape(videoUrl)).append("</BaseURL>")
        xml.append("<SegmentBase indexRange=\"").append(xmlEscape(videoIndex)).append("\" indexRangeExact=\"true\"><Initialization range=\"")
            .append(xmlEscape(videoInit)).append("\" /></SegmentBase>")
        xml.append("</Representation></AdaptationSet>")
        if (!audioUrl.isNullOrBlank() && audioInit != null && audioIndex != null) {
            xml.append("<AdaptationSet id=\"2\" contentType=\"audio\" mimeType=\"audio/mp4\" segmentAlignment=\"true\">")
            xml.append("<Representation id=\"audio\" bandwidth=\"").append(source.audioBandwidth.coerceAtLeast(1L))
                .append("\" codecs=\"").append(xmlEscape(source.audioCodecs)).append("\">")
            xml.append("<BaseURL>").append(xmlEscape(audioUrl)).append("</BaseURL>")
            xml.append("<SegmentBase indexRange=\"").append(xmlEscape(audioIndex)).append("\" indexRangeExact=\"true\"><Initialization range=\"")
                .append(xmlEscape(audioInit)).append("\" /></SegmentBase>")
            xml.append("</Representation></AdaptationSet>")
        }
        xml.append("</Period></MPD>")

        val directory = File(cacheDir, "bilidl_playback").apply { mkdirs() }
        directory.listFiles()?.filter {
            it.extension == "mpd" && System.currentTimeMillis() - it.lastModified() > 24L * 60L * 60L * 1000L
        }?.forEach { it.delete() }
        return File(directory, "play_" + System.currentTimeMillis() + ".mpd").apply {
            writeText(xml.toString(), Charsets.UTF_8)
        }
    }
    private fun startPlayback(
        video: BiliVideo,
        playerView: PlayerView,
        statusView: TextView,
        autoPlay: Boolean
    ) {
        val requestToken = ++playerRequestToken
        currentPlayer?.release()
        currentPlayer = null
        playerView.player = null
        statusView.text = "正在向 B 站获取播放地址…"

        backgroundExecutor.execute {
            try {
                val cookie = SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
                val source = BiliRepository { cookie }.getPlaySource(video, selectedQualityId)
                val mediaHeaders = BiliPlayUrlPolicy.mediaRequestHeaders(video.aid)
                val playbackSource = BiliPlaybackCdnSelector.rankSource(source, mediaHeaders)
                val playbackCandidates = BiliPlaybackCdnPolicy.fallbackCandidates(playbackSource)
                runOnUiThread {
                    if (requestToken != playerRequestToken || detailPlayerView !== playerView || detailPage == null) {
                        return@runOnUiThread
                    }
                    val requestedQualityLabel = qualityLabelForSelection(video)
                    val actualQualityLabel = BiliQualitySelector.actualQualityLabel(
                        video.qualities,
                        playbackSource.qualityId,
                        playbackSource.height
                    )
                    val playbackQualityLabel = BiliQualitySelector.playbackStatusLabel(
                        requestedQualityLabel,
                        actualQualityLabel
                    )
                    val dataSourceFactory = DefaultHttpDataSource.Factory()
                        .setUserAgent(BiliPlayUrlPolicy.PLAYER_USER_AGENT)
                        .setAllowCrossProtocolRedirects(true)
                        .setDefaultRequestProperties(mediaHeaders)
                    val progressiveFactory = ProgressiveMediaSource.Factory(dataSourceFactory)
                    val defaultDataSource = DefaultDataSource.Factory(this, dataSourceFactory)

                    fun createPlaybackMediaSource(candidate: BiliPlaybackCandidate): MediaSource {
                        val videoUrl = candidate.videoUrl
                        if (videoUrl != null) {
                            val candidateSource = playbackSource.copy(
                                videoUrls = listOf(videoUrl),
                                audioUrls = listOfNotNull(candidate.audioUrl),
                                directUrls = emptyList()
                            )
                            val manifestFile = createDashManifestFile(candidateSource, video.durationSeconds)
                            if (manifestFile != null) {
                                return DashMediaSource.Factory(defaultDataSource).createMediaSource(
                                    MediaItem.Builder()
                                        .setUri(Uri.fromFile(manifestFile))
                                        .setMimeType(MimeTypes.APPLICATION_MPD)
                                        .build()
                                )
                            }
                            val videoSource = progressiveFactory.createMediaSource(
                                MediaItem.Builder()
                                    .setUri(videoUrl)
                                    .setMimeType(MimeTypes.VIDEO_MP4)
                                    .build()
                            )
                            val audioUrl = candidate.audioUrl
                            if (audioUrl.isNullOrBlank()) return videoSource
                            val audioSource = progressiveFactory.createMediaSource(
                                MediaItem.Builder()
                                    .setUri(audioUrl)
                                    .setMimeType(MimeTypes.AUDIO_MP4)
                                    .build()
                            )
                            return MergingMediaSource(videoSource, audioSource)
                        }
                        val directUrl = candidate.directUrl
                            ?: throw IOException("B 站没有返回可播放的视频流")
                        return progressiveFactory.createMediaSource(
                            MediaItem.Builder()
                                .setUri(directUrl)
                                .setMimeType(MimeTypes.VIDEO_MP4)
                                .build()
                        )
                    }

                    if (playbackCandidates.isEmpty()) {
                        throw IOException("B 站没有返回可播放的视频流")
                    }
                    val player = ExoPlayer.Builder(this)
                        .setSeekBackIncrementMs(10_000L)
                        .setSeekForwardIncrementMs(10_000L)
                        .build()
                    var activeCandidateIndex = 0
                    currentPlayer = player
                    playerView.player = player
                    player.addListener(object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (currentPlayer !== player || requestToken != playerRequestToken) return
                            statusView.text = when (playbackState) {
                                Player.STATE_BUFFERING -> "正在缓冲视频…"
                                Player.STATE_READY -> "正在播放 · " + playbackQualityLabel
                                Player.STATE_ENDED -> "播放结束"
                                else -> statusView.text
                            }
                            detailDanmakuOverlay?.invalidate()
                        }

                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            if (currentPlayer !== player || requestToken != playerRequestToken) return
                            detailDanmakuOverlay?.invalidate()
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            if (currentPlayer !== player || requestToken != playerRequestToken) return
                            val nextCandidateIndex = activeCandidateIndex + 1
                            if (BiliPlaybackRetryPolicy.shouldTryNext(
                                    error.errorCodeName,
                                    nextCandidateIndex,
                                    playbackCandidates.size
                                )
                            ) {
                                val resumePosition = player.currentPosition.coerceAtLeast(0L)
                                val resumeWhenReady = player.playWhenReady
                                activeCandidateIndex = nextCandidateIndex
                                val nextCandidate = playbackCandidates[activeCandidateIndex]
                                statusView.text = "当前线路连接失败，正在切换备用线路（" +
                                    (activeCandidateIndex + 1) + "/" + playbackCandidates.size + "）…"
                                val fallbackSource = runCatching {
                                    createPlaybackMediaSource(nextCandidate)
                                }.getOrElse { fallbackError ->
                                    statusView.text = "备用线路准备失败：" +
                                        (fallbackError.message ?: "未知错误")
                                    return
                                }
                                player.setMediaSource(fallbackSource, true)
                                player.prepare()
                                if (resumePosition > 0L) player.seekTo(resumePosition)
                                player.playWhenReady = resumeWhenReady
                                return
                            }
                            statusView.text = "播放失败：" + error.errorCodeName +
                                "。已尝试可用备用线路，可重新进入视频或切换画质。"
                        }
                    })
                    player.setMediaSource(createPlaybackMediaSource(playbackCandidates.first()))
                    player.prepare()
                    player.playWhenReady = autoPlay
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (requestToken == playerRequestToken && detailPlayerView === playerView) {
                        statusView.text = error.message ?: "获取播放地址失败，请检查网络或账号权限"
                    }
                }
            }
        }
    }

    private fun BiliVideo.toBiliVdlUiVideo(): com.sxsbsxs.bilivdl.ui.BiliVdlVideo =
        com.sxsbsxs.bilivdl.ui.BiliVdlVideo(
            title = title,
            cover = coverUrl.orEmpty(),
            author = uploader,
            play = formatCount(viewCount),
            duration = formatDuration(durationSeconds),
            bvid = bvid.orEmpty(),
            aid = aid,
            description = description,
            authorMid = ownerMid,
            authorAvatarUrl = ownerAvatarUrl,
            publishTime = publishTime,
            viewCountText = formatCount(viewCount) + " 播放",
            danmakuCountText = formatCount(danmakuCount) + " 弹幕",
            likeCountText = formatCount(likeCount),
            coinCountText = formatCount(coinCount),
            favoriteCountText = formatCount(favoriteCount),
            publishTimeText = if (publishTime > 0L) formatPublishDate(publishTime) else "",
            userLiked = userLiked,
            userCoin = userCoin,
            userFavorited = userFavorited,
            pageCount = pages.size.coerceAtLeast(1),
            currentPage = page,
            pages = pages.map { part ->
                com.sxsbsxs.bilivdl.ui.BiliVdlPage(
                    pageNumber = part.pageNumber,
                    cid = part.cid,
                    part = part.part,
                    durationSeconds = part.durationSeconds
                )
            },
            tags = tags,
            categoryName = categoryName
        )

    private fun closeVideoDetail() {
        activeReplyPageClose?.invoke()
        detailLoadToken++
        playerRequestToken++
        currentPlayer?.release()
        currentPlayer = null
        savedPlayerScreenBrightness?.let { originalBrightness ->
            val params = window.attributes
            params.screenBrightness = originalBrightness
            window.attributes = params
            savedPlayerScreenBrightness = null
        }
        danmakuRequestToken++
        commentsRequestToken++
        detailDanmakuOverlay?.clear()
        detailDanmakuOverlay = null
        detailPlayerView?.player = null
        detailPlayerView = null
        detailPlaybackStatus = null
        detailQualityLabel = null
        detailSpeedButton = null
        detailDanmakuButton = null
        detailHtmlWebView?.let { webView ->
            webView.removeJavascriptInterface("BiliVideoDetail")
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
        detailHtmlWebView = null
        detailPlayerOverlayHost = null
        detailRelatedVideos.clear()
        detailRelatedStatus = "正在加载相关推荐…"
        detailPage?.let { rootFrame.removeView(it) }
        detailPage = null
        refreshDetailCompose = null
        detailSearchItem = null
        if (::mainContainer.isInitialized) {
            mainContainer.visibility = View.VISIBLE
            mainContainer.bringToFront()
            mainContainer.findViewById<BottomNavigationView>(
                com.sxsbsxs.bilivdl.ui.R.id.bottom_navigation
            )?.apply {
                visibility = View.VISIBLE
                alpha = 1f
                isEnabled = true
                isClickable = true
                bringToFront()
                requestLayout()
            }
        }
    }

    private fun showUploaderActions(mid: Long, uploader: String) {
        if (mid <= 0L) {
            toast("没有获取到 UP 主 UID")
            return
        }
        biliVdlAlertDialogBuilder()
            .setTitle(uploader.ifBlank { "UP 主" })
            .setItems(arrayOf("投稿视频 · 多选批量下载", "合集 / 系列 · 多选批量下载")) { _, which ->
                if (which == 0) showUploaderBatchPicker(mid, uploader)
                else showUploaderCollections(mid, uploader)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showUploaderBatchPicker(mid: Long, uploader: String) {
        toast("正在读取 UP 主投稿…")
        backgroundExecutor.execute {
            try {
                val repository = BiliRepository {
                    SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
                }
                val firstPage = repository.getUploaderVideos(mid, page = 1, pageSize = 30)
                runOnUiThread {
                    if (!isFinishing) {
                        showArchiveSelectionDialog(
                            title = (uploader.ifBlank { "UP 主" }) + " · 投稿视频",
                            firstPage = firstPage,
                            loadPage = { page -> repository.getUploaderVideos(mid, page, 30) }
                        )
                    }
                }
            } catch (error: Exception) {
                runOnUiThread { toast(error.message ?: "读取 UP 主投稿失败") }
            }
        }
    }

    private fun showUploaderCollections(mid: Long, uploader: String) {
        toast("正在读取 UP 主合集与系列…")
        backgroundExecutor.execute {
            try {
                val collections = BiliRepository {
                    SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
                }.getUploaderCollections(mid, page = 1, pageSize = 50)
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    val labels = collections.map { item ->
                        val type = if (item.isSeries) "系列" else "合集"
                        "$type · ${item.title} · ${item.videoCount} 个视频"
                    }.toTypedArray()
                    biliVdlAlertDialogBuilder()
                        .setTitle((uploader.ifBlank { "UP 主" }) + " · 选择合集")
                        .setItems(labels) { _, which ->
                            showCollectionBatchPicker(mid, collections[which])
                        }
                        .setNegativeButton("取消", null)
                        .show()
                }
            } catch (error: Exception) {
                runOnUiThread { toast(error.message ?: "读取 UP 主合集失败") }
            }
        }
    }

    private fun showCollectionBatchPicker(mid: Long, collection: BiliCreatorCollection) {
        toast("正在读取「${collection.title}」…")
        backgroundExecutor.execute {
            try {
                val repository = BiliRepository {
                    SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
                }
                val firstPage = repository.getCollectionVideos(
                    mid = mid,
                    collectionId = collection.id,
                    isSeries = collection.isSeries,
                    page = 1,
                    pageSize = 30
                )
                runOnUiThread {
                    if (!isFinishing) {
                        showArchiveSelectionDialog(
                            title = (if (collection.isSeries) "系列 · " else "合集 · ") + collection.title,
                            firstPage = firstPage,
                            loadPage = { page ->
                                repository.getCollectionVideos(
                                    mid = mid,
                                    collectionId = collection.id,
                                    isSeries = collection.isSeries,
                                    page = page,
                                    pageSize = 30
                                )
                            }
                        )
                    }
                }
            } catch (error: Exception) {
                runOnUiThread { toast(error.message ?: "读取合集视频失败") }
            }
        }
    }

    private fun showArchiveSelectionDialog(
        title: String,
        firstPage: BiliArchivePage,
        loadPage: (Int) -> BiliArchivePage
    ) {
        val videos = ArrayList(firstPage.videos.distinctBy { it.bvid })
        val selectedIds = LinkedHashSet<String>()
        var currentPage = firstPage.page
        var totalCount = firstPage.total
        var hasMore = firstPage.hasMore
        var loadingMore = false
        var updatingSelection = false

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(12))
        }
        val summary = TextView(this).apply {
            textSize = 12f
            setTextColor(sub)
            setPadding(0, 0, 0, dp(8))
        }
        content.addView(summary, LinearLayout.LayoutParams(match, wrap))

        val selectAll = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
            text = "全选"
            textSize = 14f
            setTextColor(ink)
            minHeight = dp(48)
        }
        content.addView(selectAll, LinearLayout.LayoutParams(match, wrap))

        val includeAllPages = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
            text = "每个稿件同时下载全部分 P"
            textSize = 14f
            setTextColor(ink)
            minHeight = dp(48)
            isChecked = false
        }
        content.addView(includeAllPages, LinearLayout.LayoutParams(match, wrap))

        val listScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = true
        }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        listScroll.addView(list, LinearLayout.LayoutParams(match, wrap))
        content.addView(listScroll, LinearLayout.LayoutParams(match, 0, 1f).apply {
            topMargin = dp(4)
            bottomMargin = dp(8)
        })

        val loadMoreButton = chip("加载更多", false)
        content.addView(loadMoreButton, LinearLayout.LayoutParams(match, dp(48)))
        val addButton = pillButton("加入下载（0）", true)
        content.addView(addButton, LinearLayout.LayoutParams(match, dp(48)).apply {
            topMargin = dp(8)
        })

        val dialog = biliVdlAlertDialogBuilder()
            .setTitle(title)
            .setView(content)
            .setNegativeButton("取消", null)
            .create()

        fun updateSelectionSummary() {
            summary.text = "已选 ${selectedIds.size} 项" +
                (if (totalCount > 0L) " / $totalCount" else "")
            addButton.text = "加入下载（${selectedIds.size}）"
            updatingSelection = true
            selectAll.isChecked = videos.isNotEmpty() && videos.all { it.bvid in selectedIds }
            selectAll.isEnabled = videos.isNotEmpty()
            updatingSelection = false
            loadMoreButton.visibility =
                if (hasMore && videos.size < 500) View.VISIBLE else View.GONE
            loadMoreButton.text = if (loadingMore) "正在加载…" else "加载更多"
            loadMoreButton.isEnabled = !loadingMore
        }

        fun renderVideoRows() {
            list.removeAllViews()
            updatingSelection = true
            videos.forEachIndexed { index, item ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(4), 0, dp(4))
                }
                val check = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
                    text = item.title
                    textSize = 14f
                    setTextColor(ink)
                    minHeight = dp(48)
                    isChecked = item.bvid in selectedIds
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selectedIds.add(item.bvid) else selectedIds.remove(item.bvid)
                        updateSelectionSummary()
                    }
                }
                row.addView(check, LinearLayout.LayoutParams(match, wrap))
                row.addView(TextView(this).apply {
                    text = item.author + "  ·  " + item.duration + "  ·  " + formatCount(item.viewCount) + " 播放"
                    textSize = 12f
                    setTextColor(sub)
                    setPadding(dp(34), 0, 0, dp(4))
                }, LinearLayout.LayoutParams(match, wrap))
                list.addView(row, LinearLayout.LayoutParams(match, wrap))
                if (index < videos.lastIndex) {
                    list.addView(View(this).apply { setBackgroundColor(field) },
                        LinearLayout.LayoutParams(match, dp(1)))
                }
            }
            updatingSelection = false
            updateSelectionSummary()
        }

        selectAll.setOnCheckedChangeListener { _, checked ->
            if (updatingSelection) return@setOnCheckedChangeListener
            if (checked) videos.forEach { selectedIds.add(it.bvid) }
            else videos.forEach { selectedIds.remove(it.bvid) }
            renderVideoRows()
        }

        loadMoreButton.setOnClickListener {
            if (loadingMore || !hasMore || videos.size >= 500) return@setOnClickListener
            loadingMore = true
            updateSelectionSummary()
            backgroundExecutor.execute {
                val next = runCatching { loadPage(currentPage + 1) }
                runOnUiThread {
                    if (!dialog.isShowing) return@runOnUiThread
                    loadingMore = false
                    next.onSuccess { result ->
                        val known = videos.mapTo(HashSet()) { it.bvid }
                        val additions = result.videos.filter { known.add(it.bvid) }
                        videos.addAll(additions)
                        currentPage = result.page
                        totalCount = maxOf(totalCount, result.total)
                        hasMore = result.hasMore && videos.size < 500
                        renderVideoRows()
                        if (additions.isEmpty() && hasMore) {
                            loadMoreButton.text = "本页没有新视频 · 继续加载"
                        }
                    }.onFailure { error ->
                        updateSelectionSummary()
                        toast(error.message ?: "加载下一页失败")
                    }
                }
            }
        }

        addButton.setOnClickListener {
            val selected = videos.filter { it.bvid in selectedIds }
            if (selected.isEmpty()) {
                toast("请先选择要下载的视频")
                return@setOnClickListener
            }
            dialog.dismiss()
            enqueueArchiveBatch(selected, includeAllPages.isChecked, title)
        }

        renderVideoRows()
        dialog.show()
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.94f).toInt(),
            (resources.displayMetrics.heightPixels * 0.82f).toInt()
        )
    }

    private fun enqueueArchiveBatch(
        selectedVideos: List<BiliSearchVideo>,
        includeAllPages: Boolean,
        batchTitle: String
    ) {
        if (selectedVideos.isEmpty()) return
        val audioOnly = false
        val downloadDanmaku = false
        val downloadSubtitles = false
        toast("正在逐条解析所选视频并准备下载…")
        backgroundExecutor.execute {
            val repository = BiliRepository {
                SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
            }
            val prepared = ArrayList<DownloadSpec>()
            var skipped = 0
            selectedVideos.distinctBy { it.bvid }.forEachIndexed { videoIndex, item ->
                try {
                    val identity = item.bvid.ifBlank { "av${item.aid}" }
                    val detail = repository.inspect("https://www.bilibili.com/video/$identity")
                    val pages = if (includeAllPages) detail.pages.sortedBy { it.pageNumber } else emptyList()
                    if (pages.isEmpty()) {
                        prepared += DownloadSpec(
                            video = detail,
                            qualityId = preferredQualityId(detail.qualities),
                            audioOnly = audioOnly,
                            downloadDanmaku = downloadDanmaku,
                            downloadSubtitles = downloadSubtitles,

                        )
                    } else {
                        pages.forEach { page ->
                            val partVideo = if (page.cid == detail.cid) {
                                detail
                            } else {
                                repository.inspect(pageUrl(detail, page))
                            }
                            prepared += DownloadSpec(
                                video = partVideo,
                                qualityId = preferredQualityId(partVideo.qualities),
                                audioOnly = audioOnly,
                                downloadDanmaku = downloadDanmaku,
                                downloadSubtitles = downloadSubtitles,

                            )
                        }
                    }
                } catch (_: Exception) {
                    skipped++
                }
                if ((videoIndex + 1) % 10 == 0 || videoIndex == selectedVideos.lastIndex) {
                    runOnUiThread {
                        if (!isFinishing) {
                            say("正在解析批量任务：${videoIndex + 1}/${selectedVideos.size}", sub)
                        }
                    }
                }
            }

            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                val batchId = System.currentTimeMillis()
                prepared.forEachIndexed { index, spec ->
                    val id = "bili_batch_${batchId}_${spec.video.aid}_${spec.video.page}_$index"
                    downloadSpecs[id] = spec
                    persistDownloadSpec(id, spec)
                    addDownload(id, spec.video.title, spec.video.cover)
                    enqueueDownload(id, spec)
                }
                say("", sub)
                if (prepared.isNotEmpty()) selectTab(1)
                val message = buildString {
                    append("「")
                    append(batchTitle)
                    append("」已加入 ")
                    append(prepared.size)
                    append(" 个下载任务")
                    if (skipped > 0) append("；有 $skipped 个稿件解析失败")
                }
                toast(message)
            }
        }
    }


    private fun formatCount(value: Long): String {
        val count = value.coerceAtLeast(0L)
        return when {
            count >= 100_000_000L -> String.format(java.util.Locale.getDefault(), "%.1f亿", count / 100_000_000.0)
            count >= 10_000L -> String.format(java.util.Locale.getDefault(), "%.1f万", count / 10_000.0)
            else -> count.toString()
        }
    }

    private fun formatPublishDate(timestamp: Long): String {
        return runCatching {
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
                .format(java.util.Date(timestamp * 1000L))
        }.getOrDefault("")
    }

    private fun onDownloadClicked() {
        val video = parsedVideo
        if (video == null) {
            toast("请先解析一个 B站视频")
            return
        }
        val quality = selectedQualityId.takeIf { it > 0 }
            ?: video.qualities.firstOrNull()?.id ?: 80
        toast("正在获取 BVD 式音视频规格列表…")
        backgroundExecutor.execute {
            try {
                val repository = BiliRepository {
                    SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
                }
                val options = repository.getDownloadStreamOptions(video, quality)
                runOnUiThread {
                    if (isFinishing || parsedVideo?.cid != video.cid) return@runOnUiThread
                    showDownloadOptions(video, quality, options)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    toast("获取音视频规格失败：" + (error.message ?: "未知错误"))
                }
            }
        }
    }

    private fun showDownloadOptions(
        video: BiliVideo,
        quality: Int,
        options: BiliDownloadStreamOptions,
        batchPages: List<BiliPage>? = null
    ) {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        // The options exceed the height of some phone screens. A bounded
        // viewport keeps the lower controls reachable by vertical swiping.
        val scrollHeight = minOf(
            dp(560),
            (resources.displayMetrics.heightPixels * 0.62f).toInt()
        ).coerceAtLeast(dp(180))
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = true
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(content, ViewGroup.LayoutParams(match, wrap))
            layoutParams = ViewGroup.LayoutParams(match, scrollHeight)
        }
        val videoSummary = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = shape(
                BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised),
                14,
                BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val coverPreview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = shape(field, 9)
            setImageBitmap(video.cover)
            contentDescription = "当前视频封面"
        }
        videoSummary.addView(coverPreview, LinearLayout.LayoutParams(dp(92), dp(56)))
        val summaryText = LinearLayout(this).apply {            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        summaryText.addView(TextView(this).apply {
            text = video.title
            textSize = 14f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
        }, LinearLayout.LayoutParams(match, wrap))
        summaryText.addView(TextView(this).apply {
            text = "视频流 ${options.videoChoices.size} 项  ·  音频流 ${options.audioChoices.size} 项"
            textSize = 12f
            setTextColor(sub)
            setPadding(0, dp(4), 0, 0)
        }, LinearLayout.LayoutParams(match, wrap))
        videoSummary.addView(summaryText, LinearLayout.LayoutParams(0, wrap, 1f))
        content.addView(videoSummary, LinearLayout.LayoutParams(match, wrap).apply {
            bottomMargin = dp(16)
        })

        content.addView(TextView(this).apply {
            text = "分别选择视频流与音频流"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
        }, LinearLayout.LayoutParams(match, wrap))

        fun addSection(title: String): TextView {
            return TextView(this).apply {
                text = title
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ink)
                setPadding(0, dp(16), 0, dp(8))
            }.also { content.addView(it, LinearLayout.LayoutParams(match, wrap)) }
        }

        addSection("视频流 · 画质 / 编码 / 码率")
        val videoLabels = options.videoChoices.map { it.label }.ifEmpty {
            listOf(if (options.direct) "B站直连媒体流" else "单流媒体（MP4）")
        }
        var selectedVideoIndex = BiliVideoCodecPreferencePolicy.preferredIndex(
            options.videoChoices,
            quality,
            prefs.getInt(
                BiliVideoCodecPreferencePolicy.PREF_KEY,
                BiliVideoCodecPreferencePolicy.AUTO
            ),
            supportsAv1Muxing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ) ?: 0
        val videoChoiceButton = buildChoiceButton(
            "视频流规格",
            videoLabels,
            selectedVideoIndex
        ) {
            selectedVideoIndex = it
        }.apply {
            isEnabled = options.videoChoices.isNotEmpty()
        }
        content.addView(videoChoiceButton, LinearLayout.LayoutParams(match, dp(48)))

        addSection("音频流 · 编码 / 码率")
        val audioLabels = options.audioChoices.map { it.label }.ifEmpty {
            listOf("B站没有返回可用的 AAC 音频轨")
        }
        var selectedAudioIndex = 0
        val audioChoiceButton = buildChoiceButton("音频流规格", audioLabels) {
            selectedAudioIndex = it
        }.apply {
            isEnabled = options.audioChoices.isNotEmpty()
        }
        content.addView(audioChoiceButton, LinearLayout.LayoutParams(match, dp(48)))

        var selectedMediaMode = when {
            !options.direct && options.videoChoices.isNotEmpty() && options.audioChoices.isNotEmpty() -> 0
            options.direct || options.videoChoices.isNotEmpty() -> 1
            else -> 2
        }
        val combineEnabled = !options.direct && options.videoChoices.isNotEmpty() &&
            options.audioChoices.isNotEmpty()
        val videoOnlyEnabled = options.direct || options.videoChoices.isNotEmpty()
        val audioOnlyEnabled = options.audioChoices.isNotEmpty()
        lateinit var updateMediaOptionStyles: () -> Unit
        lateinit var updateStreamEnabledState: () -> Unit

        fun createMediaOption(label: String, mode: Int, enabled: Boolean): MaterialButton =
            MaterialButton(
                this,
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                text = label
                isAllCaps = false
                isEnabled = enabled
                minHeight = dp(50)
                insetTop = 0
                insetBottom = 0
                cornerRadius = dp(12)
                strokeWidth = dp(1)
                strokeColor = ColorStateList.valueOf(
                    BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
                )
                backgroundTintList = ColorStateList.valueOf(
                    BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_secondary_bg)
                )
                setTextColor(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_secondary_text))
                tag = label
                setPadding(dp(16), dp(8), dp(16), dp(8))
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                setOnClickListener {
                    if (!enabled) return@setOnClickListener
                    selectedMediaMode = mode
                    updateMediaOptionStyles()
                    updateStreamEnabledState()
                }
            }

        val combinedOption = createMediaOption("视频 + 音频  ·  合并 MP4", 0, combineEnabled)
        val videoOnlyOption = createMediaOption(
            if (options.direct) "保存 B 站直连视频" else "仅视频  ·  不合并音频",
            1,
            videoOnlyEnabled
        )
        val audioOption = createMediaOption("仅音频  ·  M4A", 2, audioOnlyEnabled)

        updateMediaOptionStyles = {
            fun style(button: MaterialButton, selected: Boolean, enabled: Boolean) {
                button.backgroundTintList = ColorStateList.valueOf(
                    BiliVdlUiKit.color(
                        this@MainActivity,
                        com.sxsbsxs.bilivdl.ui.R.color.surface
                    )
                )
                button.strokeWidth = if (selected) dp(2) else dp(1)
                button.strokeColor = ColorStateList.valueOf(
                    BiliVdlUiKit.color(
                        this@MainActivity,
                        if (selected) com.sxsbsxs.bilivdl.ui.R.color.brand_dark
                        else com.sxsbsxs.bilivdl.ui.R.color.outline_subtle
                    )
                )
                button.setTextColor(
                    BiliVdlUiKit.color(
                        this@MainActivity,
                        com.sxsbsxs.bilivdl.ui.R.color.content_primary
                    )
                )
                button.alpha = if (enabled) 1f else 0.5f
                button.text = button.tag?.toString().orEmpty()
            }
            style(combinedOption, selectedMediaMode == 0, combineEnabled)
            style(videoOnlyOption, selectedMediaMode == 1, videoOnlyEnabled)
            style(audioOption, selectedMediaMode == 2, audioOnlyEnabled)
        }

        content.addView(combinedOption, LinearLayout.LayoutParams(match, dp(50)).apply {
            topMargin = dp(8)
        })
        content.addView(videoOnlyOption, LinearLayout.LayoutParams(match, dp(50)).apply {
            topMargin = dp(8)
        })
        content.addView(audioOption, LinearLayout.LayoutParams(match, dp(50)).apply {
            topMargin = dp(8)
        })

        val outputFormat = BiliDownloadOutputFormatPolicy.resolve(
            if (options.direct) options.directFormat else "dash",
            options.directMimeType,
            isDash = !options.direct
        )
        val outputExtensionChoices = outputFormat?.allowedExtensions.orEmpty()
        val configuredOutputExtension = outputFormat?.let {
            BiliDownloadOutputFormatPolicy.configuredDefaultExtension(
                it,
                mp4Preference = prefs.getString("mp4_output_extension", "mp4"),
                flvPreference = prefs.getString("flv_output_extension", "flv")
            )
        }.orEmpty()
        var selectedOutputExtension = configuredOutputExtension
            .takeIf { it in outputExtensionChoices }
            ?: outputFormat?.defaultExtension.orEmpty()
        val outputExtensionLabels = when {
            selectedMediaMode == 2 -> listOf("仅音频固定为 .m4a")
            outputFormat == null -> listOf("无法识别 B站本次返回的容器")
            else -> outputExtensionChoices.map { ".$it" }
        }
        addSection("输出容器与文件后缀")
        val outputExtensionButton = buildChoiceButton(
            "保存后缀",
            outputExtensionLabels,
            outputExtensionChoices.indexOf(selectedOutputExtension).coerceAtLeast(0)
        ) {
            selectedOutputExtension = outputExtensionChoices.getOrNull(it)
                ?: outputFormat?.defaultExtension.orEmpty()
        }.apply {
            isEnabled = selectedMediaMode != 2 && outputFormat != null &&
                outputExtensionChoices.isNotEmpty()
        }
        content.addView(outputExtensionButton, LinearLayout.LayoutParams(match, dp(48)))
        content.addView(TextView(this).apply {
            text = when {
                selectedMediaMode == 2 -> "音频轨会封装为 M4A，不受视频后缀选项影响。"
                outputFormat == null -> "B站没有明确返回可识别的媒体容器；为避免生成伪装格式的文件，本次会阻止下载。"
                outputFormat.sourceExtension == "m4s" ->
                    "B站返回 DASH .m4s 分轨；下载器会将视频和音频合并，最后保存为 MP4 容器家族。"
                outputFormat.allowedExtensions.size > 1 ->
                    "当前源容器：${outputFormat.sourceDescription}。可选后缀是同一容器的命名别名，不会转码。"
                else ->
                    "当前源容器：${outputFormat.sourceDescription}。仅保存为 B站实际返回的格式，不会仅靠改后缀转换。"
            }
            textSize = 12f
            setTextColor(sub)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }, LinearLayout.LayoutParams(match, wrap))

        updateStreamEnabledState = {
            val audioOnly = selectedMediaMode == 2
            val videoOnly = selectedMediaMode == 1
            videoChoiceButton.isEnabled = !audioOnly && !options.direct && options.videoChoices.isNotEmpty()
            audioChoiceButton.isEnabled = !videoOnly && options.audioChoices.isNotEmpty()
            outputExtensionButton.isEnabled = !audioOnly && outputFormat != null &&
                outputExtensionChoices.isNotEmpty()
        }
        updateMediaOptionStyles()
        updateStreamEnabledState()

        addSection("下载速度 · 并发连接数")
        var selectedConcurrencyIndex = prefs.getInt(
            "concurrent",
            DownloadConcurrencyPolicy.DEFAULT_INDEX
        ).coerceIn(0, DownloadConcurrencyPolicy.MAX_INDEX)
        val concurrencyGroup = com.google.android.material.chip.ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            chipSpacingHorizontal = dp(8)
            chipSpacingVertical = dp(4)
        }
        val concurrencyChips = listOf(1, 2, 3, 5, 8, 16, 32, 64, 128, 256).mapIndexed { index, connections ->
            com.google.android.material.chip.Chip(this).apply {
                id = View.generateViewId()
                text = "$connections 连接"
                isCheckable = true
                isClickable = true
                isChecked = index == selectedConcurrencyIndex
                chipCornerRadius = dp(16).toFloat()
                chipStrokeWidth = dp(1).toFloat()
                chipStrokeColor = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(
                        BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark),
                        BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
                    )
                )
                chipMinHeight = dp(40).toFloat()
                textSize = 14f
                chipBackgroundColor = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(
                        BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_secondary_bg),
                        BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_secondary_bg)
                    )
                )
                setTextColor(
                    ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(
                            BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary),
                            BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary)
                        )
                    )
                )
            }.also { concurrencyGroup.addView(it) }
        }
        concurrencyGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull()
            selectedConcurrencyIndex = concurrencyChips.indexOfFirst { it.id == checkedId }
                .takeIf { it >= 0 } ?: selectedConcurrencyIndex
        }
        content.addView(concurrencyGroup, LinearLayout.LayoutParams(match, wrap).apply {
            topMargin = dp(4)
        })

        addSection("失败自动重试")
        val retryValues = intArrayOf(0, 1, 3, 5)
        val retryLabels = arrayOf("关闭", "1 次", "3 次", "5 次")
        val configuredRetryCount = prefs.getInt("download_retry_count", 3)
        var selectedRetryIndex = retryValues.indexOf(configuredRetryCount).takeIf { it >= 0 } ?: 2
        val retryGroup = com.google.android.material.chip.ChipGroup(this).apply {
            isSingleSelection = true
            isSelectionRequired = true
            chipSpacingHorizontal = dp(8)
            chipSpacingVertical = dp(4)
        }
        val retryChips = retryLabels.mapIndexed { index, label ->
            com.google.android.material.chip.Chip(this).apply {
                id = View.generateViewId()
                text = label
                isCheckable = true
                isClickable = true
                isChecked = index == selectedRetryIndex
                chipCornerRadius = dp(16).toFloat()
                chipStrokeWidth = dp(1).toFloat()
                chipStrokeColor = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(
                        BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark),
                        BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
                    )
                )
                chipMinHeight = dp(40).toFloat()
                textSize = 14f
                chipBackgroundColor = ColorStateList(
                    arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(
                        BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_primary_bg),
                        BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_secondary_bg)
                    )
                )
                setTextColor(
                    ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(
                            BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_primary_text),
                            BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_secondary_text)
                        )
                    )
                )
            }.also { retryGroup.addView(it) }
        }
        retryGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedRetryIndex = retryChips.indexOfFirst { it.id == checkedIds.firstOrNull() }
                .takeIf { it >= 0 } ?: selectedRetryIndex
        }
        content.addView(retryGroup, LinearLayout.LayoutParams(match, wrap))
        content.addView(TextView(this).apply {
            text = "此项仅影响当前任务；重试次数沿用设置页默认值作为初始选择。"
            textSize = 12f
            setTextColor(sub)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }, LinearLayout.LayoutParams(match, wrap))
        content.addView(TextView(this).apply {
            text = "连接数越高不代表固定 MB/s；线路和 CDN 会影响实际速度，过多连接也可能触发限流。"
            textSize = 12f
            setTextColor(sub)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }, LinearLayout.LayoutParams(match, wrap))

        addSection("附加文件 · 可多选")
        val coverOption = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
            text = "视频封面（JPG）"
            isChecked = prefs.getBoolean("default_download_cover", false)
            isEnabled = !video.coverUrl.isNullOrBlank()
            textSize = 14f
        }
        val danmakuOption = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
            text = "弹幕文件（XML）"
            isChecked = prefs.getBoolean("default_download_danmaku", false)
            textSize = 14f
        }
        val subtitleOption = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
            text = "字幕文件（SRT）"
            isChecked = prefs.getBoolean("default_download_subtitles", false)
            textSize = 14f
        }
        val optionTint = ColorStateList.valueOf(
            BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_primary_bg)
        )
        listOf(coverOption, danmakuOption, subtitleOption).forEach {
            it.buttonTintList = optionTint
            it.setTextColor(ink)
        }
        content.addView(coverOption)
        content.addView(danmakuOption)
        content.addView(subtitleOption)

        addSection("文件保存名")
        val fileNameFormatOptions = listOf(
            "默认命名（AV号 - 视频标题）",
            "AV号 - 视频标题 - 分P",
            "UP主 - AV号 - 视频标题",
            "AV号 - 视频标题"
        )
        var selectedFileNameFormatIndex = 0
        val fileNameFormatButton = buildChoiceButton(
            "文件名格式",
            fileNameFormatOptions,
            selectedFileNameFormatIndex
        ) {
            selectedFileNameFormatIndex = it
        }.apply {
            isEnabled = batchPages.isNullOrEmpty()
        }
        content.addView(fileNameFormatButton, LinearLayout.LayoutParams(match, dp(48)))
        content.addView(TextView(this).apply {
            text = if (batchPages.isNullOrEmpty()) {
                "默认按 AV号-视频标题命名；多P视频自动追加分P序号。"
            } else {
                "批量分P视频会自动追加分P序号。"
            }
            textSize = 12f
            setTextColor(sub)
            setPadding(dp(4), dp(4), dp(4), 0)
        }, LinearLayout.LayoutParams(match, wrap))
        val customFileNameInput = EditText(this).apply {
            hint = "也可以直接输入自定义文件名（不含扩展名）"
            textSize = 14f
            setTextColor(ink)
            setHintTextColor(sub)
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = shape(BiliVdlUiKit.color(
                this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface
            ), 12, BiliVdlUiKit.color(
                this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle
            ))
        }
        content.addView(customFileNameInput, LinearLayout.LayoutParams(match, dp(48)).apply {
            topMargin = dp(8)
        })
        content.addView(TextView(this).apply {
            text = "自由输入优先于上方预设；支持 {AV号}、{视频标题}、{分P标题}、{UP主名称}、{视频编号}、{分P序号}。留空则使用 AV号-视频标题 格式。"
            textSize = 12f
            setTextColor(sub)
            setPadding(dp(4), dp(4), dp(4), 0)
        }, LinearLayout.LayoutParams(match, wrap))
        content.addView(TextView(this).apply {
            text = if (options.direct) {
                "封装格式：保留 B 站直连流的原始格式（例如 FLV 或 MP4），不会仅靠改后缀转换。"
            } else {
                "封装格式：视频与音频合并为 MP4；仅音频保存为 M4A。其他后缀需要真实转封装/转码，目前不会伪造。"
            }
            textSize = 12f
            setTextColor(sub)
            setPadding(dp(4), dp(4), dp(4), 0)
        }, LinearLayout.LayoutParams(match, wrap))
        content.addView(TextView(this).apply {
            text = if (options.direct) {
                "B站本次只返回直连媒体文件，将按原始媒体格式保存。"
            } else {
                "规格以当前视频接口实际返回为准；选定流会保存在任务中，重试不会自动换成其他码率。"
            }
            textSize = 12f
            setTextColor(sub)
            setPadding(dp(4), dp(8), dp(4), 0)
        }, LinearLayout.LayoutParams(match, wrap))

        biliVdlAlertDialogBuilder()
            .setTitle("下载设置")
            .setView(scroll)
            .setNegativeButton("取消", null)
            .setPositiveButton("开始下载") { _, _ ->
                try {
                val audioOnly = selectedMediaMode == 2
                val videoOnly = selectedMediaMode == 1
                val includeAudio = !videoOnly
                val videoChoice = if (!audioOnly && !options.direct) {
                    options.videoChoices.getOrNull(selectedVideoIndex)
                } else null
                val audioChoice = if (includeAudio) {
                    options.audioChoices.getOrNull(selectedAudioIndex)
                } else null
                if (audioOnly && audioChoice == null) {
                    toast("当前没有可用的 AAC 音频流")
                    return@setPositiveButton
                }
                if (selectedMediaMode == 0 && audioChoice == null) {
                    toast("请选择一个实际可用的 AAC 音频流")
                    return@setPositiveButton
                }
                if (!audioOnly && outputFormat == null) {
                    toast("无法确认 B站返回的媒体容器，本次已停止下载以避免错误后缀")
                    return@setPositiveButton
                }
                val selectedQuality = videoChoice?.id
                    ?: video.qualities.firstOrNull()?.id
                    ?: quality
                val spec = DownloadSpec(
                    video = video,
                    qualityId = selectedQuality,
                    audioOnly = audioOnly,
                    downloadDanmaku = danmakuOption.isChecked,
                    downloadSubtitles = subtitleOption.isChecked,
                    downloadCover = coverOption.isChecked,
                    videoStreamChoice = videoChoice,
                    audioStreamChoice = audioChoice,
                    includeAudio = includeAudio,
                    concurrencyIndex = selectedConcurrencyIndex,
                    fileNameOverride = if (batchPages.isNullOrEmpty()) {
                        val partName = video.pages.firstOrNull { it.pageNumber == video.page }?.part.orEmpty()
                        val customTemplate = customFileNameInput.text.toString().trim()
                        val presetTemplate = when (selectedFileNameFormatIndex) {
                            1 -> "AV{AV号}-{视频标题}-{分P标题}-{分P序号}"
                            2 -> "{UP主名称}-AV{AV号}-{视频标题}-{分P序号}"
                            3 -> "AV{AV号}-{视频标题}-{分P序号}"
                            else -> ""
                        }
                        val template = customTemplate.ifBlank { presetTemplate }
                        if (template.isBlank()) "" else {
                            val invalidToken = BiliDownloadFileNamePolicy.validateTemplate(template)
                            if (invalidToken != null) {
                                toast(invalidToken)
                                return@setPositiveButton
                            }
                            BiliDownloadFileNamePolicy.render(
                                template = template,
                                defaultTemplate = BiliDownloadFileNamePolicy.DEFAULT_VIDEO_TEMPLATE,
                                videoName = video.title,
                                partName = partName,
                                bvid = video.bvid.orEmpty(),
                                upName = video.uploader,
                                page = video.page.toString().takeIf { video.pageCount > 1 }.orEmpty(),
                                aid = video.aid.toString()
                            )
                        }
                    } else {
                        ""
                    },
                    retryCount = retryValues[selectedRetryIndex],
                    outputExtension = if (audioOnly) "auto" else selectedOutputExtension
                )
                prefs.edit()
                    .putInt("concurrent", selectedConcurrencyIndex)
                    .apply()
                if (batchPages.isNullOrEmpty()) {
                    val id = "bili_" + System.currentTimeMillis()
                    try {
                        downloadSpecs[id] = spec
                        persistDownloadSpec(id, spec)
                        addDownload(id, video.title, video.cover)
                        enqueueDownload(id, spec)
                        // Keep the current video/detail route alive after submission.
                        // Closing the player and immediately replacing the retained tab from
                        // a dialog callback can tear down Compose/player views while the
                        // WorkManager observer is attaching, making a successful enqueue look
                        // like the app silently exited. The Downloads tab remains available
                        // for live progress and can be opened explicitly by the user.
                        android.util.Log.i("BiliDlDownload", "Task $id enqueued; keeping current detail route")
                        toast("已加入下载任务，可在底部「下载」查看进度")
                    } catch (error: Exception) {
                        val reason = formatTaskSubmissionFailure(error)
                        android.util.Log.e("BiliDlDownload", "Unable to enqueue task $id", error)
                        if (items.containsKey(id)) {
                            failDownload(id, "添加下载任务失败：$reason")
                        }
                        biliVdlAlertDialogBuilder()
                            .setTitle("无法创建下载任务")
                            .setMessage("文件名和下载选项已读取，但任务提交失败。视频详情页已保留，没有退出应用。\n\n失败原因：$reason")
                            .setPositiveButton("知道了", null)
                            .show()
                    }
                } else {
                    try {
                        enqueueBatchPages(video, batchPages, spec)
                    } catch (error: Exception) {
                        val reason = formatTaskSubmissionFailure(error)
                        android.util.Log.e("BiliDlDownload", "Unable to enqueue batch download", error)
                        biliVdlAlertDialogBuilder()
                            .setTitle("无法创建批量下载任务")
                            .setMessage(reason)
                            .setPositiveButton("知道了", null)
                            .show()
                    }
                }
                } catch (error: Throwable) {
                    // Filename rendering, option validation, task persistence and WorkManager
                    // submission all run from this dialog callback. Previously only the final
                    // enqueue call was guarded, so an exception earlier in the callback could
                    // escape Android's click listener and close the Activity without feedback.
                    val reason = formatTaskSubmissionFailure(error)
                    android.util.Log.e("BiliDlDownload", "Unhandled download-dialog submission failure", error)
                    runCatching {
                        biliVdlAlertDialogBuilder()
                            .setTitle("下载任务未能创建")
                            .setMessage("下载设置未能提交，当前页面已保留。\n\n失败原因：$reason")
                            .setPositiveButton("知道了", null)
                            .show()
                    }.onFailure {
                        android.util.Log.e("BiliDlDownload", "Unable to show submission error dialog", it)
                        toast("下载任务未能创建：$reason")
                    }
                }
            }
            .show()
    }

    private fun formatTaskSubmissionFailure(error: Throwable): String {
        val chain = generateSequence(error) { it.cause }.take(8).toList()
        val types = chain.map { it.javaClass.simpleName.ifBlank { it.javaClass.name } }
            .distinct()
            .joinToString(" → ")
        val details = mutableListOf("异常链：$types")
        val patternError = chain.filterIsInstance<java.util.regex.PatternSyntaxException>().firstOrNull()
        if (patternError != null) {
            details += "根本原因：PatternSyntaxException"
            details += "正则错误：${patternError.description}"
            details += "错误正则：${patternError.pattern}"
            details += "错误位置：${patternError.index}"
        } else {
            val root = chain.lastOrNull()
            val message = root?.message?.trim()?.takeIf(String::isNotBlank)
                ?: chain.firstNotNullOfOrNull { it.message?.trim()?.takeIf(String::isNotBlank) }
                ?: "异常未提供详细文本"
            details += "根本原因：${root?.javaClass?.simpleName ?: "Exception"}"
            details += "详细信息：$message"
        }
        // Preserve class-initialization context such as "Could not initialize class d5.L".
        chain.mapNotNull { it.message?.trim()?.takeIf(String::isNotBlank) }
            .distinct()
            .filterNot { message -> details.any { it.endsWith(message) } }
            .forEach { details += "调用上下文：$it" }
        return details.joinToString("\n").take(1800)
    }

    private fun enqueueDownload(id: String, spec: DownloadSpec) {
        val networkType = if (prefs.getBoolean("wifi_only", true)) {
            androidx.work.NetworkType.UNMETERED
        } else {
            androidx.work.NetworkType.CONNECTED
        }
        val constraints = androidx.work.Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .build()
        val request = OneTimeWorkRequestBuilder<BiliDownloadWorker>()
            .setConstraints(constraints)
            .setInputData(
                workDataOf(
                    BiliDownloadWorker.KEY_TASK_ID to id,
                    BiliDownloadWorker.KEY_BVID to spec.video.bvid.orEmpty(),
                    BiliDownloadWorker.KEY_AID to spec.video.aid,
                    BiliDownloadWorker.KEY_CID to spec.video.cid,
                    BiliDownloadWorker.KEY_PAGE to spec.video.page,
                    BiliDownloadWorker.KEY_DURATION to spec.video.durationSeconds,
                    BiliDownloadWorker.KEY_TITLE to spec.video.title,
                    BiliDownloadWorker.KEY_UPLOADER to spec.video.uploader,
                    BiliDownloadWorker.KEY_PART_NAME to spec.video.pages
                        .firstOrNull { it.pageNumber == spec.video.page }?.part.orEmpty(),
                    BiliDownloadWorker.KEY_PAGE_COUNT to spec.video.pages.size,
                    BiliDownloadWorker.KEY_COVER_URL to spec.video.coverUrl.orEmpty(),
                    BiliDownloadWorker.KEY_QUALITY to spec.qualityId,
                    BiliDownloadWorker.KEY_AUDIO_ONLY to spec.audioOnly,
                    BiliDownloadWorker.KEY_DOWNLOAD_DANMAKU to spec.downloadDanmaku,
                    BiliDownloadWorker.KEY_DOWNLOAD_SUBTITLES to spec.downloadSubtitles,
                    BiliDownloadWorker.KEY_DOWNLOAD_COVER to spec.downloadCover,
                    BiliDownloadWorker.KEY_VIDEO_CHOICE to (spec.videoStreamChoice?.toStorage() ?: ""),
                    BiliDownloadWorker.KEY_AUDIO_CHOICE to (spec.audioStreamChoice?.toStorage() ?: ""),
                    BiliDownloadWorker.KEY_INCLUDE_AUDIO to spec.includeAudio,
                    BiliDownloadWorker.KEY_CONCURRENT to DownloadConcurrencyPolicy.connectionsForIndex(
                        spec.concurrencyIndex
                    ),
                    BiliDownloadWorker.KEY_FILE_NAME_OVERRIDE to spec.fileNameOverride,
                    BiliDownloadWorker.KEY_RETRY_COUNT to spec.retryCount,
                    BiliDownloadWorker.KEY_OUTPUT_EXTENSION to spec.outputExtension
                )
            )
            .setBackoffCriteria(
                androidx.work.BackoffPolicy.EXPONENTIAL,
                30L,
                java.util.concurrent.TimeUnit.SECONDS
            )
            .addTag(DOWNLOAD_TAG)
            .build()

        setDownloadState(id, ST_WAITING, "等待下载")
        workManager.enqueueUniqueWork("bilidl_" + id, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        observeUniqueWork(id)
    }

    private fun observeUniqueWork(id: String) {
        workManager.getWorkInfosForUniqueWorkLiveData("bilidl_" + id).observe(this) { infos ->
            // APPEND_OR_REPLACE keeps earlier WorkInfo rows in the unique-work chain.
            // Selecting the first failed row can report a stale, detail-less failure
            // immediately after a new download has actually been enqueued.
            // Each task uses its own unique-work name. If the same task is
            // re-enqueued, WorkManager returns its current chain in enqueue order.
            val info = infos.lastOrNull()
            if (info != null) handleWorkInfo(id, info)
        }
    }

    private fun persistDownloadSpec(id: String, spec: DownloadSpec) {
        val value = JSONObject()
            .put("bvid", spec.video.bvid ?: "")
            .put("aid", spec.video.aid)
            .put("cid", spec.video.cid)
            .put("page", spec.video.page)
            .put("title", spec.video.title)
            .put("uploader", spec.video.uploader)
            .put("duration", spec.video.durationSeconds)
            .put("coverUrl", spec.video.coverUrl ?: "")
            .put("quality", spec.qualityId)
            .put("audioOnly", spec.audioOnly)
            .put("includeAudio", spec.includeAudio)
            .put("videoStreamChoice", spec.videoStreamChoice?.toStorage() ?: "")
            .put("audioStreamChoice", spec.audioStreamChoice?.toStorage() ?: "")
            .put("downloadDanmaku", spec.downloadDanmaku)
            .put("downloadSubtitles", spec.downloadSubtitles)
.put("downloadCover", spec.downloadCover)
            .put("concurrencyIndex", spec.concurrencyIndex)
            .put("fileNameOverride", spec.fileNameOverride)
            .put("retryCount", spec.retryCount)
            .put("outputExtension", spec.outputExtension)
        taskPrefs.edit().putString(id, value.toString()).apply()

        // Keep SharedPreferences readable for upgrades, while Room becomes the
        // durable index used by task history, retry and resource management.
        val entity = DownloadTaskEntity(
            taskId = id,
            bvid = spec.video.bvid,
            aid = spec.video.aid,
            cid = spec.video.cid,
            pageNumber = spec.video.page,
            title = spec.video.title,
            uploader = spec.video.uploader,
            durationSeconds = spec.video.durationSeconds,
            coverUrl = spec.video.coverUrl,
            qualityId = spec.qualityId,
            audioOnly = spec.audioOnly,
            downloadDanmaku = spec.downloadDanmaku,
            downloadSubtitles = spec.downloadSubtitles,
            downloadCover = spec.downloadCover,
            videoStreamChoice = spec.videoStreamChoice?.toStorage(),
            audioStreamChoice = spec.audioStreamChoice?.toStorage(),
            includeAudio = spec.includeAudio
        )
        downloadsViewModel.registerTask(entity)
    }

    private fun persistTaskPause(id: String, reason: String) {
        downloadsViewModel.markPaused(id, reason)
    }

    private fun handleWorkInfo(id: String, info: WorkInfo) {
        if (!items.containsKey(id)) return
        when (info.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
                setDownloadState(id, ST_WAITING, "等待下载")
            WorkInfo.State.RUNNING -> {
                val reportedProgress = info.progress.getInt(BiliDownloadWorker.KEY_PROGRESS, -1)
                val progress = if (reportedProgress >= 0) {
                    reportedProgress
                } else {
                    items[id]?.progress ?: 0
                }
                val detail = info.progress.getString(BiliDownloadWorker.KEY_DETAIL).orEmpty()
                updateDownload(id, progress, detail)
            }
            WorkInfo.State.SUCCEEDED -> {
                val uriText = info.outputData.getString(BiliDownloadWorker.KEY_URI)
                if (!uriText.isNullOrBlank()) savedFileUris[id] = Uri.parse(uriText)
                finishDownload(id, info.outputData.getString(BiliDownloadWorker.KEY_SIZE_TEXT) ?: "已保存")
            }
            WorkInfo.State.FAILED -> {
                val workerError = info.outputData.getString(BiliDownloadWorker.KEY_ERROR)
                    ?.takeIf { it.isNotBlank() }
                if (workerError != null) {
                    failDownload(id, workerError)
                } else {
                    // Some early Worker/foreground-start failures may have no output
                    // Data. The worker persists its exception to Room before returning;
                    // read that durable reason rather than showing a generic failure.
                    lifecycleScope.launch(Dispatchers.IO) {
                        val record = runCatching { downloadsViewModel.loadTask(id) }.getOrNull()
                        val reason = record?.errorMessage?.takeIf { it.isNotBlank() }
                            ?: record?.detail?.takeIf { it.isNotBlank() }
                            ?: "下载任务在工作线程启动阶段终止，系统没有返回异常详情"
                        withContext(Dispatchers.Main) { failDownload(id, reason) }
                    }
                }
            }
            WorkInfo.State.CANCELLED -> {
                persistTaskPause(id, "已暂停，可继续下载")
                setDownloadState(id, ST_PAUSED)
            }
        }
    }

    private fun restoreDownloadTasks() {
        taskPrefs.all.forEach { entry ->
            val id = entry.key
            val raw = entry.value as? String ?: return@forEach
            val json = try {
                JSONObject(raw)
            } catch (_: Exception) {
                taskPrefs.edit().remove(id).apply()
                return@forEach
            }
            val video = BiliVideo(
                bvid = json.optString("bvid").takeIf { it.isNotBlank() },
                aid = json.optLong("aid"),
                cid = json.optLong("cid"),
                page = json.optInt("page", 1),
                title = json.optString("title", "B站视频"),
                uploader = json.optString("uploader"),
                durationSeconds = json.optInt("duration"),
                coverUrl = json.optString("coverUrl").takeIf { it.isNotBlank() },
                cover = null,
                qualities = emptyList()
            )
            val spec = DownloadSpec(
                video,
                json.optInt("quality", 80),
                json.optBoolean("audioOnly", false),
                json.optBoolean("downloadDanmaku", false),
                json.optBoolean("downloadSubtitles", false),
                json.optBoolean("downloadCover", false),
                BiliStreamChoice.fromStorage(json.optString("videoStreamChoice")),
                BiliStreamChoice.fromStorage(json.optString("audioStreamChoice")),
                json.optBoolean("includeAudio", true),
                json.optInt("concurrencyIndex", prefs.getInt("concurrent", DownloadConcurrencyPolicy.DEFAULT_INDEX)),
                json.optString("fileNameOverride"),
                json.optInt("retryCount", -1),
                json.optString("outputExtension", "auto")
            )
            downloadSpecs[id] = spec
            if (!items.containsKey(id)) addDownload(id, video.title, null)
            persistDownloadSpec(id, spec) // one-time migration for installations using the old task store
            observeUniqueWork(id)
        }
    }

    private fun restoreRoomTasks() {
        lifecycleScope.launch(Dispatchers.IO) {
            val records = runCatching { downloadsViewModel.loadTasks() }
                .getOrElse { emptyList() }

            // Reconcile durable task metadata with WorkManager before touching the UI.
            // A missing WorkInfo means the process/task scheduler lost the execution
            // record; only then do we enqueue again. Existing work is observed, never
            // replaced, so process recovery cannot accidentally restart a live transfer.
            val recoveryPlan = records.map { task ->
                val needsExecution = task.status == DownloadTaskStatus.QUEUED ||
                    task.status == DownloadTaskStatus.RUNNING
                val workInfos = if (needsExecution) {
                    runCatching {
                        workManager.getWorkInfosForUniqueWork("bilidl_" + task.taskId)
                            .get(15, TimeUnit.SECONDS)
                    }.getOrNull()
                } else {
                    null
                }
                task to DownloadTaskRecoveryPolicy.decide(task.status, workInfos?.size)
            }

            withContext(Dispatchers.Main) {
                recoveryPlan.forEach { (task, shouldRequeue) ->
                    val video = BiliVideo(
                        bvid = task.bvid,
                        aid = task.aid,
                        cid = task.cid,
                        page = task.pageNumber,
                        title = task.title,
                        uploader = task.uploader,
                        durationSeconds = task.durationSeconds,
                        coverUrl = task.coverUrl,
                        cover = null,
                        qualities = emptyList()
                    )
                    val previousSpec = downloadSpecs[task.taskId]
                    val spec = DownloadSpec(
                        video = video,
                        qualityId = task.qualityId,
                        audioOnly = task.audioOnly,
                        downloadDanmaku = task.downloadDanmaku,
                        downloadSubtitles = task.downloadSubtitles,
                        downloadCover = task.downloadCover,
                        videoStreamChoice = BiliStreamChoice.fromStorage(task.videoStreamChoice),
                        audioStreamChoice = BiliStreamChoice.fromStorage(task.audioStreamChoice),
                        includeAudio = task.includeAudio,
                        concurrencyIndex = previousSpec?.concurrencyIndex
                            ?: prefs.getInt("concurrent", DownloadConcurrencyPolicy.DEFAULT_INDEX),
                        fileNameOverride = previousSpec?.fileNameOverride.orEmpty(),
                        retryCount = previousSpec?.retryCount ?: -1,
                        outputExtension = previousSpec?.outputExtension ?: "auto"
                    )
                    downloadSpecs[task.taskId] = spec
                    if (!items.containsKey(task.taskId)) addDownload(task.taskId, task.title, null)
                    // Room is the durable source of truth. Restore both progress and
                    // the last transfer phase before WorkManager emits its first update.
                    items[task.taskId]?.apply {
                        progress = task.progress.coerceIn(0, 100)
                        info = when (task.status) {
                            DownloadTaskStatus.FAILED ->
                                task.errorMessage?.takeIf { it.isNotBlank() } ?: task.detail
                            DownloadTaskStatus.PAUSED ->
                                task.stage.takeIf { it.isNotBlank() && it != "已暂停" } ?: task.detail
                            else -> task.stage.takeIf { it.isNotBlank() } ?: task.detail
                        }
                    }
                    when (task.status) {
                        DownloadTaskStatus.QUEUED, DownloadTaskStatus.RUNNING -> {
                            when (shouldRequeue) {
                                DownloadTaskRecoveryAction.ENQUEUE_MISSING_WORK -> enqueueDownload(task.taskId, spec)
                                DownloadTaskRecoveryAction.OBSERVE_EXISTING_WORK -> observeUniqueWork(task.taskId)
                                DownloadTaskRecoveryAction.RESTORE_TERMINAL_STATE -> Unit
                            }
                        }
                        DownloadTaskStatus.PAUSED -> setDownloadState(task.taskId, ST_PAUSED)
                        DownloadTaskStatus.FAILED -> failDownload(task.taskId, task.errorMessage ?: task.detail)
                        DownloadTaskStatus.COMPLETED -> {
                            task.outputUri?.let { savedFileUris[task.taskId] = Uri.parse(it) }
                            finishDownload(
                                task.taskId,
                                task.outputSizeBytes?.let(BiliDownloadEngine::formatSize) ?: "已保存"
                            )
                        }
                    }
                }
            }
        }
    }

    private fun onPauseClicked(id: String) {
        workManager.cancelUniqueWork("bilidl_" + id)
        persistTaskPause(id, "已暂停，可继续下载")
        // Keep the last transfer detail visible; the card already has a separate
        // paused status label and the saved phase is needed when the task resumes.
        setDownloadState(id, ST_PAUSED)
    }

    private fun onResumeClicked(id: String) {
        val spec = downloadSpecs[id]
        if (spec == null) {
            toast("任务参数已失效，请重新解析视频")
            return
        }
        enqueueDownload(id, spec)
    }

    private fun onDeleteClicked(id: String, deleteFile: Boolean) {
        workManager.cancelUniqueWork("bilidl_" + id)
        workManager.pruneWork()
        downloadSpecs.remove(id)
        taskPrefs.edit().remove(id).apply()
        val safeId = id.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80)
        java.io.File(filesDir, "bilidl_transfers").listFiles()
            ?.filter { it.name.startsWith("task_" + safeId) }
            ?.forEach { it.delete() }
        val savedUri = savedFileUris.remove(id)
        downloadsViewModel.deleteTask(id, deleteFile, savedUri)
    }

    private fun showTaskHistory(id: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val events = runCatching {
                downloadsViewModel.loadRecentEvents(id, 50)
            }.getOrElse { emptyList() }
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                if (events.isEmpty()) {
                    toast("暂时没有任务状态记录")
                    return@withContext
                }
                val lines = events.map { event ->
                    val time = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.getDefault())
                        .format(java.util.Date(event.createdAt))
                    time + "  ·  " + event.stage + "\\n" + event.message
                }.toTypedArray()
                biliVdlAlertDialogBuilder()
                    .setTitle("任务执行记录")
                    .setItems(lines, null)
                    .setPositiveButton("关闭", null)
                    .show()
            }
        }
    }

    private fun showTaskResources(id: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val resources = runCatching {
                downloadsViewModel.loadResources(id)
            }.getOrElse { emptyList() }
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed) return@withContext
                if (resources.isEmpty()) {
                    toast("没有找到已保存的资源记录")
                    return@withContext
                }
                val labels = resources.map { resource ->
                    val size = BiliDownloadEngine.formatSize(resource.sizeBytes)
                    resource.displayName + "  ·  " + size
                }.toTypedArray()
                biliVdlAlertDialogBuilder()
                    .setTitle("已保存的资源")
                    .setItems(labels) { _, index ->
                        val resource = resources[index]
                        openSavedResource(Uri.parse(resource.contentUri), resource.mimeType)
                    }
                    .setNegativeButton("关闭", null)
                    .show()
            }
        }
    }

    private fun openSavedResource(uri: Uri, mimeType: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType.ifBlank { contentResolver.getType(uri) ?: "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (_: Exception) {
            toast("没有可打开该资源的应用")
        }
    }

    private fun onOpenClicked(id: String) {
        val uri = savedFileUris[id]
        if (uri == null) {
            toast("文件记录不存在")
            return
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, contentResolver.getType(uri) ?: "video/*")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (_: Exception) {
            toast("没有可打开此文件的播放器")
        }
    }
    private fun onClearFinishedClicked() {
        val activeIds = items.keys
        taskPrefs.all.keys.filter { it !in activeIds }.forEach { taskPrefs.edit().remove(it).apply() }
        downloadSpecs.keys.toList().filter { it !in activeIds }.forEach(downloadSpecs::remove)
        savedFileUris.keys.toList().filter { it !in activeIds }.forEach(savedFileUris::remove)
        workManager.pruneWork()
        downloadsViewModel.deleteCompletedTasks()
    }

    @Volatile private var qrLoginGeneration = 0
    @Volatile private var qrLoginActive = false

    private fun onRequestQrCode() {
        val generation = ++qrLoginGeneration
        qrLoginActive = true
        qrIv.setImageDrawable(null)
        qrOverlay.text = "正在申请二维码…"
        qrOverlay.visibility = View.VISIBLE
        setQrStatus("正在连接 B站登录服务…")

        backgroundExecutor.execute {
            try {
                val session = BiliQrLoginClient.generate()
                val bitmap = BiliQrLoginClient.renderQr(session.url)
                runOnUiThread {
                    if (!isFinishing && generation == qrLoginGeneration && qrLoginActive) {
                        showQrCode(bitmap, session.url, session.key)
                        setQrStatus("请使用哔哩哔哩 App 扫描二维码")
                    }
                }

                val expiresAt = System.currentTimeMillis() + 180_000L
                var finished = false
                while (
                    !finished &&
                    qrLoginActive &&
                    generation == qrLoginGeneration &&
                    System.currentTimeMillis() < expiresAt
                ) {
                    when (val result = BiliQrLoginClient.poll(session)) {
                        is BiliQrPollResult -> when (result.state) {
                            BiliQrLoginState.WAITING -> Unit
                            BiliQrLoginState.SCANNED -> runOnUiThread {
                                if (generation == qrLoginGeneration && qrLoginActive) {
                                    setQrStatus("已扫描，请在哔哩哔哩 App 中确认登录")
                                }
                            }
                            BiliQrLoginState.EXPIRED -> {
                                finished = true
                                runOnUiThread {
                                    if (generation == qrLoginGeneration) showQrExpired()
                                }
                            }
                            BiliQrLoginState.SUCCESS -> {
                                val sessdata = result.sessdata
                                    ?: throw IOException("扫码成功，但没有获取到登录凭据")
                                val sessionCookie = result.cookieHeader
                                    ?.takeIf { it.isNotBlank() }
                                    ?: "SESSDATA=$sessdata"
                                if (!BiliQrLoginProtocol.hasInteractiveCredentials(sessionCookie)) {
                                    throw IOException(
                                        "B站已确认扫码，但没有返回完整的 bili_jct 凭据；为避免登录后无法点赞、关注和评论，请刷新二维码重试"
                                    )
                                }
                                val loginRepository = BiliRepository(cookieProvider = { sessionCookie })
                                val profile = loginRepository.getAccountProfile(sessionCookie)
                                val storedSessionCookie = runCatching {
                                    loginRepository.prepareCookieForMutations(sessionCookie)
                                }.getOrDefault(sessionCookie)
                                SecureCookieStore.save(this, storedSessionCookie)
                                finished = true
                                qrLoginActive = false
                                runOnUiThread {
                                    if (generation == qrLoginGeneration && !isFinishing) {
                                        loginSuccess(profile.name, null, profile.vip, profile.mid)
                                    }
                                }
                            }
                        }
                    }
                    if (!finished) Thread.sleep(2_000L)
                }

                if (
                    !finished &&
                    generation == qrLoginGeneration &&
                    qrLoginActive
                ) {
                    runOnUiThread {
                        if (generation == qrLoginGeneration) showQrExpired()
                    }
                }
            } catch (error: Exception) {
                if (generation == qrLoginGeneration && qrLoginActive) {
                    runOnUiThread {
                        if (generation == qrLoginGeneration) {
                            qrOverlay.text = "登录失败，点击刷新"
                            qrOverlay.visibility = View.VISIBLE
                            loginFailed(error.message ?: "B站扫码登录失败，请重试")
                        }
                    }
                }
            } finally {
                if (generation == qrLoginGeneration) qrLoginActive = false
            }
        }
    }

    private fun stopQrLogin() {
        qrLoginActive = false
        qrLoginGeneration++
    }

    private fun openCurrentQrLoginLink() {
        val currentUrl = currentQrLoginUrl
        val currentKey = currentQrLoginKey
        if (currentUrl.isNullOrBlank() || currentKey.isNullOrBlank()) {
            toast("二维码正在刷新或已过期，请等新二维码显示后再打开")
            return
        }
        val url = BiliQrLoginProtocol.normalizeQrLoginUrl(currentUrl, currentKey)
        if (url == null) {
            toast("二维码入口暂不支持，请刷新二维码")
            return
        }
        val uri = Uri.parse(url)
        val biliAppIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            setPackage("tv.danmaku.bili")
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        try {
            // Prefer the official Bilibili app; do not let a browser silently
            // take over a link that the UI explicitly advertises as app login.
            startActivity(biliAppIntent)
        } catch (_: android.content.ActivityNotFoundException) {
            runCatching {
                startActivity(
                    Intent(Intent.ACTION_VIEW, uri).apply {
                        addCategory(Intent.CATEGORY_BROWSABLE)
                    }
                )
            }.onFailure {
                toast("无法打开 B 站登录链接，请安装哔哩哔哩 App 或检查浏览器")
            }
        }
    }

    private fun onLogoutClicked() {
        val cookie = SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
        if (cookie.isNullOrBlank()) {
            SecureCookieStore.clear(this)
            logoutDone()
            return
        }
        biliVdlAlertDialogBuilder()
            .setTitle("退出 B 站账号")
            .setMessage("将向 B 站提交退出请求。服务端确认成功后，才会清除本机保存的登录凭据。")
            .setNegativeButton("取消", null)
            .setPositiveButton("确认退出") { _, _ ->
                val progress = showMaterialProgress("正在退出账号", "正在向 B 站提交退出请求…")
                backgroundExecutor.execute {
                    val result = runCatching { BiliRepository { cookie }.logout() }
                    runOnUiThread {
                        if (progress.dialog.isShowing) progress.dialog.dismiss()
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        result.onSuccess {
                            SecureCookieStore.clear(this)
                            logoutDone()
                        }.onFailure {
                            toast("B 站尚未确认退出，已保留本机登录凭据：${it.message ?: "请求失败"}")
                        }
                    }
                }
            }
            .show()
    }

    private fun onSettingChanged(key: String, value: Any) {
        if (key == "quality") refreshQuality()
    }
    private fun onChoosePathClicked() {
        biliVdlAlertDialogBuilder()
            .setTitle("下载保存位置")
            .setItems(arrayOf("选择文件夹…", "恢复默认目录（Download/BiliDl）")) { _, which ->
                when (which) {
                    0 -> downloadDirectoryPicker.launch(null)
                    1 -> {
                        prefs.edit()
                            .remove("download_tree_uri")
                            .remove("download_tree_label")
                            .apply()
                        refreshVisibleProfileSettings()
                        toast("已恢复默认保存位置：Download/BiliDl")
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun handleDownloadDirectoryResult(uri: Uri?) {
        if (uri == null) return
        try {
            val directory = DocumentFile.fromTreeUri(this, uri)
                ?: throw IOException("无法读取所选文件夹")
            if (!directory.isDirectory || !directory.canWrite()) {
                throw IOException("所选位置不是可写文件夹")
            }
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            val label = directory.name?.takeIf { it.isNotBlank() } ?: "自定义文件夹"
            prefs.edit()
                .putString("download_tree_uri", uri.toString())
                .putString("download_tree_label", label)
                .apply()
            refreshVisibleProfileSettings()
            toast("保存位置已更新：$label")
        } catch (error: Exception) {
            toast("无法使用这个文件夹：" + (error.message ?: "授权失败，请重新选择"))
        }
    }

    private fun refreshVisibleProfileSettings() {
        supportFragmentManager.fragments
            .filterIsInstance<ProfileFragment>()
            .forEach { it.refreshSettings() }
    }

    private fun onClearCacheClicked() {
        // bilidl_transfers contains resumable task chunks/checkpoints. Never erase it
        // from a generic cache action, otherwise paused downloads can no longer resume.
        val cleared = java.io.File(cacheDir, "bilidl").deleteRecursively()
        toast(
            if (cleared) "临时缓存已清理，下载任务和续传断点已保留"
            else "没有可清理的临时缓存，下载任务和续传断点已保留"
        )
    }

    private fun formatDuration(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val minutes = safe / 60
        val remainder = safe % 60
        return if (minutes >= 60) {
            String.format(java.util.Locale.US, "%d:%02d:%02d", minutes / 60, minutes % 60, remainder)
        } else {
            String.format(java.util.Locale.US, "%d:%02d", minutes, remainder)
        }
    }

    /**
     * Bilibili search/popular endpoints are not consistent: some return duration
     * as a formatted string (10:03), others expose the raw seconds (603).
     * Normalize both forms before the UI receives the video model.
     */
    private fun formatDurationText(value: String): String {
        val raw = value.trim()
        if (raw.isEmpty()) return ""
        val seconds = raw.toLongOrNull() ?: return raw
        if (seconds < 0L) return ""
        val minutes = seconds / 60L
        val remainder = seconds % 60L
        return if (minutes >= 60L) {
            String.format(
                java.util.Locale.US,
                "%d:%02d:%02d",
                minutes / 60L,
                minutes % 60L,
                remainder
            )
        } else {
            String.format(java.util.Locale.US, "%d:%02d", minutes, remainder)
        }
    }

    private fun preferredQualityId(qualities: List<BiliQuality>): Int {
        if (qualities.isEmpty()) return 80
        val target = when (prefs.getInt("quality", 0)) {
            1 -> 80
            2 -> 64
            3 -> 32
            4 -> 16
            else -> return qualities.first().id
        }
        return qualities.firstOrNull { it.id <= target }?.id ?: qualities.last().id
    }

    private fun qualityLabelForSelection(video: BiliVideo): String {
        return video.qualities.firstOrNull { it.id == selectedQualityId }?.label
            ?: video.qualities.firstOrNull()?.label
            ?: "自动"
    }

    private fun pageUrl(video: BiliVideo, page: BiliPage): String {
        val identity = video.bvid?.takeIf { it.isNotBlank() } ?: "av" + video.aid
        return "https://www.bilibili.com/video/" + identity + "?p=" + page.pageNumber
    }

    private fun showAvailablePages() {
        val video = parsedVideo ?: return
        val pages = video.pages.sortedBy { it.pageNumber }
        if (pages.size <= 1) return

        val labels = pages.map { page ->
            "P" + page.pageNumber + " · " + page.part + " · " + formatDuration(page.durationSeconds)
        }.toTypedArray()

        biliVdlAlertDialogBuilder()
            .setTitle("选择视频分P")
            .setItems(labels) { _, which ->
                onParseClicked(pageUrl(video, pages[which]))
            }
            .setPositiveButton("批量选择下载") { _, _ ->
                showBatchPageSelection(video, pages)
            }
            .setNeutralButton("下载全部 " + pages.size + " P") { _, _ ->
                downloadAllPages(video, pages)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** Multi-select parts and enqueue one real WorkManager task per selected part. */
    private fun showBatchPageSelection(video: BiliVideo, pages: List<BiliPage>) {
        if (pages.isEmpty()) return
        val labels = pages.map { page ->
            "P" + page.pageNumber + " · " + page.part + " · " + formatDuration(page.durationSeconds)
        }.toTypedArray()
        val checked = BooleanArray(pages.size)
        var downloadButton: android.widget.Button? = null
        var selectAllButton: android.widget.Button? = null
        val summary = TextView(this).apply {
            textSize = 12f
            setTextColor(sub)
            setPadding(0, 0, 0, dp(8))
        }
        val pageList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val pageChecks = pages.mapIndexed { index, _ ->
            com.google.android.material.checkbox.MaterialCheckBox(this).apply {
                text = labels[index]
                textSize = 14f
                setTextColor(ink)
                buttonTintList = android.content.res.ColorStateList.valueOf(pink)
                setPadding(dp(4), dp(4), dp(4), dp(4))
                setOnCheckedChangeListener { _, isChecked ->
                    checked[index] = isChecked
                    summary.text = "已选择 ${checked.count { it }} / ${pages.size} 个分P"
                    downloadButton?.isEnabled = checked.any { it }
                    selectAllButton?.text = if (checked.all { it }) "取消全选" else "全选"
                }
            }
        }
        pageChecks.forEach { check ->
            pageList.addView(check, LinearLayout.LayoutParams(match, wrap))
        }
        val pageScroll = ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            addView(pageList, LinearLayout.LayoutParams(match, wrap))
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
            addView(summary, LinearLayout.LayoutParams(match, wrap))
            addView(
                pageScroll,
                LinearLayout.LayoutParams(match, dp((pages.size * 44).coerceIn(132, 360)))
            )
        }
        summary.text = "已选择 0 / ${pages.size} 个分P"
        val dialog = biliVdlAlertDialogBuilder()
            .setTitle("批量选择分P")
            .setView(content)
            .setNegativeButton("取消", null)
            .setNeutralButton("全选", null)
            .setPositiveButton("下载选中", null)
            .create()

        dialog.setOnShowListener {
            downloadButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            selectAllButton = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
            downloadButton?.isEnabled = false
            downloadButton?.setOnClickListener {
                val selected = pages.filterIndexed { index, _ -> checked[index] }
                if (selected.isEmpty()) {
                    toast("请至少选择一个分P")
                    return@setOnClickListener
                }
                dialog.dismiss()
                downloadAllPages(video, selected)
            }
            selectAllButton?.setOnClickListener {
                val selectAll = checked.any { !it }
                pageChecks.forEach { it.isChecked = selectAll }
                selectAllButton?.text = if (selectAll) "取消全选" else "全选"
                downloadButton?.isEnabled = checked.any { it }
            }
        }
        dialog.show()
    }

    /**
     * BVD-style batch flow: select streams from the first chosen P, then match
     * the same quality/codec on each remaining P using a no-upgrade fallback.
     */
    private fun downloadAllPages(video: BiliVideo, pages: List<BiliPage>) {
        val ordered = pages.distinctBy { it.cid }.sortedBy { it.pageNumber }
        if (ordered.isEmpty()) return
        toast("正在读取首个分P的实际音视频轨道…")
        backgroundExecutor.execute {
            val result = runCatching {
                val repository = BiliRepository {
                    SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
                }
                val first = ordered.first()
                val firstVideo = if (first.cid == video.cid) video
                    else repository.inspect(pageUrl(video, first))
                val quality = preferredQualityId(firstVideo.qualities)
                val options = repository.getDownloadStreamOptions(firstVideo, quality)
                Triple(firstVideo, quality, options)
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { (firstVideo, quality, options) ->
                    showDownloadOptions(firstVideo, quality, options, batchPages = ordered)
                }.onFailure { error ->
                    toast("读取批量下载规格失败：" + (error.message ?: "未知错误"))
                }
            }
        }
    }

    /**
     * BVD's ASK strategy: for a P whose stream pair cannot match the first P,
     * show the real representations returned for that P. Runs on the preparation
     * worker and waits there; the Android main thread is never blocked.
     *
     * Negative: skip this P. Neutral: cancel the whole batch preparation.
     */
    private fun awaitBatchStreamSelection(
        video: BiliVideo,
        options: BiliDownloadStreamOptions,
        preferred: DownloadSpec,
        cancelled: java.util.concurrent.atomic.AtomicBoolean
    ): BatchStreamSelection? {
        if (options.direct) return null
        val hasVideo = options.videoChoices.isNotEmpty()
        val hasAudio = options.audioChoices.isNotEmpty()
        if (!hasVideo && !hasAudio) return null

        val latch = java.util.concurrent.CountDownLatch(1)
        val result = java.util.concurrent.atomic.AtomicReference<BatchStreamSelection?>()
        val dialogRef = java.util.concurrent.atomic.AtomicReference<AlertDialog?>()

        runOnUiThread {
            if (cancelled.get() || isFinishing || isDestroyed) {
                cancelled.set(true)
                latch.countDown()
                return@runOnUiThread
            }
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(8), dp(20), dp(4))
            }
            fun heading(value: String) {
                body.addView(TextView(this).apply {
                    text = value
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(sub)
                    setPadding(0, dp(12), 0, dp(4))
                }, LinearLayout.LayoutParams(match, wrap))
            }

            val videoToggle = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
                text = "下载视频轨"
                setTextColor(ink)
                isEnabled = hasVideo
                isChecked = hasVideo && !preferred.audioOnly
            }
            val audioToggle = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
                text = "下载音频轨"
                setTextColor(ink)
                isEnabled = hasAudio
                isChecked = hasAudio && preferred.includeAudio
            }
            body.addView(videoToggle)
            body.addView(audioToggle)

            var selectedVideoIndex = options.videoChoices.indexOfFirst {
                it.id == preferred.videoStreamChoice?.id &&
                    (preferred.videoStreamChoice?.let(it::sameCodecAs) == true)
            }.coerceAtLeast(0)
            var selectedAudioIndex = options.audioChoices.indexOfFirst {
                it.id == preferred.audioStreamChoice?.id &&
                    (preferred.audioStreamChoice?.let(it::sameCodecAs) == true)
            }.coerceAtLeast(0)
            val videoChoiceButton = buildChoiceButton(
                "视频规格",
                options.videoChoices.map { it.label },
                selectedVideoIndex
            ) { selectedVideoIndex = it }
            val audioChoiceButton = buildChoiceButton(
                "音频规格",
                options.audioChoices.map { it.label },
                selectedAudioIndex
            ) { selectedAudioIndex = it }
            if (hasVideo) {
                heading("视频规格 · 画质 / 编码 / 码率")
                body.addView(videoChoiceButton, LinearLayout.LayoutParams(match, dp(48)))
            }
            if (hasAudio) {
                heading("音频规格 · 编码 / 码率")
                body.addView(audioChoiceButton, LinearLayout.LayoutParams(match, dp(48)))
            }

            fun updateSelectionControls() {
                videoChoiceButton.isEnabled = hasVideo && videoToggle.isChecked
                audioChoiceButton.isEnabled = hasAudio && audioToggle.isChecked
            }
            videoToggle.setOnCheckedChangeListener { _, _ -> updateSelectionControls() }
            audioToggle.setOnCheckedChangeListener { _, _ -> updateSelectionControls() }
            updateSelectionControls()

            body.addView(TextView(this).apply {
                text = "可只选视频、只选音频，或同时选择两条轨道。未选择的轨道不会加入该分P任务。"
                textSize = 12f
                setTextColor(sub)
                setPadding(0, dp(12), 0, dp(4))
            }, LinearLayout.LayoutParams(match, wrap))

            val dialog = biliVdlAlertDialogBuilder()
                .setTitle("P${video.page} 规格不一致")
                .setView(body)
                .setNegativeButton("跳过此P") { _, _ -> latch.countDown() }
                .setNeutralButton("取消整批") { _, _ ->
                    cancelled.set(true)
                    latch.countDown()
                }
                .setPositiveButton("使用所选轨道", null)
                .create()
            dialogRef.set(dialog)
            dialog.setOnCancelListener { latch.countDown() }
            dialog.setOnShowListener {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val includeVideo = videoToggle.isChecked
                    val includeAudio = audioToggle.isChecked
                    if (!includeVideo && !includeAudio) {
                        toast("请至少选择视频轨或音频轨")
                        return@setOnClickListener
                    }
                    val selectedVideo = if (includeVideo) {
                        options.videoChoices.getOrNull(selectedVideoIndex)
                    } else null
                    val selectedAudio = if (includeAudio) {
                        options.audioChoices.getOrNull(selectedAudioIndex)
                    } else null
                    if ((includeVideo && selectedVideo == null) ||
                        (includeAudio && selectedAudio == null)
                    ) {
                        toast("所选轨道已不可用，请重新选择")
                        return@setOnClickListener
                    }
                    result.set(
                        BatchStreamSelection(
                            video = selectedVideo,
                            audio = selectedAudio,
                            audioOnly = !includeVideo && includeAudio,
                            includeAudio = includeAudio
                        )
                    )
                    dialog.dismiss()
                    latch.countDown()
                }
            }
            dialog.show()
        }

        while (!latch.await(100, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            if (cancelled.get() || isFinishing || isDestroyed) {
                runOnUiThread { dialogRef.getAndSet(null)?.dismiss() }
                return null
            }
        }
        return result.get()
    }

    private fun enqueueBatchPages(
        sourceVideo: BiliVideo,
        pages: List<BiliPage>,
        preferred: DownloadSpec
    ) {
        val ordered = pages.distinctBy { it.cid }.sortedBy { it.pageNumber }
        if (ordered.isEmpty()) return
        val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
        val progressDialog = showMaterialProgress(
            title = "准备批量下载",
            message = "正在逐 P 匹配音视频规格…",
            max = ordered.size,
            cancelLabel = "取消准备",
            onCancel = { cancelled.set(true) }
        )

        backgroundExecutor.execute {
            val prepared = ArrayList<DownloadSpec>()
            val skipped = ArrayList<Int>()
            val repository = BiliRepository {
                SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
            }

            for ((index, page) in ordered.withIndex()) {
                if (cancelled.get()) break
                try {
                    val partVideo = if (page.cid == sourceVideo.cid) sourceVideo
                        else repository.inspect(pageUrl(sourceVideo, page))
                    val options = repository.getDownloadStreamOptions(
                        partVideo,
                        preferred.qualityId
                    )

                    val mode = BatchQualityMismatchMode.fromPreference(
                        prefs.getInt("batch_quality_mismatch", 0)
                    )
                    val videoChoice = when {
                        options.direct || preferred.audioOnly -> null
                        mode == BatchQualityMismatchMode.AUTO_FALLBACK ->
                            BiliBatchStreamPolicy.selectCompatible(
                                preferred.videoStreamChoice,
                                options.videoChoices
                            )
                        else -> BiliBatchStreamPolicy.selectExact(
                            preferred.videoStreamChoice,
                            options.videoChoices
                        )
                    }
                    val audioChoice = when {
                        !preferred.includeAudio || preferred.audioStreamChoice == null -> null
                        mode == BatchQualityMismatchMode.AUTO_FALLBACK ->
                            BiliBatchStreamPolicy.selectCompatible(
                                preferred.audioStreamChoice,
                                options.audioChoices
                            )
                        else -> BiliBatchStreamPolicy.selectExact(
                            preferred.audioStreamChoice,
                            options.audioChoices
                        )
                    }
                    val missingVideo = !options.direct && !preferred.audioOnly &&
                        preferred.videoStreamChoice != null && videoChoice == null
                    val missingAudio = preferred.includeAudio &&
                        preferred.audioStreamChoice != null && audioChoice == null
                    val incompatibleDirect = options.direct &&
                        (preferred.videoStreamChoice != null || preferred.audioStreamChoice != null)
                    val noUsableVideo = !options.direct && !preferred.audioOnly &&
                        options.videoChoices.isEmpty()
                    // A direct MP4 already carries its own media tracks; it has no separate
                    // DASH audio representation to select or compare.
                    val noUsableAudio = !options.direct &&
                        preferred.includeAudio && options.audioChoices.isEmpty()
                    val mismatch = missingVideo || missingAudio || incompatibleDirect ||
                        noUsableVideo || noUsableAudio

                    val finalSelection = when {
                        !mismatch -> BatchStreamSelection(
                            video = videoChoice,
                            audio = audioChoice,
                            audioOnly = preferred.audioOnly,
                            includeAudio = preferred.includeAudio,
                            direct = options.direct
                        )
                        mode == BatchQualityMismatchMode.ASK ->
                            awaitBatchStreamSelection(partVideo, options, preferred, cancelled)
                        else -> null
                    }
                    if (cancelled.get()) break

                    val hasSelectedMedia = finalSelection != null &&
                        (finalSelection.direct || finalSelection.video != null || finalSelection.audio != null)
                    if (!hasSelectedMedia) {
                        skipped += page.pageNumber
                    } else {
                        val selected = requireNotNull(finalSelection)
                        val targetQuality = selected.video?.id
                            ?: partVideo.qualities.firstOrNull()?.id
                            ?: preferred.qualityId
                        prepared += DownloadSpec(
                            video = partVideo,
                            qualityId = targetQuality,
                            audioOnly = selected.audioOnly,
                            downloadDanmaku = preferred.downloadDanmaku,
                            downloadSubtitles = preferred.downloadSubtitles,
                            downloadCover = preferred.downloadCover,
                            videoStreamChoice = selected.video,
                            audioStreamChoice = selected.audio,
                            includeAudio = selected.includeAudio,
                            concurrencyIndex = preferred.concurrencyIndex,
                            outputExtension = preferred.outputExtension
                        )
                    }
                } catch (_: Exception) {
                    skipped += page.pageNumber
                }

                val completed = index + 1
                runOnUiThread {
                    if (!isFinishing && progressDialog.dialog.isShowing) {
                        progressDialog.progress?.progress = completed
                        progressDialog.message.text = "正在匹配 P${page.pageNumber}（$completed/${ordered.size}）"
                    }
                }
            }

            runOnUiThread {
                if (progressDialog.dialog.isShowing) progressDialog.dialog.dismiss()
                if (cancelled.get()) {
                    toast("已取消批量准备，尚未加入新的下载任务")
                    return@runOnUiThread
                }
                val batchId = System.currentTimeMillis()
                prepared.forEachIndexed { index, spec ->
                    val id = "bili_" + batchId + "_" + spec.video.page + "_" + index
                    downloadSpecs[id] = spec
                    persistDownloadSpec(id, spec)
                    addDownload(id, spec.video.title, spec.video.cover)
                    enqueueDownload(id, spec)
                }
                if (prepared.isNotEmpty()) {
                    closeVideoDetail()
                    selectTab(1)
                }
                val message = buildString {
                    append("已加入 ")
                    append(prepared.size)
                    append("/")
                    append(ordered.size)
                    append(" 个分P任务")
                    if (skipped.isNotEmpty()) {
                        append("；规格不兼容或解析失败，跳过 P")
                        append(skipped.distinct().joinToString(", P"))
                    }
                }
                toast(message)
            }
        }
    }

    private fun showAvailableQualities() {
        val video = parsedVideo
        if (video == null || video.qualities.isEmpty()) {
            toast("请先解析视频，获取这条视频实际提供的画质")
            return
        }
        val labels = video.qualities.map { it.label }.toTypedArray()
        val selected = video.qualities.indexOfFirst { it.id == selectedQualityId }.coerceAtLeast(0)
        biliVdlAlertDialogBuilder()
            .setTitle("当前视频实际可用画质")
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                selectedQualityId = video.qualities[which].id
                refreshDetailCompose?.invoke()
                homeQualityTv.text = video.qualities[which].label
                detailQualityLabel?.text = video.qualities[which].label + "  ▾"
                dialog.dismiss()
                val activePlayerView = detailPlayerView
                val activeStatus = detailPlaybackStatus
                if (activePlayerView != null && activeStatus != null) {
                    startPlayback(video, activePlayerView, activeStatus, true)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // =======================================================

    // ===================== 供后端调用的界面方法 =====================
    fun showVideo(title: String, uploader: String, cover: Bitmap?, meta: String = "") = runOnUiThread {
        setBusy(parseBtn, false); parseBtn.text = "搜索"
        titleTv.text = title
        upTv.text = "UP主 · $uploader"
        metaTv.text = meta
        metaTv.visibility = if (meta.isEmpty()) View.GONE else View.VISIBLE
        val hasMultiplePages = (parsedVideo?.pages?.size ?: 0) > 1
        metaTv.isClickable = hasMultiplePages
        metaTv.setTextColor(if (hasMultiplePages) pink else sub)
        metaTv.setOnClickListener { if (hasMultiplePages) showAvailablePages() }
        if (cover != null) coverIv.setImageBitmap(cover) else coverIv.setImageDrawable(null)
        resultCard.visibility = View.VISIBLE
        parsedVideo?.let {
            homeQualityTv.text = qualityLabelForSelection(it)
            setTrailingChevron(homeQualityTv)
        }
        say("", sub)
    }

    fun showError(message: String) = runOnUiThread {
        setBusy(parseBtn, false); parseBtn.text = "搜索"
        parsedVideo = null
        resultCard.visibility = View.GONE
        say(message, err)
    }

    fun addDownload(id: String, title: String, cover: Bitmap?) = runOnUiThread {
        items[id] = DlItem(id, title, cover)
        refreshDownloadList()
    }

    fun updateDownload(id: String, progress: Int, info: String = "") = runOnUiThread {
        val item = items[id] ?: return@runOnUiThread
        item.progress = progress.coerceIn(0, 100)
        item.info = info
        if (item.state != ST_PAUSED) item.state = ST_DOWNLOADING
        bindRow(item)
    }

    fun setDownloadState(id: String, state: Int, info: String = "") = runOnUiThread {
        val item = items[id] ?: return@runOnUiThread
        item.state = state
        if (info.isNotEmpty()) item.info = info
        bindRow(item)
        refreshDownloadList()
    }

    fun finishDownload(id: String, sizeText: String) = runOnUiThread {
        val item = items[id] ?: return@runOnUiThread
        item.state = ST_DONE; item.progress = 100; item.sizeText = sizeText
        bindRow(item)
        refreshDownloadList()
    }

    fun failDownload(id: String, reason: String) = runOnUiThread {
        val item = items[id] ?: return@runOnUiThread
        item.state = ST_FAILED; item.info = reason
        bindRow(item)
        refreshDownloadList()
    }

    fun removeDownload(id: String) = runOnUiThread {
        items.remove(id); rows.remove(id)
        refreshDownloadList()
    }

    fun showQrCode(bmp: Bitmap, loginUrl: String, loginKey: String) = runOnUiThread {
        currentQrLoginUrl = loginUrl
        currentQrLoginKey = loginKey
        qrLoginLinkTv.isEnabled = true
        qrLoginLinkTv.alpha = 1f
        qrIv.setImageBitmap(bmp)
        qrOverlay.visibility = View.GONE
        val qrBytes = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, qrBytes)
        loginQrDataUrl = "data:image/png;base64," +
            Base64.encodeToString(qrBytes.toByteArray(), Base64.NO_WRAP)
        setQrStatus("请使用哔哩哔哩 App 扫码")
    }

    fun setQrStatus(msg: String, isError: Boolean = false) = runOnUiThread {
        loginStatusText = msg
        loginStatusIsError = isError
        qrStatusTv.text = msg
        qrStatusTv.setTextColor(if (isError) err else sub)
        refreshHtmlLogin()
    }

    fun showQrExpired() = runOnUiThread {
        // Never leave an expired QR URL active behind the refresh overlay.
        currentQrLoginUrl = null
        currentQrLoginKey = null
        loginQrDataUrl = ""
        qrLoginLinkTv.isEnabled = true
        qrLoginLinkTv.alpha = 0.72f
        qrOverlay.text = "二维码已过期\n点击刷新"
        qrOverlay.visibility = View.VISIBLE
        setQrStatus("二维码已过期，请刷新", true)
    }

    fun loginSuccess(name: String, avatar: Bitmap?, vip: Boolean = false, mid: Long = 0L) = runOnUiThread {
        accountSessionGeneration++
        loggedIn = true
        currentUserMid = mid
        userName = name
        userAvatar = avatar
        userVip = vip
        invalidateReplyEmoteCache()
        if (::detailCommentInput.isInitialized) detailCommentInput.hint = "说点什么…"
        refreshAccountUi()
        renderDetailComments()
        hideLogin()
        (supportFragmentManager.findFragmentByTag("bilivdl-profile") as? ProfileFragment)?.refreshAccount()
        (supportFragmentManager.findFragmentById(com.sxsbsxs.bilivdl.ui.R.id.fragment_container) as? UserSpaceFragment)?.refreshProfile()
        toast("登录成功，欢迎 $name")
    }

    fun loginFailed(message: String) = runOnUiThread {
        setQrStatus(message, true)
    }

    fun logoutDone() = runOnUiThread {
        accountSessionGeneration++
        loggedIn = false
        currentUserMid = 0L
        userName = ""
        userAvatar = null
        userVip = false
        invalidateReplyEmoteCache()
        if (::detailCommentInput.isInitialized) detailCommentInput.hint = "登录后参与评论"
        refreshAccountUi()
        renderDetailComments()
        (supportFragmentManager.findFragmentByTag("bilivdl-profile") as? ProfileFragment)?.refreshAccount()
        (supportFragmentManager.findFragmentById(com.sxsbsxs.bilivdl.ui.R.id.fragment_container) as? UserSpaceFragment)?.refreshProfile()
        toast("已退出登录")
    }

    fun setDownloadPathText(text: String) = runOnUiThread {
        if (::pathTv.isInitialized) {
            pathTv.text = text
            setTrailingChevron(pathTv)
        }
    }
    // ================================================================

    // ---------------- 颜色与常量 ----------------
    private val pink by lazy { BiliVdlUiKit.color(this, com.sxsbsxs.bilivdl.ui.R.color.brand) }
    private val pinkLight by lazy { BiliVdlUiKit.color(this, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) }
    private val ink by lazy { BiliVdlUiKit.color(this, com.sxsbsxs.bilivdl.ui.R.color.content_primary) }
    private val sub by lazy { BiliVdlUiKit.color(this, com.sxsbsxs.bilivdl.ui.R.color.content_secondary) }
    private val bg by lazy { BiliVdlUiKit.color(this, com.sxsbsxs.bilivdl.ui.R.color.app_background) }
    private val field by lazy { BiliVdlUiKit.color(this, com.sxsbsxs.bilivdl.ui.R.color.surface_raised) }
    private val ok by lazy { BiliVdlUiKit.color(this, com.sxsbsxs.bilivdl.ui.R.color.status_success) }
    private val err by lazy { BiliVdlUiKit.color(this, com.sxsbsxs.bilivdl.ui.R.color.status_error) }
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    private val qualityOptions = arrayOf("自动（最高可用）", "1080P", "720P", "480P", "360P")
    private val concurrentOptions = arrayOf("1 连接", "2 连接", "3 连接", "5 连接", "8 连接", "16 连接", "32 连接", "64 连接", "128 连接（默认）", "256 连接（最高）")

    // ---------------- 状态 ----------------
    private lateinit var prefs: SharedPreferences

    private val installUpdatePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            val pendingPath = prefs.getString(PREF_PENDING_UPDATE_FILE, null)
            prefs.edit().remove(PREF_PENDING_UPDATE_FILE).apply()
            if (pendingPath.isNullOrBlank()) return@registerForActivityResult

            val apk = File(pendingPath)
            if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                packageManager.canRequestPackageInstalls() &&
                apk.isFile
            ) {
                installUpdateApk(apk)
            } else {
                Toast.makeText(this, "未获得安装授权，更新包仍保留在缓存中。", Toast.LENGTH_LONG).show()
            }
        }

    private val downloadDirectoryPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            handleDownloadDirectoryResult(uri)
        }

    private lateinit var pages: List<View>
    private lateinit var rootFrame: FrameLayout
    private lateinit var mainContainer: LinearLayout
    private var detailPage: View? = null
    private var detailHtmlWebView: WebView? = null
    private var detailPlayerOverlayHost: FrameLayout? = null
    private var detailSpeedButton: MaterialButton? = null
    private var detailDanmakuButton: MaterialButton? = null
    private val detailRelatedVideos = ArrayList<BiliSearchVideo>()
    private var detailRelatedStatus = "正在加载相关推荐…"
    private var activeReplyPageClose: (() -> Unit)? = null
    private var refreshDetailCompose: (() -> Unit)? = null
    private var detailPlayerView: PlayerView? = null
    private var detailDanmakuOverlay: com.sxsbsxs.bilivdl.ui.DanmakuOverlayView? = null
    private var savedPlayerScreenBrightness: Float? = null
    private var detailPlaybackStatus: TextView? = null
    private var detailQualityLabel: TextView? = null
    private var currentPlayer: ExoPlayer? = null
    private var playerRequestToken = 0
    private var danmakuRequestToken = 0
    private var detailLoadToken = 0
    private var commentsRequestToken = 0
    private var detailSearchItem: BiliSearchVideo? = null
    private var detailDanmakuVisible = true
    private var commentsLoading = false
    private var commentsPage = 1
    private var commentsNextCursor: String? = null
    private var commentsHasMore = false
    private var commentsTotalCount = -1L
    private val detailComments = ArrayList<BiliComment>()
    private lateinit var detailCommentsContainer: LinearLayout
    private lateinit var detailCommentsTitle: TextView
    private lateinit var detailCommentInput: EditText
    private lateinit var detailCommentSend: TextView
    private lateinit var detailCommentsMore: TextView
    private var detailCommentsList: RecyclerView? = null
    private var detailCommentsStatus: TextView? = null
    private var detailCommentSortButton: MaterialButton? = null
    private var detailCommentEmotePanel: LinearLayout? = null
    private var detailCommentsAdapter: CommentAdapter? = null
    private var commentsSort = 2
    private var replyEmotes = emptyList<BiliReplyEmote>()
    private var replyEmotesLoaded = false
    private var replyEmotesLoading = false
    private var replyEmoteLoadToken = 0
    private val replyEmoteWaiters = ArrayList<(Result<List<BiliReplyEmote>>) -> Unit>()
    private val commentLikeRequests = CommentActionGate()
    private val mediaActionRequests = MediaActionGate()
    private lateinit var detailRelatedContainer: LinearLayout
    private lateinit var detailLikeButton: MaterialButton
    private lateinit var detailFavoriteButton: MaterialButton
    private val searchResults = ArrayList<BiliSearchVideo>()
    private var searchKeyword = ""
    private var searchPage = 1
    private var searchOrder = "totalrank"
    private var searchLoading = false
    private var searchRequestToken = 0
    private var canLoadMoreSearch = false
    private lateinit var resultGrid: LinearLayout
    private lateinit var loadMoreButton: TextView
    private lateinit var searchSortLabels: List<TextView>
    private lateinit var searchSortContainer: View
    private lateinit var feedSectionTitle: TextView
    private var selectedTabIndex = 0

    @Volatile private var loggedIn = false
    @Volatile private var currentUserMid = 0L
    @Volatile private var accountSessionGeneration = 0
    private var userName = ""
    private var userVip = false
    private var userAvatar: Bitmap? = null

    private val backgroundExecutor = Executors.newFixedThreadPool(3)
    /** 评论正文里的 B 站表情图：按 URL 缓存，20dp、baseline 底部对齐。 */
    private val commentEmojiRenderer: BiliCommentEmojiRenderer by lazy {
        BiliCommentEmojiRenderer(dp(20)) { url, callback ->
            backgroundExecutor.execute {
                val bitmap = runCatching { repositoryWithSavedCookie().fetchCover(url) }.getOrNull()
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) callback(bitmap)
                }
            }
        }
    }
    private val rankingCache =
        java.util.concurrent.ConcurrentHashMap<Int, Pair<Long, List<BiliVdlVideo>>>()
    private val workManager by lazy { WorkManager.getInstance(applicationContext) }
    private val taskPrefs by lazy {
        getSharedPreferences("download_tasks", Context.MODE_PRIVATE)
    }
    private var parsedVideo: BiliVideo? = null
    private var selectedQualityId = 0
    private data class BatchStreamSelection(
        val video: BiliStreamChoice?,
        val audio: BiliStreamChoice?,
        val audioOnly: Boolean,
        val includeAudio: Boolean,
        val direct: Boolean = false
    )

    private data class DownloadSpec(
        val video: BiliVideo,
        val qualityId: Int,
        val audioOnly: Boolean,
        val downloadDanmaku: Boolean = false,
        val downloadSubtitles: Boolean = false,
        val downloadCover: Boolean = false,
        val videoStreamChoice: BiliStreamChoice? = null,
        val audioStreamChoice: BiliStreamChoice? = null,
        val includeAudio: Boolean = true,
        val concurrencyIndex: Int = DownloadConcurrencyPolicy.DEFAULT_INDEX,
        val fileNameOverride: String = "",
        val retryCount: Int = -1,
        val outputExtension: String = "auto"
    )
    private val downloadSpecs = HashMap<String, DownloadSpec>()
    private val savedFileUris = HashMap<String, Uri>()


    // 首页
    private lateinit var input: EditText
    private lateinit var parseBtn: Button
    private lateinit var loginTip: View
    private lateinit var resultCard: LinearLayout
    private lateinit var coverIv: ImageView
    private lateinit var titleTv: TextView
    private lateinit var upTv: TextView
    private lateinit var metaTv: TextView
    private lateinit var homeQualityTv: TextView
    private lateinit var dlBtn: Button
    private lateinit var statusTv: TextView

    // 下载页
    private class DlItem(val id: String, var title: String, var cover: Bitmap?) {
        var state = ST_WAITING
        var progress = 0
        var info = ""
        var sizeText = ""
    }
    private class Row(
        val root: LinearLayout, val cover: ImageView, val title: TextView,
        val info: TextView, val bar: ProgressBar, val primary: TextView,
        val selection: TextView, val resources: TextView, val history: TextView
    )
    private val items = LinkedHashMap<String, DlItem>()
    private val rows = HashMap<String, Row>()
    private var dlFilter = 0
    private lateinit var dlSegs: List<TextView>
    private lateinit var listBox: LinearLayout
    private lateinit var clearTv: TextView
    private lateinit var batchTv: TextView
    private lateinit var batchBar: LinearLayout
    private lateinit var batchCountTv: TextView
    private lateinit var downloadSearch: EditText
    private var downloadQuery = ""
    private var batchMode = false
    private val selectedDownloadIds = LinkedHashSet<String>()

    // 设置页
    private lateinit var avatarIv: ImageView
    private lateinit var avatarTv: TextView
    private lateinit var nameTv: TextView
    private lateinit var subTv: TextView
    private lateinit var accountBtn: TextView
    private lateinit var setQualityTv: TextView
    private lateinit var pathTv: TextView

    // 登录页
    private lateinit var loginPage: View
    private var loginWebView: WebView? = null
    private var loginQrDataUrl: String = ""
    private var loginStatusText: String = "正在获取二维码…"
    private var loginStatusIsError: Boolean = false
    private lateinit var qrPanel: LinearLayout
    private lateinit var qrIv: ImageView
    private lateinit var qrOverlay: TextView
    private lateinit var qrStatusTv: TextView
    private lateinit var qrLoginLinkTv: TextView
    private var currentQrLoginUrl: String? = null
    private var currentQrLoginKey: String? = null

    // ---------------- 通用小工具 ----------------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun shape(color: Int, radius: Int, stroke: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun circle(color: Int) = GradientDrawable().apply {
        setShape(GradientDrawable.OVAL)
        setColor(color)
    }

    private fun rippleShape(fill: Int, radius: Int, stroke: Int? = null) = RippleDrawable(
        ColorStateList.valueOf(Color.parseColor("#22000000")),
        shape(fill, radius, stroke),
        shape(Color.WHITE, radius)
    )

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = shape(
            BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
            20,
            null
        )
        elevation = dp(3).toFloat()
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    private fun sideMargins(top: Int = 16) = LinearLayout.LayoutParams(match, wrap).apply {
        topMargin = dp(top); leftMargin = dp(16); rightMargin = dp(16)
    }

    private fun pillButton(label: String, filled: Boolean) = MaterialButton(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        minHeight = dp(48)
        insetTop = 0
        insetBottom = 0
        cornerRadius = dp(12)
        stateListAnimator = null
        val backgroundColor = if (filled) {
            com.sxsbsxs.bilivdl.ui.R.color.action_primary_bg
        } else {
            com.sxsbsxs.bilivdl.ui.R.color.action_secondary_bg
        }
        val textColor = if (filled) {
            com.sxsbsxs.bilivdl.ui.R.color.action_primary_text
        } else {
            com.sxsbsxs.bilivdl.ui.R.color.action_secondary_text
        }
        backgroundTintList = ColorStateList.valueOf(
            BiliVdlUiKit.color(this@MainActivity, backgroundColor)
        )
        setTextColor(BiliVdlUiKit.color(this@MainActivity, textColor))
        strokeWidth = if (filled) 0 else dp(1)
        strokeColor = ColorStateList.valueOf(
            BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
        )
    }

    private fun chip(label: String, filled: Boolean) = TextView(this).apply {
        text = label
        textSize = 14f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(8), dp(16), dp(8))
        val backgroundColor = if (filled) {
            BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_primary_bg)
        } else {
            BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_secondary_bg)
        }
        val textColor = if (filled) {
            BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_primary_text)
        } else {
            BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_secondary_text)
        }
        setTextColor(textColor)
        minHeight = dp(48)
        minimumWidth = dp(48)
        background = rippleShape(
            backgroundColor,
            12,
            if (filled) null else BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
        )
    }

    private fun setBusy(v: View, busy: Boolean) {
        v.isEnabled = !busy
        v.alpha = if (busy) 0.6f else 1f
    }

    private fun bar(): ProgressBar =
        ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            val trackColor = BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_secondary_bg)
            val fillColor = BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_primary_bg)
            val track = shape(trackColor, 4)
            val fill = ClipDrawable(shape(fillColor, 4), Gravity.START, ClipDrawable.HORIZONTAL)
            progressDrawable = LayerDrawable(arrayOf<Drawable>(track, fill)).apply {
                setId(0, android.R.id.background)
                setId(1, android.R.id.progress)
            }
        }

    private fun buildSegmented(
        labels: List<String>, onSelect: (Int) -> Unit
    ): Pair<LinearLayout, List<TextView>> {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = shape(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 26, BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            elevation = 0f
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val tvs = labels.mapIndexed { i, l ->
            val t = TextView(this).apply {
                text = l
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setOnClickListener { onSelect(i) }
            }
            box.addView(t, LinearLayout.LayoutParams(0, dp(48), 1f))
            t
        }
        return Pair(box, tvs)
    }

    private fun styleSegs(tvs: List<TextView>, selected: Int) {
        tvs.forEachIndexed { i, t ->
            if (i == selected) {
                val selectedColor = BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_primary_bg)
                val selectedText = BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.action_primary_text)
                t.background = shape(selectedColor, 12)
                t.setTextColor(selectedText)
            } else {
                val idleText = BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary)
                t.background = null
                t.setTextColor(idleText)
            }
        }
    }

    private fun say(msg: String, color: Int, onClick: (() -> Unit)? = null) {
        statusTv.text = msg
        statusTv.setTextColor(color)
        statusTv.visibility = if (msg.isEmpty()) View.GONE else View.VISIBLE
        statusTv.isClickable = onClick != null
        statusTv.setOnClickListener(if (onClick == null) null else View.OnClickListener { onClick() })
    }

    /**
     * 从 B站分享文案中提取可解析目标：
     * - bilibili.com / m.bilibili.com 完整链接
     * - b23.tv 短链接（由后端负责跟随重定向）
     * - BV、av、番剧 ep / ss 编号
     */
    private fun normalizeBiliInput(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        val urlPattern = Regex(
            """https?://(?:(?:www|m)\.)?(?:bilibili\.com|b23\.tv)/[^\s<>"']+""",
            RegexOption.IGNORE_CASE
        )
        val foundUrl = urlPattern.find(text)?.value
            ?.trimEnd('.', ',', ';', '，', '。', ')', '）', ']', '】')
        if (!foundUrl.isNullOrBlank()) return foundUrl

        val bvid = Regex("""\bBV[0-9A-Za-z]{10}\b""", RegexOption.IGNORE_CASE)
            .find(text)?.value
        if (bvid != null) return "https://www.bilibili.com/video/$bvid"

        val avid = Regex("""\bav\d+\b""", RegexOption.IGNORE_CASE).find(text)?.value
        if (avid != null) return "https://www.bilibili.com/video/$avid"

        val episode = Regex("""\bep\d+\b""", RegexOption.IGNORE_CASE).find(text)?.value
        if (episode != null) return "https://www.bilibili.com/bangumi/play/$episode"

        val season = Regex("""\bss\d+\b""", RegexOption.IGNORE_CASE).find(text)?.value
        if (season != null) return "https://www.bilibili.com/bangumi/play/$season"

        return null
    }

    override fun loadPopular(page: Int, callback: (Result<List<BiliVdlVideo>>) -> Unit) {
        backgroundExecutor.execute {
            val result = runCatching {
                repositoryWithSavedCookie().getPopularVideos(page, 20).map { item ->
                    BiliVdlVideo(
                        title = item.title,
                        cover = item.coverUrl.orEmpty(),
                        author = item.author,
                        play = formatUiCount(item.viewCount),
                        duration = formatDurationText(item.duration),
                        bvid = item.bvid,
                        aid = item.aid,
                        description = item.description,
                        authorMid = item.authorMid,
                        authorAvatarUrl = item.authorAvatarUrl,
                        danmaku = if (item.danmakuCount > 0L) formatUiCount(item.danmakuCount) else ""
                    )
                }
            }
            runOnUiThread { callback(result) }
        }
    }

    override fun loadRecommend(page: Int, callback: (Result<List<BiliVdlVideo>>) -> Unit) {
        backgroundExecutor.execute {
            val result = runCatching {
                // 未登录时推荐接口会返回 -101，直接退回公开热门流，
                // 首页不能一打开就是「加载失败」。
                runCatching {
                    repositoryWithSavedCookie().fetchHomeFeed(BiliHomeFeedType.RECOMMEND, page).items.map { item ->
                        BiliVdlVideo(
                            title = item.title,
                            cover = item.coverUrl.orEmpty(),
                            author = item.uploader,
                            play = formatUiCount(item.viewCount),
                            duration = item.duration,
                            bvid = item.bvid.orEmpty(),
                            aid = item.aid,
                            danmaku = if (item.danmakuCount > 0L) formatUiCount(item.danmakuCount) else ""
                        )
                    }
                }.getOrElse {
                    repositoryWithSavedCookie().getPopularVideos(page, 20).map { item ->
                        BiliVdlVideo(
                            title = item.title,
                            cover = item.coverUrl.orEmpty(),
                            author = item.author,
                            play = formatUiCount(item.viewCount),
                            duration = formatDurationText(item.duration),
                            bvid = item.bvid,
                            aid = item.aid,
                            description = item.description,
                            authorMid = item.authorMid,
                            authorAvatarUrl = item.authorAvatarUrl,
                            danmaku = if (item.danmakuCount > 0L) formatUiCount(item.danmakuCount) else ""
                        )
                    }
                }
            }
            runOnUiThread { callback(result) }
        }
    }

    override fun loadRanking(rid: Int, callback: (Result<List<BiliVdlVideo>>) -> Unit) {
        // 分区数据 5 分钟内复用，来回切 tab 不再重新请求。
        val cached = rankingCache[rid]
        if (cached != null && System.currentTimeMillis() - cached.first < 5L * 60L * 1000L) {
            callback(Result.success(cached.second))
            return
        }
        backgroundExecutor.execute {
            val result = runCatching {
                repositoryWithSavedCookie().getRankingVideos(rid).map { item ->
                    BiliVdlVideo(
                        title = item.title,
                        cover = item.coverUrl.orEmpty(),
                        author = item.author,
                        play = formatUiCount(item.viewCount),
                        duration = item.duration,
                        bvid = item.bvid,
                        aid = item.aid,
                        description = item.description,
                        authorMid = item.authorMid,
                        authorAvatarUrl = item.authorAvatarUrl,
                        danmaku = if (item.danmakuCount > 0L) formatUiCount(item.danmakuCount) else ""
                    )
                }
            }
            result.onSuccess { list -> rankingCache[rid] = System.currentTimeMillis() to list }
            runOnUiThread { callback(result) }
        }
    }

    override fun loadSearchHistory(callback: (List<String>) -> Unit) {
        val history = runCatching {
            val stored = prefs.getString("search_history", "[]").orEmpty()
            val json = org.json.JSONArray(stored)
            (0 until json.length()).mapNotNull { index ->
                json.optString(index).takeIf { it.isNotBlank() }
            }
        }.getOrDefault(emptyList())
        runOnUiThread { callback(history) }
    }

    override fun saveSearchHistory(query: String) {
        val clean = query.trim().take(100)
        if (clean.isBlank()) return
        val current = runCatching {
            val json = org.json.JSONArray(prefs.getString("search_history", "[]").orEmpty())
            (0 until json.length()).mapNotNull { index ->
                json.optString(index).takeIf { it.isNotBlank() }
            }
        }.getOrDefault(emptyList())
        val next = (listOf(clean) + current.filterNot { it.equals(clean, ignoreCase = true) })
            .take(12)
        val json = org.json.JSONArray()
        next.forEach(json::put)
        prefs.edit().putString("search_history", json.toString()).apply()
    }

    override fun clearSearchHistory() {
        prefs.edit().remove("search_history").apply()
    }

    override fun loadSearchSuggestions(
        query: String,
        callback: (List<String>) -> Unit
    ) {
        val clean = query.trim()
        if (clean.isBlank()) {
            runOnUiThread { callback(emptyList()) }
            return
        }
        backgroundExecutor.execute {
            val suggestions = runCatching {
                repositoryWithSavedCookie().getSearchSuggestions(clean)
            }.getOrDefault(emptyList())
            runOnUiThread {
                if (!isFinishing && !isDestroyed) callback(suggestions)
            }
        }
    }

    override fun searchVideos(
        query: String,
        page: Int,
        category: String,
        order: String,
        duration: Int,
        callback: (Result<List<BiliVdlVideo>>) -> Unit
    ) {
        when (val target = BiliLinkParser.parseTarget(query)) {
            is BiliLinkTarget.Uploader -> {
                runOnUiThread {
                    openUserSpace(target.mid)
                    callback(Result.success(emptyList()))
                }
                return
            }
            is BiliLinkTarget.Collection -> {
                runOnUiThread {
                    showCollectionBatchPicker(
                        target.mid,
                        BiliCreatorCollection(
                            id = target.id,
                            title = if (target.isSeries) "系列 ${target.id}" else "合集 ${target.id}",
                            description = "",
                            coverUrl = null,
                            videoCount = 0L,
                            isSeries = target.isSeries
                        )
                    )
                    callback(Result.success(emptyList()))
                }
                return
            }
            else -> Unit
        }
        // A pasted Bilibili URL is a direct-parse request. A bare AV/BV
        // identifier is still a search query: BVD returns related results for
        // those identifiers, so do not short-circuit the search to one video.
        val isExplicitVideoUrl = Regex(
            """(?i)(https?://|www\.|bilibili\.com/|b23\.tv/|bili2233\.cn/)"""
        ).containsMatchIn(query)
        val normalized = if (isExplicitVideoUrl) {
            (BiliLinkParser.parseTarget(query) as? BiliLinkTarget.Video)?.url
                ?: normalizeBiliInput(query)
        } else null
        backgroundExecutor.execute {
            val result = runCatching {
                if (normalized != null) {
                    val video = repositoryWithSavedCookie().inspect(normalized)
                    listOf(
                        BiliVdlVideo(
                            title = video.title,
                            cover = video.coverUrl.orEmpty(),
                            author = video.uploader,
                            play = formatUiCount(video.viewCount),
                            duration = formatDuration(video.durationSeconds),
                            bvid = video.bvid.orEmpty(),
                            aid = video.aid,
                            description = video.description,
                            authorMid = video.ownerMid,
                            authorAvatarUrl = video.ownerAvatarUrl
                        )
                    )
                } else if (category == "video") {
                    repositoryWithSavedCookie().searchVideos(query, page, order, duration).map { item ->
                        BiliVdlVideo(
                            title = item.title,
                            cover = item.coverUrl.orEmpty(),
                            author = item.author,
                            play = formatUiCount(item.viewCount),
                            duration = formatDurationText(item.duration),
                            bvid = item.bvid,
                            aid = item.aid,
                            description = item.description,
                            authorMid = item.authorMid,
                            authorAvatarUrl = item.authorAvatarUrl,
                            kindLabel = "视频",
                            danmaku = formatUiCount(item.danmakuCount),
                            publishTime = item.publishTime
                        )
                    }
                } else {
                    val searchCategory = when (category) {
                        "all" -> BiliSearchCategory.ALL
                        "media_bangumi" -> BiliSearchCategory.ANIME
                        "bili_user" -> BiliSearchCategory.USER
                        "media_ft" -> BiliSearchCategory.FILM_TV
                        else -> BiliSearchCategory.VIDEO
                    }
                    repositoryWithSavedCookie()
                        .searchBilibili(query, page, searchCategory, order, duration)
                        .map { item ->
                            BiliVdlVideo(
                                title = item.title,
                                cover = item.coverUrl.orEmpty(),
                                author = item.author,
                                play = item.detail,
                                duration = "",
                                bvid = "",
                                aid = 0L,
                                description = item.detail,
                                targetUrl = item.url.takeUnless { item.kindLabel == "UP主" },
                                kindLabel = item.kindLabel,
                                authorMid = item.authorMid
                            )
                        }
                }
            }
            runOnUiThread { callback(result) }
        }
    }

    /** 「我的 B 站」里点视频时把链接带回来，直接进播放页，不再先闪一下首页。 */
    private val accountCenterLauncher = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != android.app.Activity.RESULT_OK) return@registerForActivityResult
        val data = result.data ?: return@registerForActivityResult
        val url = data.getStringExtra(AccountCenterActivity.EXTRA_SELECTED_URL)
        if (!url.isNullOrBlank()) {
            onParseClicked(url)
            return@registerForActivityResult
        }
        val urls = data.getStringArrayListExtra(AccountCenterActivity.EXTRA_SELECTED_URLS)
        urls?.firstOrNull { it.isNotBlank() }?.let { onParseClicked(it) }
    }

    override fun openVideo(video: BiliVdlVideo) {
        if (video.kindLabel == "UP主" && video.authorMid > 0L) {
            openUserSpace(video.authorMid)
            return
        }
        video.targetUrl?.takeIf { it.isNotBlank() }?.let {
            onParseClicked(it)
            return
        }
        val identity = video.bvid.takeIf { it.isNotBlank() } ?: ("av" + video.aid)
        onParseClicked("https://www.bilibili.com/video/" + identity)
    }

    override fun openUploaderActions(mid: Long, uploader: String) {
        showUploaderActions(mid, uploader)
    }

    override fun openUserSpace(mid: Long) {
        openUserSpacePage(mid)
    }

    override fun loadUserSpace(mid: Long, callback: (Result<BiliVdlUserSpace>) -> Unit) {
        backgroundExecutor.execute {
            val result = runCatching {
                val profile = repositoryWithSavedCookie().getUserSpaceProfile(mid)
                BiliVdlUserSpace(
                    mid = profile.mid,
                    name = profile.name,
                    avatarUrl = profile.avatarUrl,
                    signature = profile.signature,
                    level = profile.level,
                    vipLabel = profile.vipLabel,
                    officialTitle = profile.officialTitle,
                    followerCount = profile.followerCount,
                    followingCount = profile.followingCount,
                    likeCount = profile.likeCount,
                    coverUrl = profile.coverUrl,
                    isFollowed = profile.isFollowed,
                    isSelf = profile.isSelf
                )
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) callback(result)
            }
        }
    }

    override fun loadUserSpaceVideos(
        mid: Long,
        cursor: String,
        page: Int,
        callback: (Result<BiliVdlUserSpaceVideosPage>) -> Unit
    ) {
        backgroundExecutor.execute {
            val result = runCatching {
                val repository = repositoryWithSavedCookie()
                val response = repository.getUserSpaceVideos(mid, cursor = cursor, page = page)
                BiliVdlUserSpaceVideosPage(
                    videos = response.videos.map { item ->
                        BiliVdlVideo(
                            title = item.title,
                            cover = item.coverUrl.orEmpty(),
                            author = item.author,
                            play = formatUiCount(item.viewCount),
                            duration = formatDurationText(item.duration),
                            bvid = item.bvid,
                            aid = item.aid,
                            description = item.description,
                            authorMid = item.authorMid.takeIf { it > 0L } ?: mid,
                            authorAvatarUrl = item.authorAvatarUrl
                        )
                    },
                    page = response.page,
                    pageSize = response.pageSize,
                    totalCount = response.totalCount,
                    hasMore = response.hasMore,
                    nextCursor = response.nextCursor
                )
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) callback(result)
            }
        }
    }

    override fun isInteractionReady(): Boolean =
        loggedIn && BiliQrLoginProtocol.hasInteractiveCredentials(
            SecureCookieStore.loadCookieHeader(this).orEmpty()
        )

    override fun modifyUserRelation(
        mid: Long,
        follow: Boolean,
        callback: (Result<Unit>) -> Unit
    ) {
        if (!requireInteractionLogin()) {
            callback(Result.failure(IOException("请先完成 B站账号授权")))
            return
        }
        backgroundExecutor.execute {
            val result = runCatching { repositoryWithSavedCookie().modifyUserRelation(mid, follow) }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    result.exceptionOrNull()?.let { error ->
                        if (isConfirmedBiliSessionExpired(error)) {
                            handleInteractionFailure(error, "关注操作失败")
                        }
                    }
                    callback(result)
                }
            }
        }
    }

    override fun openDanmakuSettings() {
        showDanmakuDisplaySettings()
    }

    override fun chooseDownloadDirectory() {
        onChoosePathClicked()
    }

    override fun navigateToDiscover() {
        selectTab(0)
        (supportFragmentManager.findFragmentByTag("bilidl-html-app") as? HtmlAppFragment)
            ?.openSearch()
    }

    /**
     * 老下载记录没有 completedAt 时，用成品文件的 lastModified() 兜底，
     * 再退回 Room 的 updatedAt，避免列表显示「时间未知」。
     */
    private fun resolveTaskCompletedAt(record: com.example.bilidl.data.local.entity.DownloadTaskEntity): Long {
        val uriText = record.outputUri
        if (!uriText.isNullOrBlank()) {
            val uri = Uri.parse(uriText)
            if (uri.scheme == "file") {
                val fromFile = File(uri.path ?: "").lastModified()
                if (fromFile > 0L) return fromFile
            } else {
                val fromProvider = runCatching {
                    contentResolver.query(
                        uri,
                        arrayOf(android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED),
                        null,
                        null,
                        null
                    )?.use { cursor -> if (cursor.moveToFirst()) cursor.getLong(0) else 0L } ?: 0L
                }.getOrDefault(0L)
                if (fromProvider > 0L) return fromProvider
            }
        }
        return record.updatedAt.takeIf { it > 0L } ?: 0L
    }

    override fun loadDownloadTasks(callback: (List<BiliVdlDownloadTask>) -> Unit) {
        data class LiveTaskSnapshot(
            val title: String,
            val status: String,
            val progress: Int,
            val detail: String,
            val sizeText: String
        )
        val live = items.values.associate { item ->
            val state = when (item.state) {
                ST_DOWNLOADING -> "downloading"
                ST_DONE -> "completed"
                ST_FAILED -> "failed"
                ST_PAUSED -> "paused"
                else -> "queued"
            }
            item.id to LiveTaskSnapshot(item.title, state, item.progress, item.info, item.sizeText)
        }
        val specs = downloadSpecs.toMap()
        lifecycleScope.launch(Dispatchers.IO) {
            val loaded = runCatching { downloadsViewModel.loadTasks() }
                .getOrDefault(emptyList())
            // 老记录完成时间缺失时补写 completedAt（文件 lastModified 优先）。
            val records = loaded.map { record ->
                if (record.status == DownloadTaskStatus.COMPLETED &&
                    (record.completedAt ?: 0L) <= 0L
                ) {
                    val resolved = resolveTaskCompletedAt(record)
                    if (resolved > 0L) {
                        runCatching { downloadsViewModel.backfillCompletedAt(record.taskId, resolved) }
                        record.copy(completedAt = resolved)
                    } else {
                        record
                    }
                } else {
                    record
                }
            }
            val tasksFromRoom = records.map { record ->
                val current = live[record.taskId]
                val spec = specs[record.taskId]
                val transfer = DownloadLiveTransferStats.snapshot(record.taskId)
                val qualityId = spec?.qualityId ?: record.qualityId
                val quality = spec?.video?.qualities?.firstOrNull { it.id == qualityId }?.label
                    ?: when (qualityId) {
                        80 -> "1080P"
                        64 -> "720P"
                        32 -> "480P"
                        16 -> "360P"
                        else -> "画质 $qualityId"
                    }
                val persistedStatus = when (record.status) {
                    DownloadTaskStatus.RUNNING -> "downloading"
                    DownloadTaskStatus.PAUSED -> "paused"
                    DownloadTaskStatus.FAILED -> "failed"
                    DownloadTaskStatus.COMPLETED -> "completed"
                    else -> "queued"
                }
                // Room owns terminal task states. A stale Activity snapshot must
                // not turn a persisted failure/completion/pause back into a spinner.
                val isPersistedTerminal = record.status == DownloadTaskStatus.FAILED ||
                    record.status == DownloadTaskStatus.COMPLETED ||
                    record.status == DownloadTaskStatus.PAUSED
                val status = if (isPersistedTerminal) persistedStatus else current?.status ?: persistedStatus
                BiliVdlDownloadTask(
                    id = record.taskId,
                    title = record.title,
                    quality = quality,
                    status = status,
                    progress = if (isPersistedTerminal) record.progress else current?.progress ?: record.progress,
                    // Prefer the persisted failure reason whenever one exists; the live row
                    // may still hold a generic status string from an earlier WorkManager update.
                    detail = record.errorMessage?.takeIf { it.isNotBlank() }
                        ?: record.detail.takeIf {
                            it.startsWith("本次下载失败：") || it.startsWith("CDN 地址失效：")
                        }
                        ?: current?.detail?.takeIf { it.isNotBlank() }
                        ?: record.detail.takeIf { it.isNotBlank() }
                        ?: record.stage.takeIf { it.isNotBlank() && status != "completed" }.orEmpty(),
                    coverUrl = spec?.video?.coverUrl ?: record.coverUrl,
                    uploader = record.uploader.ifBlank { spec?.video?.uploader.orEmpty() },
                    durationSeconds = record.durationSeconds,
                    sizeText = current?.sizeText?.takeIf { it.isNotBlank() }
                        ?: record.outputSizeBytes?.let(BiliDownloadEngine::formatSize).orEmpty(),
                    savedUri = record.outputUri,
                    mimeType = record.outputMimeType.orEmpty(),
                    downloadedBytes = transfer?.downloadedBytes ?: 0L,
                    totalBytes = transfer?.totalBytes ?: 0L,
                    speedBytesPerSec = if (status == "downloading") {
                        transfer?.speedBytesPerSec ?: 0L
                    } else {
                        0L
                    },
                    outputSizeBytes = record.outputSizeBytes ?: 0L,
                    completedAtMillis = record.completedAt ?: 0L
                )
            }
            val roomIds = records.mapTo(hashSetOf()) { it.taskId }
            val legacyOnly = live.mapNotNull { (id, current) ->
                if (id in roomIds) return@mapNotNull null
                val spec = specs[id]
                val qualityId = spec?.qualityId ?: 0
                val quality = spec?.video?.qualities?.firstOrNull { it.id == qualityId }?.label
                    ?: if (qualityId == 80) "1080P" else "自动"
                BiliVdlDownloadTask(
                    id = id,
                    title = spec?.video?.title ?: current.title,
                    quality = quality,
                    status = current.status,
                    progress = current.progress,
                    detail = current.detail,
                    coverUrl = spec?.video?.coverUrl,
                    uploader = spec?.video?.uploader.orEmpty(),
                    durationSeconds = spec?.video?.durationSeconds ?: 0,
                    sizeText = current.sizeText,
                    downloadedBytes = DownloadLiveTransferStats.snapshot(id)?.downloadedBytes ?: 0L,
                    totalBytes = DownloadLiveTransferStats.snapshot(id)?.totalBytes ?: 0L,
                    speedBytesPerSec = if (current.status == "downloading") {
                        DownloadLiveTransferStats.snapshot(id)?.speedBytesPerSec ?: 0L
                    } else {
                        0L
                    }
                )
            }
            withContext(Dispatchers.Main) {
                if (!isFinishing && !isDestroyed) callback(tasksFromRoom + legacyOnly)
            }
        }
    }

    override fun pauseDownload(taskId: String) {
        onPauseClicked(taskId)
    }

    override fun resumeDownload(taskId: String) {
        onResumeClicked(taskId)
    }

    override fun cancelDownload(taskId: String) {
        removeDownload(taskId)
        onDeleteClicked(taskId, false)
    }

    override fun deleteDownload(taskId: String, deleteSavedFile: Boolean) {
        removeDownload(taskId)
        onDeleteClicked(taskId, deleteSavedFile)
    }

    override fun openDownloadedTask(taskId: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val task = runCatching { downloadsViewModel.loadTask(taskId) }.getOrNull()
            withContext(Dispatchers.Main) {
                val uriText = task?.outputUri
                if (uriText.isNullOrBlank()) {
                    toast("这个任务还没有可播放的本地文件")
                    return@withContext
                }
                val uri = Uri.parse(uriText)
                runCatching {
                    startActivity(
                        LocalPlaybackActivity.intent(
                            uri,
                            task.outputName ?: task.title,
                            task.outputMimeType ?: "video/mp4"
                        ).setClass(this@MainActivity, LocalPlaybackActivity::class.java)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    )
                }.onFailure { toast("无法打开本地视频：" + (it.message ?: "未知错误")) }
            }
        }
    }

    override fun shareDownloadedTask(taskId: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val task = runCatching { downloadsViewModel.loadTask(taskId) }.getOrNull()
            withContext(Dispatchers.Main) {
                val uriText = task?.outputUri
                if (uriText.isNullOrBlank()) {
                    toast("这个任务还没有可分享的本地文件")
                    return@withContext
                }
                val uri = Uri.parse(uriText)
                val mime = task.outputMimeType?.takeIf { it.isNotBlank() } ?: "video/mp4"
                val title = task.outputName?.takeIf { it.isNotBlank() } ?: task.title
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newUri(contentResolver, title, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    startActivity(Intent.createChooser(send, "分享下载文件"))
                }.onFailure { toast("无法分享本地文件：" + (it.message ?: "未知错误")) }
            }
        }
    }

    override fun clearCompletedDownloads() {
        val ids = items.values.filter { it.state == ST_DONE }.map { it.id }
        ids.forEach { id ->
            removeDownload(id)
            onDeleteClicked(id, false)
        }
    }

    override fun retryFailedDownloads() {
        items.values.filter { it.state == ST_FAILED || it.state == ST_PAUSED }
            .map { it.id }
            .forEach(::onResumeClicked)
    }

    override fun reparseDownload(taskId: String) {
        val spec = downloadSpecs[taskId]
        if (spec == null) {
            toast("该任务的原始解析信息已不可用")
            return
        }
        openVideo(spec.video.toBiliVdlUiVideo())
    }

    override fun openDownloadDetails(taskId: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val record = runCatching { downloadsViewModel.loadTask(taskId) }.getOrNull()?.let { task ->
                if (task.status == DownloadTaskStatus.COMPLETED &&
                    (task.completedAt ?: 0L) <= 0L
                ) {
                    val resolved = resolveTaskCompletedAt(task)
                    if (resolved > 0L) {
                        runCatching { downloadsViewModel.backfillCompletedAt(taskId, resolved) }
                        task.copy(completedAt = resolved)
                    } else {
                        task
                    }
                } else {
                    task
                }
            }
            withContext(Dispatchers.Main) {
                val item = items[taskId]
                if (item == null && record == null) {
                    toast("暂时无法读取该任务详情")
                    return@withContext
                }
                val status = when {
                    record?.status == DownloadTaskStatus.FAILED || item?.state == ST_FAILED -> "失败"
                    record?.status == DownloadTaskStatus.COMPLETED || item?.state == ST_DONE -> "已完成"
                    record?.status == DownloadTaskStatus.PAUSED || item?.state == ST_PAUSED -> "已暂停"
                    record?.status == DownloadTaskStatus.RUNNING || item?.state == ST_DOWNLOADING -> "下载中"
                    else -> "等待中"
                }
                val statusColor = when (status) {
                    "失败" -> err
                    "已完成" -> ok
                    "已暂停" -> sub
                    else -> pink
                }
                val progressValue = (item?.progress ?: record?.progress ?: 0).coerceIn(0, 100)
                val transfer = DownloadLiveTransferStats.snapshot(taskId)
                val downloadedBytes = transfer?.downloadedBytes ?: 0L
                val totalBytes = transfer?.totalBytes ?: 0L
                val speed = transfer?.speedBytesPerSec ?: 0L
                val spec = downloadSpecs[taskId]
                val errorMessage = record?.errorMessage?.takeIf { it.isNotBlank() }
                val retryDetail = record?.detail?.takeIf {
                    it.startsWith("本次下载失败：") || it.startsWith("CDN 地址失效：")
                }
                val stageText = item?.info?.takeIf { it.isNotBlank() }
                    ?: record?.detail?.takeIf { it.isNotBlank() }
                    ?: record?.stage.orEmpty()

                val content = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(24), dp(6), dp(24), dp(2))
                    addView(buildDetailsHeadline(progressValue, status, statusColor))
                    addView(ProgressBar(
                        this@MainActivity,
                        null,
                        android.R.attr.progressBarStyleHorizontal
                    ).apply {
                        max = 100
                        progress = progressValue
                        progressTintList = ColorStateList.valueOf(pink)
                        progressBackgroundTintList = ColorStateList.valueOf(field)
                        layoutParams = LinearLayout.LayoutParams(match, dp(6)).also {
                            it.topMargin = dp(12)
                        }
                    })

                    // 传输：行上只留总量与速度，这条详情负责把数字摊开。
                    addView(detailsRow(
                        "传输",
                        when {
                            totalBytes > 0L ->
                                BiliDownloadEngine.formatSize(downloadedBytes) + " / " +
                                    BiliDownloadEngine.formatSize(totalBytes)
                            downloadedBytes > 0L ->
                                "已下载 " + BiliDownloadEngine.formatSize(downloadedBytes)
                            else -> "—"
                        },
                        bold = true
                    ))
                    if (speed > 0L) {
                        addView(detailsRow("速度", BiliDownloadEngine.formatSize(speed) + "/s", pink))
                    }
                    if (speed > 0L && totalBytes > downloadedBytes) {
                        val seconds = ((totalBytes - downloadedBytes) / speed).coerceAtLeast(1L)
                        addView(detailsRow("剩余", formatRemainingTime(seconds)))
                    }
                    (transfer?.connections ?: 0).takeIf { it > 0 }?.let { connections ->
                        addView(detailsRow(
                            "连接",
                            "$connections 条 · ${transfer?.chunks ?: 0} 段"
                        ))
                    }
                    transfer?.host?.takeIf { it.isNotBlank() }?.let {
                        addView(detailsRow("节点", it))
                    }

                    // 并行下载时 detail 里是「视频 … | 音频 …」，拆成两行比一整句好读。
                    val streams = stageText.split("|").map { it.trim() }.filter { it.isNotEmpty() }
                    val splitStreams = streams.size == 2 &&
                        streams[0].contains("视频") && streams[1].contains("音频")
                    if (splitStreams) {
                        addView(detailsRow("视频流", streams[0].removePrefix("视频").trim().ifBlank { "—" }))
                        addView(detailsRow("音频流", streams[1].removePrefix("音频").trim().ifBlank { "—" }))
                    } else if (stageText.isNotBlank()) {
                        addView(detailsRow("当前阶段", stageText))
                    }

                    val quality = spec?.let { qualityLabelForSelection(it.video) }.orEmpty()
                    if (quality.isNotBlank()) addView(detailsRow("画质", quality))
                    record?.outputName?.takeIf { it.isNotBlank() }?.let {
                        addView(detailsRow("保存文件", it))
                    }
                    record?.outputSizeBytes?.takeIf { it > 0L }?.let {
                        addView(detailsRow("文件大小", BiliDownloadEngine.formatSize(it)))
                    }
                    record?.completedAt?.takeIf { it > 0L }?.let {
                        val time = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                            .format(java.util.Date(it))
                        addView(detailsRow("完成时间", time))
                    }
                    if ((record?.attemptCount ?: 0) > 0) {
                        addView(detailsRow("尝试次数", "${record?.attemptCount} 次"))
                    }
                    if (errorMessage != null) {
                        addView(detailsRow("失败原因", errorMessage, err))
                    } else if (retryDetail != null) {
                        addView(detailsRow("最近失败", retryDetail.removePrefix(retryDetail.takeWhile { it != '：' } + "："), err))
                    }
                }

                biliVdlAlertDialogBuilder()
                    .setTitle(record?.title ?: item?.title.orEmpty())
                    .setView(ScrollView(this@MainActivity).apply { addView(content) })
                    .setPositiveButton("关闭", null)
                    .show()
            }
        }
    }

    private fun buildDetailsHeadline(progress: Int, status: String, statusColor: Int): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(this@MainActivity).apply {
                text = "$progress%"
                textSize = 30f
                setTextColor(ink)
                setTypeface(typeface, Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, wrap, 1f)
            })
            addView(TextView(this@MainActivity).apply {
                text = status
                textSize = 12f
                setTextColor(Color.WHITE)
                setPadding(dp(10), dp(3), dp(10), dp(3))
                background = shape(statusColor, 9)
            })
        }

    private fun detailsRow(
        label: String,
        value: String,
        color: Int = ink,
        bold: Boolean = false
    ): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(7), 0, dp(7))
        addView(TextView(this@MainActivity).apply {
            text = label
            textSize = 13f
            setTextColor(sub)
            layoutParams = LinearLayout.LayoutParams(dp(64), wrap)
        })
        addView(TextView(this@MainActivity).apply {
            text = value
            textSize = 13.5f
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, wrap, 1f)
        })
    }

    private fun formatRemainingTime(seconds: Long): String =
        if (seconds < 60L) "$seconds 秒" else "${seconds / 60L} 分 ${seconds % 60L} 秒"

    override fun clearDownloadHistory() {
        val ids = items.values.filter { it.state == ST_DONE || it.state == ST_FAILED }
            .map { it.id }
        ids.forEach { id ->
            removeDownload(id)
            onDeleteClicked(id, false)
        }
    }

    override fun loadAccount(callback: (BiliVdlAccount) -> Unit) {
        val generation = accountSessionGeneration
        val cookie = SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
        if (cookie.isNullOrBlank()) {
            runOnUiThread {
                if (generation != accountSessionGeneration) return@runOnUiThread
                loggedIn = false
                currentUserMid = 0L
                userName = ""
                userVip = false
                renderDetailComments()
                callback(BiliVdlAccount("未登录", "尚未连接 B 站账号", false))
            }
            return
        }
        backgroundExecutor.execute {
            val result = runCatching {
                BiliRepository(cookieProvider = { cookie }).getAccountProfile(cookie)
            }
            runOnUiThread {
                if (generation != accountSessionGeneration || isFinishing || isDestroyed) return@runOnUiThread
                result.fold(
                    onSuccess = { profile ->
                        loggedIn = true
                        currentUserMid = profile.mid
                        userName = profile.name
                        userVip = profile.vip
                        renderDetailComments()
                        callback(
                            BiliVdlAccount(
                                name = profile.name,
                                status = if (profile.vip) "账号已连接 · 大会员" else "账号已连接",
                                loggedIn = true,
                                avatarUrl = profile.avatarUrl,
                                signature = profile.signature,
                                mid = profile.mid
                            )
                        )
                    },
                    onFailure = { error ->
                        if (isConfirmedBiliSessionExpired(error)) {
                            SecureCookieStore.clear(this)
                            loggedIn = false
                            currentUserMid = 0L
                            userName = ""
                            userVip = false
                            renderDetailComments()
                            callback(BiliVdlAccount("未登录", error.message ?: "登录状态已失效", false))
                        } else {
                            // Keep encrypted credentials during network or API outages.
                            val hasInteractiveCookie = BiliQrLoginProtocol.hasInteractiveCredentials(cookie)
                            loggedIn = hasInteractiveCookie
                            val savedMid = SecureCookieStore.cookieValue(cookie, "DedeUserID").toLongOrNull() ?: currentUserMid
                            if (savedMid > 0L) currentUserMid = savedMid
                            renderDetailComments()
                            callback(
                                BiliVdlAccount(
                                    name = userName.ifBlank { "B站账号" },
                                    status = "登录凭据已保存 · 暂时无法验证，点击刷新重试",
                                    loggedIn = hasInteractiveCookie,
                                    mid = currentUserMid
                                )
                            )
                        }
                    }
                )
            }
        }
    }

    override fun loadSettings(callback: (BiliVdlSettings) -> Unit) {
        val defaultHost = BiliDownloadSourcePreset.ALI.host
        val customHost = prefs.getString(
            BiliDownloadSourcePolicy.KEY_CUSTOM_HOST,
            defaultHost
        )?.let(BiliDownloadSourcePolicy::normalizeHost) ?: defaultHost
        fun readNameTemplate(key: String, defaultValue: String, legacyDefault: String): String {
            val saved = prefs.getString(key, null)?.takeIf { it.isNotBlank() }
                ?: return defaultValue
            // Replace only the app's former built-in example; never overwrite a custom template.
            return if (saved == legacyDefault) defaultValue else saved
        }
        val settings = BiliVdlSettings(
            qualityIndex = prefs.getInt("quality", 0).coerceIn(0, qualityOptions.lastIndex),
            wifiOnly = prefs.getBoolean("wifi_only", true),
            concurrencyIndex = prefs.getInt("concurrent", DownloadConcurrencyPolicy.DEFAULT_INDEX)
                .coerceIn(0, concurrentOptions.lastIndex),
            autoCheckUpdate = prefs.getBoolean("auto_check_update", true),
            downloadPath = prefs.getString("download_tree_label", "Download/BiliDl")
                ?.takeIf { it.isNotBlank() } ?: "Download/BiliDl",
            batchQualityMismatchIndex = prefs.getInt("batch_quality_mismatch", 0)
                .coerceIn(0, BatchQualityMismatchMode.values().lastIndex),
            downloadSourceMode = BiliDownloadSourceMode.fromCode(
                prefs.getInt(
                    BiliDownloadSourcePolicy.KEY_MODE,
                    BiliDownloadSourceMode.AUTO_PROBE.code
                )
            ).code,
            downloadSourceHost = customHost,
            downloadSourcePresets = BiliDownloadSourcePreset.entries.map { it.host },
            autoRefreshExpiredUrls = prefs.getBoolean(
                BiliDownloadRetryPolicy.PREF_AUTO_REFRESH_EXPIRED_URLS,
                true
            ),
            downloadRetryCount = prefs.getInt(
                BiliDownloadRetryPolicy.PREF_RETRY_COUNT,
                3
            ).coerceIn(0, 4),
            videoNameTemplate = readNameTemplate(
                BiliDownloadFileNamePolicy.KEY_VIDEO_TEMPLATE,
                BiliDownloadFileNamePolicy.DEFAULT_VIDEO_TEMPLATE,
                "视频-{视频标题}-{分P标题}"
            ),
            audioNameTemplate = readNameTemplate(
                BiliDownloadFileNamePolicy.KEY_AUDIO_TEMPLATE,
                BiliDownloadFileNamePolicy.DEFAULT_AUDIO_TEMPLATE,
                "音频-{视频标题}-{分P标题}"
            ),
            mixedNameTemplate = readNameTemplate(
                BiliDownloadFileNamePolicy.KEY_MIXED_TEMPLATE,
                BiliDownloadFileNamePolicy.DEFAULT_MIXED_TEMPLATE,
                "{视频标题}-{分P标题}"
            ),
            duplicateFilePolicyIndex = prefs.getInt(
                BiliDownloadFileNamePolicy.KEY_DUPLICATE_FILE_POLICY,
                BiliDownloadFileNamePolicy.DUPLICATE_APPEND_SUFFIX
            ).coerceIn(
                BiliDownloadFileNamePolicy.DUPLICATE_APPEND_SUFFIX,
                BiliDownloadFileNamePolicy.DUPLICATE_KEEP_NAME
            ),
            preferredVideoCodecIndex = prefs.getInt(
                BiliVideoCodecPreferencePolicy.PREF_KEY,
                BiliVideoCodecPreferencePolicy.AUTO
            ).coerceIn(
                BiliVideoCodecPreferencePolicy.AUTO,
                BiliVideoCodecPreferencePolicy.AV1
            ),
            defaultDownloadCover = prefs.getBoolean("default_download_cover", false),
            defaultDownloadDanmaku = prefs.getBoolean("default_download_danmaku", false),
            defaultDownloadSubtitles = prefs.getBoolean("default_download_subtitles", false),
            mp4OutputExtension = prefs.getString("mp4_output_extension", "mp4")
                ?.takeIf { it in setOf("mp4", "m4v", "mpeg4") } ?: "mp4",
            flvOutputExtension = prefs.getString("flv_output_extension", "flv")
                ?.takeIf { it in setOf("flv", "blv", "hlv") } ?: "flv"
        )
        runOnUiThread { callback(settings) }
    }

    override fun updateSetting(key: String, value: Any) {
        when (key) {
            "quality" -> {
                val index = (value as? Int) ?: return
                prefs.edit().putInt(key, index.coerceIn(0, qualityOptions.lastIndex)).apply()
                refreshQuality()
            }
            "concurrent" -> {
                val index = (value as? Int) ?: return
                prefs.edit()
                    .putInt("concurrent", index.coerceIn(0, concurrentOptions.lastIndex))
                    .apply()
            }
            "batch_quality_mismatch" -> {
                val index = (value as? Int) ?: return
                prefs.edit()
                    .putInt("batch_quality_mismatch", index.coerceIn(0, BatchQualityMismatchMode.values().lastIndex))
                    .apply()
            }
            "wifi_only" -> {
                val enabled = value as? Boolean ?: return
                prefs.edit().putBoolean(key, enabled).apply()
            }
            "auto_check_update" -> {
                val enabled = value as? Boolean ?: return
                prefs.edit().putBoolean(key, enabled).apply()
            }
            "download_source_mode" -> {
                val mode = BiliDownloadSourceMode.fromCode((value as? Int) ?: return)
                prefs.edit().putInt(BiliDownloadSourcePolicy.KEY_MODE, mode.code).apply()
            }
            "download_source_custom_host" -> {
                val host = BiliDownloadSourcePolicy.normalizeHost(value as? String ?: return)
                if (host == null) {
                    toast("请输入有效的 B 站 CDN Host（bilivideo.com / akamaized.net）")
                    return
                }
                prefs.edit().putString(BiliDownloadSourcePolicy.KEY_CUSTOM_HOST, host).apply()
            }
            "auto_refresh_expired_urls" -> {
                val enabled = value as? Boolean ?: return
                prefs.edit()
                    .putBoolean(BiliDownloadRetryPolicy.PREF_AUTO_REFRESH_EXPIRED_URLS, enabled)
                    .apply()
            }
            "download_retry_count" -> {
                val count = (value as? Int) ?: return
                if (count !in setOf(0, 1, 3, 5)) return
                prefs.edit().putInt(BiliDownloadRetryPolicy.PREF_RETRY_COUNT, count).apply()
            }
            BiliDownloadFileNamePolicy.KEY_VIDEO_TEMPLATE -> {
                if (!updateFileNameTemplate(BiliDownloadFileNamePolicy.KEY_VIDEO_TEMPLATE, value)) return
            }
            BiliDownloadFileNamePolicy.KEY_AUDIO_TEMPLATE -> {
                if (!updateFileNameTemplate(BiliDownloadFileNamePolicy.KEY_AUDIO_TEMPLATE, value)) return
            }
            BiliDownloadFileNamePolicy.KEY_MIXED_TEMPLATE -> {
                if (!updateFileNameTemplate(BiliDownloadFileNamePolicy.KEY_MIXED_TEMPLATE, value)) return
            }
            BiliDownloadFileNamePolicy.KEY_DUPLICATE_FILE_POLICY -> {
                val index = (value as? Int) ?: return
                if (index !in BiliDownloadFileNamePolicy.DUPLICATE_APPEND_SUFFIX..BiliDownloadFileNamePolicy.DUPLICATE_KEEP_NAME) {
                    return
                }
                prefs.edit()
                    .putInt(BiliDownloadFileNamePolicy.KEY_DUPLICATE_FILE_POLICY, index)
                    .apply()
            }
            "preferred_video_codec" -> {
                val index = (value as? Int) ?: return
                if (index !in BiliVideoCodecPreferencePolicy.AUTO..BiliVideoCodecPreferencePolicy.AV1) {
                    return
                }
                prefs.edit()
                    .putInt(BiliVideoCodecPreferencePolicy.PREF_KEY, index)
                    .apply()
            }
            "default_download_cover",
            "default_download_danmaku",
            "default_download_subtitles" -> {
                val enabled = value as? Boolean ?: return
                prefs.edit().putBoolean(key, enabled).apply()
            }
            "mp4_output_extension" -> {
                val extension = (value as? String)?.trim()?.removePrefix(".") ?: return
                if (extension !in setOf("mp4", "m4v", "mpeg4")) return
                prefs.edit().putString("mp4_output_extension", extension).apply()
            }
            "flv_output_extension" -> {
                val extension = (value as? String)?.trim()?.removePrefix(".") ?: return
                if (extension !in setOf("flv", "blv", "hlv")) return
                prefs.edit().putString("flv_output_extension", extension).apply()
            }
            else -> return
        }
        onSettingChanged(key, value)
    }

    private fun updateFileNameTemplate(key: String, value: Any): Boolean {
        val template = value as? String ?: return false
        val error = BiliDownloadFileNamePolicy.validateTemplate(template)
        if (error != null) {
            toast(error)
            return false
        }
        prefs.edit().putString(key, template.trim()).apply()
        return true
    }

    override fun clearTemporaryCache() {
        onClearCacheClicked()
    }

    override fun openAccountCenter() {
        if (!loggedIn) {
            showLogin()
            return
        }
        accountCenterLauncher.launch(Intent(this, WebSpaceActivity::class.java))
    }

    override fun openSearchPage() {
        navigateToDiscover()
    }

    override fun openLocalResourceCenter() {
        startActivity(Intent(this, LocalResourceCenterActivity::class.java))
    }

    override fun requestLogin() {
        showLogin()
    }

    override fun requestLogout() {
        onLogoutClicked()
    }

    override fun openRepository() {
        openExternalPage(APP_REPOSITORY_URL)
    }

    override fun checkForUpdates() {
        checkLatestGitHubRelease()
    }

    private fun openUserSpacePage(mid: Long) {
        if (mid <= 0L) {
            toast("B站没有返回这个用户的 UID")
            return
        }
        // The player is an overlay above the fragment container. Close it before
        // routing to a user page so avatar taps never disappear behind the player.
        if (detailPage != null) closeVideoDetail()

        val tag = "bilivdl-user-space-$mid"
        val current = supportFragmentManager.findFragmentById(
            com.sxsbsxs.bilivdl.ui.R.id.fragment_container
        )
        if (current?.tag == tag) return

        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(
                com.sxsbsxs.bilivdl.ui.R.id.fragment_container,
                UserSpaceFragment.newInstance(mid),
                tag
            )
            .addToBackStack(tag)
            .commit()
    }

    private fun openExternalPage(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(this, "无法打开链接，请检查浏览器。", Toast.LENGTH_SHORT).show()
        }
    }

    /** 启动时静默检查更新：12 小时内只查一次，只在新版本时打扰用户。 */
    private fun maybeAutoCheckUpdates() {
        if (!prefs.getBoolean("auto_check_update", true)) return
        val now = System.currentTimeMillis()
        val last = prefs.getLong("last_update_check", 0L)
        if (now - last < 12 * 60 * 60 * 1000L) return
        prefs.edit().putLong("last_update_check", now).apply()
        checkLatestGitHubRelease(silent = true)
    }

    private fun checkLatestGitHubRelease(silent: Boolean = false) {
        val checking = if (silent) null else showMaterialProgress("检查更新", "正在检查 GitHub Releases…")
        backgroundExecutor.execute {
            val result = GitHubReleaseUpdater.checkLatest(this)
            runOnUiThread {
                if (checking?.dialog?.isShowing == true) checking.dialog.dismiss()
                if (isFinishing || isDestroyed) return@runOnUiThread

                when (result) {
                    is GitHubReleaseUpdater.CheckResult.UpdateAvailable -> {
                        val notes = result.release.notes
                            .take(1400)
                            .ifBlank { "仓库已发布新版本。" }
                        val message = buildString {
                            append("当前版本：")
                            append(result.currentVersion.ifBlank { "未知" })
                            append("\n最新版本：")
                            append(result.release.tagName)
                            append("\n安装包：")
                            append(result.release.assetName)
                            append("\n\n")
                            append(notes)
                        }
                        biliVdlAlertDialogBuilder()
                            .setTitle("发现新版本")
                            .setMessage(message)
                            .setNegativeButton("稍后", null)
                            .setPositiveButton("下载并安装") { _, _ ->
                                downloadAndInstallRelease(result.release)
                            }
                            .show()
                    }
                    is GitHubReleaseUpdater.CheckResult.AlreadyLatest -> {
                        if (silent) return@runOnUiThread
                        biliVdlAlertDialogBuilder()
                            .setTitle("已经是最新版本")
                            .setMessage("当前版本 ${result.currentVersion} 已经是仓库发布的最新版本。")
                            .setPositiveButton("知道了", null)
                            .show()
                    }
                    GitHubReleaseUpdater.CheckResult.NoReleasePublished -> {
                        if (silent) return@runOnUiThread
                        biliVdlAlertDialogBuilder()
                            .setTitle("暂未发布正式安装包")
                            .setMessage(
                                "仓库目前还没有发布 GitHub Release，因此暂时没有可供应用内更新的正式 APK。发布带 APK 的正式版本后，这里会自动识别最新版本。"
                            )
                            .setNegativeButton("关闭", null)
                            .setPositiveButton("打开 Releases") { _, _ ->
                                openExternalPage(APP_RELEASES_URL)
                            }
                            .show()
                    }
                    is GitHubReleaseUpdater.CheckResult.NoApkAsset -> {
                        if (silent) return@runOnUiThread
                        biliVdlAlertDialogBuilder()
                            .setTitle("没有找到 APK")
                            .setMessage("Release ${result.releaseTag} 已发布，但没有附带可安装的 APK 文件。")
                            .setPositiveButton("打开 Releases") { _, _ ->
                                openExternalPage(APP_RELEASES_URL)
                            }
                            .setNegativeButton("关闭", null)
                            .show()
                    }
                    is GitHubReleaseUpdater.CheckResult.Failed -> {
                        if (silent) return@runOnUiThread
                        biliVdlAlertDialogBuilder()
                            .setTitle("检查更新失败")
                            .setMessage(result.message)
                            .setNegativeButton("关闭", null)
                            .setPositiveButton("重试") { _, _ ->
                                checkLatestGitHubRelease()
                            }
                            .show()
                    }
                }
            }
        }
    }

    private fun downloadAndInstallRelease(release: GitHubReleaseUpdater.ReleaseInfo) {
        val progress = showMaterialProgress("下载更新", "正在下载更新包…", max = 100)

        backgroundExecutor.execute {
            try {
                var lastShown = -2
                val apk = GitHubReleaseUpdater.download(this, release) { percent ->
                    if (percent != lastShown) {
                        lastShown = percent
                        runOnUiThread {
                            if (progress.dialog.isShowing && percent >= 0) {
                                progress.progress?.progress = percent
                            } else if (progress.dialog.isShowing && percent < 0) {
                                progress.progress?.isIndeterminate = true
                                progress.message.text = "正在下载更新包…"
                            }
                        }
                    }
                }
                runOnUiThread {
                    if (progress.dialog.isShowing) progress.dialog.dismiss()
                    if (!isFinishing && !isDestroyed) promptInstallUpdate(apk)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (progress.dialog.isShowing) progress.dialog.dismiss()
                    if (!isFinishing && !isDestroyed) {
                        biliVdlAlertDialogBuilder()
                            .setTitle("下载更新失败")
                            .setMessage(error.message ?: "网络异常，请稍后重试。")
                            .setPositiveButton("重试") { _, _ ->
                                downloadAndInstallRelease(release)
                            }
                            .setNegativeButton("关闭", null)
                            .show()
                    }
                }
            }
        }
    }

    private fun promptInstallUpdate(apk: File) {
        if (!apk.isFile) {
            Toast.makeText(this, "更新安装包不存在，请重新下载。", Toast.LENGTH_LONG).show()
            return
        }

        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !packageManager.canRequestPackageInstalls()
        ) {
            prefs.edit().putString(PREF_PENDING_UPDATE_FILE, apk.absolutePath).apply()
            biliVdlAlertDialogBuilder()
                .setTitle("需要安装授权")
                .setMessage("Android 需要你允许 BiliDl 安装从 GitHub 下载的更新包。")
                .setNegativeButton("取消") { _, _ ->
                    prefs.edit().remove(PREF_PENDING_UPDATE_FILE).apply()
                }
                .setPositiveButton("前往授权") { _, _ ->
                    val intent = Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                    installUpdatePermissionLauncher.launch(intent)
                }
                .show()
            return
        }

        installUpdateApk(apk)
    }

    private fun installUpdateApk(apk: File) {
        try {
            val uri = FileProvider.getUriForFile(
                this,
                "$packageName.fileprovider",
                apk
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(installIntent)
        } catch (error: Exception) {
            biliVdlAlertDialogBuilder()
                .setTitle("无法打开安装程序")
                .setMessage(error.message ?: "请确认系统允许安装此来源的应用。")
                .setPositiveButton("知道了", null)
                .show()
        }
    }

    private fun formatUiCount(value: Long): String = when {
        value >= 100_000_000L -> String.format(java.util.Locale.US, "%.1f亿", value / 100_000_000.0)
        value >= 10_000L -> String.format(java.util.Locale.US, "%.1f万", value / 10_000.0)
        else -> value.toString()
    }

    // ---------------- 生命周期 ----------------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("ui", Context.MODE_PRIVATE)
        val savedTab = prefs.getInt(STATE_SELECTED_TAB, 0)
        selectedTabIndex = (savedInstanceState?.getInt(STATE_SELECTED_TAB, savedTab) ?: savedTab)
            .coerceIn(0, 2)
        // The UI shell and its resources are imported from the user's BiliVdl project.
        rootFrame = FrameLayout(this).apply {
            setBackgroundColor(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.app_background))
            clipToPadding = false
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(
                bars.left,
                bars.top,
                bars.right,
                maxOf(bars.bottom, ime.bottom)
            )
            WindowInsetsCompat.CONSUMED
        }
        val nightMode = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, rootFrame).apply {
            isAppearanceLightStatusBars = !nightMode
            isAppearanceLightNavigationBars = !nightMode
        }
        mainContainer = layoutInflater.inflate(
            com.sxsbsxs.bilivdl.ui.R.layout.activity_main,
            rootFrame,
            false
        ) as LinearLayout
        rootFrame.addView(mainContainer, FrameLayout.LayoutParams(match, match))

        // Retain small invisible compatibility widgets for legacy download/detail
        // helpers; the visible home/search/download/profile screens belong to bilivdl-ui.
        input = EditText(this)
        parseBtn = Button(this)
        statusTv = TextView(this)
        resultCard = LinearLayout(this)
        coverIv = ImageView(this)
        titleTv = TextView(this)
        upTv = TextView(this)
        metaTv = TextView(this)
        homeQualityTv = TextView(this)
        dlBtn = Button(this)

        val bottomNavigation = mainContainer.findViewById<BottomNavigationView>(
            com.sxsbsxs.bilivdl.ui.R.id.bottom_navigation
        )
        bottomNavigation.setOnItemSelectedListener { item ->
            when (item.itemId) {
                com.sxsbsxs.bilivdl.ui.R.id.nav_home -> selectTab(0)
                com.sxsbsxs.bilivdl.ui.R.id.nav_downloads -> selectTab(1)
                com.sxsbsxs.bilivdl.ui.R.id.nav_profile -> selectTab(2)
                else -> false
            }
        }
        // 底部导航只留图标，文字仅用于无障碍朗读。
        bottomNavigation.labelVisibilityMode =
            com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_UNLABELED

        loginPage = buildLogin()
        loginPage.visibility = View.GONE
        rootFrame.addView(loginPage, FrameLayout.LayoutParams(match, match))
        setContentView(rootFrame)
        ViewCompat.requestApplyInsets(rootFrame)

        // FragmentManager restores existing tab fragments after process recreation.
        selectTab(selectedTabIndex)
        refreshAccountUi()
        restoreDownloadTasks()
        restoreRoomTasks()
        setDownloadPathText("Download/BiliDl")

        loadAccount { }
        handleIncomingShareIntent(intent)
        maybeAutoCheckUpdates()

    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_SELECTED_TAB, selectedTabIndex)
        super.onSaveInstanceState(outState)
    }

    /**
     * Accept a Bilibili link shared from Bilibili or another app.
     * Keep the existing parser and navigation flow as the single source of truth.
     */
    private fun handleIncomingShareIntent(source: Intent?) {
        val sharedText = when (source?.action) {
            Intent.ACTION_SEND -> (
                source.getCharSequenceExtra(Intent.EXTRA_TEXT)
                    ?: source.getCharSequenceExtra(Intent.EXTRA_HTML_TEXT)
                    ?: source.clipData?.getItemAt(0)?.coerceToText(this)
                )?.toString()
            Intent.ACTION_VIEW -> source.dataString
            else -> null
        }?.trim().orEmpty()
        if (sharedText.isBlank()) return
        when (val target = BiliLinkParser.parseTarget(sharedText)) {
            null -> return
            is BiliLinkTarget.Video -> {
                // 从「我的 B站」等页面传进来的是具体视频链接，直接进播放/解析页。
                // 不切回首页 tab，否则会先闪一下主页再打开详情。
                onParseClicked(target.url)
                return
            }
            is BiliLinkTarget.Uploader -> {
                selectTab(0)
                openUserSpace(target.mid)
                return
            }
            else -> Unit
        }

        // Route shared links into the HTML search screen; pasted URLs use the same
        // native Bilibili parser as the regular search flow.
        selectTab(0)
        (supportFragmentManager.findFragmentByTag("bilidl-html-app") as? HtmlAppFragment)
            ?.submitSharedLink(sharedText)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        when {
            activeReplyPageClose != null -> activeReplyPageClose?.invoke()
            loginPage.visibility == View.VISIBLE -> hideLogin()
            detailPage != null -> closeVideoDetail()
            (supportFragmentManager.findFragmentByTag("bilidl-html-app") as? HtmlAppFragment)
                ?.collapseSearchIfExpanded() == true -> Unit
            supportFragmentManager.backStackEntryCount > 0 -> supportFragmentManager.popBackStack()
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        activeReplyPageClose?.invoke()
        stopQrLogin()
        loginWebView?.let { webView ->
            webView.removeJavascriptInterface("BiliLoginHost")
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
        loginWebView = null
        detailHtmlWebView?.let { webView ->
            webView.removeJavascriptInterface("BiliVideoDetail")
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }
        detailHtmlWebView = null
        playerRequestToken++
        currentPlayer?.release()
        currentPlayer = null
        backgroundExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun navigateTabBySwipe(delta: Int) {
        if (detailPage != null || !::loginPage.isInitialized || loginPage.visibility == View.VISIBLE) return
        selectTab((selectedTabIndex + delta).coerceIn(0, 2))
    }

    /** Persist the active HTML tab so activity recreation restores the same page. */
    fun persistHtmlTabSelection(index: Int) {
        val safeIndex = index.coerceIn(0, 2)
        selectedTabIndex = safeIndex
        if (::prefs.isInitialized && prefs.getInt(STATE_SELECTED_TAB, -1) != safeIndex) {
            prefs.edit().putInt(STATE_SELECTED_TAB, safeIndex).apply()
        }
    }

    // ---------------- 底部导航 ----------------
    private fun selectTab(i: Int): Boolean {
        val selectedTab = i.coerceIn(0, 2)
        selectedTabIndex = selectedTab
        if (prefs.getInt(STATE_SELECTED_TAB, -1) != selectedTab) {
            prefs.edit().putInt(STATE_SELECTED_TAB, selectedTab).apply()
        }

        val containerId = com.sxsbsxs.bilivdl.ui.R.id.fragment_container
        val navigation = mainContainer.findViewById<BottomNavigationView>(
            com.sxsbsxs.bilivdl.ui.R.id.bottom_navigation
        )
        // The HTML shell owns the complete three-tab navigation now.
        navigation.visibility = View.GONE
        mainContainer.visibility = View.VISIBLE

        val manager = supportFragmentManager
        manager.executePendingTransactions()
        while (manager.backStackEntryCount > 0) {
            if (!manager.popBackStackImmediate()) break
        }

        val htmlFragment = manager.findFragmentByTag("bilidl-html-app") as? HtmlAppFragment
        if (htmlFragment != null && htmlFragment.isAdded) {
            manager.fragments
                .filter { it.isAdded && it.id == containerId && it !== htmlFragment }
                .forEach { fragment ->
                    manager.beginTransaction().remove(fragment).commitNowAllowingStateLoss()
                }
            htmlFragment.selectTab(selectedTab)
            return true
        }

        manager.beginTransaction()
            .setReorderingAllowed(true)
            .replace(containerId, HtmlAppFragment(), "bilidl-html-app")
            .commitNow()
        (manager.findFragmentByTag("bilidl-html-app") as? HtmlAppFragment)
            ?.selectTab(selectedTab)
        navigation.visibility = View.GONE
        return true
    }

    // ================= 首页 =================
    private fun qualityText() =
        qualityOptions[prefs.getInt("quality", 0).coerceIn(0, qualityOptions.lastIndex)]

    private fun setTrailingChevron(view: TextView) {
        view.compoundDrawablePadding = dp(4)
        view.setCompoundDrawablesRelativeWithIntrinsicBounds(
            null,
            null,
            getDrawable(com.sxsbsxs.bilivdl.ui.R.drawable.ic_chevron_right)?.mutate()?.apply {
                setTint(sub)
            },
            null
        )
    }

    private fun refreshQuality() {
        val label = qualityText()
        if (::homeQualityTv.isInitialized) {
            homeQualityTv.text = label
            setTrailingChevron(homeQualityTv)
        }
        if (::setQualityTv.isInitialized) setQualityTv.text = label
    }

    private data class MaterialProgressHandle(
        val dialog: AlertDialog,
        val message: TextView,
        val progress: com.google.android.material.progressindicator.LinearProgressIndicator?
    )

    private fun showMaterialProgress(
        title: String,
        message: String,
        max: Int? = null,
        cancelLabel: String? = null,
        onCancel: (() -> Unit)? = null
    ): MaterialProgressHandle {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(12))
        }
        val messageView = TextView(this).apply {
            text = message
            setTextAppearance(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.style.BiliVdlSecondary)
            setTextColor(sub)
            setPadding(0, 0, 0, dp(16))
        }
        body.addView(messageView, LinearLayout.LayoutParams(match, wrap))

        val progress = if (max != null) {
            com.google.android.material.progressindicator.LinearProgressIndicator(this).apply {
                this.max = max.coerceAtLeast(1)
                isIndeterminate = false
                trackCornerRadius = dp(4)
                trackThickness = dp(4)
                trackColor = BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised)
                setIndicatorColor(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.brand))
            }.also {
                body.addView(it, LinearLayout.LayoutParams(match, dp(4)))
            }
        } else {
            val holder = FrameLayout(this).apply {
                addView(
                    com.google.android.material.progressindicator.CircularProgressIndicator(this@MainActivity).apply {
                        indicatorSize = dp(32)
                        trackThickness = dp(4)
                        setIndicatorColor(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.brand))
                    },
                    FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER)
                )
            }
            body.addView(holder, LinearLayout.LayoutParams(match, dp(44)))
            null
        }

        val builder = biliVdlAlertDialogBuilder()
            .setTitle(title)
            .setView(body)
        if (cancelLabel != null && onCancel != null) {
            builder.setNegativeButton(cancelLabel) { _, _ -> onCancel() }
        }
        val dialog = builder.create().apply {
            setCancelable(false)
            setCanceledOnTouchOutside(false)
            show()
        }
        return MaterialProgressHandle(dialog, messageView, progress)
    }

    private fun pickOption(title: String, key: String, options: Array<String>, def: Int, after: () -> Unit) {
        val selectedIndex = prefs.getInt(key, def).coerceIn(options.indices)
        biliVdlAlertDialogBuilder()
            .setTitle(title)
            .setSingleChoiceItems(options, selectedIndex) { dialog, which ->
                prefs.edit().putInt(key, which).apply()
                onSettingChanged(key, which)
                after()
                dialog.dismiss()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun buildHome(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(bg)
            isVerticalScrollBarEnabled = false
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col, match, wrap)
        col.addView(header("BiliDl", "搜索 B 站视频，点开即可查看详情与播放", 34), match, wrap)

        // Keep the old result widgets initialized for compatibility with existing UI callbacks.
        resultCard = card()
        coverIv = ImageView(this)
        titleTv = TextView(this)
        upTv = TextView(this)
        metaTv = TextView(this)
        homeQualityTv = TextView(this)
        dlBtn = pillButton("下载视频", true)

        val searchCard = card()
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        input = EditText(this).apply {
            hint = "搜索视频标题、UP主或关键词"
            setHintTextColor(sub)
            setTextColor(ink)
            textSize = 14f
            isSingleLine = true
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            background = shape(field, 14)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val pasteButton = chip("粘贴", false)
        parseBtn = pillButton("搜索", true)
        searchRow.addView(input, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            rightMargin = dp(8)
        })
        searchRow.addView(pasteButton, LinearLayout.LayoutParams(wrap, dp(48)).apply {
            rightMargin = dp(8)
        })
        searchRow.addView(parseBtn, LinearLayout.LayoutParams(dp(70), dp(48)))
        searchCard.addView(searchRow, LinearLayout.LayoutParams(match, wrap))
        col.addView(searchCard, sideMargins(8))

        loginTip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        (loginTip as LinearLayout).addView(TextView(this).apply {
            text = "登录后可按账号权限获取更多画质"
            textSize = 12f
            setTextColor(sub)
        }, LinearLayout.LayoutParams(0, wrap, 1f))
        (loginTip as LinearLayout).addView(chip("账号登录", true).apply {
            setOnClickListener { showLogin() }
        })
        col.addView(loginTip, sideMargins(12))

        feedSectionTitle = TextView(this).apply {
            text = "热门推荐"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            setPadding(dp(4), dp(16), dp(4), dp(8))
        }
        col.addView(feedSectionTitle, sideMargins(14))

        val (sortBox, sortLabels) = buildSegmented(listOf("综合", "最多播放", "最新发布")) { index ->
            searchOrder = when (index) {
                1 -> "click"
                2 -> "pubdate"
                else -> "totalrank"
            }
            styleSegs(searchSortLabels, index)
            if (searchKeyword.isNotBlank()) startVideoSearch(searchKeyword, true)
            else loadHomeFeed(true)
        }
        searchSortLabels = sortLabels
        searchSortContainer = sortBox
        searchSortContainer.visibility = View.GONE
        styleSegs(searchSortLabels, 0)
        col.addView(sortBox, sideMargins(12))

        statusTv = TextView(this).apply {
            textSize = 12f
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        col.addView(statusTv, sideMargins(12))

        resultGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        col.addView(resultGrid, sideMargins(12))
        loadMoreButton = TextView(this).apply {
            text = "继续上滑，自动加载更多"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(
                BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary)
            )
            background = shape(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 14, BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            visibility = View.GONE
            isClickable = false
        }
        col.addView(loadMoreButton, sideMargins(12).apply {
            topMargin = dp(4)
            bottomMargin = dp(24)
        })
        renderSearchResults()
        scroll.setOnScrollChangeListener { view, _, scrollY, _, _ ->
            val contentView = (view as? ScrollView)?.getChildAt(0) ?: return@setOnScrollChangeListener
            val nearBottom = scrollY + view.height >= contentView.height - dp(420)
            if (nearBottom && searchResults.isNotEmpty() && canLoadMoreSearch && !searchLoading) {
                if (searchKeyword.isBlank()) loadHomeFeed(false)
                else startVideoSearch(searchKeyword, false)
            }
        }

        pasteButton.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val value = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.coerceToText(this)?.toString()
            if (value.isNullOrBlank()) {
                say("剪贴板是空的", sub)
            } else {
                input.setText(value)
                input.setSelection(input.text.length)
                runHomeSearch()
            }
        }
        parseBtn.setOnClickListener { runHomeSearch() }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) {
                runHomeSearch()
                true
            } else {
                false
            }
        }
        return scroll
    }

    // ================= 下载管理页 =================
    private fun buildDownloads(): View {
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(bg) }

        val hdr = FrameLayout(this)
        hdr.addView(header("下载管理", "任务进度会实时显示在这里", 52), FrameLayout.LayoutParams(match, wrap))
        clearTv = TextView(this).apply {
            text = "清空已完成"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = shape(Color.parseColor("#33FFFFFF"), 16)
            visibility = View.GONE
            setOnClickListener { confirmClear() }
        }
        hdr.addView(clearTv, FrameLayout.LayoutParams(wrap, wrap, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(28); rightMargin = dp(20)
        })
        batchTv = TextView(this).apply {
            text = "批量选择"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = shape(Color.parseColor("#33FFFFFF"), 16)
            setOnClickListener { setBatchMode(!batchMode) }
        }
        hdr.addView(batchTv, FrameLayout.LayoutParams(wrap, wrap, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(28); rightMargin = dp(112)
        })
        page.addView(hdr, match, wrap)

        val (segBox, segs) = buildSegmented(listOf("进行中", "已完成", "失败")) { i ->
            dlFilter = i
            refreshDownloadList()
        }
        dlSegs = segs
        page.addView(segBox, sideMargins(8))

        batchBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = shape(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 14, BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
        }
        batchCountTv = TextView(this).apply {
            text = "已选 0 项"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
        }
        batchBar.addView(batchCountTv, LinearLayout.LayoutParams(0, wrap, 1f))
        val selectAllButton = chip("全选", false).apply { setOnClickListener { selectVisibleDownloads() } }
        val pauseButton = chip("暂停", false).apply { setOnClickListener { pauseSelectedDownloads() } }
        val retryButton = chip("重试", true).apply { setOnClickListener { retrySelectedDownloads() } }
        val deleteButton = chip("删除", false).apply { setOnClickListener { confirmDeleteSelected() } }
        listOf(selectAllButton, pauseButton, retryButton, deleteButton).forEach { button ->
            batchBar.addView(button, LinearLayout.LayoutParams(wrap, wrap).apply { leftMargin = dp(4) })
        }
        page.addView(batchBar, sideMargins(8))

        downloadSearch = EditText(this).apply {
            hint = "搜索任务名称或状态信息"
            setHintTextColor(sub)
            setTextColor(ink)
            textSize = 14f
            isSingleLine = true
            background = shape(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 14, BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    downloadQuery = s?.toString()?.trim().orEmpty()
                    refreshDownloadList()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        page.addView(downloadSearch, sideMargins(12))

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        listBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        scroll.addView(listBox, match, wrap)
        page.addView(scroll, LinearLayout.LayoutParams(match, 0, 1f))
        return page
    }

    private fun emptyView(): View = TextView(this).apply {
        val (message, iconRes) = when {
            downloadQuery.isNotBlank() ->
                "没有找到匹配的任务\n试试其他关键词" to com.sxsbsxs.bilivdl.ui.R.drawable.ic_search
            dlFilter == 0 ->
                "暂无进行中的任务\n去首页粘贴 B 站链接开始下载" to com.sxsbsxs.bilivdl.ui.R.drawable.ic_download
            dlFilter == 1 ->
                "还没有已完成的下载" to com.sxsbsxs.bilivdl.ui.R.drawable.ic_folder_video
            else ->
                "目前没有失败任务" to com.sxsbsxs.bilivdl.ui.R.drawable.ic_refresh
        }
        text = message
        textSize = 14f
        setTextColor(sub)
        gravity = Gravity.CENTER
        setLineSpacing(0f, 1.2f)
        setPadding(0, dp(64), 0, 0)
        compoundDrawablePadding = dp(16)
        setCompoundDrawablesRelativeWithIntrinsicBounds(
            null,
            getDrawable(iconRes)?.mutate()?.apply { setTint(sub) },
            null,
            null
        )
    }

    private fun buildRow(item: DlItem): Row {
        val root = card().apply { setPadding(dp(16), dp(16), dp(16), dp(12)) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = getDrawable(com.sxsbsxs.bilivdl.ui.R.drawable.bg_input_outline)
            clipToOutline = true
        }
        val selection = TextView(this).apply {
            text = "○"
            textSize = 21f
            gravity = Gravity.CENTER
            setTextColor(pink)
            visibility = View.GONE
            minWidth = dp(28)
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(this).apply {
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val info = TextView(this).apply { textSize = 12f; setTextColor(sub) }
        col.addView(title, match, wrap)
        col.addView(info, LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(8) })
        top.addView(selection, LinearLayout.LayoutParams(dp(28), dp(70)))
        top.addView(cover, LinearLayout.LayoutParams(dp(112), dp(70)))
        top.addView(col, LinearLayout.LayoutParams(0, wrap, 1f).apply { leftMargin = dp(12) })

        val progress = bar()
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val primary = chip("暂停", true)
        val resources = chip("资源", false)
        val history = chip("记录", false)
        val delete = chip("删除", false)
        actions.addView(delete, LinearLayout.LayoutParams(wrap, wrap).apply { rightMargin = dp(8) })
        actions.addView(history, LinearLayout.LayoutParams(wrap, wrap).apply { rightMargin = dp(8) })
        actions.addView(resources, LinearLayout.LayoutParams(wrap, wrap).apply { rightMargin = dp(8) })
        actions.addView(primary)

        root.addView(top, match, wrap)
        root.addView(progress, LinearLayout.LayoutParams(match, dp(8)).apply { topMargin = dp(12) })
        root.addView(actions, LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(12) })

        primary.setOnClickListener { onPrimary(item.id) }
        delete.setOnClickListener { confirmDelete(item.id) }
        selection.setOnClickListener { toggleDownloadSelection(item.id) }
        resources.setOnClickListener { showTaskResources(item.id) }
        history.setOnClickListener { showTaskHistory(item.id) }
        root.setOnLongClickListener {
            if (!batchMode) setBatchMode(true)
            if (item.id !in selectedDownloadIds) toggleDownloadSelection(item.id)
            true
        }
        return Row(root, cover, title, info, progress, primary, selection, resources, history)
    }

    private fun bindRow(item: DlItem) {
        val r = rows[item.id] ?: return
        r.title.text = item.title
        r.selection.visibility = if (batchMode) View.VISIBLE else View.GONE
        val selected = item.id in selectedDownloadIds
        r.selection.text = if (selected) "✓" else "○"
        r.selection.setTextColor(
            BiliVdlUiKit.color(
                this,
                if (selected) {
                    com.sxsbsxs.bilivdl.ui.R.color.action_primary_text
                } else {
                    com.sxsbsxs.bilivdl.ui.R.color.icon_secondary
                }
            )
        )
        r.selection.background = if (selected) {
            shape(
                BiliVdlUiKit.color(this, com.sxsbsxs.bilivdl.ui.R.color.action_primary_bg),
                24
            )
        } else {
            null
        }
        val c = item.cover
        if (c != null) r.cover.setImageBitmap(c) else r.cover.setImageDrawable(null)
        r.bar.progress = item.progress
        r.resources.visibility = if (item.state == ST_DONE) View.VISIBLE else View.GONE
        when (item.state) {
            ST_DOWNLOADING -> {
                r.bar.visibility = View.VISIBLE
                r.info.text = if (item.info.isEmpty()) "${item.progress}%" else "${item.progress}%  ·  ${item.info}"
                r.info.setTextColor(sub)
                r.primary.text = "取消"
            }
            ST_WAITING -> {
                r.bar.visibility = View.VISIBLE
                r.info.text = "等待中…"
                r.info.setTextColor(sub)
                r.primary.text = "暂停"
            }
            ST_PAUSED -> {
                r.bar.visibility = View.VISIBLE
                r.info.text = "已取消 · 可从头重新下载"
                r.info.setTextColor(sub)
                r.primary.text = "重新下载"
            }
            ST_FAILED -> {
                r.bar.visibility = View.GONE
                r.info.text = "失败：${item.info}"
                r.info.setTextColor(err)
                r.primary.text = "重试"
            }
            else -> {
                r.bar.visibility = View.GONE
                r.info.text = item.sizeText
                r.info.setTextColor(ok)
                r.primary.text = "打开"
                r.resources.visibility = View.VISIBLE
            }
        }
    }

    private fun visibleDownloadItems(): List<DlItem> = items.values.filter { item ->
        val matchesState = when (dlFilter) {
            0 -> item.state == ST_DOWNLOADING || item.state == ST_WAITING || item.state == ST_PAUSED
            1 -> item.state == ST_DONE
            else -> item.state == ST_FAILED
        }
        val matchesQuery = downloadQuery.isBlank() ||
            item.title.contains(downloadQuery, ignoreCase = true) ||
            item.info.contains(downloadQuery, ignoreCase = true) ||
            item.sizeText.contains(downloadQuery, ignoreCase = true)
        matchesState && matchesQuery
    }.sortedByDescending { item ->
        item.id.substringAfterLast('_').toLongOrNull() ?: 0L
    }

    private fun setBatchMode(enabled: Boolean) {
        batchMode = enabled
        if (!enabled) selectedDownloadIds.clear()
        batchTv.text = if (enabled) "退出选择" else "批量选择"
        batchBar.visibility = if (enabled) View.VISIBLE else View.GONE
        refreshDownloadList()
    }

    private fun toggleDownloadSelection(id: String) {
        if (!batchMode) return
        if (!selectedDownloadIds.add(id)) selectedDownloadIds.remove(id)
        refreshDownloadList()
    }

    private fun selectVisibleDownloads() {
        val visible = visibleDownloadItems().map { it.id }
        if (visible.isNotEmpty() && visible.all { it in selectedDownloadIds }) {
            selectedDownloadIds.removeAll(visible.toSet())
        } else {
            selectedDownloadIds.addAll(visible)
        }
        refreshDownloadList()
    }

    private fun pauseSelectedDownloads() {
        val targets = selectedDownloadIds.mapNotNull { items[it] }
            .filter { it.state == ST_DOWNLOADING || it.state == ST_WAITING }
        targets.forEach { onPauseClicked(it.id) }
        toast("已暂停 " + targets.size + " 个任务")
    }

    private fun retrySelectedDownloads() {
        val targets = selectedDownloadIds.mapNotNull { id ->
            val item = items[id] ?: return@mapNotNull null
            val spec = downloadSpecs[id] ?: return@mapNotNull null
            if (item.state == ST_FAILED || item.state == ST_PAUSED) id to spec else null
        }
        if (targets.isEmpty()) {
            toast("所选任务中没有可重试的项目")
            return
        }
        lifecycleScope.launch(Dispatchers.IO) {
            var submitted = 0
            targets.forEach { (id, spec) ->
                val eligible = runCatching { downloadsViewModel.retryTask(id) }
                    .getOrDefault(false)
                if (eligible) {
                    submitted++
                    withContext(Dispatchers.Main) {
                        if (!isFinishing && !isDestroyed) enqueueDownload(id, spec)
                    }
                }
            }
            withContext(Dispatchers.Main) {
                toast("已提交 " + submitted + " 个重试任务")
            }
        }
    }

    private fun confirmDeleteSelected() {
        val ids = selectedDownloadIds.filter { items.containsKey(it) }
        if (ids.isEmpty()) {
            toast("请先选择任务")
            return
        }
        val deleteFiles = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
            text = "同时删除已保存的视频、弹幕和字幕文件"
            setTextColor(ink)
            buttonTintList = android.content.res.ColorStateList.valueOf(pink)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
            addView(deleteFiles, LinearLayout.LayoutParams(match, wrap))
        }
        biliVdlAlertDialogBuilder()
            .setTitle("删除 " + ids.size + " 个任务？")
            .setView(content)
            .setPositiveButton("删除") { _, _ ->
                ids.forEach { id ->
                    removeDownload(id)
                    onDeleteClicked(id, deleteFiles.isChecked)
                }
                selectedDownloadIds.clear()
                setBatchMode(false)
                toast("已删除 " + ids.size + " 个任务记录")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun refreshDownloadList() {
        if (!::dlSegs.isInitialized || !::listBox.isInitialized) return
        val done = items.values.count { it.state == ST_DONE }
        val failed = items.values.count { it.state == ST_FAILED }
        val active = items.values.count { it.state == ST_DOWNLOADING || it.state == ST_WAITING || it.state == ST_PAUSED }
        dlSegs[0].text = "进行中 ($active)"
        dlSegs[1].text = "已完成 ($done)"
        dlSegs[2].text = "失败 ($failed)"
        styleSegs(dlSegs, dlFilter)
        clearTv.visibility = if (dlFilter == 1 && done > 0) View.VISIBLE else View.GONE

        selectedDownloadIds.retainAll(items.keys)
        batchCountTv.text = "已选 " + selectedDownloadIds.size + " 项"
        listBox.removeAllViews()
        val shown = visibleDownloadItems()

        if (shown.isEmpty()) {
            listBox.addView(emptyView(), match, wrap)
            return
        }
        for (item in shown) {
            val row = rows.getOrPut(item.id) { buildRow(item) }
            bindRow(item)
            listBox.addView(row.root, LinearLayout.LayoutParams(match, wrap).apply { bottomMargin = dp(12) })
        }
    }

    private fun onPrimary(id: String) {
        val item = items[id] ?: return
        when (item.state) {
            ST_DOWNLOADING, ST_WAITING -> onPauseClicked(id)
            ST_PAUSED, ST_FAILED -> onResumeClicked(id)
            else -> onOpenClicked(id)
        }
    }

    private fun confirmDelete(id: String) {
        val deleteFile = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
            text = "同时删除本地文件"
            setTextColor(ink)
            buttonTintList = android.content.res.ColorStateList.valueOf(pink)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
            addView(deleteFile, LinearLayout.LayoutParams(match, wrap))
        }
        biliVdlAlertDialogBuilder()
            .setTitle("删除这个任务？")
            .setView(content)
            .setPositiveButton("删除") { _, _ ->
                removeDownload(id)
                onDeleteClicked(id, deleteFile.isChecked)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmClear() {
        biliVdlAlertDialogBuilder()
            .setTitle("清空已完成的记录？")
            .setMessage("只清除列表，不会删除已保存的视频文件。")
            .setPositiveButton("清空") { _, _ ->
                items.values.filter { it.state == ST_DONE }.map { it.id }.forEach {
                    items.remove(it); rows.remove(it)
                }
                refreshDownloadList()
                onClearFinishedClicked()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ================= 设置页 =================
    private fun settingRow(title: String, desc: String?, right: View?, onClick: (() -> Unit)?): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = title; textSize = 16f; setTextColor(ink) })
        if (desc != null) {
            col.addView(TextView(this).apply {
                text = desc; textSize = 12f; setTextColor(sub); setPadding(0, dp(4), 0, 0)
            })
        }
        row.addView(col, LinearLayout.LayoutParams(0, wrap, 1f))
        if (right != null) row.addView(right, LinearLayout.LayoutParams(wrap, wrap))
        if (onClick != null) {
            row.background = RippleDrawable(
                ColorStateList.valueOf(Color.parseColor("#14000000")), null, ColorDrawable(Color.WHITE)
            )
            row.setOnClickListener { onClick() }
        }
        return row
    }

    private fun valueText(text: String) = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTextColor(sub)
        compoundDrawablePadding = dp(4)
        setCompoundDrawablesRelativeWithIntrinsicBounds(
            null,
            null,
            getDrawable(com.sxsbsxs.bilivdl.ui.R.drawable.ic_chevron_right)?.mutate()?.apply {
                setTint(sub)
            },
            null
        )
    }

    private fun choiceRow(title: String, key: String, options: Array<String>, def: Int): View {
        val value = valueText("")
        fun refresh() {
            value.text = options[prefs.getInt(key, def).coerceIn(0, options.lastIndex)]
        }
        refresh()
        return settingRow(title, null, value) { pickOption(title, key, options, def) { refresh() } }
    }

    private fun switchRow(title: String, key: String, def: Boolean, desc: String? = null): View {
        val sw = Switch(this)
        sw.isChecked = prefs.getBoolean(key, def)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(states, intArrayOf(pink, BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)))
        sw.trackTintList = ColorStateList(states, intArrayOf(pink, BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)))
        sw.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(key, checked).apply()
            onSettingChanged(key, checked)
        }
        return settingRow(title, desc, sw) { sw.toggle() }
    }

    private fun group(title: String, vararg rowViews: View): View {
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrapper.addView(TextView(this).apply {
            text = title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(sub)
            setPadding(dp(8), 0, 0, dp(8))
        })
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 20, BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            clipToOutline = true
            elevation = dp(4).toFloat()
        }
        rowViews.forEachIndexed { i, r ->
            if (i > 0) {
                val line = View(this).apply { setBackgroundColor(BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)) }
                box.addView(line, LinearLayout.LayoutParams(match, dp(1)).apply { leftMargin = dp(16) })
            }
            box.addView(r, match, wrap)
        }
        wrapper.addView(box, match, wrap)
        return wrapper
    }

    private fun buildSettings(): View {
        val scroll = ScrollView(this).apply { setBackgroundColor(bg); isVerticalScrollBarEnabled = false }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col, match, wrap)
        col.addView(header("设置", "", 56), match, wrap)

        // 账号卡片
        avatarIv = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = circle(pinkLight)
            clipToOutline = true
        }
        avatarTv = TextView(this).apply {
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        val avatar = FrameLayout(this)
        avatar.addView(avatarIv, FrameLayout.LayoutParams(match, match))
        avatar.addView(avatarTv, FrameLayout.LayoutParams(match, match))
        nameTv = TextView(this).apply { textSize = 16f; typeface = Typeface.DEFAULT_BOLD; setTextColor(ink) }
        subTv = TextView(this).apply { textSize = 12f; setTextColor(sub) }
        accountBtn = chip("登录", true)
        val acct = card().apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val acol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        acol.addView(nameTv)
        acol.addView(subTv, LinearLayout.LayoutParams(wrap, wrap).apply { topMargin = dp(4) })
        acct.addView(avatar, LinearLayout.LayoutParams(dp(60), dp(60)))
        acct.addView(acol, LinearLayout.LayoutParams(0, wrap, 1f).apply { leftMargin = dp(16) })
        acct.addView(accountBtn)
        acct.setOnClickListener { onAccountClick() }
        accountBtn.setOnClickListener { onAccountClick() }
        col.addView(acct, sideMargins())

        // 下载
        setQualityTv = valueText(qualityText())
        val qualityRow = settingRow("优先画质", "最终选项取决于视频源和账号权限", setQualityTv) {
            pickOption("优先画质", "quality", qualityOptions, 0) { refreshQuality() }
        }
        pathTv = valueText("系统下载目录")
        val pathRow = settingRow("下载位置", "Download/BiliDl", pathTv) { onChoosePathClicked() }
        col.addView(
            group(
                "下载",
                qualityRow,
                choiceRow("单文件并发连接数", "concurrent", concurrentOptions, DownloadConcurrencyPolicy.DEFAULT_INDEX),
                switchRow("仅 Wi-Fi 下载", "wifi_only", true, "使用移动数据时不自动下载"),
                pathRow
            ), sideMargins(20)
        )

        // 内容
        col.addView(
            group(
                "内容",
                switchRow("同时下载弹幕", "danmaku", false, "保存为 B站兼容 XML 弹幕文件"),
                switchRow("同时下载字幕", "subtitles", false, "下载视频提供的字幕并保存为 SRT"),
                switchRow("仅保存音频", "audio_only", false, "只提取音频，不保留画面")
            ), sideMargins(20)
        )

        // 通用
        col.addView(
            group(
                "通用",
                switchRow("下载完成通知", "notify", true),
                settingRow("清除缓存", null, valueText("")) { onClearCacheClicked() },
                settingRow("关于", null, valueText("v1.0")) {
                    biliVdlAlertDialogBuilder()
                        .setTitle("B站下载器 v1.0")
                        .setMessage("本工具仅供个人学习与备份使用。\n请尊重 UP 主的版权，不要二次上传或用于商业用途。")
                        .setPositiveButton("知道了", null)
                        .show()
                }
            ), sideMargins(20)
        )

        col.addView(TextView(this).apply {
            text = "仅供个人学习使用 · 请尊重 UP 主版权"
            textSize = 12f
            setTextColor(sub)
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, dp(32))
        }, match, wrap)
        return scroll
    }

    private fun onAccountClick() {
        if (!loggedIn) { showLogin(); return }
        biliVdlAlertDialogBuilder()
            .setTitle("退出登录？")
            .setPositiveButton("退出") { _, _ -> onLogoutClicked() }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun refreshAccountUi() {
        // The account card now lives in the BiliVdl ProfileFragment.
        // Keep compatibility with legacy settings widgets if they are instantiated.
        if (!::nameTv.isInitialized || !::loginTip.isInitialized) return
        if (loggedIn) {
            nameTv.text = userName
            subTv.text = if (userVip) "已登录 · 大会员" else "已登录"
            accountBtn.text = "退出"
            avatarTv.text = userName.take(1)
            val a = userAvatar
            if (a != null) {
                avatarIv.setImageBitmap(a); avatarTv.visibility = View.GONE
            } else {
                avatarIv.setImageDrawable(null); avatarTv.visibility = View.VISIBLE
            }
        } else {
            nameTv.text = "未登录"
            subTv.text = "登录后可下载高清画质"
            accountBtn.text = "登录"
            avatarTv.text = "?"
            avatarIv.setImageDrawable(null)
            avatarTv.visibility = View.VISIBLE
        }
        loginTip.visibility = if (loggedIn) View.GONE else View.VISIBLE
    }

    // ================= 登录页 =================
    private fun header(title: String, subtitle: String, bottom: Int): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(bottom))
            background = shape(bg, 20, BiliVdlUiKit.color(this@MainActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            elevation = 0f
        }
        panel.addView(TextView(this).apply {
            text = title
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
        })
        if (subtitle.isNotBlank()) {
            panel.addView(TextView(this).apply {
                text = subtitle
                textSize = 14f
                setTextColor(sub)
                setPadding(0, dp(8), 0, 0)
            })
        }
        return panel
    }

    private inner class LoginBridge {
        @JavascriptInterface
        fun action(action: String) {
            runOnUiThread {
                when (action) {
                    "back" -> hideLogin()
                    "refresh" -> refreshQr()
                    "open-app-login" -> openCurrentQrLoginLink()
                    else -> toast("不支持的登录操作")
                }
            }
        }
    }

    private fun buildLogin(): View {
        // Keep the legacy status holders as lightweight state mirrors for the QR
        // polling logic; the visible login screen itself is rendered by HTML.
        qrPanel = LinearLayout(this)
        qrIv = ImageView(this)
        qrOverlay = TextView(this)
        qrStatusTv = TextView(this)
        qrLoginLinkTv = TextView(this)
        val webView = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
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
            addJavascriptInterface(LoginBridge(), "BiliLoginHost")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    refreshHtmlLogin()
                }
            }
        }
        loginWebView = webView
        webView.loadUrl("file:///android_asset/web/login.html")
        return webView
    }

    private fun refreshHtmlLogin() {
        val webView = loginWebView ?: return
        val payload = JSONObject().apply {
            put("qrData", loginQrDataUrl)
            put("status", loginStatusText)
            put("error", loginStatusIsError)
            put("loading", loginQrDataUrl.isBlank() && currentQrLoginUrl == null)
            put("expired", loginStatusText.contains("过期", ignoreCase = true))
            put(
                "overlayText",
                when {
                    loginStatusText.contains("过期", ignoreCase = true) -> "二维码已失效，请点击下方按钮重新获取"
                    loginStatusText.contains("确认", ignoreCase = true) -> "已扫码，正在等待账号授权"
                    loginQrDataUrl.isBlank() -> loginStatusText
                    else -> ""
                }
            )
        }
        val script = "window.BiliLogin&&window.BiliLogin.update(JSON.parse(" +
            JSONObject.quote(payload.toString()) + "));"
        webView.post {
            if (loginWebView === webView) webView.evaluateJavascript(script, null)
        }
    }

    private fun showLogin() {
        loginPage.visibility = View.VISIBLE
        loginPage.bringToFront()
        refreshQr()
    }

    private fun hideLogin() {
        stopQrLogin()
        loginPage.visibility = View.GONE
    }

    private fun refreshQr() {
        currentQrLoginUrl = null
        currentQrLoginKey = null
        loginQrDataUrl = ""
        // Keep the link tappable while loading so it can explain that the new
        // session is not ready yet instead of silently ignoring the tap.
        qrLoginLinkTv.isEnabled = true
        qrLoginLinkTv.alpha = 0.72f
        qrIv.setImageDrawable(null)
        qrOverlay.text = "加载中…"
        qrOverlay.visibility = View.VISIBLE
        setQrStatus("正在获取二维码…")
        onRequestQrCode()
    }

}
