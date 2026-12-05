package com.example.bilidl

import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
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
import android.app.AlertDialog
import android.Manifest
import android.content.pm.PackageManager
import java.io.File
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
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
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.content.Intent
import android.net.Uri
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.ConcurrentHashMap
import java.io.IOException
import android.text.TextUtils
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import org.json.JSONObject
import com.example.bilidl.data.local.entity.DownloadTaskEntity
import com.example.bilidl.data.local.entity.DownloadTaskStatus
import com.example.bilidl.data.repository.BiliDownloadTaskRepository
import com.example.bilidl.data.repository.DownloadTaskRecoveryAction
import com.example.bilidl.data.repository.DownloadTaskRecoveryPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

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
 * 登录页： showQrCode(bitmap) / setQrStatus(msg,isError) / showQrExpired()
 *          loginSuccess(name,avatar,vip) / loginFailed(msg) / logoutDone()
 * 设置：   值保存在 SharedPreferences("ui")，键：quality(Int 0..4 =自动/1080/720/480/360)
 *          concurrent(Int 0..3 =1/2/3/5) wifi_only danmaku audio_only notify(Boolean)
 *          变化时会回调 onSettingChanged(key, value)
 */
@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {

    companion object {
        private const val DOWNLOAD_TAG = "bilidl-download"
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
            say("输入 BV / 视频链接、UP 主空间或关键词开始搜索", sub)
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
                textSize = 13f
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
                    if (index == 0) rightMargin = dp(6) else leftMargin = dp(6)
                }
                row.addView(buildSearchCard(item), params)
            }
            if (pair.size == 1) {
                row.addView(View(this), LinearLayout.LayoutParams(0, wrap, 1f).apply {
                    leftMargin = dp(6)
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
            background = shape(Color.WHITE, 13)
            clipToOutline = true
            elevation = dp(1).toFloat()
        }
        val imageFrame = FrameLayout(this)
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = shape(Color.parseColor("#E8EAF0"), 0)
            tag = item.coverUrl
        }
        imageFrame.addView(cover, FrameLayout.LayoutParams(match, dp(100)))
        val duration = TextView(this).apply {
            text = item.duration.ifBlank { "--:--" }
            textSize = 10f
            setTextColor(Color.WHITE)
            setPadding(dp(5), dp(2), dp(5), dp(2))
            background = shape(Color.parseColor("#B8000000"), 5)
        }
        imageFrame.addView(duration, FrameLayout.LayoutParams(wrap, wrap, Gravity.END or Gravity.BOTTOM).apply {
            rightMargin = dp(6)
            bottomMargin = dp(6)
        })
        root.addView(imageFrame, LinearLayout.LayoutParams(match, dp(100)))

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(9), dp(8), dp(9), dp(10))
        }
        body.addView(TextView(this).apply {
            text = item.title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(0f, 1.08f)
        }, LinearLayout.LayoutParams(match, wrap))
        body.addView(TextView(this).apply {
            text = item.author
            textSize = 11f
            setTextColor(sub)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, dp(6), 0, 0)
        }, LinearLayout.LayoutParams(match, wrap))
        body.addView(TextView(this).apply {
            text = "播放 " + formatCount(item.viewCount) + "  ·  弹幕 " + formatCount(item.danmakuCount)
            textSize = 10f
            setTextColor(sub)
            maxLines = 1
            setPadding(0, dp(3), 0, 0)
        }, LinearLayout.LayoutParams(match, wrap))
        root.addView(body, LinearLayout.LayoutParams(match, wrap))
        root.setOnClickListener { onSearchItemClicked(item) }
        val coverUrl = item.coverUrl
        if (!coverUrl.isNullOrBlank()) {
            val cached = coverCache.get(coverUrl)
            if (cached != null) {
                cover.setImageBitmap(cached)
            } else if (loadingCovers.add(coverUrl)) {
                imageExecutor.execute {
                    val bitmap = runCatching {
                        BiliRepository().loadCoverImage(coverUrl)
                    }.getOrNull()
                    loadingCovers.remove(coverUrl)
                    if (bitmap != null) {
                        coverCache.put(coverUrl, bitmap)
                        runOnUiThread {
                            if (!isFinishing && cover.tag == coverUrl) cover.setImageBitmap(bitmap)
                            items.values.filter { it.coverUrl == coverUrl }.forEach { downloadItem ->
                                downloadItem.cover = bitmap
                                bindRow(downloadItem)
                            }
                        }
                    }
                }
            }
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
        selectedQualityId = preferredQualityId(video.qualities)
        detailSearchItem = searchItem
        commentsRequestToken++
        commentsLoading = false
        detailPlaybackNeedsLogin = false
        detailCommentsNeedsLogin = false
        detailDanmakuNeedsLogin = false
        commentsPage = 1
        commentsHasMore = false
        commentsTotalCount = 0L
        detailComments.clear()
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
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = shape(Color.WHITE, 0)
        }
        toolbar.addView(TextView(this).apply {
            text = "‹"
            textSize = 32f
            setTextColor(ink)
            gravity = Gravity.CENTER
            setOnClickListener { closeVideoDetail() }
        }, LinearLayout.LayoutParams(dp(42), dp(48)))
        toolbar.addView(TextView(this).apply {
            text = "视频详情"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
        }, LinearLayout.LayoutParams(0, wrap, 1f))
        toolbar.addView(TextView(this).apply {
            text = "BiliDl"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pink)
        })
        page.addView(toolbar, LinearLayout.LayoutParams(match, dp(56)))

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(26))
        }
        scroll.addView(column, LinearLayout.LayoutParams(match, wrap))
        page.addView(scroll, LinearLayout.LayoutParams(match, 0, 1f))

        val playerFrame = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val playerView = PlayerView(this).apply {
            useController = true
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setBackgroundColor(Color.BLACK)
        }
        detailPlayerView = playerView
        playerFrame.addView(playerView, FrameLayout.LayoutParams(match, match))
        val danmakuOverlay = BiliDanmakuOverlay(this).apply {
            positionProvider = { currentPlayer?.currentPosition ?: 0L }
            playingProvider = { currentPlayer?.isPlaying == true }
            danmakuEnabled = detailDanmakuVisible
        }
        detailDanmakuOverlay = danmakuOverlay
        playerFrame.addView(danmakuOverlay, FrameLayout.LayoutParams(match, match))
        column.addView(playerFrame, LinearLayout.LayoutParams(match, dp(218)))

        val playbackStatus = TextView(this).apply {
            text = "正在准备播放器…"
            textSize = 12f
            setTextColor(sub)
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = ColorDrawable(Color.WHITE)
        }
        detailPlaybackStatus = playbackStatus
        column.addView(playbackStatus, LinearLayout.LayoutParams(match, wrap))
        val danmakuControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(3), dp(14), dp(3))
        }
        val danmakuToggle = chip(if (detailDanmakuVisible) "弹幕：开" else "弹幕：关", false)
        danmakuToggle.setOnClickListener {
            detailDanmakuVisible = !detailDanmakuVisible
            detailDanmakuOverlay?.danmakuEnabled = detailDanmakuVisible
            danmakuToggle.text = if (detailDanmakuVisible) "弹幕：开" else "弹幕：关"
        }
        danmakuControls.addView(danmakuToggle, LinearLayout.LayoutParams(0, wrap, 1f))
        val sendDanmaku = chip("发送弹幕", true)
        sendDanmaku.setOnClickListener { showDanmakuComposer(video) }
        danmakuControls.addView(sendDanmaku)
        column.addView(danmakuControls, LinearLayout.LayoutParams(match, wrap))

        val info = card()
        info.addView(TextView(this).apply {
            text = video.title
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            setLineSpacing(0f, 1.15f)
        }, LinearLayout.LayoutParams(match, wrap))

        val author = TextView(this).apply {
            text = "UP主  ·  " + video.uploader + if (video.ownerMid > 0L) "  ·  查看投稿与合集 ›" else ""
            textSize = 13f
            setTextColor(if (video.ownerMid > 0L) pink else sub)
            setPadding(0, dp(9), 0, 0)
            isClickable = video.ownerMid > 0L
            if (video.ownerMid > 0L) {
                setOnClickListener { showUploaderActions(video.ownerMid, video.uploader) }
            }
        }
        info.addView(author, LinearLayout.LayoutParams(match, wrap))
        val identityText = buildString {
            if (video.categoryName.isNotBlank()) append(video.categoryName)
            if (video.categoryId > 0) {
                if (isNotEmpty()) append("  ·  ")
                append("分区 ")
                append(video.categoryId)
            }
            if (video.bvid != null) {
                if (isNotEmpty()) append("  ·  ")
                append(video.bvid)
            } else if (video.aid > 0L) {
                if (isNotEmpty()) append("  ·  ")
                append("AV")
                append(video.aid)
            }
            if (video.cid > 0L) {
                if (isNotEmpty()) append("  ·  ")
                append("CID ")
                append(video.cid)
            }
            if (video.ownerMid > 0L) {
                if (isNotEmpty()) append("  ·  ")
                append("UP主 UID ")
                append(video.ownerMid)
            }
            if (video.copyright > 0) {
                if (isNotEmpty()) append("  ·  ")
                append(if (video.copyright == 1) "自制" else "转载")
            }
        }
        if (identityText.isNotBlank()) {
            info.addView(TextView(this).apply {
                text = identityText
                textSize = 11f
                setTextColor(sub)
                setPadding(0, dp(5), 0, 0)
            }, LinearLayout.LayoutParams(match, wrap))
        }

        if (video.pages.size > 1) {
            info.addView(TextView(this).apply {
                text = (if (video.isBangumi) "番剧剧集 · " else "视频分P · ") + video.pages.size + if (video.isBangumi) " 集" else " P"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(ink)
                setPadding(0, dp(13), 0, dp(6))
            }, LinearLayout.LayoutParams(match, wrap))
            val pageScroller = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
            }
            val pageRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            video.pages.forEach { videoPage ->
                val selected = videoPage.cid == video.cid
                val label = (if (video.isBangumi) "第 " else "P") + videoPage.pageNumber +
                    (if (video.isBangumi) " 集  " else "  ") +
                    videoPage.part.ifBlank { if (video.isBangumi) "第 ${videoPage.pageNumber} 集" else "第 ${videoPage.pageNumber} P" }
                pageRow.addView(chip(label, selected).apply {
                    setOnClickListener {
                        if (videoPage.cid != video.cid) {
                            val nextVideo = video.copy(
                                bvid = videoPage.bvid ?: video.bvid,
                                aid = videoPage.aid ?: video.aid,
                                cid = videoPage.cid,
                                page = videoPage.pageNumber,
                                durationSeconds = videoPage.durationSeconds,
                                title = if (video.isBangumi) {
                                    video.title.substringBeforeLast(" - ") + " - " + videoPage.part
                                } else video.title
                            )
                            showVideoDetail(nextVideo, searchItem)
                        }
                    }
                }, LinearLayout.LayoutParams(wrap, dp(40)).apply {
                    rightMargin = dp(8)
                })
            }
            pageScroller.addView(pageRow, FrameLayout.LayoutParams(wrap, wrap))
            info.addView(pageScroller, LinearLayout.LayoutParams(match, wrap))
        }

        val views = if (video.viewCount > 0L) video.viewCount else searchItem?.viewCount ?: 0L
        val danmaku = if (video.danmakuCount > 0L) video.danmakuCount else searchItem?.danmakuCount ?: 0L
        val likes = if (video.likeCount > 0L) video.likeCount else searchItem?.likeCount ?: 0L
        val favorites = if (video.favoriteCount > 0L) video.favoriteCount else searchItem?.favoriteCount ?: 0L
        val comments = if (video.commentCount > 0L) video.commentCount else searchItem?.commentCount ?: 0L
        info.addView(TextView(this).apply {
            text = "播放 " + formatCount(views) + "  ·  弹幕 " + formatCount(danmaku) +
                "  ·  评论 " + formatCount(comments)
            textSize = 12f
            setTextColor(sub)
            setPadding(0, dp(8), 0, 0)
        }, LinearLayout.LayoutParams(match, wrap))
        info.addView(TextView(this).apply {
            text = "点赞 " + formatCount(likes) + "  ·  投币 " + formatCount(video.coinCount) +
                "  ·  收藏 " + formatCount(favorites)
            textSize = 12f
            setTextColor(sub)
            setPadding(0, dp(5), 0, 0)
        }, LinearLayout.LayoutParams(match, wrap))
        info.addView(TextView(this).apply {
            text = "分享 " + formatCount(video.shareCount) +
                "  ·  时长 " + formatDuration(video.durationSeconds)
            textSize = 12f
            setTextColor(sub)
            setPadding(0, dp(5), 0, 0)
        }, LinearLayout.LayoutParams(match, wrap))

        val interactionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        detailLikeButton = chip(if (video.userLiked) "已点赞" else "点赞", video.userLiked)
        detailLikeButton.setOnClickListener {
            parsedVideo?.let { currentVideo -> performVideoLike(currentVideo) }
        }
        interactionRow.addView(detailLikeButton, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
            rightMargin = dp(4)
        })
        interactionRow.addView(chip("投币", false).apply {
            setOnClickListener { showCoinDialog(video) }
        }, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
            leftMargin = dp(4)
            rightMargin = dp(4)
        })
        detailFavoriteButton = chip(if (video.userFavorited) "已收藏" else "收藏", video.userFavorited)
        detailFavoriteButton.setOnClickListener { showFavoriteFolderPicker(video) }
        interactionRow.addView(detailFavoriteButton, LinearLayout.LayoutParams(0, dp(42), 1f).apply {
            leftMargin = dp(4)
        })
        info.addView(interactionRow, LinearLayout.LayoutParams(match, wrap).apply {
            topMargin = dp(12)
        })
        info.addView(chip("一键三连", false).apply {
            setOnClickListener { performTripleLike(video) }
        }, LinearLayout.LayoutParams(match, dp(42)).apply {
            topMargin = dp(6)
        })

        val published = if (video.publishTime > 0L) video.publishTime else searchItem?.publishTime ?: 0L
        if (published > 0L) {
            info.addView(TextView(this).apply {
                text = "投稿时间  ·  " + formatPublishDate(published)
                textSize = 12f
                setTextColor(sub)
                setPadding(0, dp(5), 0, 0)
            }, LinearLayout.LayoutParams(match, wrap))
        }

        val description = video.description.ifBlank { searchItem?.description.orEmpty() }
        if (description.isNotBlank()) {
            info.addView(TextView(this).apply {
                text = description
                textSize = 13f
                setTextColor(ink)
                setLineSpacing(dp(3).toFloat(), 1.1f)
                setPadding(0, dp(13), 0, 0)
            }, LinearLayout.LayoutParams(match, wrap))
        }
        val tags = video.tags.ifEmpty { searchItem?.tags.orEmpty() }
        if (tags.isNotEmpty()) {
            info.addView(TextView(this).apply {
                text = "标签  ·  " + tags.joinToString("   ") { "#" + it }
                textSize = 12f
                setTextColor(pink)
                setPadding(0, dp(12), 0, 0)
                setOnClickListener {
                    val firstTag = tags.firstOrNull()
                    if (!firstTag.isNullOrBlank()) {
                        closeVideoDetail()
                        input.setText(firstTag)
                        startVideoSearch(firstTag, true)
                    }
                }
            }, LinearLayout.LayoutParams(match, wrap))
        }
        val qualityRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = shape(field, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        qualityRow.addView(TextView(this).apply {
            text = "播放 / 下载画质"
            textSize = 13f
            setTextColor(ink)
        }, LinearLayout.LayoutParams(0, wrap, 1f))
        val qualityLabel = TextView(this).apply {
            text = qualityLabelForSelection(video) + "  ▾"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(pink)
        }
        detailQualityLabel = qualityLabel
        qualityRow.addView(qualityLabel)
        qualityRow.setOnClickListener { showAvailableQualities() }
        info.addView(qualityRow, LinearLayout.LayoutParams(match, wrap).apply {
            topMargin = dp(16)
        })

        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val downloadButton = pillButton("下载视频", true)
        downloadButton.setOnClickListener { onDownloadClicked() }
        actionRow.addView(downloadButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            rightMargin = dp(6)
        })
        val pagesButton = pillButton(
            if (video.pages.size > 1) "分P / 批量下载" else "加入下载",
            false
        )
        pagesButton.setOnClickListener {
            if (video.pages.size > 1) showAvailablePages() else onDownloadClicked()
        }
        actionRow.addView(pagesButton, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            leftMargin = dp(6)
        })
        info.addView(actionRow, LinearLayout.LayoutParams(match, wrap).apply {
            topMargin = dp(12)
        })
        column.addView(info, sideMargins(14).apply { topMargin = dp(14) })
        column.addView(buildCommentsSection(video), sideMargins(14).apply { topMargin = dp(12) })
        column.addView(buildRelatedSection(), sideMargins(14).apply { topMargin = dp(12) })

        val note = TextView(this).apply {
            text = "播放地址实时向 B 站获取；能否播放和画质取决于该视频的公开状态及账号权限。"
            textSize = 11f
            setTextColor(sub)
            setPadding(dp(20), dp(12), dp(20), 0)
        }
        column.addView(note, LinearLayout.LayoutParams(match, wrap))
        return page
    }

    private fun repositoryWithSavedCookie() = BiliRepository {
        SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this)
    }

    private fun requireInteractionLogin(): Boolean {
        if (!loggedIn) {
            toast("请先登录 B 站账号")
            showLogin()
            return false
        }
        if (SecureCookieStore.csrf(this).isNullOrBlank()) {
            toast("当前登录凭据缺少 bili_jct，请重新扫码登录后再互动")
            showLogin()
            return false
        }
        return true
    }

    private fun recoverInteractionLogin(error: Throwable): Boolean {
        if (!BiliApiErrors.requiresLogin(error.message.orEmpty())) return false
        toast("B站登录凭据已失效，请重新扫码授权后重试")
        showLogin()
        return true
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
                    // An expired login must be fixed by the user; legacy XML cannot repair it.
                    if (BiliApiErrors.requiresLogin(protoError.message.orEmpty())) throw protoError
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
                    detailDanmakuNeedsLogin = false
                    when {
                        items.isNotEmpty() -> detailDanmakuOverlay?.setDanmaku(items)
                        xmlFallback != null -> detailDanmakuOverlay?.setXml(xmlFallback)
                        else -> detailPlaybackStatus?.text = "当前视频暂无可显示的弹幕"
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (requestToken == danmakuRequestToken && parsedVideo?.cid == video.cid) {
                        val loginRequired = BiliApiErrors.requiresLogin(error.message.orEmpty())
                        detailDanmakuNeedsLogin = loginRequired
                        detailPlaybackStatus?.text = if (loginRequired) {
                            "弹幕需要登录 · 点击这里扫码登录"
                        } else {
                            error.message?.let { "弹幕暂不可用：$it" } ?: "弹幕暂不可用"
                        }
                        detailPlaybackStatus?.setTextColor(if (loginRequired) err else sub)
                        detailPlaybackStatus?.isClickable = loginRequired
                        detailPlaybackStatus?.setOnClickListener(
                            if (loginRequired) View.OnClickListener { showLogin() } else null
                        )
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
            textSize = 15f
            minLines = 2
            maxLines = 3
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            filters = arrayOf(android.text.InputFilter.LengthFilter(50))
            background = shape(field, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val modeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("滚动弹幕", "顶部弹幕", "底部弹幕")
            )
        }
        val colorChoices = listOf(
            "白色" to 0xFFFFFF,
            "黄色" to 0xFFFF00,
            "粉色" to 0xFF79B8,
            "蓝色" to 0x66CCFF,
            "绿色" to 0x66CC66
        )
        val colorSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                colorChoices.map { it.first }
            )
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
            addView(editor, LinearLayout.LayoutParams(match, wrap))
            addView(TextView(this@MainActivity).apply {
                text = "显示方式"
                textSize = 12f
                setTextColor(sub)
                setPadding(0, dp(12), 0, dp(2))
            })
            addView(modeSpinner, LinearLayout.LayoutParams(match, dp(44)))
            addView(TextView(this@MainActivity).apply {
                text = "弹幕颜色"
                textSize = 12f
                setTextColor(sub)
                setPadding(0, dp(8), 0, dp(2))
            })
            addView(colorSpinner, LinearLayout.LayoutParams(match, dp(44)))
        }
        val dialog = AlertDialog.Builder(this)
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
                val selectedMode = modes.getOrElse(modeSpinner.selectedItemPosition) { 1 }
                val selectedColor = colorChoices.getOrElse(colorSpinner.selectedItemPosition) {
                    colorChoices.first()
                }.second
                val progressMs = currentPlayer?.currentPosition ?: 0L
                setBusy(dialog.getButton(AlertDialog.BUTTON_POSITIVE), true)
                backgroundExecutor.execute {
                    try {
                        repositoryWithSavedCookie().sendDanmaku(
                            video = video,
                            text = message,
                            progressMs = progressMs,
                            color = selectedColor,
                            mode = selectedMode
                        )
                        runOnUiThread {
                            if (parsedVideo?.cid == video.cid) {
                                detailDanmakuOverlay?.addLocalDanmaku(
                                    message, selectedColor, selectedMode, progressMs
                                )
                            }
                            toast("弹幕发送成功")
                            dialog.dismiss()
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            setBusy(dialog.getButton(AlertDialog.BUTTON_POSITIVE), false)
                            if (!recoverInteractionLogin(error)) toast(error.message ?: "弹幕发送失败")
                        }
                    }
                }
            }
        }
        dialog.show()
        editor.requestFocus()
    }

    private fun performVideoLike(video: BiliVideo) {
        if (!requireInteractionLogin()) return
        val targetLiked = !video.userLiked
        backgroundExecutor.execute {
            try {
                repositoryWithSavedCookie().setVideoLike(video.aid, targetLiked)
                runOnUiThread {
                    val updated = video.copy(userLiked = targetLiked)
                    parsedVideo = updated
                    detailLikeButton.text = if (targetLiked) "已点赞" else "点赞"
                    detailLikeButton.setTextColor(if (targetLiked) Color.WHITE else sub)
                    detailLikeButton.background = rippleShape(if (targetLiked) pink else field, 18)
                    toast(if (targetLiked) "点赞成功" else "已取消点赞")
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!recoverInteractionLogin(error)) toast(error.message ?: "点赞失败")
                }
            }
        }
    }

    private fun performTripleLike(video: BiliVideo) {
        if (!requireInteractionLogin()) return
        backgroundExecutor.execute {
            try {
                repositoryWithSavedCookie().tripleLike(video.aid)
                runOnUiThread {
                    parsedVideo = video.copy(userLiked = true)
                    detailLikeButton.text = "已点赞"
                    detailLikeButton.setTextColor(Color.WHITE)
                    detailLikeButton.background = rippleShape(pink, 18)
                    toast("一键三连成功")
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!recoverInteractionLogin(error)) toast(error.message ?: "一键三连失败")
                }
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
        AlertDialog.Builder(this)
            .setTitle("给 UP 主投币")
            .setItems(options) { _, index ->
                val coins = index + 1
                backgroundExecutor.execute {
                    try {
                        repositoryWithSavedCookie().addVideoCoin(video.aid, coins)
                        runOnUiThread {
                            if (parsedVideo?.aid == video.aid) {
                                val latest = parsedVideo ?: video
                                parsedVideo = latest.copy(
                                    coinCount = latest.coinCount + coins,
                                    userCoin = (latest.userCoin + coins).coerceAtMost(2)
                                )
                            }
                            toast("投币成功")
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            if (!recoverInteractionLogin(error)) toast(error.message ?: "投币失败")
                        }
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showFavoriteFolderPicker(video: BiliVideo) {
        if (!requireInteractionLogin()) return
        toast("正在读取收藏夹状态…")
        backgroundExecutor.execute {
            try {
                val folders = repositoryWithSavedCookie().getFavoriteFolders(video.aid)
                runOnUiThread {
                    if (detailPage == null || parsedVideo?.aid != video.aid) return@runOnUiThread
                    if (folders.isEmpty()) {
                        toast("没有可用收藏夹，请先在 B 站创建收藏夹")
                        return@runOnUiThread
                    }
                    val isAlreadyFavorited = folders.any { it.favState }
                    if (parsedVideo?.aid == video.aid) {
                        parsedVideo = video.copy(userFavorited = isAlreadyFavorited)
                        detailFavoriteButton.text = if (isAlreadyFavorited) "已收藏" else "收藏"
                        detailFavoriteButton.setTextColor(if (isAlreadyFavorited) Color.WHITE else sub)
                        detailFavoriteButton.background =
                            rippleShape(if (isAlreadyFavorited) pink else field, 18)
                    }
                    val content = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(18), dp(4), dp(18), dp(4))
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
                        CheckBox(this).apply {
                            text = folder.title + "  ·  " + folder.mediaCount + " 个视频"
                            textSize = 13f
                            setTextColor(ink)
                            isChecked = folder.favState
                            setPadding(dp(4), dp(5), dp(4), dp(5))
                            list.addView(this, LinearLayout.LayoutParams(match, wrap))
                        }
                    }
                    val scroll = ScrollView(this).apply {
                        isVerticalScrollBarEnabled = true
                        addView(list, FrameLayout.LayoutParams(match, wrap))
                    }
                    content.addView(scroll, LinearLayout.LayoutParams(match, dp(300)))
                    val dialog = AlertDialog.Builder(this)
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
                            setBusy(saveButton, true)
                            backgroundExecutor.execute {
                                try {
                                    repositoryWithSavedCookie().updateVideoFavoriteFolders(
                                        video.aid, addIds, removeIds
                                    )
                                    runOnUiThread {
                                        if (parsedVideo?.aid == video.aid) {
                                            val isFavorited = selectedIds.isNotEmpty()
                                            parsedVideo = video.copy(userFavorited = isFavorited)
                                            detailFavoriteButton.text =
                                                if (isFavorited) "已收藏" else "收藏"
                                            detailFavoriteButton.setTextColor(
                                                if (isFavorited) Color.WHITE else sub
                                            )
                                            detailFavoriteButton.background =
                                                rippleShape(if (isFavorited) pink else field, 18)
                                        }
                                        toast("收藏夹更新成功")
                                        dialog.dismiss()
                                    }
                                } catch (error: Exception) {
                                    runOnUiThread {
                                        setBusy(saveButton, false)
                                        if (!recoverInteractionLogin(error)) {
                                            toast(error.message ?: "收藏夹更新失败")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    dialog.show()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!recoverInteractionLogin(error)) toast(error.message ?: "读取收藏夹失败")
                }
            }
        }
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
            setPadding(0, dp(10), 0, dp(8))
        }
        detailCommentInput = EditText(this).apply {
            hint = if (loggedIn) "说点什么…" else "登录后参与评论"
            setHintTextColor(sub)
            setTextColor(ink)
            textSize = 13f
            minLines = 1
            maxLines = 3
            background = shape(field, 12)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        detailCommentSend = chip("发送", true)
        detailCommentSend.setOnClickListener { sendDetailComment(video) }
        composer.addView(detailCommentInput, LinearLayout.LayoutParams(0, wrap, 1f).apply {
            rightMargin = dp(8)
        })
        composer.addView(detailCommentSend, LinearLayout.LayoutParams(wrap, dp(42)))
        section.addView(composer, LinearLayout.LayoutParams(match, wrap))

        detailCommentsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        section.addView(detailCommentsContainer, LinearLayout.LayoutParams(match, wrap))
        detailCommentsMore = TextView(this).apply {
            text = "加载更多评论"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(pink)
            setPadding(dp(10), dp(12), dp(10), dp(8))
            visibility = View.GONE
            setOnClickListener {
                if (!commentsLoading && commentsHasMore) loadVideoComments(video, false)
            }
        }
        section.addView(detailCommentsMore, LinearLayout.LayoutParams(match, wrap))
        return section
    }

    private fun buildRelatedSection(): View {
        val section = card()
        section.addView(TextView(this).apply {
            text = "相关推荐"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
        }, LinearLayout.LayoutParams(match, wrap))
        detailRelatedContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        section.addView(detailRelatedContainer, LinearLayout.LayoutParams(match, wrap).apply {
            topMargin = dp(10)
        })
        return section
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
                    if (!recoverInteractionLogin(error)) toast(error.message ?: "评论发送失败")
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
            commentsHasMore = true
            renderDetailComments()
        } else if (!commentsHasMore) {
            return
        }
        val requestToken = ++commentsRequestToken
        val page = if (reset) 1 else commentsPage
        commentsLoading = true
        detailCommentsMore.visibility = View.VISIBLE
        detailCommentsMore.text = "正在加载评论…"
        backgroundExecutor.execute {
            try {
                val result = repositoryWithSavedCookie().getVideoComments(video.aid, page)
                runOnUiThread {
                    if (requestToken != commentsRequestToken || detailPage == null ||
                        parsedVideo?.aid != video.aid
                    ) return@runOnUiThread
                    commentsLoading = false
                    detailCommentsNeedsLogin = false
                    val known = detailComments.mapTo(HashSet()) { it.id }
                    result.comments.filter { known.add(it.id) }.forEach(detailComments::add)
                    commentsPage = result.nextPage
                    commentsHasMore = result.hasMore
                    commentsTotalCount = result.totalCount
                    renderDetailComments()
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (requestToken != commentsRequestToken) return@runOnUiThread
                    commentsLoading = false
                    val loginRequired = BiliApiErrors.requiresLogin(error.message.orEmpty())
                    detailCommentsNeedsLogin = loginRequired
                    detailCommentsMore.visibility = View.VISIBLE
                    detailCommentsMore.text = when {
                        loginRequired -> "评论需要登录 · 点击扫码登录"
                        detailComments.isEmpty() -> "评论加载失败，点此重试"
                        else -> "加载更多评论"
                    }
                    detailCommentsMore.setOnClickListener {
                        if (loginRequired) showLogin()
                        else loadVideoComments(video, reset = detailComments.isEmpty())
                    }
                    if (detailComments.isEmpty() && !loginRequired) {
                        toast(error.message ?: "评论加载失败")
                    }
                }
            }
        }
    }

    private fun renderDetailComments() {
        if (!::detailCommentsContainer.isInitialized) return
        detailCommentsTitle.text = if (commentsTotalCount > 0L) {
            "评论 · " + formatCount(commentsTotalCount)
        } else "评论"
        detailCommentsContainer.removeAllViews()
        if (detailComments.isEmpty()) {
            detailCommentsContainer.addView(TextView(this).apply {
                text = if (commentsLoading) "正在加载评论…" else "还没有评论"
                textSize = 12f
                setTextColor(sub)
                setPadding(0, dp(12), 0, dp(12))
            })
        } else {
            detailComments.forEachIndexed { index, comment ->
                if (index > 0) detailCommentsContainer.addView(View(this).apply {
                    setBackgroundColor(field)
                }, LinearLayout.LayoutParams(match, dp(1)).apply {
                    topMargin = dp(8)
                    bottomMargin = dp(8)
                })
                val item = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val top = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(TextView(this).apply {
                    text = comment.userName
                    textSize = 12f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(ink)
                }, LinearLayout.LayoutParams(0, wrap, 1f))
                top.addView(TextView(this).apply {
                    text = formatPublishDate(comment.createTime)
                    textSize = 10f
                    setTextColor(sub)
                })
                item.addView(top)
                item.addView(TextView(this).apply {
                    text = comment.message
                    textSize = 13f
                    setTextColor(ink)
                    setLineSpacing(dp(2).toFloat(), 1.08f)
                    setPadding(0, dp(6), 0, dp(6))
                })
                val actions = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                actions.addView(chip(
                    (if (comment.likedByMe) "已赞 " else "点赞 ") + formatCount(comment.likeCount),
                    comment.likedByMe
                ).apply {
                    setOnClickListener {
                        parsedVideo?.let { currentVideo -> performCommentLike(currentVideo, comment) }
                    }
                })
                actions.addView(chip(
                    if (comment.replyCount > 0L) formatCount(comment.replyCount) + " 条回复" else "回复",
                    false
                ).apply {
                    setOnClickListener {
                        parsedVideo?.let { currentVideo ->
                            showCommentReplyDialog(currentVideo, comment)
                        }
                    }
                })
                item.addView(actions)
                detailCommentsContainer.addView(item, LinearLayout.LayoutParams(match, wrap))
            }
        }
        detailCommentsMore.visibility = if (commentsHasMore || commentsLoading || detailComments.isEmpty()) {
            View.VISIBLE
        } else View.GONE
        detailCommentsMore.text = when {
            commentsLoading -> "正在加载评论…"
            commentsHasMore -> "加载更多评论"
            detailComments.isEmpty() -> "评论加载失败，点此重试"
            else -> "已经到底了"
        }
        detailCommentsMore.setOnClickListener {
            if (!commentsLoading) {
                if (detailComments.isEmpty()) loadVideoComments(parsedVideo ?: return@setOnClickListener, true)
                else if (commentsHasMore) loadVideoComments(parsedVideo ?: return@setOnClickListener, false)
            }
        }
    }

    private fun showCommentReplyDialog(video: BiliVideo, rootComment: BiliComment) {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        body.addView(TextView(this).apply {
            text = rootComment.userName + "  ·  " + formatPublishDate(rootComment.createTime)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(sub)
        })
        body.addView(TextView(this).apply {
            text = rootComment.message
            textSize = 14f
            setTextColor(ink)
            setPadding(0, dp(6), 0, dp(12))
        })
        val repliesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = true
            addView(repliesContainer, FrameLayout.LayoutParams(match, wrap))
        }
        body.addView(scroll, LinearLayout.LayoutParams(match, dp(280)))

        val more = TextView(this).apply {
            text = "加载回复"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(pink)
            setPadding(0, dp(10), 0, dp(8))
        }
        body.addView(more)

        val editor = EditText(this).apply {
            hint = "回复这条评论…"
            textSize = 13f
            setTextColor(ink)
            setHintTextColor(sub)
            minLines = 1
            maxLines = 3
            background = shape(field, 12)
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        body.addView(editor, LinearLayout.LayoutParams(match, wrap).apply {
            topMargin = dp(6)
        })
        var targetParentId = rootComment.id
        var currentPage = 1
        var hasMore = true
        var loading = false
        val replyItems = ArrayList<BiliComment>()
        lateinit var dialog: AlertDialog

        fun render() {
            repliesContainer.removeAllViews()
            if (replyItems.isEmpty()) {
                repliesContainer.addView(TextView(this).apply {
                    text = if (loading) "正在加载回复…" else "暂无回复"
                    textSize = 12f
                    setTextColor(sub)
                    setPadding(0, dp(10), 0, dp(10))
                })
            } else {
                replyItems.forEachIndexed { index, reply ->
                    if (index > 0) repliesContainer.addView(View(this).apply {
                        setBackgroundColor(field)
                    }, LinearLayout.LayoutParams(match, dp(1)).apply {
                        topMargin = dp(7)
                        bottomMargin = dp(7)
                    })
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    row.addView(TextView(this).apply {
                        text = reply.userName + "  ·  " + formatPublishDate(reply.createTime)
                        textSize = 11f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(ink)
                    })
                    row.addView(TextView(this).apply {
                        text = reply.message
                        textSize = 13f
                        setTextColor(ink)
                        setPadding(0, dp(4), 0, dp(4))
                    })
                    row.addView(chip("回复", false).apply {
                        setOnClickListener {
                            targetParentId = reply.id
                            editor.hint = "回复 " + reply.userName
                            editor.requestFocus()
                        }
                    })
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
                    currentPage = 1
                    hasMore = true
                    replyItems.clear()
                }
                loading = true
                render()
                val requestedPage = currentPage
                backgroundExecutor.execute {
                    try {
                        val result = repositoryWithSavedCookie().getVideoCommentReplies(
                            video.aid, rootComment.id, requestedPage
                        )
                        runOnUiThread {
                            if (dialog.isShowing && parsedVideo?.aid == video.aid) {
                                loading = false
                                val known = replyItems.mapTo(HashSet()) { it.id }
                                result.comments.filter { known.add(it.id) }.forEach(replyItems::add)
                                currentPage = result.nextPage
                                hasMore = result.hasMore
                                render()
                            }
                        }
                    } catch (error: Exception) {
                        runOnUiThread {
                            loading = false
                            hasMore = true
                            render()
                            val loginRequired = BiliApiErrors.requiresLogin(error.message.orEmpty())
                            more.text = if (loginRequired) {
                                "回复需要登录 · 点击扫码登录"
                            } else {
                                "加载失败，点击重试"
                            }
                            more.setOnClickListener {
                                if (loginRequired) {
                                    pendingReplyRetry = { loadReplies(true) }
                                    showLogin()
                                } else {
                                    loadReplies(false)
                                }
                            }
                            if (replyItems.isEmpty() && !loginRequired) {
                                toast(error.message ?: "回复加载失败")
                            }
                        }
                    }
                }
            }
        }
        more.setOnClickListener { loadReplies(false) }

        val send = chip("发送回复", true)
        body.addView(send, LinearLayout.LayoutParams(match, dp(42)).apply {
            topMargin = dp(8)
        })
        dialog = AlertDialog.Builder(this)
            .setTitle("评论回复")
            .setView(body)
            .setNegativeButton("关闭", null)
            .create()
        send.setOnClickListener {
            if (!requireInteractionLogin()) return@setOnClickListener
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
                        message = message,
                        rootId = rootComment.id,
                        parentId = targetParentId
                    )
                    runOnUiThread {
                        setBusy(send, false)
                        editor.setText("")
                        targetParentId = rootComment.id
                        editor.hint = "回复这条评论…"
                        toast("回复发送成功")
                        loadReplies(true)
                    }
                } catch (error: Exception) {
                    runOnUiThread {
                        setBusy(send, false)
                        if (!recoverInteractionLogin(error)) toast(error.message ?: "回复发送失败")
                    }
                }
            }
        }
        dialog.setOnShowListener {
            dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.92f).toInt(), wrap)
        }
        dialog.setOnDismissListener {
            pendingReplyRetry = null
        }
        dialog.show()
        loadReplies(true)
    }

    private fun performCommentLike(video: BiliVideo, comment: BiliComment) {
        if (!requireInteractionLogin()) return
        backgroundExecutor.execute {
            try {
                repositoryWithSavedCookie().likeVideoComment(video.aid, comment.id, !comment.likedByMe)
                runOnUiThread { loadVideoComments(video, true) }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!recoverInteractionLogin(error)) toast(error.message ?: "评论点赞失败")
                }
            }
        }
    }

    private fun loadRelatedVideos(video: BiliVideo) {
        if (!::detailRelatedContainer.isInitialized) return
        detailRelatedContainer.removeAllViews()
        backgroundExecutor.execute {
            try {
                val related = repositoryWithSavedCookie().getRelatedVideos(video.aid)
                runOnUiThread {
                    if (detailPage == null || parsedVideo?.aid != video.aid) return@runOnUiThread
                    detailRelatedContainer.removeAllViews()
                    related.filterNot { it.aid == video.aid }.take(8).chunked(2).forEach { pair ->
                        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                        pair.forEachIndexed { index, item ->
                            row.addView(buildSearchCard(item), LinearLayout.LayoutParams(0, wrap, 1f).apply {
                                if (index == 0) rightMargin = dp(6) else leftMargin = dp(6)
                            })
                        }
                        if (pair.size == 1) row.addView(View(this), LinearLayout.LayoutParams(0, wrap, 1f))
                        detailRelatedContainer.addView(row, LinearLayout.LayoutParams(match, wrap).apply {
                            bottomMargin = dp(10)
                        })
                    }
                    if (related.isEmpty()) {
                        detailRelatedContainer.addView(TextView(this).apply {
                            text = "暂无相关推荐"
                            textSize = 12f
                            setTextColor(sub)
                        })
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    if (detailPage != null && parsedVideo?.aid == video.aid) {
                        detailRelatedContainer.addView(TextView(this).apply {
                            text = "相关推荐暂不可用"
                            textSize = 12f
                            setTextColor(sub)
                        })
                    }
                }
            }
        }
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
        xml.append("<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" type=\"static\" profiles=\"urn:mpeg:dash:profile:isoff-live:2011\" minBufferTime=\"PT1.5S\" mediaPresentationDuration=\"PT")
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
                runOnUiThread {
                    if (requestToken != playerRequestToken || detailPlayerView !== playerView || detailPage == null) {
                        return@runOnUiThread
                    }
                    val headers = HashMap<String, String>().apply {
                        put("Referer", "https://www.bilibili.com/")
                        put("Origin", "https://www.bilibili.com")
                        if (!cookie.isNullOrBlank()) {
                            put(
                                "Cookie",
                                if (cookie.contains(Regex("""(?:^|;\s*)SESSDATA="""))) cookie
                                else "SESSDATA=" + cookie
                            )
                        }
                    }
                    val dataSourceFactory = DefaultHttpDataSource.Factory()
                        .setUserAgent("Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 Chrome/124.0.0.0 Mobile Safari/537.36")
                        .setAllowCrossProtocolRedirects(true)
                        .setDefaultRequestProperties(headers)
                    val progressiveFactory = ProgressiveMediaSource.Factory(dataSourceFactory)
                    val mediaSource: MediaSource = when {
                        source.videoUrls.isNotEmpty() -> {
                            val manifestFile = createDashManifestFile(source, video.durationSeconds)
                            if (manifestFile != null) {
                                val defaultDataSource = DefaultDataSource.Factory(this, dataSourceFactory)
                                DashMediaSource.Factory(defaultDataSource).createMediaSource(
                                    MediaItem.Builder()
                                        .setUri(Uri.fromFile(manifestFile))
                                        .setMimeType(MimeTypes.APPLICATION_MPD)
                                        .build()
                                )
                            } else {
                                val videoSource = progressiveFactory.createMediaSource(
                                    MediaItem.Builder()
                                        .setUri(source.videoUrls.first())
                                        .setMimeType(MimeTypes.VIDEO_MP4)
                                        .build()
                                )
                                val audioUrl = source.audioUrls.firstOrNull()
                                if (audioUrl.isNullOrBlank()) {
                                    videoSource
                                } else {
                                    val audioSource = progressiveFactory.createMediaSource(
                                        MediaItem.Builder()
                                            .setUri(audioUrl)
                                            .setMimeType(MimeTypes.AUDIO_MP4)
                                            .build()
                                    )
                                    MergingMediaSource(videoSource, audioSource)
                                }
                            }
                        }
                        source.directUrls.isNotEmpty() -> {
                            progressiveFactory.createMediaSource(
                                MediaItem.Builder()
                                    .setUri(source.directUrls.first())
                                    .setMimeType(MimeTypes.VIDEO_MP4)
                                    .build()
                            )
                        }
                        else -> throw IOException("B 站没有返回可播放的视频流")
                    }

                    detailPlaybackNeedsLogin = false
                    statusView.isClickable = false
                    statusView.setOnClickListener(null)
                    val player = ExoPlayer.Builder(this).build()
                    currentPlayer = player
                    playerView.player = player
                    player.addListener(object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            statusView.text = when (playbackState) {
                                Player.STATE_BUFFERING -> "正在缓冲视频…"
                                Player.STATE_READY -> "正在播放 · " + qualityLabelForSelection(video)
                                Player.STATE_ENDED -> "播放结束"
                                else -> statusView.text
                            }
                            detailDanmakuOverlay?.invalidate()
                        }

                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            detailDanmakuOverlay?.invalidate()
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            statusView.text = "播放失败：" + error.errorCodeName +
                                "。可重新进入视频或切换可用画质。"
                        }
                    })
                    player.setMediaSource(mediaSource)
                    player.prepare()
                    player.playWhenReady = autoPlay
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (requestToken == playerRequestToken && detailPlayerView === playerView) {
                        val message = error.message ?: "获取播放地址失败，请检查网络或账号权限"
                        val loginRequired = BiliApiErrors.requiresLogin(message)
                        detailPlaybackNeedsLogin = loginRequired
                        statusView.text = if (loginRequired) "$message\n点击这里扫码登录" else message
                        statusView.setTextColor(if (loginRequired) err else sub)
                        statusView.isClickable = loginRequired
                        statusView.setOnClickListener(
                            if (loginRequired) View.OnClickListener { showLogin() } else null
                        )
                    }
                }
            }
        }
    }

    private fun closeVideoDetail() {
        detailLoadToken++
        playerRequestToken++
        currentPlayer?.release()
        currentPlayer = null
        danmakuRequestToken++
        commentsRequestToken++
        detailDanmakuOverlay?.clear()
        detailDanmakuOverlay = null
        detailPlayerView?.player = null
        detailPlayerView = null
        detailPlaybackStatus = null
        detailQualityLabel = null
        detailPage?.let { rootFrame.removeView(it) }
        detailPage = null
        detailSearchItem = null
        if (::mainContainer.isInitialized) {
            mainContainer.visibility = View.VISIBLE
            selectTab(0)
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
        val pages = video.pages.sortedBy { it.pageNumber }
        if (pages.size <= 1) {
            enqueueVideoDownload(video)
            return
        }

        // Multi-part selection: one independent, resumable WorkManager task per CID.
        val checked = BooleanArray(pages.size) { true }
        val labels = pages.map { page ->
            val duration = formatDuration(page.durationSeconds)
            "P${page.pageNumber}  ${page.part.ifBlank { "第 ${page.pageNumber} P" }}  ·  $duration"
        }.toTypedArray()
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (video.isBangumi) "选择要下载的剧集（${pages.size} 集）" else "选择要下载的分P（${pages.size}P）")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setNegativeButton("取消", null)
            .setNeutralButton("仅当前P", null)
            .setPositiveButton("下载所选", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                dialog.dismiss()
                enqueueVideoDownload(video)
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val selected = pages.filterIndexed { index, _ -> checked[index] }
                if (selected.isEmpty()) {
                    toast("至少选择一个分P")
                    return@setOnClickListener
                }
                val currentPart = pages.firstOrNull { it.pageNumber == video.page }?.part.orEmpty()
                val baseTitle = if (currentPart.isNotBlank()) video.title.removeSuffix(" - $currentPart") else video.title
                selected.forEach { part ->
                    val partVideo = video.copy(
                        bvid = part.bvid ?: video.bvid,
                        aid = part.aid ?: video.aid,
                        cid = part.cid,
                        page = part.pageNumber,
                        durationSeconds = part.durationSeconds,
                        title = "$baseTitle - ${part.part.ifBlank { if (video.isBangumi) "第 ${part.pageNumber} 集" else "P${part.pageNumber}" }}"
                    )
                    enqueueVideoDownload(partVideo, navigateAfterEnqueue = false)
                }
                dialog.dismiss()
                closeVideoDetail()
                selectTab(1)
                toast("已加入 ${selected.size} 个分P下载任务")
            }
        }
        dialog.show()
    }

    private fun enqueueVideoDownload(video: BiliVideo, navigateAfterEnqueue: Boolean = true) {
        val spec = DownloadSpec(
            video = video,
            qualityId = selectedQualityId.takeIf { it > 0 } ?: video.qualities.firstOrNull()?.id ?: 80,
            audioOnly = prefs.getBoolean("audio_only", false),
            downloadDanmaku = prefs.getBoolean("danmaku", false),
            downloadSubtitles = prefs.getBoolean("subtitles", false),
            destinationFolder = BiliDownloadFolder.sanitize(
                prefs.getString(BiliDownloadFolder.PREFERENCE_KEY, BiliDownloadFolder.DEFAULT)
            )
        )
        val id = "bili_${System.currentTimeMillis()}_${video.page}_${System.nanoTime()}"
        downloadSpecs[id] = spec
        persistDownloadSpec(id, spec)
        addDownload(id, video.title, video.cover, video.coverUrl)
        enqueueDownload(id, spec)
        if (navigateAfterEnqueue) {
            closeVideoDetail()
            selectTab(1)
            toast("已加入下载任务")
        }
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
                    BiliDownloadWorker.KEY_COVER_URL to spec.video.coverUrl.orEmpty(),
                    BiliDownloadWorker.KEY_QUALITY to spec.qualityId,
                    BiliDownloadWorker.KEY_AUDIO_ONLY to spec.audioOnly,
                    BiliDownloadWorker.KEY_DOWNLOAD_DANMAKU to spec.downloadDanmaku,
                    BiliDownloadWorker.KEY_DOWNLOAD_SUBTITLES to spec.downloadSubtitles,
                    BiliDownloadWorker.KEY_CONCURRENT to intArrayOf(1, 2, 3, 5)[prefs.getInt("concurrent", 1).coerceIn(0, 3)],
                    BiliDownloadWorker.KEY_DOWNLOAD_FOLDER to spec.destinationFolder,
                    BiliDownloadWorker.KEY_FILENAME_TEMPLATE to prefs.getString(
                        "file_name_template",
                        BiliFileNameFormatter.DEFAULT_TEMPLATE
                    ),
                    BiliDownloadWorker.KEY_NOTIFY to prefs.getBoolean("notify", false)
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
        workManager.enqueueUniqueWork("bilidl_" + id, ExistingWorkPolicy.REPLACE, request)
        observeUniqueWork(id)
    }

    private fun observeUniqueWork(id: String) {
        workManager.getWorkInfosForUniqueWorkLiveData("bilidl_" + id).observe(this) { infos ->
            val info = infos.firstOrNull { it.state == WorkInfo.State.RUNNING }
                ?: infos.firstOrNull { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED }
                ?: infos.firstOrNull()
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
            .put("downloadDanmaku", spec.downloadDanmaku)
            .put("downloadSubtitles", spec.downloadSubtitles)
            .put("downloadFolder", spec.destinationFolder)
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
            downloadFolder = spec.destinationFolder
        )
        backgroundExecutor.execute {
            runCatching {
                runBlocking(Dispatchers.IO) {
                    BiliDownloadTaskRepository.getInstance(applicationContext).registerTask(entity)
                }
            }
        }
    }

    private fun persistTaskPause(id: String, reason: String) {
        backgroundExecutor.execute {
            runCatching {
                runBlocking(Dispatchers.IO) {
                    BiliDownloadTaskRepository.getInstance(applicationContext).markPaused(id, reason)
                }
            }
        }
    }

    private fun handleWorkInfo(id: String, info: WorkInfo) {
        if (!items.containsKey(id)) return
        when (info.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
                setDownloadState(id, ST_WAITING, "等待下载")
            WorkInfo.State.RUNNING -> {
                val progress = info.progress.getInt(BiliDownloadWorker.KEY_PROGRESS, 0)
                val detail = info.progress.getString(BiliDownloadWorker.KEY_DETAIL).orEmpty()
                updateDownload(id, progress, detail)
            }
            WorkInfo.State.SUCCEEDED -> {
                val uriText = info.outputData.getString(BiliDownloadWorker.KEY_URI)
                if (!uriText.isNullOrBlank()) savedFileUris[id] = Uri.parse(uriText)
                finishDownload(id, info.outputData.getString(BiliDownloadWorker.KEY_SIZE_TEXT) ?: "已保存")
            }
            WorkInfo.State.FAILED -> failDownload(
                id,
                info.outputData.getString(BiliDownloadWorker.KEY_ERROR) ?: "下载失败"
            )
            WorkInfo.State.CANCELLED -> {
                persistTaskPause(id, "已取消 · 可继续下载")
                setDownloadState(id, ST_PAUSED, "已取消 · 可继续下载")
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
                BiliDownloadFolder.sanitize(json.optString("downloadFolder", BiliDownloadFolder.DEFAULT))
            )
            downloadSpecs[id] = spec
            if (!items.containsKey(id)) addDownload(id, video.title, null, video.coverUrl)
            persistDownloadSpec(id, spec) // one-time migration for installations using the old task store
            observeUniqueWork(id)
        }
    }

    private fun restoreRoomTasks() {
        backgroundExecutor.execute {
            val repository = BiliDownloadTaskRepository.getInstance(applicationContext)
            val records = runCatching {
                runBlocking(Dispatchers.IO) { repository.getAllTasks() }
            }.getOrElse { emptyList() }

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

            runOnUiThread {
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
                    val spec = DownloadSpec(
                        video = video,
                        qualityId = task.qualityId,
                        audioOnly = task.audioOnly,
                        downloadDanmaku = task.downloadDanmaku,
                        downloadSubtitles = task.downloadSubtitles,
                        destinationFolder = downloadSpecs[task.taskId]?.destinationFolder
                            ?: BiliDownloadFolder.sanitize(task.downloadFolder)
                    )
                    downloadSpecs[task.taskId] = spec
                    if (!items.containsKey(task.taskId)) addDownload(task.taskId, task.title, null, task.coverUrl)
                    when (task.status) {
                        DownloadTaskStatus.QUEUED, DownloadTaskStatus.RUNNING -> {
                            when (shouldRequeue) {
                                DownloadTaskRecoveryAction.ENQUEUE_MISSING_WORK -> enqueueDownload(task.taskId, spec)
                                DownloadTaskRecoveryAction.OBSERVE_EXISTING_WORK -> observeUniqueWork(task.taskId)
                                DownloadTaskRecoveryAction.RESTORE_TERMINAL_STATE -> Unit
                            }
                        }
                        DownloadTaskStatus.PAUSED -> setDownloadState(task.taskId, ST_PAUSED, task.detail)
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
        persistTaskPause(id, "已暂停，可从断点继续")
        setDownloadState(id, ST_PAUSED, "已暂停，可从断点继续")
    }

    private fun onResumeClicked(id: String) {
        val spec = downloadSpecs[id]
        if (spec == null) {
            toast("任务参数已失效，请重新解析视频")
            return
        }
        // Keep Room's attempt counter and lifecycle in sync for the single-task
        // action, just as the batch retry path does. Older installs may only have
        // the SharedPreferences record, so a missing Room row remains recoverable.
        backgroundExecutor.execute {
            val repository = BiliDownloadTaskRepository.getInstance(applicationContext)
            val prepared = runCatching {
                runBlocking(Dispatchers.IO) {
                    val task = repository.getTask(id) ?: return@runBlocking true
                    if (task.status == DownloadTaskStatus.PAUSED ||
                        task.status == DownloadTaskStatus.FAILED
                    ) {
                        repository.retry(id)
                        true
                    } else {
                        task.status == DownloadTaskStatus.QUEUED
                    }
                }
            }.getOrDefault(false)
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (prepared) {
                    enqueueDownload(id, spec)
                } else {
                    toast("任务状态已变化，请刷新下载列表后重试")
                }
            }
        }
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
        backgroundExecutor.execute {
            runCatching {
                runBlocking(Dispatchers.IO) {
                    val repository = BiliDownloadTaskRepository.getInstance(applicationContext)
                    val resourceUris = repository.getResources(id).map { it.contentUri } +
                        listOfNotNull(savedUri?.toString())
                    if (deleteFile) {
                        resourceUris.distinct().forEach { value ->
                            runCatching { contentResolver.delete(Uri.parse(value), null, null) }
                        }
                    }
                    repository.deleteTask(id)
                }
            }
        }
    }

    private fun showTaskHistory(id: String) {
        backgroundExecutor.execute {
            val events = runCatching {
                runBlocking(Dispatchers.IO) {
                    BiliDownloadTaskRepository.getInstance(applicationContext).getRecentEvents(id, 50)
                }
            }.getOrElse { emptyList() }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (events.isEmpty()) {
                    toast("暂时没有任务状态记录")
                    return@runOnUiThread
                }
                val lines = events.map { event ->
                    val time = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.getDefault())
                        .format(java.util.Date(event.createdAt))
                    time + "  ·  " + event.stage + "\n" + event.message
                }.toTypedArray()
                AlertDialog.Builder(this)
                    .setTitle("任务执行记录")
                    .setItems(lines, null)
                    .setPositiveButton("关闭", null)
                    .show()
            }
        }
    }

    private fun showTaskResources(id: String) {
        backgroundExecutor.execute {
            val resources = runCatching {
                runBlocking(Dispatchers.IO) {
                    BiliDownloadTaskRepository.getInstance(applicationContext).getResources(id)
                }
            }.getOrElse { emptyList() }
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                if (resources.isEmpty()) {
                    toast("没有找到已保存的资源记录")
                    return@runOnUiThread
                }
                val labels = resources.map { resource ->
                    val size = BiliDownloadEngine.formatSize(resource.sizeBytes)
                    resource.displayName + "  ·  " + size
                }.toTypedArray()
                AlertDialog.Builder(this)
                    .setTitle("已保存的资源")
                    .setItems(labels) { _, index ->
                        val resource = resources[index]
                        AlertDialog.Builder(this)
                            .setTitle(resource.displayName)
                            .setItems(arrayOf("打开", "分享", "复制文件名", "删除")) { _, action ->
                                when (action) {
                                    0 -> openSavedResource(Uri.parse(resource.contentUri), resource.mimeType)
                                    1 -> shareSavedResource(resource.contentUri, resource.mimeType, resource.displayName)
                                    2 -> {
                                        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("文件名", resource.displayName))
                                        toast("已复制文件名")
                                    }
                                    3 -> AlertDialog.Builder(this)
                                        .setTitle(if (resource.resourceType == com.example.bilidl.data.local.entity.DownloadResourceType.MEDIA) "删除整个下载？" else "删除这个文件？")
                                        .setMessage(
                                            if (resource.resourceType == com.example.bilidl.data.local.entity.DownloadResourceType.MEDIA)
                                                "将删除主视频、关联的弹幕/字幕/NFO 文件和下载记录。此操作无法撤销。"
                                            else
                                                "将从设备中删除 ${resource.displayName}。此操作无法撤销。"
                                        )
                                        .setNegativeButton("取消", null)
                                        .setPositiveButton("删除") { _, _ ->
                                            backgroundExecutor.execute {
                                                val repository = BiliDownloadTaskRepository.getInstance(applicationContext)
                                                val deleted = runCatching {
                                                    if (resource.resourceType == com.example.bilidl.data.local.entity.DownloadResourceType.MEDIA) {
                                                        resources.distinctBy { it.contentUri }.forEach { item ->
                                                            runCatching { contentResolver.delete(Uri.parse(item.contentUri), null, null) }
                                                        }
                                                        runBlocking(Dispatchers.IO) { repository.deleteTask(id) }
                                                    } else {
                                                        val count = contentResolver.delete(Uri.parse(resource.contentUri), null, null)
                                                        if (count > 0) {
                                                            runBlocking(Dispatchers.IO) { repository.deleteResource(resource.resourceId) }
                                                        }
                                                        count > 0
                                                    }
                                                    true
                                                }.getOrDefault(false)
                                                runOnUiThread {
                                                    if (deleted) {
                                                        toast("已删除")
                                                        showTaskResources(id)
                                                    } else {
                                                        toast("删除失败，请检查文件权限")
                                                    }
                                                }
                                            }
                                        }
                                        .show()
                                }
                            }
                            .setNegativeButton("返回", null)
                            .show()
                    }
                    .setNegativeButton("关闭", null)
                    .show()
            }
        }
    }

    private fun shareSavedResource(contentUri: String, mimeType: String, displayName: String) {
        val uri = Uri.parse(contentUri)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { contentResolver.getType(uri) ?: "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, displayName)
            clipData = ClipData.newUri(contentResolver, displayName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(send, "分享 $displayName"))
        } catch (_: Exception) {
            toast("没有可用的分享应用")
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
        backgroundExecutor.execute {
            runCatching {
                runBlocking(Dispatchers.IO) {
                    BiliDownloadTaskRepository.getInstance(applicationContext).deleteCompletedTasks()
                }
            }
        }
    }

    @Volatile private var qrLoginGeneration = 0
    @Volatile private var qrLoginActive = false
    private var activeLoginSegment = -1
    private var currentQrBitmap: Bitmap? = null
    private var currentQrLoginUrl: String? = null
    private var currentQrLoginKey: String? = null

    private fun onRequestQrCode() {
        val generation = ++qrLoginGeneration
        qrLoginActive = true
        currentQrLoginUrl = null
        currentQrLoginKey = null
        qrLoginLinkTv.isEnabled = false
        qrLoginLinkTv.alpha = 0.55f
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
                                val (name, vip) = BiliRepository().verifyCookie(sessdata)
                                SecureCookieStore.save(this, result.cookieHeader?.takeIf { it.isNotBlank() } ?: sessdata)
                                finished = true
                                qrLoginActive = false
                                runOnUiThread {
                                    if (generation == qrLoginGeneration && !isFinishing) {
                                        loginSuccess(name, null, vip)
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

    /**
     * Open the same one-time URL encoded in the visible QR code.
     * Android will dispatch the HTTPS App Link to Bilibili when its client
     * has claimed the official domain; the QR poller keeps running in background.
     */
    private fun openCurrentQrLoginLink() {
        val url = BiliQrLoginProtocol.normalizeQrLoginUrl(
            currentQrLoginUrl.orEmpty(),
            currentQrLoginKey.orEmpty()
        )
        if (url == null) {
            toast("二维码链接无效，请刷新二维码")
            return
        }
        runCatching {
            startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
            )
        }.onFailure {
            toast("无法打开 B 站登录链接，请确认已安装哔哩哔哩 App")
        }
    }

    private fun startBiliWebLogin() {
        stopQrLogin()
        setQrStatus("正在打开 B 站官方网页登录…")
        runCatching {
            webLoginLauncher.launch(Intent(this, BiliWebLoginActivity::class.java))
        }.onFailure { error ->
            toast(error.message ?: "无法打开网页登录页")
            refreshQr()
        }
    }

    private fun verifyAndSaveWebLoginCookie(cookieHeader: String) {
        setQrStatus("网页登录已完成，正在验证账号…")
        backgroundExecutor.execute {
            try {
                val (name, vip) = BiliRepository().verifyCookie(cookieHeader)
                // Save only after the /nav account verification succeeds.
                SecureCookieStore.save(this, cookieHeader)
                runOnUiThread {
                    if (!isFinishing) loginSuccess(name, null, vip)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    if (!isFinishing) {
                        setQrStatus(
                            error.message ?: "网页登录验证失败，请重新登录",
                            true
                        )
                        toast("网页登录验证失败，请重试")
                    }
                }
            }
        }
    }

    private fun onCookieLogin(cookie: String) {
        backgroundExecutor.execute {
            try {
                val (name, vip) = BiliRepository().verifyCookie(cookie)
                SecureCookieStore.save(this, cookie)
                runOnUiThread { loginSuccess(name, null, vip) }
            } catch (error: Exception) {
                loginFailed(error.message ?: "授权验证失败")
            }
        }
    }

    private fun onLogoutClicked() {
        SecureCookieStore.clear(this)
        logoutDone()
    }

    private fun onSettingChanged(key: String, value: Any) {}

    private fun downloadFolderLabel(): String {
        val folder = BiliDownloadFolder.sanitize(
            prefs.getString(BiliDownloadFolder.PREFERENCE_KEY, BiliDownloadFolder.DEFAULT)
        )
        return "Download/$folder  ›"
    }

    private fun onChoosePathClicked() {
        val current = BiliDownloadFolder.sanitize(
            prefs.getString(BiliDownloadFolder.PREFERENCE_KEY, BiliDownloadFolder.DEFAULT)
        )
        val field = EditText(this).apply {
            setSingleLine(true)
            hint = "例如 BiliDl"
            setText(current)
            setSelection(text.length)
            textSize = 15f
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = shape(field, 12)
        }
        AlertDialog.Builder(this)
            .setTitle("设置下载文件夹")
            .setMessage(
                "文件仍保存在系统 Download 目录中。这里只能修改 Download 下的子文件夹名称，" +
                    "不会访问其他目录；新设置只对之后加入的任务生效。"
            )
            .setView(field)
            .setPositiveButton("保存") { _, _ ->
                val folder = BiliDownloadFolder.sanitize(field.text?.toString())
                prefs.edit().putString(BiliDownloadFolder.PREFERENCE_KEY, folder).apply()
                pathTv.text = downloadFolderLabel()
                toast("下载目录已更新")
            }
            .setNeutralButton("恢复默认") { _, _ ->
                prefs.edit()
                    .putString(BiliDownloadFolder.PREFERENCE_KEY, BiliDownloadFolder.DEFAULT)
                    .apply()
                pathTv.text = downloadFolderLabel()
                toast("已恢复 Download/BiliDl")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun onClearCacheClicked() {
        java.io.File(cacheDir, "bilidl").deleteRecursively()
        java.io.File(filesDir, "bilidl_transfers").deleteRecursively()
        toast("临时下载缓存已清理")
    }

    private fun formatDuration(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        return String.format(java.util.Locale.US, "%02d:%02d", safe / 60, safe % 60)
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
        val selected = BooleanArray(pages.size)

        AlertDialog.Builder(this)
            .setTitle("选择要下载的分 P（支持多选）")
            .setMultiChoiceItems(labels, selected) { _, which, checked ->
                selected[which] = checked
            }
            .setPositiveButton("下载已选") { _, _ ->
                val chosen = pages.filterIndexed { index, _ -> selected[index] }
                if (chosen.isEmpty()) toast("请先勾选要下载的分 P")
                else downloadAllPages(video, chosen)
            }
            .setNeutralButton("全部下载 " + pages.size + " P") { _, _ ->
                downloadAllPages(video, pages)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showUploaderActions(mid: Long, uploader: String) {
        if (mid <= 0L) {
            toast("没有获取到 UP 主 UID")
            return
        }
        AlertDialog.Builder(this)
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
                    AlertDialog.Builder(this)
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
            setPadding(dp(18), dp(8), dp(18), dp(10))
        }
        val summary = TextView(this).apply {
            textSize = 12f
            setTextColor(sub)
            setPadding(0, 0, 0, dp(8))
        }
        content.addView(summary, LinearLayout.LayoutParams(match, wrap))

        val selectAll = CheckBox(this).apply {
            text = "全选当前已加载的视频"
            textSize = 13f
            setTextColor(ink)
            minHeight = dp(44)
        }
        content.addView(selectAll, LinearLayout.LayoutParams(match, wrap))

        val includeAllPages = CheckBox(this).apply {
            text = "每个稿件同时下载全部分 P"
            textSize = 13f
            setTextColor(ink)
            minHeight = dp(44)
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
        content.addView(loadMoreButton, LinearLayout.LayoutParams(match, dp(44)))
        val addButton = pillButton("加入下载（0）", true)
        content.addView(addButton, LinearLayout.LayoutParams(match, dp(48)).apply {
            topMargin = dp(8)
        })

        val dialog = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(content)
            .setNegativeButton("取消", null)
            .create()

        fun updateSelectionSummary() {
            summary.text = "已加载 ${videos.size} 项" +
                (if (totalCount > 0L) " / $totalCount" else "") +
                "    ·    已选 ${selectedIds.size} 项"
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
                    setPadding(0, dp(5), 0, dp(5))
                }
                val check = CheckBox(this).apply {
                    text = item.title
                    textSize = 13f
                    setTextColor(ink)
                    minHeight = dp(44)
                    isChecked = item.bvid in selectedIds
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) selectedIds.add(item.bvid) else selectedIds.remove(item.bvid)
                        updateSelectionSummary()
                    }
                }
                row.addView(check, LinearLayout.LayoutParams(match, wrap))
                row.addView(TextView(this).apply {
                    text = item.author + "  ·  " + item.duration + "  ·  " + formatCount(item.viewCount) + " 播放"
                    textSize = 11f
                    setTextColor(sub)
                    setPadding(dp(34), 0, 0, dp(2))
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
        val audioOnly = prefs.getBoolean("audio_only", false)
        val destinationFolder = BiliDownloadFolder.sanitize(
            prefs.getString(BiliDownloadFolder.PREFERENCE_KEY, BiliDownloadFolder.DEFAULT)
        )
        val downloadDanmaku = prefs.getBoolean("danmaku", false)
        val downloadSubtitles = prefs.getBoolean("subtitles", false)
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
                            destinationFolder = destinationFolder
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
                                destinationFolder = destinationFolder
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
                    addDownload(id, spec.video.title, spec.video.cover, spec.video.coverUrl)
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

    private fun downloadAllPages(video: BiliVideo, pages: List<BiliPage>) {
        if (pages.isEmpty()) return
        toast("正在逐P获取画质并准备下载任务…")
        val audioOnly = prefs.getBoolean("audio_only", false)
        val destinationFolder = BiliDownloadFolder.sanitize(
            prefs.getString(BiliDownloadFolder.PREFERENCE_KEY, BiliDownloadFolder.DEFAULT)
        )
        val backgroundDanmaku = prefs.getBoolean("danmaku", false)
        val backgroundSubtitles = prefs.getBoolean("subtitles", false)
        backgroundExecutor.execute {
            val prepared = ArrayList<DownloadSpec>()
            val skipped = ArrayList<Int>()
            val repository = BiliRepository { SecureCookieStore.loadCookieHeader(this) ?: SecureCookieStore.load(this) }
            for (page in pages.sortedBy { it.pageNumber }) {
                try {
                    // Fetch each P independently so its available quality list is respected.
                    val partVideo = repository.inspect(pageUrl(video, page))
                    val quality = preferredQualityId(partVideo.qualities)
                    prepared += DownloadSpec(
                        partVideo,
                        quality,
                        audioOnly,
                        backgroundDanmaku,
                        backgroundSubtitles,
                        destinationFolder
                    )
                } catch (_: Exception) {
                    skipped += page.pageNumber
                }
            }

            runOnUiThread {
                val batchId = System.currentTimeMillis()
                prepared.forEachIndexed { index, spec ->
                    val id = "bili_" + batchId + "_" + spec.video.page + "_" + index
                    downloadSpecs[id] = spec
                    persistDownloadSpec(id, spec)
                    addDownload(id, spec.video.title, spec.video.cover, spec.video.coverUrl)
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
                    append(pages.size)
                    append(" 个分P任务")
                    if (skipped.isNotEmpty()) append("；跳过 P" + skipped.joinToString(", P"))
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
        AlertDialog.Builder(this)
            .setTitle("选择当前视频可用画质")
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                selectedQualityId = video.qualities[which].id
                homeQualityTv.text = video.qualities[which].label + "  ›"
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
        parsedVideo?.let { homeQualityTv.text = qualityLabelForSelection(it) + "  ›" }
        say("", sub)
    }

    fun showError(message: String) = runOnUiThread {
        setBusy(parseBtn, false); parseBtn.text = "搜索"
        parsedVideo = null
        resultCard.visibility = View.GONE
        if (BiliApiErrors.requiresLogin(message)) {
            say("$message\n点击这里扫码登录", err) { showLogin() }
        } else {
            say(message, err)
        }
    }

    fun addDownload(id: String, title: String, cover: Bitmap?, coverUrl: String? = null) = runOnUiThread {
        items[id] = DlItem(id, title, cover, coverUrl)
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
        currentQrBitmap = bmp
        currentQrLoginUrl = loginUrl
        currentQrLoginKey = loginKey
        qrLoginLinkTv.isEnabled = true
        qrLoginLinkTv.alpha = 1f
        qrIv.setImageBitmap(bmp)
        qrOverlay.visibility = View.GONE
        setQrStatus("请使用哔哩哔哩 App 扫码")
    }

    fun setQrStatus(msg: String, isError: Boolean = false) = runOnUiThread {
        qrStatusTv.text = msg
        qrStatusTv.setTextColor(if (isError) err else sub)
    }

    fun showQrExpired() = runOnUiThread {
        currentQrBitmap = null
        currentQrLoginUrl = null
        currentQrLoginKey = null
        qrLoginLinkTv.isEnabled = false
        qrLoginLinkTv.alpha = 0.55f
        qrOverlay.text = "二维码已过期\n点击刷新"
        qrOverlay.visibility = View.VISIBLE
        setQrStatus("二维码已过期，请刷新", true)
    }

    fun loginSuccess(name: String, avatar: Bitmap?, vip: Boolean = false) = runOnUiThread {
        loggedIn = true; userName = name; userAvatar = avatar; userVip = vip
        setBusy(cookieBtn, false); cookieBtn.text = "登录"; cookieInput.setText("")
        refreshAccountUi()
        hideLogin()
        refreshDownloadList()
        val blockedTasks = items.values
            .filter { it.state == ST_FAILED && BiliApiErrors.requiresLogin(it.info) }
            .map { it.id }
        blockedTasks.forEach(::onResumeClicked)

        val replyRetry = pendingReplyRetry
        pendingReplyRetry = null
        replyRetry?.invoke()

        val activeVideo = parsedVideo
        if (detailPage != null && activeVideo != null) {
            if (detailPlaybackNeedsLogin) {
                detailPlaybackNeedsLogin = false
                val playerView = detailPlayerView
                val statusView = detailPlaybackStatus
                if (playerView != null && statusView != null) {
                    startPlayback(activeVideo, playerView, statusView, autoPlay = true)
                }
            }
            if (detailCommentsNeedsLogin) {
                detailCommentsNeedsLogin = false
                loadVideoComments(activeVideo, reset = true)
            }
            if (detailDanmakuNeedsLogin) {
                detailDanmakuNeedsLogin = false
                loadVideoDanmaku(activeVideo)
            }
        }
        toast(
            if (blockedTasks.isEmpty()) "登录成功，欢迎 $name"
            else "登录成功，已重新加入 ${blockedTasks.size} 个待授权任务"
        )
    }

    fun loginFailed(message: String) = runOnUiThread {
        setBusy(cookieBtn, false); cookieBtn.text = "登录"
        cookieErrTv.text = message
        setQrStatus(message, true)
    }

    fun logoutDone() = runOnUiThread {
        loggedIn = false; userName = ""; userAvatar = null; userVip = false
        refreshAccountUi()
        toast("已退出登录")
    }

    fun setDownloadPathText(text: String) = runOnUiThread { pathTv.text = "$text  ›" }
    // ================================================================

    // ---------------- 颜色与常量 ----------------
    private val pink = Color.parseColor("#FB7299")
    private val pinkLight = Color.parseColor("#FF9DB6")
    private val ink = Color.parseColor("#1F2329")
    private val sub = Color.parseColor("#8B93A1")
    private val bg = Color.parseColor("#F5F6FA")
    private val field = Color.parseColor("#F1F2F6")
    private val ok = Color.parseColor("#2DB36B")
    private val err = Color.parseColor("#E5484D")
    private val match = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

    private val qualityOptions = arrayOf("自动（最高可用）", "1080P", "720P", "480P", "360P")
    private val concurrentOptions = arrayOf("1 个", "2 个", "3 个", "5 个")

    // ---------------- 状态 ----------------
    private lateinit var prefs: SharedPreferences
    private lateinit var pages: List<View>
    private lateinit var rootFrame: FrameLayout
    private lateinit var mainContainer: LinearLayout
    private var detailPage: View? = null
    private var detailPlayerView: PlayerView? = null
    private var detailDanmakuOverlay: BiliDanmakuOverlay? = null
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
    private var detailPlaybackNeedsLogin = false
    private var detailCommentsNeedsLogin = false
    private var detailDanmakuNeedsLogin = false
    private var pendingReplyRetry: (() -> Unit)? = null
    private var commentsPage = 1
    private var commentsHasMore = false
    private var commentsTotalCount = 0L
    private val detailComments = ArrayList<BiliComment>()
    private lateinit var detailCommentsContainer: LinearLayout
    private lateinit var detailCommentsTitle: TextView
    private lateinit var detailCommentInput: EditText
    private lateinit var detailCommentSend: TextView
    private lateinit var detailCommentsMore: TextView
    private lateinit var detailRelatedContainer: LinearLayout
    private lateinit var detailLikeButton: TextView
    private lateinit var detailFavoriteButton: TextView
    private val imageExecutor = Executors.newFixedThreadPool(3)
    private val coverCache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt().coerceAtLeast(1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = (value.byteCount / 1024).coerceAtLeast(1)
    }
    private val loadingCovers = ConcurrentHashMap.newKeySet<String>()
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
    private val tabIcon = ArrayList<TextView>()
    private val tabText = ArrayList<TextView>()

    private var loggedIn = false
    private var userName = ""
    private var userVip = false
    private var userAvatar: Bitmap? = null

    private val backgroundExecutor = Executors.newFixedThreadPool(2)
    private val workManager by lazy { WorkManager.getInstance(applicationContext) }
    private val taskPrefs by lazy {
        getSharedPreferences("download_tasks", Context.MODE_PRIVATE)
    }
    private var parsedVideo: BiliVideo? = null
    private var selectedQualityId = 0
    private data class DownloadSpec(
        val video: BiliVideo,
        val qualityId: Int,
        val audioOnly: Boolean,
        val downloadDanmaku: Boolean = false,
        val downloadSubtitles: Boolean = false,
        val destinationFolder: String = BiliDownloadFolder.DEFAULT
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
    private class DlItem(
        val id: String,
        var title: String,
        var cover: Bitmap?,
        var coverUrl: String?
    ) {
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
    private lateinit var notificationPermissionLauncher: ActivityResultLauncher<String>
    private var notificationSwitch: Switch? = null
    private lateinit var webLoginLauncher: ActivityResultLauncher<Intent>

    // 登录页
    private lateinit var loginPage: View
    private lateinit var loginSegs: List<TextView>
    private lateinit var qrPanel: LinearLayout
    private lateinit var cookiePanel: LinearLayout
    private lateinit var qrIv: ImageView
    private lateinit var qrOverlay: TextView
    private lateinit var qrStatusTv: TextView
    private lateinit var qrLoginLinkTv: TextView
    private lateinit var cookieInput: EditText
    private lateinit var cookieBtn: Button
    private lateinit var cookieErrTv: TextView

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
        background = shape(Color.WHITE, 20)
        setPadding(dp(18), dp(18), dp(18), dp(18))
        elevation = dp(2).toFloat()
    }

    private fun sideMargins(top: Int = 16) = LinearLayout.LayoutParams(match, wrap).apply {
        topMargin = dp(top); leftMargin = dp(16); rightMargin = dp(16)
    }

    private fun pillButton(label: String, filled: Boolean) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        stateListAnimator = null
        if (filled) {
            setTextColor(Color.WHITE)
            background = rippleShape(pink, 24)
        } else {
            setTextColor(pink)
            background = rippleShape(Color.WHITE, 24, pink)
        }
    }

    private fun chip(label: String, filled: Boolean) = TextView(this).apply {
        text = label
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(8), dp(16), dp(8))
        if (filled) {
            setTextColor(Color.WHITE)
            background = rippleShape(pink, 18)
        } else {
            setTextColor(sub)
            background = rippleShape(field, 18)
        }
    }

    private fun setBusy(v: View, busy: Boolean) {
        v.isEnabled = !busy
        v.alpha = if (busy) 0.6f else 1f
    }

    private fun bar(): ProgressBar =
        ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            val track = shape(field, 4)
            val fill = ClipDrawable(shape(pink, 4), Gravity.START, ClipDrawable.HORIZONTAL)
            progressDrawable = LayerDrawable(arrayOf<Drawable>(track, fill)).apply {
                setId(0, android.R.id.background)
                setId(1, android.R.id.progress)
            }
        }

    private fun header(title: String, subtitle: String, bottom: Int): LinearLayout {
        val h = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(26), dp(24), dp(bottom))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR, intArrayOf(pink, pinkLight)
            ).apply {
                val r = dp(32).toFloat()
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
            }
        }
        h.addView(TextView(this).apply {
            text = title
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        })
        if (subtitle.isNotEmpty()) {
            h.addView(TextView(this).apply {
                text = subtitle
                textSize = 13f
                setTextColor(Color.parseColor("#CCFFFFFF"))
                setPadding(0, dp(6), 0, 0)
            })
        }
        return h
    }

    private fun buildSegmented(
        labels: List<String>, onSelect: (Int) -> Unit
    ): Pair<LinearLayout, List<TextView>> {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = shape(Color.WHITE, 26)
            elevation = dp(4).toFloat()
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
            box.addView(t, LinearLayout.LayoutParams(0, dp(42), 1f))
            t
        }
        return Pair(box, tvs)
    }

    private fun styleSegs(tvs: List<TextView>, selected: Int) {
        tvs.forEachIndexed { i, t ->
            if (i == selected) {
                t.background = shape(pink, 22); t.setTextColor(Color.WHITE)
            } else {
                t.background = null; t.setTextColor(sub)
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
    private fun normalizeBiliInput(raw: String): String? = BiliLinkParser.normalize(raw)

    /** Accept Bilibili links shared from Bilibili or any other Android app. */
    private fun handleIncomingIntent(source: Intent?) {
        if (source == null) return
        val sharedText = when (source.action) {
            Intent.ACTION_SEND -> source.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            Intent.ACTION_VIEW -> source.dataString
            else -> null
        }?.trim().orEmpty()
        if (sharedText.isBlank() || !::input.isInitialized) return
        val candidate = normalizeBiliInput(sharedText) ?: sharedText
        input.setText(candidate)
        input.setSelection(input.text.length)
        rootFrame.post { if (!isFinishing) runHomeSearch() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    // ---------------- 生命周期 ----------------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("ui", Context.MODE_PRIVATE)
        notificationPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) {
                // Setting the switch now runs the normal persistence path.
                notificationSwitch?.isChecked = true
                toast("已开启下载完成通知")
            } else {
                prefs.edit().putBoolean("notify", false).apply()
                toast("未授予通知权限，下载完成时不会提醒")
            }
        }
        webLoginLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == RESULT_OK) {
                val cookie = result.data
                    ?.getStringExtra(BiliWebLoginActivity.EXTRA_COOKIE_HEADER)
                    .orEmpty()
                if (cookie.isNotBlank()) {
                    verifyAndSaveWebLoginCookie(cookie)
                } else {
                    setQrStatus("网页登录未返回有效凭据，请重试", true)
                    toast("未获取到 B 站登录凭据")
                    if (loginPage.visibility == View.VISIBLE && !loggedIn) refreshQr()
                }
            } else if (loginPage.visibility == View.VISIBLE && !loggedIn) {
                // The WebView route was cancelled; restore the QR route automatically.
                refreshQr()
            }
        }
        window.statusBarColor = bg
        window.navigationBarColor = Color.WHITE
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        rootFrame = FrameLayout(this)
        mainContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val content = FrameLayout(this)
        pages = listOf(buildHome(), buildDownloads(), buildSettings())
        pages.forEach { content.addView(it, FrameLayout.LayoutParams(match, match)) }
        mainContainer.addView(content, LinearLayout.LayoutParams(match, 0, 1f))
        mainContainer.addView(buildNavBar(), LinearLayout.LayoutParams(match, dp(62)))
        rootFrame.addView(mainContainer, FrameLayout.LayoutParams(match, match))

        loginPage = buildLogin()
        loginPage.visibility = View.GONE
        rootFrame.addView(loginPage, FrameLayout.LayoutParams(match, match))

        setContentView(rootFrame)
        selectTab(0)
        handleIncomingIntent(intent)
        loadHomeFeed(true)
        refreshAccountUi()
        refreshDownloadList()
        restoreDownloadTasks()
        restoreRoomTasks()
        setDownloadPathText(downloadFolderLabel().removeSuffix("  ›"))
        backgroundExecutor.execute {
            val cookie = SecureCookieStore.load(this)
            if (!cookie.isNullOrBlank()) {
                try {
                    val (name, vip) = BiliRepository().verifyCookie(cookie)
                    runOnUiThread { if (!isFinishing) loginSuccess(name, null, vip) }
                } catch (_: Exception) {
                    SecureCookieStore.clear(this)
                }
            }
        }
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        when {
            loginPage.visibility == View.VISIBLE -> hideLogin()
            detailPage != null -> closeVideoDetail()
            else -> super.onBackPressed()
        }
    }

    override fun onDestroy() {
        stopQrLogin()
        playerRequestToken++
        currentPlayer?.release()
        currentPlayer = null
        imageExecutor.shutdownNow()
        backgroundExecutor.shutdownNow()
        super.onDestroy()
    }

    // ---------------- 底部导航 ----------------
    private fun buildNavBar(): View {
        val navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.WHITE)
            elevation = dp(8).toFloat()
        }
        val names = listOf("首页", "下载", "设置")
        val icons = listOf("🏠", "📥", "⚙️")
        for (i in 0..2) {
            val tab = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
            }
            val ic = TextView(this).apply { text = icons[i]; textSize = 20f; gravity = Gravity.CENTER }
            val tx = TextView(this).apply { text = names[i]; textSize = 11f; gravity = Gravity.CENTER }
            tab.addView(ic)
            tab.addView(tx)
            tab.setOnClickListener { selectTab(i) }
            tabIcon.add(ic); tabText.add(tx)
            navBar.addView(tab, LinearLayout.LayoutParams(0, match, 1f))
        }
        return navBar
    }

    private fun selectTab(i: Int) {
        pages.forEachIndexed { idx, p -> p.visibility = if (idx == i) View.VISIBLE else View.GONE }
        for (k in 0 until 3) {
            val on = k == i
            tabIcon[k].alpha = if (on) 1f else 0.4f
            tabText[k].setTextColor(if (on) pink else sub)
            tabText[k].typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    // ================= 首页 =================
    private fun qualityText() =
        qualityOptions[prefs.getInt("quality", 0).coerceIn(0, qualityOptions.lastIndex)] + "  ›"

    private fun refreshQuality() {
        homeQualityTv.text = qualityText()
        setQualityTv.text = qualityText()
    }

    private fun pickOption(title: String, key: String, options: Array<String>, def: Int, after: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(options, prefs.getInt(key, def)) { d, which ->
                prefs.edit().putInt(key, which).apply()
                onSettingChanged(key, which)
                after()
                d.dismiss()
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
            rightMargin = dp(6)
        })
        searchRow.addView(pasteButton, LinearLayout.LayoutParams(wrap, dp(44)).apply {
            rightMargin = dp(6)
        })
        searchRow.addView(parseBtn, LinearLayout.LayoutParams(dp(70), dp(44)))
        searchCard.addView(searchRow, LinearLayout.LayoutParams(match, wrap))
        col.addView(searchCard, sideMargins().apply { topMargin = -dp(20) })

        loginTip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(3), dp(4), dp(3))
        }
        (loginTip as LinearLayout).addView(TextView(this).apply {
            text = "登录后可按账号权限获取更多画质"
            textSize = 11f
            setTextColor(sub)
        }, LinearLayout.LayoutParams(0, wrap, 1f))
        (loginTip as LinearLayout).addView(chip("一键扫码登录", true).apply {
            setOnClickListener { showLogin() }
        })
        col.addView(loginTip, sideMargins(12))

        feedSectionTitle = TextView(this).apply {
            text = "热门推荐"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            setPadding(dp(2), dp(16), dp(2), dp(8))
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
            setTextColor(pink)
            background = shape(Color.WHITE, 14)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            visibility = View.GONE
            isClickable = false
        }
        col.addView(loadMoreButton, sideMargins(12).apply {
            topMargin = dp(2)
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
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = shape(Color.parseColor("#33FFFFFF"), 16)
            visibility = View.GONE
            setOnClickListener { confirmClear() }
        }
        hdr.addView(clearTv, FrameLayout.LayoutParams(wrap, wrap, Gravity.TOP or Gravity.END).apply {
            topMargin = dp(28); rightMargin = dp(20)
        })
        batchTv = TextView(this).apply {
            text = "批量选择"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(dp(12), dp(6), dp(12), dp(6))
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
        page.addView(segBox, sideMargins().apply { topMargin = -dp(26) })

        // Queue-wide controls inspired by mature downloader task managers.
        val queueControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(4), dp(16), 0)
        }
        queueControls.addView(chip("全部暂停", false).apply {
            setOnClickListener { pauseAllDownloads() }
        }, LinearLayout.LayoutParams(0, dp(38), 1f).apply { rightMargin = dp(8) })
        queueControls.addView(chip("恢复暂停/失败", true).apply {
            setOnClickListener { resumeAllDownloads() }
        }, LinearLayout.LayoutParams(0, dp(38), 1f))
        page.addView(queueControls, LinearLayout.LayoutParams(match, wrap))

        batchBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = shape(Color.WHITE, 14)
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
            batchBar.addView(button, LinearLayout.LayoutParams(wrap, wrap).apply { leftMargin = dp(5) })
        }
        page.addView(batchBar, sideMargins(8))

        downloadSearch = EditText(this).apply {
            hint = "搜索任务名称或状态信息"
            setHintTextColor(sub)
            setTextColor(ink)
            textSize = 14f
            isSingleLine = true
            background = shape(Color.WHITE, 14, Color.parseColor("#E8EAF0"))
            setPadding(dp(14), dp(12), dp(14), dp(12))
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
        text = when {
            downloadQuery.isNotBlank() -> "🔎\n\n没有找到匹配的任务\n试试其他关键词"
            dlFilter == 0 -> "📭\n\n暂无进行中的任务\n去首页粘贴 B站链接开始下载"
            dlFilter == 1 -> "📂\n\n还没有已完成的下载"
            else -> "✨\n\n目前没有失败任务"
        }
        textSize = 14f
        setTextColor(sub)
        gravity = Gravity.CENTER
        setLineSpacing(0f, 1.2f)
        setPadding(0, dp(64), 0, 0)
    }

    private fun buildRow(item: DlItem): Row {
        val root = card().apply { setPadding(dp(14), dp(14), dp(14), dp(12)) }
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = shape(Color.parseColor("#E8EAF0"), 12)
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
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val info = TextView(this).apply { textSize = 12f; setTextColor(sub) }
        col.addView(title, match, wrap)
        col.addView(info, LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(6) })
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
        root.addView(progress, LinearLayout.LayoutParams(match, dp(6)).apply { topMargin = dp(12) })
        root.addView(actions, LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(10) })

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
        r.selection.setTextColor(if (selected) Color.WHITE else pink)
        r.selection.background = if (selected) shape(pink, 24) else null
        val c = item.cover
        if (c != null) {
            r.cover.tag = item.coverUrl
            r.cover.setImageBitmap(c)
        } else {
            r.cover.setImageDrawable(null)
            val coverUrl = item.coverUrl
            r.cover.tag = coverUrl
            if (!coverUrl.isNullOrBlank()) {
                val cached = coverCache.get(coverUrl)
                if (cached != null) {
                    item.cover = cached
                    r.cover.setImageBitmap(cached)
                } else if (loadingCovers.add(coverUrl)) {
                    imageExecutor.execute {
                        val bitmap = runCatching {
                            BiliRepository().loadCoverImage(coverUrl)
                        }.getOrNull()
                        loadingCovers.remove(coverUrl)
                        if (bitmap != null) {
                            coverCache.put(coverUrl, bitmap)
                            runOnUiThread {
                                if (!isFinishing) {
                                    items.values.filter { it.coverUrl == coverUrl }.forEach { downloadItem ->
                                        downloadItem.cover = bitmap
                                        bindRow(downloadItem)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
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
                r.info.text = "已暂停 · 可从断点继续"
                r.info.setTextColor(sub)
                r.primary.text = "重新下载"
            }
            ST_FAILED -> {
                r.bar.visibility = View.GONE
                r.info.text = "失败：${item.info}"
                r.info.setTextColor(err)
                r.primary.text = if (
                    !loggedIn && BiliApiErrors.requiresLogin(item.info)
                ) "去登录" else "重新获取地址并重试"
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

    private fun pauseAllDownloads() {
        val targets = items.values.filter {
            it.state == ST_DOWNLOADING || it.state == ST_WAITING
        }
        targets.forEach { onPauseClicked(it.id) }
        toast("已暂停全部任务（${targets.size} 个）")
    }

    private fun resumeAllDownloads() {
        val targets = items.values.filter {
            (it.state == ST_PAUSED || it.state == ST_FAILED) && downloadSpecs.containsKey(it.id)
        }
        if (targets.isEmpty()) {
            toast("没有可恢复的暂停或失败任务")
            return
        }
        targets.forEach { onResumeClicked(it.id) }
        toast("已重新加入 ${targets.size} 个任务")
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
        backgroundExecutor.execute {
            val repository = BiliDownloadTaskRepository.getInstance(applicationContext)
            var submitted = 0
            targets.forEach { (id, spec) ->
                val eligible = runCatching {
                    runBlocking(Dispatchers.IO) {
                        val task = repository.getTask(id) ?: return@runBlocking false
                        if (task.status == DownloadTaskStatus.FAILED ||
                            task.status == DownloadTaskStatus.PAUSED
                        ) {
                            repository.retry(id)
                            true
                        } else {
                            false
                        }
                    }
                }.getOrDefault(false)
                if (eligible) {
                    submitted++
                    runOnUiThread {
                        if (!isFinishing) enqueueDownload(id, spec)
                    }
                }
            }
            runOnUiThread {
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
        val deleteFiles = booleanArrayOf(false)
        AlertDialog.Builder(this)
            .setTitle("删除 " + ids.size + " 个任务？")
            .setMultiChoiceItems(arrayOf("同时删除已保存的视频、弹幕和字幕文件"), deleteFiles) { _, index, checked ->
                deleteFiles[index] = checked
            }
            .setPositiveButton("删除") { _, _ ->
                ids.forEach { id ->
                    removeDownload(id)
                    onDeleteClicked(id, deleteFiles[0])
                }
                selectedDownloadIds.clear()
                setBatchMode(false)
                toast("已删除 " + ids.size + " 个任务记录")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun refreshDownloadList() {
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
            ST_PAUSED -> onResumeClicked(id)
            ST_FAILED -> {
                if (!loggedIn && BiliApiErrors.requiresLogin(item.info)) {
                    showLogin()
                } else {
                    onResumeClicked(id)
                }
            }
            else -> onOpenClicked(id)
        }
    }

    private fun confirmDelete(id: String) {
        val checked = booleanArrayOf(false)
        AlertDialog.Builder(this)
            .setTitle("删除这个任务？")
            .setMultiChoiceItems(arrayOf("同时删除本地文件"), checked) { _, i, c -> checked[i] = c }
            .setPositiveButton("删除") { _, _ ->
                removeDownload(id)
                onDeleteClicked(id, checked[0])
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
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
            setPadding(dp(18), dp(14), dp(18), dp(14))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply { text = title; textSize = 15f; setTextColor(ink) })
        if (desc != null) {
            col.addView(TextView(this).apply {
                text = desc; textSize = 12f; setTextColor(sub); setPadding(0, dp(2), 0, 0)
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
    }

    private fun choiceRow(title: String, key: String, options: Array<String>, def: Int): View {
        val value = valueText("")
        fun refresh() {
            value.text = options[prefs.getInt(key, def).coerceIn(0, options.lastIndex)] + "  ›"
        }
        refresh()
        return settingRow(title, null, value) { pickOption(title, key, options, def) { refresh() } }
    }

    private fun switchRow(title: String, key: String, def: Boolean, desc: String? = null): View {
        val sw = Switch(this)
        sw.isChecked = prefs.getBoolean(key, def)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(states, intArrayOf(pink, Color.parseColor("#BFC5D0")))
        sw.trackTintList = ColorStateList(states, intArrayOf(Color.parseColor("#FDB9CC"), Color.parseColor("#E3E6EC")))
        if (key == "notify") notificationSwitch = sw
        sw.setOnCheckedChangeListener { _, checked ->
            handleSwitchChanged(sw, key, checked)
        }
        return settingRow(title, desc, sw) { sw.toggle() }
    }

    private fun handleSwitchChanged(sw: Switch, key: String, checked: Boolean) {
        if (
            key == "notify" &&
            checked &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            // Restore the current value until the person explicitly grants access.
            sw.setOnCheckedChangeListener(null)
            sw.isChecked = false
            sw.setOnCheckedChangeListener { _, next -> handleSwitchChanged(sw, key, next) }
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        prefs.edit().putBoolean(key, checked).apply()
        onSettingChanged(key, checked)
    }

    private fun group(title: String, vararg rowViews: View): View {
        val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        wrapper.addView(TextView(this).apply {
            text = title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(sub)
            setPadding(dp(8), 0, 0, dp(8))
        })
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(Color.WHITE, 20)
            clipToOutline = true
            elevation = dp(2).toFloat()
        }
        rowViews.forEachIndexed { i, r ->
            if (i > 0) {
                val line = View(this).apply { setBackgroundColor(Color.parseColor("#F0F1F4")) }
                box.addView(line, LinearLayout.LayoutParams(match, dp(1)).apply { leftMargin = dp(18) })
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
        nameTv = TextView(this).apply { textSize = 17f; typeface = Typeface.DEFAULT_BOLD; setTextColor(ink) }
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
        acct.addView(acol, LinearLayout.LayoutParams(0, wrap, 1f).apply { leftMargin = dp(14) })
        acct.addView(accountBtn)
        acct.setOnClickListener { onAccountClick() }
        accountBtn.setOnClickListener { onAccountClick() }
        col.addView(acct, sideMargins().apply { topMargin = -dp(32) })

        // 下载
        setQualityTv = valueText(qualityText())
        val qualityRow = settingRow("优先画质", "最终选项取决于视频源和账号权限", setQualityTv) {
            pickOption("优先画质", "quality", qualityOptions, 0) { refreshQuality() }
        }
        pathTv = valueText(downloadFolderLabel())
        val pathRow = settingRow(
            "下载位置",
            "保存在 Download/ 下；仅影响新加入的任务",
            pathTv
        ) { onChoosePathClicked() }
        col.addView(
            group(
                "下载",
                qualityRow,
                choiceRow("同时下载数", "concurrent", concurrentOptions, 1),
                settingRow(
                    "文件命名模板",
                    "支持 {title} {uploader} {bvid} {aid} {cid} {page} {quality}",
                    valueText(prefs.getString("file_name_template", BiliFileNameFormatter.DEFAULT_TEMPLATE)
                        ?: BiliFileNameFormatter.DEFAULT_TEMPLATE)
                ) { showFileNameTemplateDialog() },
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
                switchRow("下载完成通知", "notify", false, "开启后会申请系统通知权限"),
                settingRow("清除缓存", null, valueText("›")) { onClearCacheClicked() },
                settingRow("关于", null, valueText("v1.0  ›")) {
                    AlertDialog.Builder(this)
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

    private fun showFileNameTemplateDialog() {
        val current = prefs.getString("file_name_template", BiliFileNameFormatter.DEFAULT_TEMPLATE)
            ?: BiliFileNameFormatter.DEFAULT_TEMPLATE
        val editor = EditText(this).apply {
            setSingleLine(true)
            setText(current)
            setSelection(text.length)
            hint = "{title} - {bvid}"
            setTextColor(ink)
            setHintTextColor(sub)
            textSize = 15f
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(editor, LinearLayout.LayoutParams(match, wrap))
            addView(TextView(this@MainActivity).apply {
                text = "变量：{title} 标题、{uploader} UP主、{bvid} BV号、{aid} AV号、{cid} CID、{page} 分P序号、{quality} 画质。非法文件名字符会自动替换。"
                textSize = 12f
                setTextColor(sub)
                setPadding(0, dp(10), 0, 0)
            })
        }
        AlertDialog.Builder(this)
            .setTitle("文件命名模板")
            .setView(container)
            .setNeutralButton("恢复默认") { _, _ ->
                prefs.edit().remove("file_name_template").apply()
                toast("已恢复默认命名")
            }
            .setNegativeButton("取消", null)
            .setPositiveButton("保存") { _, _ ->
                val value = editor.text.toString().trim().take(160)
                prefs.edit().putString(
                    "file_name_template",
                    value.ifBlank { BiliFileNameFormatter.DEFAULT_TEMPLATE }
                ).apply()
                toast("命名模板已保存，新任务生效")
            }
            .show()
    }

    private fun onAccountClick() {
        if (!loggedIn) { showLogin(); return }
        AlertDialog.Builder(this)
            .setTitle("退出登录？")
            .setPositiveButton("退出") { _, _ -> onLogoutClicked() }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun refreshAccountUi() {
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
    private fun buildLogin(): View {
        val page = ScrollView(this).apply {
            setBackgroundColor(bg)
            isClickable = true
            isVerticalScrollBarEnabled = false
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        page.addView(col, match, wrap)

        val h = header("登录哔哩哔哩", "授权后尝试获取账号可访问的画质", 56)
        h.addView(TextView(this).apply {
            text = "←  返回"
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(0, 0, dp(16), dp(14))
            setOnClickListener { hideLogin() }
        }, 0)
        col.addView(h, match, wrap)

        val (segBox, segs) = buildSegmented(listOf("扫码登录", "Cookie 登录")) { i -> selectLoginSeg(i) }
        loginSegs = segs
        col.addView(segBox, sideMargins().apply { topMargin = -dp(26) })

        // 扫码面板
        qrPanel = card()
        val qrBox = FrameLayout(this).apply {
            background = shape(Color.WHITE, 16, Color.parseColor("#E6E8EE"))
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        qrIv = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        qrOverlay = TextView(this).apply {
            text = "加载中…"
            textSize = 14f
            setTextColor(sub)
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F5FFFFFF"))
            setOnClickListener { refreshQr() }
        }
        qrBox.addView(qrIv, FrameLayout.LayoutParams(match, match))
        qrBox.addView(qrOverlay, FrameLayout.LayoutParams(match, match))
        qrPanel.addView(qrBox, LinearLayout.LayoutParams(dp(220), dp(220)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        qrStatusTv = TextView(this).apply {
            textSize = 14f
            setTextColor(sub)
            gravity = Gravity.CENTER
        }
        qrPanel.addView(qrStatusTv, LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(16) })
        qrLoginLinkTv = TextView(this).apply {
            text = "也可以点击这里，直接打开哔哩哔哩 App 登录"
            textSize = 12f
            setTextColor(pink)
            gravity = Gravity.CENTER
            paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            isEnabled = false
            alpha = 0.55f
            setPadding(0, dp(8), 0, dp(2))
            setOnClickListener { openCurrentQrLoginLink() }
        }
        qrPanel.addView(qrLoginLinkTv, LinearLayout.LayoutParams(match, wrap).apply {
            topMargin = dp(2)
        })
        val refreshBtn = pillButton("刷新二维码", false)
        refreshBtn.setOnClickListener { refreshQr() }
        qrPanel.addView(refreshBtn, LinearLayout.LayoutParams(match, dp(46)).apply { topMargin = dp(14) })
        val saveQrButton = pillButton("保存二维码到相册", true)
        saveQrButton.setOnClickListener { saveQrToPictures() }
        qrPanel.addView(saveQrButton, LinearLayout.LayoutParams(match, dp(46)).apply { topMargin = dp(8) })
        qrPanel.addView(TextView(this).apply {
            text = "只有一台手机？先保存二维码，再切到哔哩哔哩 App → 扫一扫 → 相册选择刚保存的图片。授权成功后会自动返回并继续当前操作。"
            textSize = 12f
            setTextColor(sub)
            setLineSpacing(0f, 1.2f)
            setPadding(0, dp(14), 0, 0)
        }, match, wrap)
        col.addView(qrPanel, sideMargins())

        // Cookie 面板
        cookiePanel = card().apply { visibility = View.GONE }
        cookiePanel.addView(TextView(this).apply {
            text = "使用 Cookie 登录"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
        })
        cookiePanel.addView(TextView(this).apply {
            text = "粘贴 B 站完整 Cookie（需包含 SESSDATA 和 bili_jct），才能使用点赞、投币、收藏、评论和弹幕互动。凭据使用 Android Keystore 加密保存，不会上传到本应用服务器；请勿分享给他人。"
            textSize = 12f
            setTextColor(sub)
            setLineSpacing(0f, 1.2f)
            setPadding(0, dp(6), 0, dp(12))
        })
        cookieInput = EditText(this).apply {
            hint = "粘贴完整 Cookie，至少包含 SESSDATA 和 bili_jct"
            setHintTextColor(sub)
            setTextColor(ink)
            textSize = 14f
            minLines = 3
            gravity = Gravity.TOP
            background = shape(field, 14)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        cookiePanel.addView(cookieInput, match, wrap)
        cookieErrTv = TextView(this).apply { textSize = 13f; setTextColor(err) }
        cookiePanel.addView(cookieErrTv, LinearLayout.LayoutParams(match, wrap).apply { topMargin = dp(8) })
        cookieBtn = pillButton("登录", true)
        cookieBtn.setOnClickListener {
            val v = cookieInput.text.toString().trim()
            if (v.isEmpty()) { cookieErrTv.text = "请先粘贴完整 Cookie"; return@setOnClickListener }
            cookieErrTv.text = ""
            setBusy(cookieBtn, true)
            cookieBtn.text = "登录中…"
            onCookieLogin(v)
        }
        cookiePanel.addView(cookieBtn, LinearLayout.LayoutParams(match, dp(48)).apply { topMargin = dp(12) })
        col.addView(cookiePanel, sideMargins())

        col.addView(View(this), match, dp(32))
        styleSegs(loginSegs, 0)
        return page
    }

    private fun saveQrToPictures() {
        val bitmap = currentQrBitmap
        if (bitmap == null) {
            toast("二维码尚未生成或已过期，请先刷新")
            return
        }
        var uri: Uri? = null
        try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "BiliDl-Login-${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/BiliDl")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("无法创建相册文件")
            val output = contentResolver.openOutputStream(uri)
                ?: throw IOException("无法写入相册文件")
            output.use {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) {
                    throw IOException("二维码图片编码失败")
                }
            }
            val published = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            if (contentResolver.update(uri, published, null, null) <= 0) {
                throw IOException("二维码已写入，但无法发布到相册")
            }
            toast("二维码已保存到相册 Pictures/BiliDl。登录后建议删除这张授权图片。")
        } catch (error: Exception) {
            uri?.let { runCatching { contentResolver.delete(it, null, null) } }
            toast(error.message ?: "保存二维码失败")
        }
    }

    private fun selectLoginSeg(i: Int) {
        val changed = activeLoginSegment != i
        activeLoginSegment = i
        if (i != 0) stopQrLogin()
        styleSegs(loginSegs, i)
        qrPanel.visibility = if (i == 0) View.VISIBLE else View.GONE
        cookiePanel.visibility = if (i == 1) View.VISIBLE else View.GONE
        if (i == 0 && changed) refreshQr()
    }

    private fun showLogin() {
        cookieErrTv.text = ""
        loginPage.visibility = View.VISIBLE
        selectLoginSeg(0)
    }

    private fun hideLogin() {
        stopQrLogin()
        activeLoginSegment = -1
        loginPage.visibility = View.GONE
    }

    private fun refreshQr() {
        currentQrBitmap = null
        currentQrLoginUrl = null
        currentQrLoginKey = null
        qrLoginLinkTv.isEnabled = false
        qrLoginLinkTv.alpha = 0.55f
        qrIv.setImageDrawable(null)
        qrOverlay.text = "加载中…"
        qrOverlay.visibility = View.VISIBLE
        setQrStatus("正在获取二维码…")
        onRequestQrCode()
    }

}
