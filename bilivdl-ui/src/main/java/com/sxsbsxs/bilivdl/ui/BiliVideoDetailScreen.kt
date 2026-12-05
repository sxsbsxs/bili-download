package com.sxsbsxs.bilivdl.ui

import android.view.View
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import coil.compose.AsyncImage

private val PlayerPink = Color(0xFFFB7299)
private val PlayerInk = Color(0xFF18181B)
private val PlayerMuted = Color(0xFF777780)
private val PlayerLine = Color(0xFFE8E9ED)
private val PlayerCanvas = Color(0xFFF5F6F8)
private val PlayerCard = RoundedCornerShape(13.dp)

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
                        BiliMiaoVideoCoverPreview(
                            coverUrl = video.cover,
                            title = video.title,
                            duration = video.duration,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        BiliMiaoUploaderRow(
                            name = video.author,
                            avatarUrl = video.authorAvatarUrl,
                            onOpenSpace = onUploader
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(video.title, color = PlayerInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            listOf(video.viewCountText, video.danmakuCountText, video.publishTimeText).filter { it.isNotBlank() }.joinToString("  ·  "),
                            color = PlayerMuted, fontSize = 11.sp
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            video.description.ifBlank { "暂无简介" },
                            color = PlayerMuted, fontSize = 13.sp, lineHeight = 20.sp,
                            maxLines = if (descriptionExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            onClick = { descriptionExpanded = !descriptionExpanded },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)
                        ) {
                            Text(
                                if (descriptionExpanded) "收起" else "展开简介",
                                color = PlayerPink,
                                fontSize = 12.sp
                            )
                        }
                        if (video.tags.isNotEmpty()) {
                            Spacer(Modifier.height(9.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                video.tags.take(4).forEach { tag ->
                                    Surface(color = PlayerCanvas, shape = RoundedCornerShape(8.dp)) {
                                        Text(tag, Modifier.padding(horizontal = 9.dp, vertical = 5.dp), color = PlayerMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                    PlayerSection {
                        Text("播放设置", color = PlayerInk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onQuality, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Icon(Icons.Default.HighQuality, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp)); Text(qualityLabel, maxLines = 1)
                            }
                            OutlinedButton(onClick = onSpeed, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                                Icon(Icons.Default.Speed, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp)); Text(speedLabel, maxLines = 1)
                            }
                            Button(
                                onClick = onDownload, modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = PlayerPink),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Icon(Icons.Default.Download, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp)); Text("下载")
                            }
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
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            OutlinedButton(onClick = onDanmaku, colors = ButtonDefaults.outlinedButtonColors(contentColor = if (danmakuVisible) PlayerPink else PlayerInk)) {
                                Icon(Icons.Default.Subtitles, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp)); Text(if (danmakuVisible) "弹幕已开启" else "弹幕已关闭")
                            }
                            OutlinedButton(onClick = onDanmakuSettings) {
                                Icon(Icons.Default.Tune, null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(4.dp)); Text("弹幕设置")
                            }
                            TextButton(onClick = onSendDanmaku) { Text("发送弹幕", color = PlayerPink) }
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
                            Icon(Icons.Default.Sort, null, tint = PlayerMuted, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(commentsSortLabel, color = PlayerInk, fontSize = 12.sp)
                        }
                    }
                    HorizontalDivider(color = PlayerLine)
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f).background(Color.White),
                        contentPadding = PaddingValues(vertical = 4.dp)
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
                        if (comments.isEmpty() && !commentsLoading) {
                            item {
                                Text(
                                    if (commentsStatus.contains("失败")) commentsStatus else "暂无评论",
                                    color = PlayerMuted,
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 36.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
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
                    Row(Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = commentsInput, onValueChange = onCommentsInput, modifier = Modifier.weight(1f), singleLine = true,
                            shape = RoundedCornerShape(22.dp),
                            placeholder = { Text(if (loggedIn) "发一条友善的评论…" else "登录后参与评论") },
                            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = PlayerPink, unfocusedBorderColor = PlayerLine, focusedContainerColor = Color(0xFFF7F8FA), unfocusedContainerColor = Color(0xFFF7F8FA))
                        )
                        Spacer(Modifier.width(6.dp))
                        IconButton(onClick = onSendComment, enabled = loggedIn && commentsInput.isNotBlank(), modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Send, "发送评论", tint = if (loggedIn && commentsInput.isNotBlank()) PlayerPink else PlayerMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerSection(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.White,
        shape = PlayerCard,
        border = BorderStroke(1.dp, PlayerLine),
        shadowElevation = 0.dp
    ) {
        Column(Modifier.padding(13.dp), content = content)
    }
}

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
        Text(
            label, color = if (selected) PlayerInk else PlayerMuted,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 14.sp,
            modifier = Modifier.weight(1f).wrapContentHeight(Alignment.CenterVertically)
        )
        Box(Modifier.width(34.dp).height(3.dp).background(
            if (selected) PlayerPink else Color.Transparent,
            RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
        ))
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
    Column(
        modifier.heightIn(min = 52.dp)
            .biliPressFeedback(interactionSource, RoundedCornerShape(10.dp))
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, null, tint = if (selected) PlayerPink else PlayerInk, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = PlayerMuted, fontSize = 10.sp, maxLines = 1)
    }
}
