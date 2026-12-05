package com.sxsbsxs.bilivdl.ui

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
private fun BiliTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = lightColorScheme(
        primary = Pink, onPrimary = Color.White, secondary = Pink,
        background = Color.White, surface = Color.White,
        onSurface = Ink, onBackground = Ink, outline = Line
    )) { Surface(Modifier.fillMaxSize(), color = Color.White, content = content) }
}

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
                    Column(Modifier.fillMaxWidth().clickable { host.openVideo(video) }) {
                        AsyncImage(video.cover, null, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)),
                            contentScale = ContentScale.Crop, placeholder = painterResource(R.drawable.ic_video_placeholder),
                            error = painterResource(R.drawable.ic_video_placeholder))
                        Spacer(Modifier.height(7.dp))
                        Text(video.title, color = Ink, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(video.authorAvatarUrl, null, Modifier.size(20.dp).clip(CircleShape),
                                placeholder = painterResource(GuestAvatar), error = painterResource(GuestAvatar))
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
    Column(Modifier.fillMaxSize().background(Color.White)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("下载", fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { refresh() }) { Icon(Icons.Default.Refresh, "刷新下载", tint = Ink) }
        }
        when {
            loading && tasks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Pink) }
            tasks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.PlayArrow, null, tint = Muted, modifier = Modifier.size(42.dp))
                    Text("暂无下载任务", color = Ink, fontWeight = FontWeight.Medium)
                    Text("解析视频后即可在这里管理下载", color = Muted, fontSize = 13.sp)
                }
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                items(tasks, key = { it.id }) { task ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(task.coverUrl, null, Modifier.size(104.dp, 60.dp).clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop, placeholder = painterResource(R.drawable.ic_video_placeholder),
                                error = painterResource(R.drawable.ic_video_placeholder))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(task.title, color = Ink, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(listOf(task.quality, task.uploader, task.detail.ifBlank { task.status }).filter { it.isNotBlank() }.joinToString(" · "),
                                    color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(task.progress.coerceIn(0, 100) / 100f, Modifier.fillMaxWidth().height(3.dp).clip(CircleShape), color = Pink, trackColor = Line)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(task.progress.coerceIn(0, 100).toString() + "%", color = Muted, fontSize = 11.sp)
                            if (task.sizeText.isNotBlank()) Text(" · " + task.sizeText, color = Muted, fontSize = 11.sp)
                            Spacer(Modifier.weight(1f))
                            when (task.status.lowercase()) {
                                "downloading", "running" -> IconButton(onClick = { host.pauseDownload(task.id); refresh() }) { Icon(Icons.Default.Pause, "暂停", tint = Ink) }
                                "paused", "queued", "waiting" -> IconButton(onClick = { host.resumeDownload(task.id); refresh() }) { Icon(Icons.Default.PlayArrow, "继续", tint = Ink) }
                                "failed" -> IconButton(onClick = { host.retryFailedDownloads(); refresh() }) { Icon(Icons.Default.Refresh, "重试", tint = Ink) }
                                "completed" -> IconButton(onClick = { host.openDownloadedTask(task.id) }) { Icon(Icons.Default.PlayArrow, "播放", tint = Ink) }
                            }
                            if (task.status == "completed") IconButton(onClick = { host.shareDownloadedTask(task.id) }) { Icon(Icons.Default.Share, "分享", tint = Ink) }
                            IconButton(onClick = { host.deleteDownload(task.id, false); refresh() }) { Icon(Icons.Default.Delete, "删除记录", tint = Muted) }
                        }
                    }
                    HorizontalDivider(color = Line)
                }
            }
        }
    }
}

@Composable
internal fun BiliProfileScreen(host: BiliVdlUiHost, version: Int) {
    var account by remember { mutableStateOf(BiliVdlAccount("未登录", "", false)) }
    var settings by remember { mutableStateOf<BiliVdlSettings?>(null) }
    var qualityMenu by remember { mutableStateOf(false) }
    var concurrencyMenu by remember { mutableStateOf(false) }
    val main = remember { Handler(Looper.getMainLooper()) }
    val qualities = listOf("自动（最高可用）", "1080P", "720P", "480P", "360P")
    val connections = listOf("1 连接", "2 连接", "3 连接", "5 连接", "8 连接（推荐）", "16 连接")
    LaunchedEffect(version) {
        host.loadAccount { main.post { account = it } }
        host.loadSettings { main.post { settings = it } }
    }
    Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())) {
        Text("我的", Modifier.padding(start = 20.dp, top = 18.dp, bottom = 14.dp), fontSize = 23.sp, fontWeight = FontWeight.SemiBold, color = Ink)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(account.avatarUrl, null, Modifier.size(54.dp).clip(CircleShape),
                placeholder = painterResource(GuestAvatar), error = painterResource(GuestAvatar))
            Spacer(Modifier.width(12.dp))
            Text(account.name.ifBlank { "未登录" }, Modifier.weight(1f), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = { if (account.loggedIn) host.openAccountCenter() else host.requestLogin() }) { Icon(Icons.Default.Login, "登录或账号中心", tint = Ink) }
            IconButton(onClick = { host.loadAccount { main.post { account = it } } }) { Icon(Icons.Default.Refresh, "刷新账号", tint = Ink) }
            if (account.loggedIn) IconButton(onClick = { host.requestLogout(); account = BiliVdlAccount("未登录", "", false) }) {
                Icon(Icons.Default.Logout, "退出登录", tint = Ink)
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), color = Line)
        Text("下载设置", Modifier.padding(start = 20.dp, top = 6.dp, bottom = 8.dp), color = Muted, fontSize = 12.sp)
        val current = settings
        if (current == null) {
            Text("正在读取设置…", Modifier.padding(horizontal = 20.dp, vertical = 14.dp), color = Muted, fontSize = 13.sp)
        } else {
            Row(Modifier.fillMaxWidth().clickable { qualityMenu = true }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("优先画质", Modifier.weight(1f), color = Ink, fontSize = 14.sp)
                Text(qualities.getOrElse(current.qualityIndex) { qualities[0] }, color = Muted, fontSize = 13.sp)
                DropdownMenu(qualityMenu, { qualityMenu = false }) {
                    qualities.forEachIndexed { index, label -> DropdownMenuItem(text = { Text(label) }, onClick = {
                        host.updateSetting("quality", index); settings = current.copy(qualityIndex = index); qualityMenu = false
                    }) }
                }
            }
            HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().clickable { concurrencyMenu = true }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("并发连接", Modifier.weight(1f), color = Ink, fontSize = 14.sp)
                Text(connections.getOrElse(current.concurrencyIndex) { connections[4] }, color = Muted, fontSize = 13.sp)
                DropdownMenu(concurrencyMenu, { concurrencyMenu = false }) {
                    connections.forEachIndexed { index, label -> DropdownMenuItem(text = { Text(label) }, onClick = {
                        host.updateSetting("concurrent", index); settings = current.copy(concurrencyIndex = index); concurrencyMenu = false
                    }) }
                }
            }
            HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("仅 Wi-Fi 下载", color = Ink, fontSize = 14.sp)
                    Text("使用移动数据时暂停自动下载", color = Muted, fontSize = 11.sp)
                }
                Switch(current.wifiOnly, onCheckedChange = {
                    host.updateSetting("wifi_only", it); settings = current.copy(wifiOnly = it)
                })
            }
            HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().clickable { host.chooseDownloadDirectory() }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.FolderOpen, null, tint = Muted)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("下载位置", color = Ink, fontSize = 14.sp)
                    Text(current.downloadPath, color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), color = Line)
        Text("应用", Modifier.padding(start = 20.dp, bottom = 8.dp), color = Muted, fontSize = 12.sp)
        Row(Modifier.fillMaxWidth().clickable { host.checkForUpdates() }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Update, null, tint = Ink); Spacer(Modifier.width(12.dp)); Text("检查更新", color = Ink, fontSize = 14.sp)
        }
        Row(Modifier.fillMaxWidth().clickable { host.openRepository() }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Code, null, tint = Ink); Spacer(Modifier.width(12.dp)); Text("GitHub 仓库", color = Ink, fontSize = 14.sp)
        }
        Text("BiliDl · B 站视频下载工具", Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 24.dp),
            color = Muted, fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
