package com.sxsbsxs.bilivdl.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collect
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

private val Pink = Color(0xFFFB7299)
private val Ink = Color(0xFF18181B)
private val Muted = Color(0xFF777780)
private val Line = Color(0xFFEDEDF0)
private val GuestAvatar = R.drawable.bili_miao_guest_avatar

@Composable
private fun BiliTheme(content: @Composable () -> Unit) = BiliVdlTheme(content)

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
    Column(Modifier.fillMaxSize().background(Color.White)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("首页", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { expanded.value = !expanded.value }) { Icon(Icons.Default.Search, "搜索", tint = Ink) }
            IconButton(onClick = { popular() }) { Icon(Icons.Default.Refresh, "刷新", tint = Ink) }
        }
        if (expanded.value) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, modifier = Modifier.weight(1f),
                    singleLine = true, placeholder = { Text("搜索视频或粘贴 B 站链接") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() })
                )
                IconButton(onClick = { search() }) { Icon(Icons.Default.Search, "开始搜索", tint = Pink) }
            }
        }
        if (loading && videos.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Pink) }
        } else if (error.isNotBlank() && videos.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Text(error, color = Muted) }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(164.dp), modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(videos, key = { if (it.aid > 0) it.aid else it.bvid }) { video ->
                    val cardShape = RoundedCornerShape(11.dp)
                    Column(
                        Modifier.fillMaxWidth().clip(cardShape).background(Color.White)
                            .border(1.dp, Line, cardShape)
                            .clickable { host.openVideo(video) }
                    ) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                            AsyncImage(
                                model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, video.cover),
                                contentDescription = video.title, modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop,
                                placeholder = painterResource(R.drawable.ic_video_placeholder),
                                error = painterResource(R.drawable.ic_video_placeholder)
                            )
                            if (video.duration.isNotBlank()) {
                                Surface(
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
                                    color = Color.Black.copy(alpha = 0.72f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(video.duration, Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                        color = Color.White, fontSize = 10.sp)
                                }
                            }
                        }
                        Column(Modifier.padding(horizontal = 9.dp, vertical = 8.dp)) {
                            Text(video.title, color = Ink, fontSize = 13.sp, lineHeight = 18.sp,
                                maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(7.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AsyncImage(
                                    model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, video.authorAvatarUrl),
                                    contentDescription = "UP主头像", modifier = Modifier.size(20.dp).clip(CircleShape),
                                    placeholder = painterResource(GuestAvatar), error = painterResource(GuestAvatar)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(video.author, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.weight(1f))
                                Text(video.play, color = Muted, fontSize = 10.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BiliDownloadsScreen(host: BiliVdlUiHost, version: Int) {
    var tasks by remember { mutableStateOf<List<BiliVdlDownloadTask>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("全部") }
    val main = remember { Handler(Looper.getMainLooper()) }

    fun refresh() {
        loading = true
        host.loadDownloadTasks { value -> main.post { tasks = value; loading = false } }
    }

    fun normalizedStatus(task: BiliVdlDownloadTask) = task.status.trim().lowercase()
    fun isActive(task: BiliVdlDownloadTask) =
        normalizedStatus(task) in setOf("downloading", "running", "queued", "waiting", "paused")
    fun statusLabel(task: BiliVdlDownloadTask) = when (normalizedStatus(task)) {
        "downloading", "running" -> "下载中"
        "queued", "waiting" -> "等待中"
        "paused" -> "已暂停"
        "failed" -> "失败"
        "completed" -> "已完成"
        else -> task.status.ifBlank { "未知状态" }
    }

    LaunchedEffect(version) { refresh() }

    val activeCount = tasks.count(::isActive)
    val completedCount = tasks.count { normalizedStatus(it) == "completed" }
    val failedCount = tasks.count { normalizedStatus(it) == "failed" }
    val visibleTasks = tasks.filter { task ->
        val matchesFilter = when (filter) {
            "进行中" -> isActive(task)
            "已完成" -> normalizedStatus(task) == "completed"
            "失败" -> normalizedStatus(task) == "failed"
            else -> true
        }
        val matchesQuery = query.isBlank() ||
            task.title.contains(query, ignoreCase = true) ||
            task.uploader.contains(query, ignoreCase = true)
        matchesFilter && matchesQuery
    }

    Column(Modifier.fillMaxSize().background(Color.White)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("下载", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = Ink)
                Text("$activeCount 个任务进行中 · 共 ${tasks.size} 个任务", color = Muted, fontSize = 12.sp)
            }
            IconButton(onClick = { refresh() }, enabled = !loading) {
                Icon(Icons.Default.Refresh, "刷新下载", tint = Ink)
            }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null, tint = Muted) },
            placeholder = { Text("搜索视频标题或 UP 主") },
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Pink,
                unfocusedBorderColor = Line,
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                cursorColor = Pink
            )
        )

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                "全部" to tasks.size,
                "进行中" to activeCount,
                "已完成" to completedCount,
                "失败" to failedCount
            ).forEach { (label, count) ->
                val selected = filter == label
                val chipShape = RoundedCornerShape(18.dp)
                Row(
                    Modifier.clip(chipShape)
                        .background(if (selected) Color(0xFFF4F5F7) else Color.White)
                        .border(1.dp, if (selected) Pink else Line, chipShape)
                        .clickable { filter = label }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(label, color = if (selected) Pink else Ink, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                    Text(count.toString(), color = Muted, fontSize = 11.sp)
                }
            }
        }

        when {
            loading && tasks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Pink)
            }
            visibleTasks.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.DownloadDone, null, tint = Muted, modifier = Modifier.size(42.dp))
                    Text(
                        when {
                            query.isNotBlank() -> "没有找到匹配的下载任务"
                            filter == "全部" -> "暂无下载任务"
                            else -> "这个分类暂时没有任务"
                        },
                        color = Ink, fontWeight = FontWeight.Medium
                    )
                    Text("解析 B 站视频后，任务会显示在这里", color = Muted, fontSize = 12.sp)
                    if (query.isNotBlank() || filter != "全部") {
                        TextButton(onClick = { query = ""; filter = "全部" }) { Text("清除筛选", color = Pink) }
                    }
                }
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visibleTasks, key = { it.id }) { task ->
                    val status = normalizedStatus(task)
                    val progress = task.progress.coerceIn(0, 100)
                    val shape = RoundedCornerShape(13.dp)
                    Column(
                        Modifier.fillMaxWidth().clip(shape).background(Color.White)
                            .border(1.dp, Line, shape).padding(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            AsyncImage(
                                model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, task.coverUrl),
                                contentDescription = task.title,
                                modifier = Modifier.size(108.dp, 62.dp).clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop,
                                placeholder = painterResource(R.drawable.ic_video_placeholder),
                                error = painterResource(R.drawable.ic_video_placeholder)
                            )
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(task.title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    listOf(task.quality, task.uploader).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "B 站视频" },
                                    color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(statusLabel(task), color = when (status) {
                                    "failed" -> Color(0xFFB3261E)
                                    "completed" -> Color(0xFF39745D)
                                    else -> Pink
                                }, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress / 100f,
                            Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                            color = if (status == "failed") Muted else Pink,
                            trackColor = Line
                        )
                        Spacer(Modifier.height(5.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("$progress%", color = Muted, fontSize = 11.sp)
                            if (task.sizeText.isNotBlank()) Text(" · ${task.sizeText}", color = Muted, fontSize = 11.sp)
                            if (task.detail.isNotBlank()) {
                                Text(" · ${task.detail}", color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.weight(1f))
                            when (status) {
                                "downloading", "running" -> IconButton(onClick = { host.pauseDownload(task.id); refresh() }) {
                                    Icon(Icons.Default.Pause, "暂停任务", tint = Ink)
                                }
                                "paused", "queued", "waiting" -> IconButton(onClick = { host.resumeDownload(task.id); refresh() }) {
                                    Icon(Icons.Default.PlayArrow, "继续任务", tint = Ink)
                                }
                                "failed" -> IconButton(onClick = { host.retryFailedDownloads(); refresh() }) {
                                    Icon(Icons.Default.Refresh, "重试失败任务", tint = Ink)
                                }
                                "completed" -> IconButton(onClick = { host.openDownloadedTask(task.id) }) {
                                    Icon(Icons.Default.PlayArrow, "播放视频", tint = Ink)
                                }
                            }
                            if (status == "completed") IconButton(onClick = { host.shareDownloadedTask(task.id) }) {
                                Icon(Icons.Default.Share, "分享视频", tint = Ink)
                            }
                            IconButton(onClick = { host.deleteDownload(task.id, false); refresh() }) {
                                Icon(Icons.Default.DeleteOutline, "删除任务记录", tint = Muted)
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

    Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())) {
        Text("设置", Modifier.padding(start = 20.dp, top = 18.dp, bottom = 14.dp), fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = Ink)

        BiliSettingsSection("B 站账号") {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AsyncImage(
                    model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, account.avatarUrl),
                    contentDescription = "账号头像",
                    modifier = Modifier.size(48.dp).clip(CircleShape),
                    placeholder = painterResource(GuestAvatar),
                    error = painterResource(GuestAvatar)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(account.name.ifBlank { "未登录" }, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (account.loggedIn) "已连接 B 站账号" else "基础解析和下载无需登录", color = Muted, fontSize = 11.sp)
                }
                IconButton(onClick = { if (account.loggedIn) host.openAccountCenter() else host.requestLogin() }) {
                    Icon(Icons.Default.Login, "登录或账号中心", tint = Ink)
                }
                IconButton(onClick = { host.loadAccount { main.post { account = it } } }) {
                    Icon(Icons.Default.Refresh, "刷新账号", tint = Ink)
                }
                if (account.loggedIn) IconButton(onClick = {
                    host.requestLogout()
                    account = BiliVdlAccount("未登录", "", false)
                }) {
                    Icon(Icons.Default.Logout, "退出登录", tint = Ink)
                }
            }
        }

        val current = settings
        if (current == null) {
            Text("正在读取设置…", Modifier.padding(horizontal = 20.dp, vertical = 14.dp), color = Muted, fontSize = 13.sp)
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
                BiliActionRow("下载位置", current.downloadPath, Icons.Default.FolderOpen) { host.chooseDownloadDirectory() }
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
                    BiliActionRow("自定义 CDN Host", current.downloadSourceHost.ifBlank { "设置 B 站 CDN 域名" }, Icons.Default.Dns) {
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
                BiliActionRow("视频文件名", current.videoNameTemplate, Icons.Default.Edit) {
                    templateValue = current.videoNameTemplate; templateDialog = "file_name_template_video"
                }
                BiliActionRow("音频文件名", current.audioNameTemplate, Icons.Default.Edit) {
                    templateValue = current.audioNameTemplate; templateDialog = "file_name_template_audio"
                }
                BiliActionRow("音视频合并文件名", current.mixedNameTemplate, Icons.Default.Edit) {
                    templateValue = current.mixedNameTemplate; templateDialog = "file_name_template_mixed"
                }
                Text("可用变量：{VideoName}、{PartName}、{BVID}、{UPName}、{Page}",
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = Muted, fontSize = 11.sp)
            }
        }

        BiliSettingsSection("应用") {
            BiliActionRow("弹幕显示设置", "调整弹幕显示效果", Icons.Default.Subtitles) { host.openDanmakuSettings() }
            BiliActionRow("清理临时缓存", "删除可重新生成的缓存文件", Icons.Default.DeleteSweep) { host.clearTemporaryCache() }
            BiliActionRow("检查更新", "获取 GitHub 最新 APK", Icons.Default.Update) { host.checkForUpdates() }
            BiliActionRow("GitHub 仓库", "查看源代码与版本记录", Icons.Default.Code) { host.openRepository() }
        }

        Text(
            "BiliDl · B 站视频发现、解析与下载工具",
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 24.dp),
            color = Muted, fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }

    if (templateDialog != null) {
        AlertDialog(
            onDismissRequest = { templateDialog = null },
            containerColor = Color.White,
            tonalElevation = 0.dp,
            title = { Text("编辑文件名模板", color = Ink) },
            text = {
                Column {
                    OutlinedTextField(
                        value = templateValue, onValueChange = { templateValue = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("模板") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Pink, unfocusedBorderColor = Line,
                            focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                            cursorColor = Pink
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
            dismissButton = {
                TextButton(onClick = { templateDialog = null }) { Text("取消", color = Ink) }
            }
        )
    }

    if (customHostDialog) {
        AlertDialog(
            onDismissRequest = { customHostDialog = false },
            containerColor = Color.White,
            tonalElevation = 0.dp,
            title = { Text("自定义 CDN Host", color = Ink) },
            text = {
                OutlinedTextField(
                    value = customHostValue,
                    onValueChange = { customHostValue = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("例如：upos-sz-mirrorali.bilivideo.com") },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Pink, unfocusedBorderColor = Line,
                        focusedContainerColor = Color.White, unfocusedContainerColor = Color.White,
                        cursorColor = Pink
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
            dismissButton = {
                TextButton(onClick = { customHostDialog = false }) { Text("取消", color = Ink) }
            }
        )
    }
}

@Composable
private fun BiliSettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 7.dp)) {
        Text(
            title,
            Modifier.padding(start = 4.dp, bottom = 7.dp),
            color = Muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        val cardShape = RoundedCornerShape(13.dp)
        Column(
            Modifier.fillMaxWidth().clip(cardShape).background(Color.White)
                .border(1.dp, Line, cardShape),
            content = content
        )
    }
}

@Composable
private fun BiliChoiceRow(label: String, selected: String, options: List<String>, onSelected: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().clickable { expanded = true }.padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Ink, fontSize = 14.sp)
        Text(selected, color = Muted, fontSize = 13.sp)
        Icon(Icons.Default.ChevronRight, null, tint = Muted, modifier = Modifier.padding(start = 6.dp).size(18.dp))
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, modifier = Modifier.background(Color.White), containerColor = Color.White, tonalElevation = 0.dp) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { expanded = false; onSelected(index) })
            }
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Line)
}

@Composable
private fun BiliSwitchRow(label: String, description: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = Ink, fontSize = 14.sp)
            Text(description, color = Muted, fontSize = 11.sp)
        }
        Switch(checked = checked, onCheckedChange = onChecked)
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Line)
}

@Composable
private fun BiliActionRow(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Muted)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = Ink, fontSize = 14.sp)
            Text(value, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Default.ChevronRight, null, tint = Muted, modifier = Modifier.size(18.dp))
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Line)
}
