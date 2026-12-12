package com.sxsbsxs.bilivdl.ui

import android.os.Handler
import androidx.activity.compose.BackHandler
import android.os.Looper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ripple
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.happycola233.bilitools.ui.haptics.rememberAppHaptics
import com.happycola233.bilitools.ui.theme.AppSurfaces
import com.happycola233.bilitools.ui.theme.animateSegmentShape

private val Pink: Color
    @Composable
    get() = MaterialTheme.colorScheme.primary
private val Ink: Color
    @Composable
    get() = MaterialTheme.colorScheme.onSurface
private val Muted: Color
    @Composable
    get() = MaterialTheme.colorScheme.onSurfaceVariant
private val Line: Color
    @Composable
    get() = MaterialTheme.colorScheme.outlineVariant
private val CardBg: Color
    @Composable
    get() = MaterialTheme.colorScheme.surface
private val GuestAvatar = R.drawable.bili_miao_guest_avatar

private data class HomeCategory(val key: String, val label: String)
private val homeCategories = listOf(
    HomeCategory("all", "综合"),
    HomeCategory("video", "视频"),
    HomeCategory("media_bangumi", "番剧"),
    HomeCategory("media_ft", "影视"),
    HomeCategory("bili_user", "用户")
)

@Composable
private fun BiliTheme(content: @Composable () -> Unit) = BiliVdlTheme(content)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
internal fun BiliHomeScreen(
    host: BiliVdlUiHost,
    expanded: MutableState<Boolean>,
    version: Int,
    pendingSharedLink: String?,
    onSharedLinkConsumed: () -> Unit
) {
    var videos by remember { mutableStateOf<List<BiliVdlVideo>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var page by remember { mutableStateOf(1) }
    var searchMode by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(true) }
    var requestToken by remember { mutableStateOf(0) }
    var category by remember { mutableStateOf("all") }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val main = remember { Handler(Looper.getMainLooper()) }
    fun popular(reset: Boolean = true) {
        if (loading && !reset) return
        val nextPage = if (reset) 1 else page + 1
        if (reset) {
            videos = emptyList()
            searchMode = false
            hasMore = true
            scope.launch { listState.scrollToItem(0) }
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
    fun exitSearch() {
        query = ""
        category = "all"
        popular()
    }
    fun search(reset: Boolean = true) {
        val value = query.trim()
        if (value.isEmpty() || (loading && !reset)) return
        val nextPage = if (reset) 1 else page + 1
        if (reset) {
            videos = emptyList()
            searchMode = true
            hasMore = true
            scope.launch { listState.scrollToItem(0) }
            host.saveSearchHistory(value)
        }
        page = nextPage
        loading = true
        error = ""
        val token = ++requestToken
        host.searchVideos(value, nextPage, category, "totalrank", 0) { result -> main.post {
            if (token != requestToken) return@post
            result.onSuccess {
                videos = if (reset) it else videos + it
                hasMore = it.size >= 20
            }.onFailure { error = it.message ?: "搜索失败"; hasMore = false }
            loading = false
        } }
    }
    fun selectCategory(key: String) {
        if (category == key) return
        category = key
        if (searchMode) {
            scope.launch { listState.scrollToItem(0) }
            search()
        }
    }
    LaunchedEffect(pendingSharedLink) {
        val shared = pendingSharedLink?.trim().orEmpty()
        if (shared.isNotEmpty()) {
            query = shared
            search()
            onSharedLinkConsumed()
        }
    }
    fun loadMore() {
        if (loading || !hasMore || videos.isEmpty()) return
        if (searchMode) search(reset = false) else popular(reset = false)
    }
    BackHandler(enabled = searchMode) { exitSearch() }
    LaunchedEffect(version) { popular() }
    LaunchedEffect(listState, videos.size, hasMore, loading, searchMode) {
        snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: 0) to info.totalItemsCount
        }.collect { (lastVisible, totalItems) ->
            if (videos.isNotEmpty() && hasMore && !loading && lastVisible >= totalItems - 4) {
                loadMore()
            }
        }
    }
    Column(Modifier.fillMaxSize().background(AppSurfaces.pageContainerColor)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (searchMode) "搜索结果" else "推荐",
                    color = Ink,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    if (searchMode) "在 B 站寻找你想看的内容" else "发现 B 站热门视频",
                    color = Muted,
                    fontSize = 12.sp
                )
            }
            if (searchMode) {
                TextButton(
                    onClick = { exitSearch() },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("取消", color = Pink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        val pullRefreshState = rememberPullRefreshState(
            refreshing = loading,
            onRefresh = { if (searchMode) search() else popular() }
        )
        Box(Modifier.fillMaxSize().pullRefresh(pullRefreshState)) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "search") {
                    HomeSearchCard(
                        query = query,
                        searchMode = searchMode,
                        category = category,
                        onQueryChange = { query = it },
                        onSearch = { search() },
                        onClear = { query = "" },
                        onCategorySelected = { selectCategory(it) }
                    )
                }
                if (loading && videos.isEmpty()) {
                    items(3, key = { "skeleton-$it" }) {
                        HomeSkeletonCard(coverHeight = if (it == 0) 204.dp else 168.dp)
                    }
                } else if (error.isNotBlank() && videos.isEmpty()) {
                    item(key = "error") {
                        HomeMessageCard(
                            icon = Icons.Default.CloudOff,
                            title = "加载失败",
                            message = error,
                            actionLabel = "重新加载",
                            onAction = { if (searchMode) search() else popular() }
                        )
                    }
                } else if (videos.isEmpty()) {
                    item(key = "empty") {
                        HomeMessageCard(
                            icon = Icons.Default.VideoLibrary,
                            title = if (searchMode) "没有找到相关视频" else "暂时没有推荐内容",
                            message = if (searchMode) "试试更短的关键词，或检查视频链接" else "稍后刷新再试",
                            actionLabel = "刷新",
                            onAction = { if (searchMode) search() else popular() }
                        )
                    }
                } else if (searchMode) {
                    itemsIndexed(
                        videos,
                        key = { index, video -> "${videoIdentity(video)}#$index" }
                    ) { _, video ->
                        HomeVideoCard(video) { host.openVideo(video) }
                    }
                } else {
                    val hero = videos.firstOrNull()
                    if (hero != null) {
                        item(key = "hero") {
                            HomeHeroCard(hero) { host.openVideo(hero) }
                        }
                    }
                    item(key = "section") {
                        HomeSectionHeader(onRefresh = { popular() })
                    }
                    itemsIndexed(
                        videos.drop(1),
                        key = { index, video -> "${videoIdentity(video)}#$index" }
                    ) { _, video ->
                        HomeVideoCard(video) { host.openVideo(video) }
                    }
                }
                if (loading && videos.isNotEmpty()) {
                    item(key = "loading-more") {
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = Pink, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("加载更多…", color = Muted, fontSize = 12.sp)
                        }
                    }
                }
            }
            PullRefreshIndicator(
                refreshing = loading,
                state = pullRefreshState,
                modifier = Modifier.align(Alignment.TopCenter),
                backgroundColor = CardBg,
                contentColor = Pink
            )
        }
    }
}

private fun videoIdentity(video: BiliVdlVideo): String = when {
    video.aid > 0L -> "aid:${video.aid}"
    video.bvid.isNotBlank() -> "bvid:${video.bvid}"
    else -> "video"
}

private fun videoMeta(video: BiliVdlVideo): String = buildList {
    if (video.kindLabel.isNotBlank()) add(video.kindLabel)
    when {
        video.publishTimeText.isNotBlank() -> add(video.publishTimeText)
        video.publishTime > 0L -> add(
            java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
                .format(java.util.Date(video.publishTime * 1000L))
        )
    }
}.joinToString("  ·  ")

@Composable
private fun HomeSearchCard(
    query: String,
    searchMode: Boolean,
    category: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    onCategorySelected: (String) -> Unit
) {
    val focusManager = LocalFocusManager.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = CardBg,
        tonalElevation = 0.dp
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                if (searchMode) "搜索 B 站" else "探索 B 站",
                color = Ink,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold
            )
            Surface(
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp),
                color = AppSurfaces.insetContainerColor,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    Modifier.fillMaxSize().padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = null,
                        tint = Muted,
                        modifier = Modifier.size(22.dp)
                    )
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Ink),
                        cursorBrush = SolidColor(Pink),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            focusManager.clearFocus()
                            onSearch()
                        }),
                        decorationBox = { innerTextField ->
                            Box(contentAlignment = Alignment.CenterStart) {
                                if (query.isBlank()) {
                                    Text(
                                        "搜索视频、UP 主或粘贴链接",
                                        color = Muted,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )
                    if (query.isNotBlank()) {
                        IconButton(onClick = onClear, modifier = Modifier.size(44.dp)) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "清空搜索",
                                tint = Muted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
            if (searchMode) {
                HomeCategoryPicker(selected = category, onSelected = onCategorySelected)
            }
            Button(
                onClick = {
                    focusManager.clearFocus()
                    onSearch()
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (searchMode) "搜索" else "搜索 B 站",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun HomeCategoryPicker(selected: String, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val label = homeCategories.firstOrNull { it.key == selected }?.label ?: "综合"
    Box {
        Surface(
            modifier = Modifier.fillMaxWidth().height(48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable { expanded = true },
            shape = RoundedCornerShape(14.dp),
            color = AppSurfaces.insetContainerColor,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("搜索分区", color = Muted, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.weight(1f))
                Text(
                    label,
                    color = Ink,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = Muted,
                    modifier = Modifier.padding(start = 6.dp).size(20.dp)
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            homeCategories.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            item.label,
                            color = if (item.key == selected) Pink else Ink,
                            fontWeight = if (item.key == selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    trailingIcon = {
                        if (item.key == selected) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = Pink,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelected(item.key)
                    }
                )
            }
        }
    }
}

@Composable
private fun HomeSectionHeader(onRefresh: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "热门推荐",
            Modifier.weight(1f),
            color = Muted,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
        TextButton(
            onClick = onRefresh,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text("换一换", color = Pink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun HomeHeroCard(video: BiliVdlVideo, onClick: () -> Unit) {
    val haptics = rememberAppHaptics()
    Surface(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable { haptics.tap(); onClick() },
        shape = RoundedCornerShape(20.dp),
        color = CardBg
    ) {
        Column {
            Box(Modifier.fillMaxWidth().height(204.dp).background(AppSurfaces.insetContainerColor)) {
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
                        modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                        color = Color.Black.copy(alpha = 0.66f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            video.duration,
                            Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    video.title,
                    color = Ink,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, video.authorAvatarUrl),
                        contentDescription = "UP 主头像",
                        modifier = Modifier.size(24.dp).clip(CircleShape),
                        placeholder = painterResource(GuestAvatar),
                        error = painterResource(GuestAvatar)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        video.author.ifBlank { "未知 UP 主" },
                        Modifier.weight(1f),
                        color = Muted,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (video.play.isNotBlank()) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Muted,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            video.play,
                            Modifier.padding(start = 2.dp),
                            color = Muted,
                            fontSize = 12.sp
                        )
                    }
                }
                val meta = videoMeta(video)
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        color = Muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeVideoCard(video: BiliVdlVideo, onClick: () -> Unit) {
    val haptics = rememberAppHaptics()
    Surface(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable { haptics.tap(); onClick() },
        shape = RoundedCornerShape(20.dp),
        color = CardBg
    ) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(AppSurfaces.insetContainerColor)) {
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
                        modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                        color = Color.Black.copy(alpha = 0.66f),
                        shape = RoundedCornerShape(5.dp)
                    ) {
                        Text(
                            video.duration,
                            Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
            Column(
                Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    video.title,
                    color = Ink,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, video.authorAvatarUrl),
                        contentDescription = "UP 主头像",
                        modifier = Modifier.size(20.dp).clip(CircleShape),
                        placeholder = painterResource(GuestAvatar),
                        error = painterResource(GuestAvatar)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        video.author.ifBlank { "未知 UP 主" },
                        Modifier.weight(1f),
                        color = Muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (video.play.isNotBlank()) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Muted,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            video.play,
                            Modifier.padding(start = 2.dp),
                            color = Muted,
                            fontSize = 11.sp
                        )
                    }
                }
                val meta = videoMeta(video)
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        color = Muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeMessageCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    message: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = CardBg
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier.size(56.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Pink, modifier = Modifier.size(26.dp))
            }
            Text(title, color = Ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(
                message,
                color = Muted,
                fontSize = 12.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            TextButton(onClick = onAction) {
                Text(actionLabel, color = Pink, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun HomeSkeletonCard(coverHeight: androidx.compose.ui.unit.Dp) {
    val transition = rememberInfiniteTransition(label = "homeSkeleton")
    val shimmer by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "homeSkeletonAlpha"
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = CardBg
    ) {
        Column {
            Box(
                Modifier.fillMaxWidth().height(coverHeight)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = shimmer))
            )
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    Modifier.fillMaxWidth(0.92f).height(14.dp).clip(RoundedCornerShape(7.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = shimmer))
                )
                Box(
                    Modifier.fillMaxWidth(0.62f).height(12.dp).clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = shimmer))
                )
                Box(
                    Modifier.fillMaxWidth(0.45f).height(10.dp).clip(RoundedCornerShape(5.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = shimmer))
                )
            }
        }
    }
}

@Composable
internal fun BiliProfileScreen(host: BiliVdlUiHost, version: Int) {
    var account by remember { mutableStateOf(BiliVdlAccount("未登录", "", false)) }
    var settings by remember { mutableStateOf<BiliVdlSettings?>(null) }
    var customHostDialog by remember { mutableStateOf(false) }
    var customHostValue by remember { mutableStateOf("") }
    val main = remember { Handler(Looper.getMainLooper()) }
    val qualities = listOf("自动（最高可用）", "1080P", "720P", "480P", "360P")
    val connections = listOf("1 连接", "2 连接", "3 连接", "5 连接", "8 连接（推荐）", "16 连接")
    LaunchedEffect(version) {
        host.loadAccount { main.post { account = it } }
        host.loadSettings { main.post { settings = it } }
    }
    Column(
        Modifier.fillMaxSize()
            .background(AppSurfaces.pageContainerColor)
            .verticalScroll(rememberScrollState())
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            Text("我的", fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("账号与下载偏好", color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        val profileHaptics = rememberAppHaptics()
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable {
                    profileHaptics.tap()
                    if (account.loggedIn) host.openAccountCenter() else host.requestLogin()
                },
            shape = RoundedCornerShape(20.dp),
            color = CardBg
        ) {
            Box(Modifier.fillMaxWidth()) {
                if (!account.avatarUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, account.avatarUrl),
                        contentDescription = null,
                        modifier = Modifier.matchParentSize().blur(28.dp).alpha(0.16f),
                        contentScale = ContentScale.Crop
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AsyncImage(
                        model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, account.avatarUrl),
                        contentDescription = "账号头像",
                        modifier = Modifier.size(64.dp).clip(CircleShape)
                            .border(2.dp, MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                        placeholder = painterResource(GuestAvatar),
                        error = painterResource(GuestAvatar)
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            account.name.ifBlank { "未登录" },
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            if (account.loggedIn) "Bilibili 账号已登录" else "登录后同步账号与收藏",
                            color = Muted,
                            fontSize = 12.sp
                        )
                    }
                    if (account.loggedIn) {
                        IconButton(onClick = { host.loadAccount { main.post { account = it } } }) {
                            BiliVdlIcon(R.drawable.bt_ic_refresh_24, "刷新账号", tint = Muted, modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { host.requestLogout(); account = BiliVdlAccount("未登录", "", false) }) {
                            BiliVdlIcon(R.drawable.bt_ic_logout_24, "退出登录", tint = Muted, modifier = Modifier.size(20.dp))
                        }
                    } else {
                        Button(
                            onClick = {
                                profileHaptics.tap()
                                host.requestLogin()
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text("登录", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        val current = settings
        if (current == null) {
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                shape = RoundedCornerShape(16.dp),
                color = CardBg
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
                        cursorColor = Pink,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(
            title,
            Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 6.dp),
            color = Muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content
        )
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
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = animateSegmentShape(
        topCorner = 20.dp,
        bottomCorner = 20.dp,
        pressed = pressed,
        pressedCorner = 40.dp
    )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = CardBg
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(interactionSource = interactionSource, indication = null) {
                    haptics.tap()
                    sheetVisible = true
                }
                .padding(horizontal = 18.dp, vertical = 16.dp),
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
    }

    if (sheetVisible) {
        ModalBottomSheet(
            onDismissRequest = { sheetVisible = false },
            sheetState = sheetState,
            containerColor = CardBg,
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
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = animateSegmentShape(
        topCorner = 20.dp,
        bottomCorner = 20.dp,
        pressed = pressed,
        pressedCorner = 40.dp
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = CardBg
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(interactionSource = interactionSource, indication = null) {
                    haptics.tap()
                    onChecked(!checked)
                }
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(label, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(description, color = Muted, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Switch(
                checked = checked,
                onCheckedChange = {
                    haptics.tap()
                    onChecked(it)
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = Pink,
                    checkedBorderColor = Pink,
                    uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
    }
}

@Composable
private fun BiliActionRow(label: String, value: String, iconRes: Int, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = animateSegmentShape(
        topCorner = 20.dp,
        bottomCorner = 20.dp,
        pressed = pressed,
        pressedCorner = 40.dp
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = CardBg
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(interactionSource = interactionSource, indication = null) {
                    haptics.tap()
                    onClick()
                }
                .padding(horizontal = 18.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BiliVdlIcon(iconRes, null, tint = Muted)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(label, color = Ink, fontSize = 14.sp)
                Text(value, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BiliVdlIcon(R.drawable.bt_ic_chevron_right_24, null, tint = Muted, modifier = Modifier.size(18.dp))
        }
    }
}
