package com.sxsbsxs.bilivdl.ui

import android.view.View
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
    commentsHasMore: Boolean,
    commentsLoading: Boolean,
    loggedIn: Boolean,
    qualityLabel: String,
    speedLabel: String,
    danmakuVisible: Boolean,
    commentsSortLabel: String,
    onBack: () -> Unit,
    onUploader: () -> Unit,
    onLike: () -> Unit,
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
    BiliVdlTheme {
        Column(Modifier.fillMaxSize().background(PlayerCanvas)) {
            BvdTransplantedTopBar(
                title = "视频播放",
                onBack = onBack,
                onMore = onMore,
                modifier = Modifier.height(48.dp).background(Color.White)
            )
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
                AndroidView(factory = { playerSurface }, modifier = Modifier.fillMaxSize())
            }
            Row(Modifier.fillMaxWidth().height(48.dp).background(Color.White), verticalAlignment = Alignment.CenterVertically) {
                PlayerTab("简介", !commentsTab, Modifier.weight(1f)) { commentsTab = false }
                PlayerTab("评论", commentsTab, Modifier.weight(1f)) { commentsTab = true }
            }
            HorizontalDivider(color = PlayerLine)
            if (!commentsTab) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PlayerSection {
                        BiliMiaoUploaderRow(
                            name = video.author,
                            avatarUrl = video.authorAvatarUrl,
                            onOpenSpace = onUploader
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            video.title,
                            color = PlayerInk,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 25.sp
                        )
                        Spacer(Modifier.height(7.dp))
                        Text(
                            listOf(video.viewCountText, video.danmakuCountText, video.publishTimeText)
                                .filter { it.isNotBlank() }
                                .joinToString("  ·  "),
                            color = PlayerMuted,
                            fontSize = 12.sp
                        )
                        Spacer(Modifier.height(13.dp))
                        HorizontalDivider(color = PlayerLine)
                        Spacer(Modifier.height(11.dp))
                        Text(
                            video.description.ifBlank { "暂无简介" },
                            color = PlayerInk.copy(alpha = 0.78f),
                            fontSize = 13.sp,
                            lineHeight = 21.sp,
                            maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            onClick = { descriptionExpanded = !descriptionExpanded },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp),
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 6.dp)
                        ) {
                            Text(
                                if (descriptionExpanded) "收起简介" else "展开简介",
                                color = PlayerPink,
                                fontSize = 12.sp
                            )
                        }
                        if (video.tags.isNotEmpty()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier.padding(top = 5.dp)
                            ) {
                                video.tags.take(4).forEach { tag ->
                                    Surface(
                                        color = BiliVdlPalette.NeutralSurface,
                                        shape = RoundedCornerShape(7.dp)
                                    ) {
                                        Text(
                                            tag,
                                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            color = PlayerMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                    PlayerSection {
                        BiliMiaoVideoStatRow(
                            video = video,
                            onLike = onLike,
                            onCoin = onCoin,
                            onFavorite = onFavorite,
                            onTriple = onTriple,
                            onShare = onShare
                        )
                    }
                    PlayerSection {
                        Text("播放设置", color = PlayerInk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            PlayerControlButton(
                                label = qualityLabel,
                                iconRes = R.drawable.bt_ic_high_quality_24,
                                modifier = Modifier.weight(1f),
                                onClick = onQuality
                            )
                            PlayerControlButton(
                                label = speedLabel,
                                iconRes = R.drawable.bt_ic_graphic_eq_24,
                                modifier = Modifier.weight(1f),
                                onClick = onSpeed
                            )
                            PlayerControlButton(
                                label = "下载",
                                iconRes = R.drawable.bt_ic_download_for_offline_24,
                                modifier = Modifier.weight(1f),
                                primary = true,
                                onClick = onDownload
                            )
                        }
                        if (video.pages.size > 1) {
                            BiliMiaoPartStrip(
                                pages = video.pages,
                                currentPage = video.currentPage,
                                onSelectPage = onSelectPage,
                                onMoreClick = onParts
                            )
                        } else if (video.pageCount > 1) {
                            TextButton(onClick = onParts, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("选择分P · 共 ${video.pageCount} P", color = PlayerPink)
                            }
                        }
                        HorizontalDivider(color = PlayerLine, modifier = Modifier.padding(vertical = 6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            PlayerControlButton(
                                label = if (danmakuVisible) "弹幕开启" else "弹幕关闭",
                                iconRes = R.drawable.bt_ic_subtitles_24,
                                modifier = Modifier.weight(1f),
                                selected = danmakuVisible,
                                onClick = onDanmaku
                            )
                            PlayerControlButton(
                                label = "弹幕设置",
                                iconRes = R.drawable.bt_ic_tune_24,
                                modifier = Modifier.weight(1f),
                                onClick = onDanmakuSettings
                            )
                            TextButton(
                                onClick = onSendDanmaku,
                                modifier = Modifier.heightIn(min = 44.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) { Text("发送", color = PlayerPink, fontWeight = FontWeight.Medium) }
                        }
                        AndroidView(factory = { playbackStatus }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    }
                    PlayerSection {
                        Text("相关推荐", color = PlayerInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(9.dp))
                        AndroidView(factory = { relatedSection }, modifier = Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(12.dp))
                }
            } else {
                Column(Modifier.fillMaxSize().background(Color.White)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("视频评论", color = PlayerInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            if (commentsStatus.isNotBlank()) Text(commentsStatus, color = PlayerMuted, fontSize = 11.sp)
                        }
                        TextButton(onClick = onCommentsSort) {
                            BiliVdlIcon(R.drawable.bt_ic_filter_list_24, null, tint = PlayerMuted, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(commentsSortLabel, color = PlayerInk, fontSize = 12.sp)
                        }
                    }
                    HorizontalDivider(color = PlayerLine)
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f).background(PlayerCanvas),
                        contentPadding = PaddingValues(vertical = 7.dp)
                    ) {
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
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 42.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (commentsLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            color = PlayerPink,
                                            strokeWidth = 2.dp
                                        )
                                    } else {
                                        Icon(
                                            Icons.Default.Forum,
                                            contentDescription = null,
                                            tint = PlayerMuted,
                                            modifier = Modifier.size(28.dp)
                                        )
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
                    }
                    if (commentsHasMore) {
                        TextButton(onClick = onLoadMoreComments, enabled = !commentsLoading, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(if (commentsLoading) "正在加载更多…" else "查看更多评论", color = PlayerPink)
                        }
                    } else if (comments.isNotEmpty()) {
                        Text("已显示全部评论", color = PlayerMuted, fontSize = 11.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                    HorizontalDivider(color = PlayerLine)
                    Row(
                        Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(24.dp),
                            color = BiliVdlPalette.NeutralSurface,
                            border = BorderStroke(1.dp, PlayerLine)
                        ) {
                            BasicTextField(
                                value = commentsInput,
                                onValueChange = onCommentsInput,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                                enabled = loggedIn,
                                singleLine = true,
                                textStyle = TextStyle(color = PlayerInk, fontSize = 14.sp),
                                cursorBrush = SolidColor(PlayerPink),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = { if (loggedIn && commentsInput.isNotBlank()) onSendComment() }
                                ),
                                decorationBox = { innerTextField ->
                                    Box(contentAlignment = Alignment.CenterStart) {
                                        if (commentsInput.isBlank()) {
                                            Text(
                                                if (loggedIn) "发一条友善的评论…" else "登录后参与评论",
                                                color = PlayerMuted,
                                                fontSize = 13.sp
                                            )
                                        }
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
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = PlayerPink,
                                contentColor = Color.White,
                                disabledContainerColor = Color(0xFFEDEEF1),
                                disabledContentColor = PlayerMuted
                            )
                        ) {
                            Icon(Icons.Default.Send, "发送评论")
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
                .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec())
                .padding(horizontal = 15.dp, vertical = 14.dp),
            content = content
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PlayerTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier.fillMaxHeight()
            .heightIn(min = 48.dp)
            .biliPressFeedback(interactionSource, RoundedCornerShape(6.dp))
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom
    ) {
        val labelColor by animateColorAsState(
            targetValue = if (selected) PlayerInk else PlayerMuted,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "PlayerTabLabel"
        )
        val indicatorColor by animateColorAsState(
            targetValue = if (selected) PlayerPink else Color.Transparent,
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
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
            animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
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
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "PlayerActionTint"
    )
    Column(
        modifier.heightIn(min = 52.dp)
            .biliPressFeedback(interactionSource, RoundedCornerShape(10.dp))
            .clickable(interactionSource = interactionSource, indication = null) { haptics.tap(); onClick() }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = PlayerMuted, fontSize = 10.sp, maxLines = 1)
    }
}
