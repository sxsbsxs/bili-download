package com.sxsbsxs.bilivdl.ui

import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
private val PlayerLine = Color(0xFFEDEDF0)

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
    onDanmaku: () -> Unit,
    onDanmakuSettings: () -> Unit,
    onMore: () -> Unit,
    onSendDanmaku: () -> Unit,
    onCommentsInput: (String) -> Unit,
    onSendComment: () -> Unit,
    onCommentsSort: () -> Unit,
    onLoadMoreComments: () -> Unit
) {
    var commentsTab by remember { mutableStateOf(false) }
    var descriptionExpanded by remember { mutableStateOf(false) }
    MaterialTheme(colorScheme = lightColorScheme(
        primary = PlayerPink,
        onPrimary = Color.White,
        background = Color.White,
        surface = Color.White,
        onSurface = PlayerInk,
        onBackground = PlayerInk,
        outline = PlayerLine
    )) {
        Column(Modifier.fillMaxSize().background(Color.White)) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, "返回", tint = PlayerInk) }
                Text("视频播放", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = PlayerInk)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onMore) { Icon(Icons.Default.MoreVert, "更多操作", tint = PlayerInk) }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
                AndroidView(factory = { playerSurface }, modifier = Modifier.fillMaxSize())
            }
            Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayerTab("详情", !commentsTab, Modifier.weight(1f)) { commentsTab = false }
                PlayerTab("评论", commentsTab, Modifier.weight(1f)) { commentsTab = true }
            }
            HorizontalDivider(color = PlayerLine)
            if (!commentsTab) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PlayerAction(Icons.Default.ThumbUpAlt, video.likeCountText.ifBlank { "点赞" }, video.userLiked, onLike, Modifier.weight(1f))
                        PlayerAction(Icons.Default.MonetizationOn, video.coinCountText.ifBlank { "投币" }, false, onCoin, Modifier.weight(1f))
                        PlayerAction(Icons.Default.BookmarkBorder, video.favoriteCountText.ifBlank { "收藏" }, video.userFavorited, onFavorite, Modifier.weight(1f))
                        PlayerAction(Icons.Default.Favorite, "三连", video.userLiked && video.userCoin >= 2, onTriple, Modifier.weight(1f))
                        PlayerAction(Icons.Default.Share, "分享", false, onShare, Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(video.authorAvatarUrl, null, Modifier.size(42.dp).clip(CircleShape), placeholder = painterResource(R.drawable.bili_miao_guest_avatar), error = painterResource(R.drawable.bili_miao_guest_avatar))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(video.author, color = PlayerInk, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("UP主", color = PlayerMuted, fontSize = 11.sp)
                        }
                        TextButton(onClick = onUploader) { Text("进入空间", color = PlayerPink) }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(video.title, color = PlayerInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 24.sp)
                    Spacer(Modifier.height(7.dp))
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
                        modifier = Modifier.fillMaxWidth().clickable { descriptionExpanded = !descriptionExpanded }
                    )
                    Text(if (descriptionExpanded) "收起" else "展开简介", color = PlayerPink, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp).clickable { descriptionExpanded = !descriptionExpanded })
                    if (video.tags.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            video.tags.take(4).forEach { tag ->
                                Surface(color = Color(0xFFF6F6F8), shape = RoundedCornerShape(14.dp)) {
                                    Text(tag, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = PlayerMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = onQuality, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Icon(Icons.Default.HighQuality, null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text(qualityLabel, maxLines = 1)
                        }
                        OutlinedButton(onClick = onSpeed, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Icon(Icons.Default.Speed, null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text(speedLabel, maxLines = 1)
                        }
                        Button(onClick = onDownload, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = PlayerPink), contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Icon(Icons.Default.Download, null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(4.dp)); Text("下载")
                        }
                    }
                    if (video.pageCount > 1) {
                        TextButton(onClick = onParts) { Text("选择分P · 共 ${video.pageCount} P", color = PlayerPink) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onDanmaku, colors = ButtonDefaults.outlinedButtonColors(contentColor = if (danmakuVisible) PlayerPink else PlayerInk)) {
                            Icon(Icons.Default.Subtitles, null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text(if (danmakuVisible) "弹幕已开启" else "弹幕已关闭")
                        }
                        OutlinedButton(onClick = onDanmakuSettings) { Icon(Icons.Default.Tune, null, modifier = Modifier.size(17.dp)); Spacer(Modifier.width(5.dp)); Text("弹幕设置") }
                        TextButton(onClick = onSendDanmaku) { Text("发送弹幕", color = PlayerPink) }
                    }
                    AndroidView(factory = { playbackStatus }, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
                    Spacer(Modifier.height(18.dp))
                    Text("相关推荐", color = PlayerInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    AndroidView(factory = { relatedSection }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(24.dp))
                }
            } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(commentsStatus, color = PlayerMuted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = onCommentsSort) { Text(commentsSortLabel, color = PlayerPink) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = commentsInput, onValueChange = onCommentsInput,
                            modifier = Modifier.weight(1f), singleLine = true,
                            placeholder = { Text(if (loggedIn) "写下你的评论…" else "登录后参与评论") }
                        )
                        Spacer(Modifier.width(8.dp))
                        IconButton(onClick = onSendComment, enabled = loggedIn && commentsInput.isNotBlank()) {
                            Icon(Icons.Default.Send, "发送评论", tint = PlayerPink)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    AndroidView(
                        factory = { commentsList.apply { isNestedScrollingEnabled = true } },
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerTab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.fillMaxHeight().clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
        Text(label, color = if (selected) PlayerInk else PlayerMuted, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal, fontSize = 14.sp, modifier = Modifier.weight(1f).wrapContentHeight(Alignment.CenterVertically))
        Box(Modifier.width(34.dp).height(3.dp).background(if (selected) PlayerPink else Color.Transparent, RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)))
    }
}

@Composable
private fun PlayerAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.clickable(onClick = onClick).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = if (selected) PlayerPink else PlayerInk, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = PlayerMuted, fontSize = 10.sp, maxLines = 1)
    }
}
