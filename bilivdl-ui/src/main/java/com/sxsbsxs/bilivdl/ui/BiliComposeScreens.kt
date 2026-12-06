@file:Suppress("DEPRECATION")

package com.sxsbsxs.bilivdl.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.happycola233.bilitools.ui.haptics.rememberAppHaptics

private val Pink = Color(0xFFFB7299)
private val Ink = Color(0xFF18181B)
private val Muted = Color(0xFF777780)
private val Line = Color(0xFFEDEDF0)
private val GuestAvatar = R.drawable.bili_miao_guest_avatar

@Composable
private fun BiliTheme(content: @Composable () -> Unit) = BiliVdlTheme(content)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
internal fun BiliHomeScreen(host: BiliVdlUiHost, expanded: MutableState<Boolean>, version: Int) {
    var videos by remember { mutableStateOf<List<BiliVdlVideo>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(1) }
    var searchMode by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(true) }
    var requestToken by remember { mutableStateOf(0) }
    val gridState = rememberLazyGridState()
    val main = remember { Handler(Looper.getMainLooper()) }
    fun popular(reset: Boolean = true) {
        if (loading && !reset) return
        val nextPage = if (reset) 1 else page + 1
        if (reset) {
            videos = emptyList()
            searchMode = false
            hasMore = true
        }
        page = nextPage
        loading = true
        error = ""
        val token = ++requestToken
        host.loadPopular(nextPage) { result -> main.post {
            if (token != requestToken) return@post
            result.onSuccess {
                videos = if (reset) it else videos + it
                hasMore = it.size >= 20
            }.onFailure { error = it.message ?: "加载失败"; hasMore = false }
            loading = false
        } }
    }
    fun search(reset: Boolean = true) {
        val value = query.trim()
        if (value.isEmpty() || (loading && !reset)) return
        val nextPage = if (reset) 1 else page + 1
        if (reset) {
            videos = emptyList()
            searchMode = true
            hasMore = true
            host.saveSearchHistory(value)
        }
        page = nextPage
        loading = true
        error = ""
        val token = ++requestToken
        host.searchVideos(value, nextPage, "all", "totalrank", 0) { result -> main.post {
            if (token != requestToken) return@post
            result.onSuccess {
                videos = if (reset) it else videos + it
                hasMore = it.size >= 20
            }.onFailure { error = it.message ?: "搜索失败"; hasMore = false }
            loading = false
        } }
    }
    fun loadMore() {
        if (loading || !hasMore || videos.isEmpty()) return
        if (searchMode) search(reset = false) else popular(reset = false)
    }
    LaunchedEffect(version) { popular() }
    LaunchedEffect(gridState, videos.size, hasMore, loading, searchMode) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { lastVisible ->
                if (videos.isNotEmpty() && hasMore && !loading && lastVisible >= videos.size - 4) {
                    loadMore()
                }
            }
    }
    Column(Modifier.fillMaxSize().background(Color(0xFFF6F7F9))) {
        Row(
            Modifier.fillMaxWidth().height(58.dp).background(Color.White)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("首页", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = Ink)
            Row(
                Modifier.weight(1f).height(36.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFFF3F4F6))
                    .clickable(indication = rememberRipple(bounded = true, color = Pink), interactionSource = remember { MutableInteractionSource() }) { expanded.value = true }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BiliVdlIcon(
                    R.drawable.bt_ic_search_24,
                    "搜索",
                    tint = Muted,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    "搜索视频、UP主或粘贴链接",
                    color = Muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        HorizontalDivider(color = Line)
        AnimatedVisibility(visible = expanded.value, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    placeholder = { Text("搜索视频或粘贴 B 站链接", fontSize = 13.sp) },
                    leadingIcon = {
                        BiliVdlIcon(
                            R.drawable.bt_ic_search_24,
                            null,
                            tint = Muted,
                            modifier = Modifier.size(19.dp)
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Pink,
                        unfocusedBorderColor = Line,
                        focusedContainerColor = Color.White,
                        unfocusedContainerColor = Color.White,
                        cursorColor = Pink
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() })
                )
                IconButton(onClick = { search() }) {
                    BiliVdlIcon(R.drawable.bt_ic_search_24, "开始搜索", tint = Pink)
                }
                IconButton(onClick = { expanded.value = false }) {
                    Icon(Icons.Default.Close, contentDescription = "收起搜索", tint = Muted)
                }
            }
        }
        val pullRefreshState = rememberPullRefreshState(
            refreshing = loading,
            onRefresh = { if (searchMode) search() else popular() }
        )
        Box(Modifier.fillMaxSize().pullRefresh(pullRefreshState)) {
            if (loading && videos.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(color = Pink, strokeWidth = 2.5.dp)
                        Text("正在加载视频", color = Muted, fontSize = 13.sp)
                    }
                }
            } else if (error.isNotBlank() && videos.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.CloudOff, null, tint = Muted, modifier = Modifier.size(36.dp))
                        Text("加载失败", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(error, color = Muted, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        TextButton(onClick = { if (searchMode) search() else popular() }) {
                            Text("重新加载", color = Pink, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else if (videos.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.VideoLibrary, null, tint = Muted, modifier = Modifier.size(38.dp))
                        Text(if (searchMode) "没有找到相关视频" else "暂时没有推荐内容", color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (searchMode) "试试更短的关键词，或检查视频链接" else "稍后刷新再试", color = Muted, fontSize = 12.sp)
                        TextButton(onClick = { if (searchMode) search() else popular() }) {
                            Text("刷新", color = Pink, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(150.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(
                        videos,
                        key = { _, video -> if (video.aid > 0) video.aid else video.bvid },
                        span = { index, _ ->
                            if (index == 0) GridItemSpan(maxLineSpan) else GridItemSpan(1)
                        }
                    ) { index, video ->
                        val cardShape = RoundedCornerShape(12.dp)
                        val cardInteraction = remember(video.aid, video.bvid) { MutableInteractionSource() }
                        val haptics = rememberAppHaptics()
                        val cardModifier = Modifier.fillMaxWidth()
                            .clip(cardShape).background(Color.White)
                            .border(1.dp, Color(0xFFEEF0F3), cardShape)
                            .biliPressFeedback(cardInteraction, cardShape)
                            .clickable(
                                interactionSource = cardInteraction,
                                indication = rememberRipple(bounded = true, color = Pink)
                            ) {
                                haptics.tap()
                                host.openVideo(video)
                            }
                        if (index == 0) {
                            // Featured item: landscape thumbnail + compact metadata.
                            // This uses the existing first feed item, not a new content source.
                            Row(
                                cardModifier.padding(9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    Modifier.width(144.dp).aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(8.dp))
                                ) {
                                    AsyncImage(
                                        model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, video.cover),
                                        contentDescription = video.title,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                        placeholder = painterResource(R.drawable.ic_video_placeholder),
                                        error = painterResource(R.drawable.ic_video_placeholder)
                                    )
                                    if (video.duration.isNotBlank()) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp),
                                            color = Color.Black.copy(alpha = 0.76f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                video.duration,
                                                Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(11.dp))
                                Column(
                                    Modifier.weight(1f),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        video.title,
                                        color = Ink,
                                        fontSize = 14.sp,
                                        lineHeight = 19.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(9.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        AsyncImage(
                                            model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, video.authorAvatarUrl),
                                            contentDescription = "UP主头像",
                                            modifier = Modifier.size(17.dp).clip(CircleShape),
                                            placeholder = painterResource(GuestAvatar),
                                            error = painterResource(GuestAvatar)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            video.author,
                                            Modifier.weight(1f),
                                            color = Muted,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (video.kindLabel == "视频" && video.play.isNotBlank()) {
                                        Row(
                                            Modifier.padding(top = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Default.PlayArrow,
                                                contentDescription = "播放量",
                                                tint = Muted,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                video.play,
                                                Modifier.padding(start = 2.dp),
                                                color = Muted,
                                                fontSize = 10.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Column(cardModifier) {
                                Box(
                                    Modifier.fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                                ) {
                                    AsyncImage(
                                        model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, video.cover),
                                        contentDescription = video.title,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop,
                                        placeholder = painterResource(R.drawable.ic_video_placeholder),
                                        error = painterResource(R.drawable.ic_video_placeholder)
                                    )
                                    if (video.duration.isNotBlank()) {
                                        Surface(
                                            modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                                            color = Color.Black.copy(alpha = 0.76f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                video.duration,
                                                Modifier.padding(horizontal = 5.dp, vertical = 3.dp),
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 9.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        video.title,
                                        Modifier.fillMaxWidth(),
                                        color = Ink,
                                        fontSize = 14.sp,
                                        lineHeight = 19.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 2,
                                        minLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 7.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        AsyncImage(
                                            model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, video.authorAvatarUrl),
                                            contentDescription = "UP主头像",
                                            modifier = Modifier.size(17.dp).clip(CircleShape),
                                            placeholder = painterResource(GuestAvatar),
                                            error = painterResource(GuestAvatar)
                                        )
                                        Spacer(Modifier.width(5.dp))
                                        Text(
                                            video.author,
                                            Modifier.weight(1f),
                                            color = Muted,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (video.kindLabel == "视频" && video.play.isNotBlank()) {
                                            Icon(
                                                Icons.Default.PlayArrow,
                                                contentDescription = "播放量",
                                                tint = Muted,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                video.play,
                                                Modifier.padding(start = 1.dp),
                                                color = Muted,
                                                fontSize = 10.sp,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            PullRefreshIndicator(
                refreshing = loading,
                state = pullRefreshState,
                modifier = Modifier.align(Alignment.TopCenter),
                backgroundColor = Color.White,
                contentColor = Pink
            )
        }
    }
}

@Composable
internal fun BiliDownloadsScreen(host: BiliVdlUiHost, version: Int) {
    var tasks by remember { mutableStateOf<List<BiliVdlDownloadTask>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val main = remember { Handler(Looper.getMainLooper()) }
    fun refresh() {
        loading = true
        host.loadDownloadTasks { value -> main.post { tasks = value; loading = false } }
    }
    LaunchedEffect(version) { refresh() }
    Column(Modifier.fillMaxSize().background(Color(0xFFF6F7F9))) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).background(Color.White)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("下载", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { refresh() }) {
                BiliVdlIcon(R.drawable.bt_ic_refresh_24, "刷新下载", tint = Muted, modifier = Modifier.size(22.dp))
            }
        }
        HorizontalDivider(color = Line)
        when {
            loading && tasks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Pink) }
            tasks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    BiliVdlIcon(R.drawable.bt_ic_play_arrow_24, null, tint = Muted, modifier = Modifier.size(42.dp))
                    Text("暂无下载任务", color = Ink, fontWeight = FontWeight.Medium)
                    Text("解析视频后即可在这里管理下载", color = Muted, fontSize = 13.sp)
                }
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(tasks, key = { it.id }) { task ->
                    val statusLabel = when (task.status.lowercase()) {
                        "downloading", "running" -> "下载中"
                        "paused" -> "已暂停"
                        "queued", "waiting" -> "排队中"
                        "failed" -> "失败"
                        "completed" -> "已完成"
                        "cancelled", "canceled" -> "已取消"
                        else -> task.status.ifBlank { "等待中" }
                    }
                    val statusColor = when (task.status.lowercase()) {
                        "downloading", "running" -> Pink
                        "completed" -> Color(0xFF26845E)
                        "failed" -> Color(0xFFCE4B55)
                        "paused" -> Color(0xFF8A6A31)
                        else -> Muted
                    }
                    val statusBackground = when (task.status.lowercase()) {
                        "downloading", "running" -> Color(0xFFFFF1F5)
                        "completed" -> Color(0xFFEDF8F2)
                        "failed" -> Color(0xFFFFF0F1)
                        "paused" -> Color(0xFFFFF7E8)
                        else -> Color(0xFFF1F2F4)
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = Color.White,
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Line)
                    ) {
                    Column(Modifier.fillMaxWidth().animateContentSize().padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.width(116.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(9.dp))
                            ) {
                                AsyncImage(
                                    model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, task.coverUrl),
                                    contentDescription = task.title,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                    placeholder = painterResource(R.drawable.ic_video_placeholder),
                                    error = painterResource(R.drawable.ic_video_placeholder)
                                )
                                if (task.durationSeconds > 0) {
                                    val durationMinutes = task.durationSeconds / 60
                                    val durationRemainder = task.durationSeconds % 60
                                    Text(
                                        String.format(java.util.Locale.US, "%d:%02d", durationMinutes, durationRemainder),
                                        Modifier.align(Alignment.BottomEnd)
                                            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(topStart = 5.dp))
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    task.title,
                                    color = Ink,
                                    fontSize = 14.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Surface(
                                        shape = RoundedCornerShape(5.dp),
                                        color = statusBackground
                                    ) {
                                        Text(
                                            statusLabel,
                                            Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                            color = statusColor,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        listOf(task.quality, task.uploader, task.detail)
                                            .filter { it.isNotBlank() }.joinToString(" · "),
                                        color = Muted,
                                        fontSize = 11.sp,
                                        maxLines = 2,
                                        lineHeight = 14.sp,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { task.progress.coerceIn(0, 100) / 100f },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                            color = Pink,
                            trackColor = Color(0xFFF0F1F3),
                            strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                task.progress.coerceIn(0, 100).toString() + "%",
                                color = if (task.status.equals("completed", true)) Color(0xFF26845E) else Pink,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (task.sizeText.isNotBlank()) {
                                Text("  ·  " + task.sizeText, color = Muted, fontSize = 11.sp)
                            }
                            Spacer(Modifier.weight(1f))
                            when (task.status.lowercase()) {
                                "downloading", "running" -> IconButton(onClick = { host.pauseDownload(task.id); refresh() }) { BiliVdlIcon(R.drawable.bt_ic_pause_24, "暂停", tint = Ink) }
                                "paused", "queued", "waiting" -> IconButton(onClick = { host.resumeDownload(task.id); refresh() }) { BiliVdlIcon(R.drawable.bt_ic_play_arrow_24, "继续", tint = Ink) }
                                "failed" -> IconButton(onClick = { host.retryFailedDownloads(); refresh() }) { BiliVdlIcon(R.drawable.bt_ic_retry_24, "重试", tint = Ink) }
                                "completed" -> IconButton(onClick = { host.openDownloadedTask(task.id) }) { BiliVdlIcon(R.drawable.bt_ic_play_arrow_24, "播放", tint = Ink) }
                            }
                            if (task.status == "completed") IconButton(onClick = { host.shareDownloadedTask(task.id) }) { BiliVdlIcon(R.drawable.bt_ic_share_24, "分享", tint = Ink) }
                            IconButton(onClick = { host.deleteDownload(task.id, false); refresh() }) { BiliVdlIcon(R.drawable.bt_ic_delete_outline_rounded_24, "删除记录", tint = Muted) }
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BiliProfileScreen(host: BiliVdlUiHost, version: Int) {
    var account by remember { mutableStateOf(BiliVdlAccount("未登录", "", false)) }
    var settings by remember { mutableStateOf<BiliVdlSettings?>(null) }
    var templateDialog by remember { mutableStateOf<String?>(null) }
    var templateValue by remember { mutableStateOf("") }
    var customHostDialog by remember { mutableStateOf(false) }
    var customHostValue by remember { mutableStateOf("") }
    val main = remember { Handler(Looper.getMainLooper()) }
    val qualities = listOf("自动（最高可用）", "1080P", "720P", "480P", "360P")
    val connections = listOf("1 连接", "2 连接", "3 连接", "5 连接", "8 连接（推荐）", "16 连接")
    LaunchedEffect(version) {
        host.loadAccount { main.post { account = it } }
        host.loadSettings { main.post { settings = it } }
    }
    Column(Modifier.fillMaxSize().background(Color(0xFFF6F7F9)).verticalScroll(rememberScrollState())) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).background(Color.White)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("我的", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        }
        HorizontalDivider(color = Line)
        Spacer(Modifier.height(14.dp))
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            shape = RoundedCornerShape(20.dp),
            color = Color.White,
            border = androidx.compose.foundation.BorderStroke(1.dp, Line)
        ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, account.avatarUrl), contentDescription = "账号头像", modifier = Modifier.size(60.dp).clip(CircleShape).border(1.dp, Line, CircleShape),
                placeholder = painterResource(GuestAvatar), error = painterResource(GuestAvatar))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(account.name.ifBlank { "未登录" }, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (account.loggedIn) "Bilibili 账号已登录" else "未登录", color = Muted, fontSize = 12.sp)
            }
            IconButton(onClick = { if (account.loggedIn) host.openAccountCenter() else host.requestLogin() }) { BiliVdlIcon(R.drawable.bt_ic_account_circle_24, "登录或账号中心", tint = Ink) }
            IconButton(onClick = { host.loadAccount { main.post { account = it } } }) { BiliVdlIcon(R.drawable.bt_ic_refresh_24, "刷新账号", tint = Ink) }
            if (account.loggedIn) IconButton(onClick = { host.requestLogout(); account = BiliVdlAccount("未登录", "", false) }) {
                BiliVdlIcon(R.drawable.bt_ic_logout_24, "退出登录", tint = Ink)
            }
        }
        }
        Spacer(Modifier.height(18.dp))
        val current = settings
        if (current == null) {
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                border = androidx.compose.foundation.BorderStroke(1.dp, Line)
            ) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = Pink, strokeWidth = 2.dp)
                    Text("正在读取设置…", Modifier.padding(start = 12.dp), color = Muted, fontSize = 13.sp)
                }
            }
        } else {
            BiliSettingsSection("下载设置") {
            BiliChoiceRow("优先画质", qualities.getOrElse(current.qualityIndex) { qualities[0] }, qualities) {
                host.updateSetting("quality", it); settings = current.copy(qualityIndex = it)
            }
            BiliChoiceRow("并发连接", connections.getOrElse(current.concurrencyIndex) { connections[4] }, connections) {
                host.updateSetting("concurrent", it); settings = current.copy(concurrencyIndex = it)
            }
            BiliSwitchRow("仅 Wi-Fi 下载", "使用移动数据时暂停自动下载", current.wifiOnly) {
                host.updateSetting("wifi_only", it); settings = current.copy(wifiOnly = it)
            }
            BiliActionRow("下载位置", current.downloadPath, R.drawable.bt_ic_folder_24) { host.chooseDownloadDirectory() }

            }
            BiliSettingsSection("下载行为") {
            BiliChoiceRow("批量画质不一致时", listOf("按最高可用画质", "按所选画质", "跳过不符合的视频").getOrElse(current.batchQualityMismatchIndex) { "按最高可用画质" },
                listOf("按最高可用画质", "按所选画质", "跳过不符合的视频")) {
                host.updateSetting("batch_quality_mismatch", it); settings = current.copy(batchQualityMismatchIndex = it)
            }
            BiliChoiceRow("下载线路", listOf("默认线路", "自动测速选择", "自定义 CDN").getOrElse(current.downloadSourceMode) { "自动测速选择" },
                listOf("默认线路", "自动测速选择", "自定义 CDN")) {
                host.updateSetting("download_source_mode", it); settings = current.copy(downloadSourceMode = it)
            }
            if (current.downloadSourceMode == 2) {
                BiliActionRow("自定义 CDN Host", current.downloadSourceHost.ifBlank { "设置 B 站 CDN 域名" }, R.drawable.bt_ic_cell_tower_24) {
                    customHostValue = current.downloadSourceHost
                    customHostDialog = true
                }
            }
            if (current.downloadSourceMode == 2 && current.downloadSourcePresets.isNotEmpty()) {
                BiliChoiceRow("常用 CDN", current.downloadSourceHost, current.downloadSourcePresets) {
                    val preset = current.downloadSourcePresets.getOrNull(it) ?: return@BiliChoiceRow
                    host.updateSetting("download_source_custom_host", preset)
                    settings = current.copy(downloadSourceHost = preset)
                }
            }
            BiliSwitchRow("自动刷新失效链接", "下载地址过期时重新获取", current.autoRefreshExpiredUrls) {
                host.updateSetting("auto_refresh_expired_urls", it); settings = current.copy(autoRefreshExpiredUrls = it)
            }
            BiliChoiceRow("失败重试次数", "${current.downloadRetryCount} 次", listOf("0 次", "1 次", "3 次", "5 次")) {
                val count = listOf(0, 1, 3, 5)[it]
                host.updateSetting("download_retry_count", count); settings = current.copy(downloadRetryCount = count)
            }
            BiliChoiceRow("视频编码偏好", listOf("自动（兼容优先）", "AVC / H.264", "HEVC / H.265", "AV1").getOrElse(current.preferredVideoCodecIndex) { "自动（兼容优先）" },
                listOf("自动（兼容优先）", "AVC / H.264", "HEVC / H.265", "AV1")) {
                host.updateSetting("preferred_video_codec", it); settings = current.copy(preferredVideoCodecIndex = it)
            }
            BiliChoiceRow("同名文件处理", listOf("自动添加序号", "保留原文件名").getOrElse(current.duplicateFilePolicyIndex) { "自动添加序号" },
                listOf("自动添加序号", "保留原文件名")) {
                host.updateSetting("duplicate_file_policy", it); settings = current.copy(duplicateFilePolicyIndex = it)
            }

            }
            BiliSettingsSection("下载内容") {
            BiliSwitchRow("默认下载封面", "将视频封面保存为独立文件", current.defaultDownloadCover) {
                host.updateSetting("default_download_cover", it); settings = current.copy(defaultDownloadCover = it)
            }
            BiliSwitchRow("默认下载弹幕", "同时保存弹幕文件", current.defaultDownloadDanmaku) {
                host.updateSetting("default_download_danmaku", it); settings = current.copy(defaultDownloadDanmaku = it)
            }
            BiliSwitchRow("默认下载字幕", "同时保存可用字幕", current.defaultDownloadSubtitles) {
                host.updateSetting("default_download_subtitles", it); settings = current.copy(defaultDownloadSubtitles = it)
            }
            BiliChoiceRow("MP4 输出扩展名", current.mp4OutputExtension, listOf("mp4", "m4v", "mpeg4")) {
                val ext = listOf("mp4", "m4v", "mpeg4")[it]
                host.updateSetting("mp4_output_extension", ext); settings = current.copy(mp4OutputExtension = ext)
            }
            BiliChoiceRow("FLV 输出扩展名", current.flvOutputExtension, listOf("flv", "blv", "hlv")) {
                val ext = listOf("flv", "blv", "hlv")[it]
                host.updateSetting("flv_output_extension", ext); settings = current.copy(flvOutputExtension = ext)
            }

            }
            BiliSettingsSection("文件命名") {
            BiliActionRow("视频文件名", current.videoNameTemplate, R.drawable.bt_ic_style_24) {
                templateValue = current.videoNameTemplate; templateDialog = "file_name_template_video"
            }
            BiliActionRow("音频文件名", current.audioNameTemplate, R.drawable.bt_ic_style_24) {
                templateValue = current.audioNameTemplate; templateDialog = "file_name_template_audio"
            }
            BiliActionRow("音视频合并文件名", current.mixedNameTemplate, R.drawable.bt_ic_style_24) {
                templateValue = current.mixedNameTemplate; templateDialog = "file_name_template_mixed"
            }
            Text("可用变量：{VideoName}、{PartName}、{BVID}、{UPName}、{Page}",
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = Muted, fontSize = 11.sp)
            }
        }
        BiliSettingsSection("应用") {
            BiliActionRow("弹幕显示设置", "调整弹幕显示效果", R.drawable.bt_ic_subtitles_24) { host.openDanmakuSettings() }
            BiliActionRow("清理临时缓存", "删除可重新生成的缓存文件", R.drawable.bt_ic_delete_sweep_24) { host.clearTemporaryCache() }
            BiliActionRow("检查更新", "获取 GitHub 最新 APK", R.drawable.bt_ic_update_24) { host.checkForUpdates() }
            BiliActionRow("GitHub 仓库", "查看源代码与版本记录", R.drawable.bt_ic_code_24) { host.openRepository() }
        }
        Text("BiliDl · B 站视频下载工具", Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 28.dp),
            color = Muted, fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
    if (templateDialog != null) {
        BiliVdlAlertDialog(
            onDismissRequest = { templateDialog = null },
            title = { Text("编辑文件名模板", color = Ink) },
            text = {
                Column {
                    OutlinedTextField(
                        value = templateValue, onValueChange = { templateValue = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        shape = RoundedCornerShape(12.dp), label = { Text("模板") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Pink, unfocusedBorderColor = Line,
                            cursorColor = Pink, focusedContainerColor = Color(0xFFFAFAFB),
                            unfocusedContainerColor = Color(0xFFFAFAFB)
                        )
                    )
                    Text("支持变量：{VideoName}、{PartName}、{BVID}、{UPName}、{Page}",
                        color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val key = templateDialog ?: return@TextButton
                    host.updateSetting(key, templateValue)
                    settings = when (key) {
                        "file_name_template_video" -> settings?.copy(videoNameTemplate = templateValue)
                        "file_name_template_audio" -> settings?.copy(audioNameTemplate = templateValue)
                        else -> settings?.copy(mixedNameTemplate = templateValue)
                    }
                    templateDialog = null
                }) { Text("保存", color = Pink) }
            },
            dismissButton = { TextButton(onClick = { templateDialog = null }) { Text("取消", color = Ink) }
            }
        )
    }
    if (customHostDialog) {
        BiliVdlAlertDialog(
            onDismissRequest = { customHostDialog = false },
            title = { Text("自定义 CDN Host", color = Ink) },
            text = {
                OutlinedTextField(
                    value = customHostValue,
                    onValueChange = { customHostValue = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("例如：upos-sz-mirrorali.bilivideo.com") },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Pink, unfocusedBorderColor = Line,
                        cursorColor = Pink, focusedContainerColor = Color(0xFFFAFAFB),
                        unfocusedContainerColor = Color(0xFFFAFAFB)
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val hostValue = customHostValue.trim()
                    host.updateSetting("download_source_custom_host", hostValue)
                    settings = settings?.copy(downloadSourceHost = hostValue)
                    customHostDialog = false
                }) { Text("保存", color = Pink) }
            },
            dismissButton = { TextButton(onClick = { customHostDialog = false }) { Text("取消", color = Ink) } }
        )
    }
}

@Composable
private fun BiliSettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            title,
            Modifier.padding(start = 4.dp),
            color = Ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            border = androidx.compose.foundation.BorderStroke(1.dp, Line)
        ) {
            Column(content = content)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BiliChoiceRow(label: String, selected: String, options: List<String>, onSelected: (Int) -> Unit) {
    var sheetVisible by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()

    Row(
        Modifier.fillMaxWidth()
            .biliPressFeedback(interactionSource, RoundedCornerShape(12.dp))
            .clickable(interactionSource = interactionSource, indication = null) {
                haptics.tap()
                sheetVisible = true
            }
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, Modifier.weight(1f), color = Ink, fontSize = 14.sp)
        Text(selected, color = Muted, fontSize = 13.sp, maxLines = 1)
        BiliVdlIcon(
            R.drawable.bt_ic_chevron_right_24,
            null,
            tint = Muted,
            modifier = Modifier.padding(start = 6.dp).size(18.dp)
        )
    }
    HorizontalDivider(color = Line)

    if (sheetVisible) {
        ModalBottomSheet(
            onDismissRequest = { sheetVisible = false },
            sheetState = sheetState,
            containerColor = Color.White,
            contentColor = Ink,
            tonalElevation = 0.dp,
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = Line)
            }
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            ) {
                Text(
                    label,
                    color = Ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 5.dp)
                )
                Text(
                    "当前：$selected",
                    color = Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 4.dp, bottom = 12.dp)
                )
                options.forEachIndexed { index, option ->
                    val isSelected = option == selected
                    val optionInteraction = remember(index) { MutableInteractionSource() }
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .biliPressFeedback(optionInteraction, RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = optionInteraction,
                                indication = null
                            ) {
                                haptics.tap()
                                scope.launch {
                                    sheetState.hide()
                                    sheetVisible = false
                                    onSelected(index)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            option,
                            Modifier.weight(1f),
                            color = if (isSelected) Pink else Ink,
                            fontSize = 14.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        if (isSelected) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = "当前选项",
                                tint = Pink,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BiliSwitchRow(label: String, description: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()
    Row(
        Modifier.fillMaxWidth()
            .biliPressFeedback(interactionSource, RoundedCornerShape(12.dp))
            .clickable(interactionSource = interactionSource, indication = null) {
                haptics.tap()
                onChecked(!checked)
            }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(description, color = Muted, fontSize = 11.sp, lineHeight = 16.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = {
                haptics.tap()
                onChecked(it)
            },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Pink,
                checkedBorderColor = Pink,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFFE8E8EB),
                uncheckedBorderColor = Color(0xFFD5D5DA)
            )
        )
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Line)
}

@Composable
private fun BiliActionRow(label: String, value: String, iconRes: Int, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()
    Row(Modifier.fillMaxWidth().biliPressFeedback(interactionSource, RoundedCornerShape(12.dp))
        .clickable(interactionSource = interactionSource, indication = null) { haptics.tap(); onClick() }
        .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BiliVdlIcon(iconRes, null, tint = Muted)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = Ink, fontSize = 14.sp)
            Text(value, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BiliVdlIcon(R.drawable.bt_ic_chevron_right_24, null, tint = Muted, modifier = Modifier.size(18.dp))
    }
    HorizontalDivider(color = Line)
}
