package com.sxsbsxs.bilivdl.ui

import android.view.View
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import com.happycola233.bilitools.ui.haptics.rememberAppHaptics
import kotlinx.coroutines.launch
import com.sxsbsxs.bilivdl.ui.Spacing


@Composable
fun BiliVideoDetailScreen(
    video: BiliVdlVideo,
    playerSurface: View,
    playbackStatus: View,
    commentsList: RecyclerView,
    relatedSection: View,
    comments: List<BiliVdlComment>,
    commentsInput: String,
    commentsStatus: String,
    commentsCount: Long,
    commentsHasMore: Boolean,
    commentsLoading: Boolean,
    loggedIn: Boolean,
    qualityLabel: String,
    speedLabel: String,
    danmakuVisible: Boolean,
    commentsSortLabel: String,
    onBack: () -> Unit,
    onUploader: () -> Unit,
    onFollow: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
    onCoin: () -> Unit,
    onFavorite: () -> Unit,
    onShare: () -> Unit,
    onQuality: () -> Unit,
    onSpeed: () -> Unit,
    onDownload: () -> Unit,
    onParts: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onDanmaku: () -> Unit,
    onDanmakuSettings: () -> Unit,
    onMore: () -> Unit,
    onSendDanmaku: () -> Unit,
    onCommentsInput: (String) -> Unit,
    onSendComment: () -> Unit,
    onCommentsSort: () -> Unit,
    onCommentLike: (BiliVdlComment) -> Unit,
    onCommentReply: (BiliVdlComment) -> Unit,
    onCommentUser: (BiliVdlComment) -> Unit,
    onCommentMore: (BiliVdlComment) -> Unit,
    onLoadMoreComments: () -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { 2 })
    val pagerScope = rememberCoroutineScope()
    val commentsTab = pagerState.currentPage == 1
    var descriptionExpanded by remember { mutableStateOf(false) }
    val commentsListState = rememberLazyListState()
    LaunchedEffect(commentsTab, comments.size, commentsHasMore, commentsLoading) {
        if (commentsTab) {
            snapshotFlow { commentsListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
                .collect { lastVisibleIndex ->
                    if (commentsHasMore && !commentsLoading && comments.isNotEmpty() && lastVisibleIndex >= comments.size - 8) {
                        onLoadMoreComments()
                    }
                }
        }
    }
    BiliVdlTheme {
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
                AndroidView(factory = { playerSurface }, modifier = Modifier.fillMaxSize())
                Box(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(52.dp)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0f))))
                ) {
                    Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Default.ArrowBack, "返回", tint = Color.White)
                        }
                        Spacer(Modifier.weight(1f))
                        Surface(
                            onClick = onQuality,
                            color = Color.Black.copy(alpha = 0.54f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                        ) {
                            Text(qualityLabel.ifBlank { "画质" }, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                        }
                    }
                }
                // 播放器底部控制条：点赞 / 倍速 / 弹幕设置 / 发弹幕 / 弹幕开关。
                // 信息区不再重复这一整行操作，避免同一页出现两套入口。
                Row(
                    Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 78.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerOverlayChip(
                        iconRes = R.drawable.ic_action_like,
                        label = video.likeCountText.ifBlank { "点赞" },
                        contentDescription = "点赞",
                        tint = if (video.userLiked) MaterialTheme.colorScheme.primary else Color.White,
                        onClick = onLike
                    )
                    PlayerOverlayChip(
                        iconRes = R.drawable.ic_speed,
                        label = speedLabel.substringAfter(' ', "1.0x").ifBlank { "1.0x" },
                        contentDescription = speedLabel,
                        onClick = onSpeed
                    )
                    PlayerOverlayChip(
                        iconRes = R.drawable.bt_ic_tune_24,
                        label = null,
                        contentDescription = "弹幕设置",
                        onClick = onDanmakuSettings
                    )
                    PlayerOverlayChip(
                        iconRes = R.drawable.ic_send,
                        label = null,
                        contentDescription = "发送弹幕",
                        onClick = onSendDanmaku
                    )
                    PlayerOverlayChip(
                        iconRes = R.drawable.bt_ic_danmaku_24,
                        label = "弹幕",
                        contentDescription = "弹幕开关",
                        tint = if (danmakuVisible) MaterialTheme.colorScheme.primary else Color.White,
                        onClick = onDanmaku
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().height(48.dp).background(MaterialTheme.colorScheme.surface).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlayerTab("简介", !commentsTab, Modifier.widthIn(min = 56.dp)) {
                    pagerScope.launch { pagerState.animateScrollToPage(0) }
                }
                Spacer(Modifier.width(16.dp))
                PlayerTab(if (commentsCount >= 0L) "评论 $commentsCount" else "评论", commentsTab, Modifier.widthIn(min = 64.dp)) {
                    pagerScope.launch { pagerState.animateScrollToPage(1) }
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onMore) {
                    Icon(Icons.Default.MoreVert, "更多操作", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
            if (page == 0) {
                Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
                        .verticalScroll(rememberScrollState())
                        .padding(start = Spacing.list, end = Spacing.list, top = Spacing.list, bottom = 20.dp)
                ) {
                    // 标题：16sp 加粗两行，点一下展开全文。
                    var titleExpanded by remember(video.aid) { mutableStateOf(false) }
                    Text(
                        video.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = video.title.length > 40) { titleExpanded = !titleExpanded },
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = if (titleExpanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(8.dp))
                    // 播放 / 弹幕 / 投币 / 收藏 / 分享：等分 5 格，图标和数字垂直居中。
                    BiliMiaoVideoStatRow(
                        video = video,
                        onCoin = onCoin,
                        onFavorite = onFavorite,
                        onShare = onShare
                    )
                    Spacer(Modifier.height(Spacing.list))
                    BiliMiaoUploaderRow(
                        name = video.author,
                        subtitle = listOf("UP主", video.publishTimeText)
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                        avatarUrl = video.authorAvatarUrl,
                        onOpenSpace = onUploader,
                        onFollow = onFollow
                    )
                    Spacer(Modifier.height(Spacing.list))
                    // 简介 12sp 灰色两行，右侧「展开」看全文。
                    val description = video.description.ifBlank { "暂无简介" }
                    val descriptionExpandable = description.length > 45
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                        Text(
                            description,
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            maxLines = if (descriptionExpanded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (descriptionExpandable) {
                            Text(
                                if (descriptionExpanded) "收起" else "展开",
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .clickable { descriptionExpanded = !descriptionExpanded }
                                    .padding(vertical = 1.dp),
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        }
                    }
                    // 标签不跟着简介折叠，登录前也能直接看到投稿分区。
                    if (video.tags.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        ) {
                            video.tags.take(6).forEach { tag ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        tag,
                                        Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(Spacing.list))
                    // 下载是这个应用的主操作，粉色胶囊实心按钮。
                    Button(
                        onClick = onDownload,
                        modifier = Modifier.fillMaxWidth().height(42.dp),
                        shape = RoundedCornerShape(21.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("下载", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                    if (video.pages.size > 1) {
                        Spacer(Modifier.height(Spacing.list))
                        BiliMiaoPartStrip(
                            pages = video.pages,
                            currentPage = video.currentPage,
                            onSelectPage = onSelectPage,
                            onMoreClick = onParts
                        )
                    } else if (video.pageCount > 1) {
                        Spacer(Modifier.height(Spacing.list))
                        TextButton(onClick = onParts, modifier = Modifier.heightIn(min = 44.dp)) {
                            Text("选择分P · 共 ${video.pageCount} P", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.height(Spacing.list))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(Spacing.list))
                    Text(
                        "相关推荐",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    AndroidView(factory = { relatedSection }, modifier = Modifier.fillMaxWidth().wrapContentHeight())
                    Spacer(Modifier.height(18.dp))
                }
            } else {
                Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (commentsCount > 0L) "评论 $commentsCount" else "评论",
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.weight(1f))
                        // 「最热 / 最新」二选一：选中粉色、未选中灰色；只有未选中项可点，避免误触反向切换。
                        val hotSelected = commentsSortLabel.contains("热")
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text(
                                "最热",
                                color = if (hotSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                fontWeight = if (hotSelected) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier
                                    .clickable(enabled = !hotSelected) { onCommentsSort() }
                                    .padding(vertical = 6.dp)
                            )
                            Text(
                                "最新",
                                color = if (hotSelected) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                fontSize = 13.sp,
                                fontWeight = if (hotSelected) FontWeight.Normal else FontWeight.SemiBold,
                                modifier = Modifier
                                    .clickable(enabled = hotSelected) { onCommentsSort() }
                                    .padding(vertical = 6.dp)
                            )
                        }
                    }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    LazyColumn(state = commentsListState, modifier = Modifier.fillMaxWidth().weight(1f).background(MaterialTheme.colorScheme.surface), contentPadding = PaddingValues(vertical = Spacing.sm)) {
                        items(comments, key = { it.id }) { comment ->
                            BiliMiaoReplyItem(
                                comment = comment,
                                onAvatarClick = { onCommentUser(comment) },
                                onLikeClick = { if (loggedIn) onCommentLike(comment) },
                                onReplyClick = { onCommentReply(comment) },
                                onMoreClick = { onCommentMore(comment) }
                            )
                        }
                        if (comments.isEmpty()) {
                            item {
                                Column(Modifier.fillMaxWidth().padding(vertical = 42.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (commentsLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Default.Forum, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(28.dp))
                                    }
                                    Text(
                                        when {
                                            commentsLoading -> "正在加载评论…"
                                            commentsStatus.contains("失败") -> commentsStatus
                                            else -> "还没有评论，来发表第一条吧"
                                        },
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 13.sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                        if (commentsLoading && comments.isNotEmpty()) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Surface(color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(modifier = Modifier.weight(1f), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            BasicTextField(
                                value = commentsInput,
                                onValueChange = onCommentsInput,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                enabled = loggedIn,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { if (loggedIn && commentsInput.isNotBlank()) onSendComment() }),
                                decorationBox = { innerTextField ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (commentsInput.isBlank()) Text(if (loggedIn) "发一条友善的评论…" else "登录后参与评论", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                        innerTextField()
                                    }
                                }
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledIconButton(
                            onClick = onSendComment,
                            enabled = loggedIn && commentsInput.isNotBlank(),
                            modifier = Modifier.size(40.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = Color.White, disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant)
                        ) {
                            Icon(Icons.Default.Send, "发送评论")
                        }
                    }
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun PlayerControlButton(
    label: String,
    iconRes: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val foreground = if (primary) Color.White else if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = { haptics.tap(); onClick() },
        modifier = modifier.heightIn(min = 44.dp),
        shape = MaterialTheme.shapes.small,
        color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
        border = if (primary) null else BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.72f) else MaterialTheme.colorScheme.outlineVariant
        ),
        tonalElevation = 0.dp
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            BiliVdlIcon(iconRes, null, modifier = Modifier.size(17.dp), tint = foreground)
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                color = foreground,
                fontSize = 12.sp,
                fontWeight = if (selected || primary) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PlayerSection(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.82f)),
        shadowElevation = 0.dp
    ) {
        Column(
            Modifier.fillMaxWidth()
                .animateContentSize(animationSpec = tween(durationMillis = 240))
                .padding(horizontal = 15.dp, vertical = 14.dp),
            content = content
        )
    }
}

@Composable
private fun PlayerTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier.fillMaxHeight()
            .heightIn(min = 48.dp)
            .biliPressFeedback(interactionSource, MaterialTheme.shapes.extraSmall)
            .clickable(interactionSource = interactionSource, indication = ripple(bounded = true, color = MaterialTheme.colorScheme.primary), onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom
    ) {
        val labelColor by animateColorAsState(
            targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            animationSpec = tween(durationMillis = 180),
            label = "PlayerTabLabel"
        )
        val indicatorColor by animateColorAsState(
            targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
            animationSpec = tween(durationMillis = 180),
            label = "PlayerTabIndicator"
        )
        Text(
            label, color = labelColor,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 15.sp,
            modifier = Modifier.weight(1f).wrapContentHeight(Alignment.CenterVertically)
        )
        // 下划线固定 16dp × 2dp，和 B 站一致，不能再粗。
        Box(
            Modifier.width(16.dp).height(2.dp).background(
                indicatorColor,
                RoundedCornerShape(2.dp)
            )
        )
    }
}

/** 播放器底部控制条上的小胶囊按钮：半透明黑底 + 白色图标/文字。 */
@Composable
private fun PlayerOverlayChip(
    @DrawableRes iconRes: Int,
    label: String?,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color = Color.White
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.54f),
        contentColor = tint,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
    ) {
        Row(
            Modifier.height(28.dp).padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BiliVdlIcon(iconRes, contentDescription, modifier = Modifier.size(15.dp), tint = tint)
            if (!label.isNullOrBlank()) {
                Spacer(Modifier.width(4.dp))
                Text(label, color = tint, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PlayerAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptics = rememberAppHaptics()
    val iconTint by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(durationMillis = 180),
        label = "PlayerActionTint"
    )
    Column(
        modifier.heightIn(min = 52.dp)
            .biliPressFeedback(interactionSource, MaterialTheme.shapes.small)
            .clickable(interactionSource = interactionSource, indication = ripple(bounded = true, color = MaterialTheme.colorScheme.primary)) { haptics.tap(); onClick() }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}


@Preview(showBackground = true)
@Composable
private fun PlayerActionPreview() {
    BiliVdlTheme {
        PlayerAction(
            icon = Icons.Default.Favorite,
            label = "点赞",
            selected = true,
            onClick = {}
        )
    }
}
