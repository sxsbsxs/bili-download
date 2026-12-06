package com.sxsbsxs.bilivdl.ui

import android.view.View
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import coil.compose.AsyncImage
import com.happycola233.bilitools.ui.haptics.rememberAppHaptics

private val PlayerPink = BiliVdlPalette.Brand
private val PlayerInk = BiliVdlPalette.Ink
private val PlayerMuted = BiliVdlPalette.Muted
private val PlayerLine = BiliVdlPalette.Line
private val PlayerCanvas = Color(0xFFF7F7F8)
private val PlayerCard = RoundedCornerShape(16.dp)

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
    onTriple: () -> Unit,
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
    var commentsTab by remember { mutableStateOf(false) }
    var descriptionExpanded by remember { mutableStateOf(false) }
    val commentsListState = rememberLazyListState()
    val swipeContentModifier = Modifier.pointerInput(commentsTab) {
        var horizontalDistance = 0f
        detectHorizontalDragGestures(
            onHorizontalDrag = { change, dragAmount ->
                horizontalDistance += dragAmount
                change.consume()
            },
            onDragEnd = {
                val threshold = 72.dp.toPx()
                if (horizontalDistance <= -threshold) commentsTab = true
                else if (horizontalDistance >= threshold) commentsTab = false
                horizontalDistance = 0f
            },
            onDragCancel = { horizontalDistance = 0f }
        )
    }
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
        Column(Modifier.fillMaxSize().background(Color.White)) {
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
                        IconButton(onClick = onBack) {
                            BiliVdlIcon(R.drawable.bt_ic_home_24, "主页", tint = Color.White)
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
                Surface(
                    onClick = onDanmaku,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 78.dp),
                    color = Color.Black.copy(alpha = 0.58f),
                    contentColor = Color.White,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f))
                ) {
                    Row(Modifier.padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        BiliVdlIcon(R.drawable.bt_ic_danmaku_24, null, modifier = Modifier.size(17.dp), tint = if (danmakuVisible) PlayerPink else Color.White)
                        Text("弹幕", color = Color.White, fontSize = 11.sp)
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().height(50.dp).background(Color.White).padding(start = 14.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlayerTab("简介", !commentsTab, Modifier.widthIn(min = 70.dp)) { commentsTab = false }
                Spacer(Modifier.width(14.dp))
                PlayerTab(if (commentsCount >= 0L) "评论" + commentsCount.toString() else "评论", commentsTab, Modifier.widthIn(min = 76.dp)) { commentsTab = true }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onMore) {
                    Icon(Icons.Default.MoreVert, "更多操作", tint = PlayerMuted)
                }
            }
            HorizontalDivider(color = PlayerLine)
            AnimatedContent(
                targetState = commentsTab,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    if (targetState) {
                        (slideInHorizontally(tween(220)) { it } + fadeIn(tween(140))) togetherWith
                            (slideOutHorizontally(tween(220)) { -it } + fadeOut(tween(140)))
                    } else {
                        (slideInHorizontally(tween(220)) { -it } + fadeIn(tween(140))) togetherWith
                            (slideOutHorizontally(tween(220)) { it } + fadeOut(tween(140)))
                    }
                },
                label = "video-detail-tabs"
            ) { showComments ->
            if (!showComments) {
                Column(
                    Modifier.fillMaxSize().background(Color.White).then(swipeContentModifier).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    BiliMiaoUploaderRow(name = video.author, avatarUrl = video.authorAvatarUrl, onOpenSpace = onUploader, onFollow = onFollow)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(video.title, modifier = Modifier.weight(1f), color = PlayerInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { descriptionExpanded = !descriptionExpanded }, modifier = Modifier.size(36.dp)) {
                            Icon(if (descriptionExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, if (descriptionExpanded) "收起简介" else "展开简介", tint = PlayerMuted)
                        }
                    }
                    if (descriptionExpanded) {
                        Text(video.description.ifBlank { "暂无简介" }, color = PlayerMuted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.fillMaxWidth())
                        if (video.tags.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.padding(top = 2.dp)) {
                                video.tags.take(4).forEach { tag ->
                                    Surface(color = BiliVdlPalette.NeutralSurface, shape = RoundedCornerShape(7.dp)) {
                                        Text(tag, Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = PlayerMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (video.viewCountText.isNotBlank()) PlayerMetaStat(Icons.Default.PlayArrow, video.viewCountText, Modifier.weight(1f))
                        if (video.danmakuCountText.isNotBlank()) PlayerMetaStat(Icons.Default.ChatBubbleOutline, video.danmakuCountText, Modifier.weight(1f))
                        if (video.publishTimeText.isNotBlank()) PlayerMetaStat(Icons.Default.CalendarToday, video.publishTimeText, Modifier.weight(1f))
                    }
                    HorizontalDivider(color = PlayerLine)
                    BiliMiaoVideoStatRow(video = video, onLike = onLike, onDislike = onDislike, onCoin = onCoin, onFavorite = onFavorite, onTriple = onTriple, onShare = onShare)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onSpeed, modifier = Modifier.weight(1f).heightIn(min = 42.dp)) {
                            BiliVdlIcon(R.drawable.bt_ic_graphic_eq_24, null, modifier = Modifier.size(17.dp), tint = PlayerMuted)
                            Spacer(Modifier.width(5.dp))
                            Text(speedLabel, color = PlayerMuted, fontSize = 12.sp, maxLines = 1)
                        }
                        TextButton(onClick = onDanmakuSettings, modifier = Modifier.weight(1f).heightIn(min = 42.dp)) {
                            BiliVdlIcon(R.drawable.bt_ic_tune_24, null, modifier = Modifier.size(17.dp), tint = PlayerMuted)
                            Spacer(Modifier.width(5.dp))
                            Text("弹幕设置", color = PlayerMuted, fontSize = 12.sp, maxLines = 1)
                        }
                        TextButton(onClick = onSendDanmaku, modifier = Modifier.weight(1f).heightIn(min = 42.dp)) {
                            BiliVdlIcon(R.drawable.bt_ic_share_24, null, modifier = Modifier.size(17.dp), tint = PlayerMuted)
                            Spacer(Modifier.width(5.dp))
                            Text("发送弹幕", color = PlayerMuted, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = onDownload,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, PlayerLine),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PlayerPink)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("下载")
                    }
                    if (video.pages.size > 1) {
                        BiliMiaoPartStrip(pages = video.pages, currentPage = video.currentPage, onSelectPage = onSelectPage, onMoreClick = onParts)
                    } else if (video.pageCount > 1) {
                        TextButton(onClick = onParts, modifier = Modifier.heightIn(min = 44.dp)) {
                            Text("选择分P · 共 \${video.pageCount} P", color = PlayerPink)
                        }
                    }
                    HorizontalDivider(color = PlayerLine)
                    Text("相关推荐", color = PlayerInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    AndroidView(factory = { relatedSection }, modifier = Modifier.fillMaxWidth().wrapContentHeight())
                    Spacer(Modifier.height(18.dp))
                }
            } else {
                Column(Modifier.fillMaxSize().background(Color.White).then(swipeContentModifier)) {
                    Row(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onCommentsSort) {
                            BiliVdlIcon(R.drawable.bt_ic_filter_list_24, null, tint = PlayerMuted, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(commentsSortLabel, color = PlayerInk, fontSize = 12.sp)
                        }
                    }
                    HorizontalDivider(color = PlayerLine)
                    LazyColumn(state = commentsListState, modifier = Modifier.fillMaxWidth().weight(1f).background(Color.White), contentPadding = PaddingValues(vertical = 7.dp)) {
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
                                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = PlayerPink, strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Default.Forum, null, tint = PlayerMuted, modifier = Modifier.size(28.dp))
                                    }
                                    Text(
                                        when {
                                            commentsLoading -> "正在加载评论…"
                                            commentsStatus.contains("失败") -> commentsStatus
                                            else -> "还没有评论，来发表第一条吧"
                                        },
                                        color = PlayerMuted,
                                        fontSize = 13.sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                        if (commentsLoading && comments.isNotEmpty()) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PlayerPink, strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = PlayerLine)
                    Row(Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp), color = BiliVdlPalette.NeutralSurface, border = BorderStroke(1.dp, PlayerLine)) {
                            BasicTextField(
                                value = commentsInput,
                                onValueChange = onCommentsInput,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                                enabled = loggedIn,
                                singleLine = true,
                                textStyle = TextStyle(color = PlayerInk, fontSize = 14.sp),
                                cursorBrush = SolidColor(PlayerPink),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { if (loggedIn && commentsInput.isNotBlank()) onSendComment() }),
                                decorationBox = { innerTextField ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (commentsInput.isBlank()) Text(if (loggedIn) "发一条友善的评论…" else "登录后参与评论", color = PlayerMuted, fontSize = 13.sp)
                                        innerTextField()
                                    }
                                }
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledIconButton(
                            onClick = onSendComment,
                            enabled = loggedIn && commentsInput.isNotBlank(),
                            modifier = Modifier.size(44.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = PlayerPink, contentColor = Color.White, disabledContainerColor = Color(0xFFEDEEF1), disabledContentColor = PlayerMuted)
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

@Composable
private fun PlayerMetaStat(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier.heightIn(min = 30.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, tint = PlayerMuted, modifier = Modifier.size(14.dp))
        Text(value, color = PlayerMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
    val foreground = if (primary) Color.White else if (selected) PlayerPink else PlayerInk
    Surface(
        onClick = { haptics.tap(); onClick() },
        modifier = modifier.heightIn(min = 44.dp),
        shape = RoundedCornerShape(11.dp),
        color = if (primary) PlayerPink else Color.White,
        border = if (primary) null else BorderStroke(
            1.dp,
            if (selected) PlayerPink.copy(alpha = 0.72f) else PlayerLine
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
        color = Color.White,
        shape = PlayerCard,
        border = BorderStroke(1.dp, PlayerLine.copy(alpha = 0.82f)),
        shadowElevation = 1.dp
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
            .biliPressFeedback(interactionSource, RoundedCornerShape(6.dp))
            .clickable(interactionSource = interactionSource, indication = ripple(bounded = true, color = PlayerPink), onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom
    ) {
        val labelColor by animateColorAsState(
            targetValue = if (selected) PlayerPink else PlayerMuted,
            animationSpec = tween(durationMillis = 180),
            label = "PlayerTabLabel"
        )
        val indicatorColor by animateColorAsState(
            targetValue = if (selected) PlayerPink else Color.Transparent,
            animationSpec = tween(durationMillis = 180),
            label = "PlayerTabIndicator"
        )
        Text(
            label, color = labelColor,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f).wrapContentHeight(Alignment.CenterVertically)
        )
        val indicatorWidth by animateDpAsState(
            targetValue = if (selected) 34.dp else 18.dp,
            animationSpec = tween(durationMillis = 220),
            label = "PlayerTabIndicatorWidth"
        )
        Box(
            Modifier.width(indicatorWidth).height(3.dp).background(
                indicatorColor,
                RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
            )
        )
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
        targetValue = if (selected) PlayerPink else PlayerInk,
        animationSpec = tween(durationMillis = 180),
        label = "PlayerActionTint"
    )
    Column(
        modifier.heightIn(min = 52.dp)
            .biliPressFeedback(interactionSource, RoundedCornerShape(10.dp))
            .clickable(interactionSource = interactionSource, indication = ripple(bounded = true, color = PlayerPink)) { haptics.tap(); onClick() }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = PlayerMuted, fontSize = 10.sp, maxLines = 1)
    }
}
