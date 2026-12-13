package com.sxsbsxs.bilivdl.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.painterResource
import coil.compose.AsyncImage
import com.happycola233.bilitools.ui.haptics.rememberAppHaptics

/**
 * Native Android port of bilimiao2's VideoStatBox / VideoStatButton.
 * Upstream: 10miaomiao/bilimiao2
 * File: VideoStatBox.kt
 * Revision: d60a9477e7b3a3d1bfe7570e43ab9370803a8a6b
 * GPL-3.0; see third_party/ui-transplants/bilimiao2/LICENSE.
 *
 * The source's horizontally scrollable row and elevated assist-chip action
 * hierarchy are retained; BiliVdl callbacks and model values are adapted here.
 */
@Composable
internal fun BiliMiaoVideoStatRow(
    video: BiliVdlVideo,
    onCoin: () -> Unit,
    onFavorite: () -> Unit,
    onShare: () -> Unit,
) {
    // 等分 5 格、垂直居中：weight(1f) 保证每格同宽，内容在格内居中。
    Row(
        modifier = Modifier.fillMaxWidth().height(44.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BiliMiaoVideoStatButton(
            icon = Icons.Default.PlayArrow,
            count = statNumber(video.viewCountText, "播放"),
            label = "播放",
            selected = false,
            enabled = false,
            modifier = Modifier.weight(1f),
            onClick = {}
        )
        BiliMiaoVideoStatButton(
            icon = Icons.Default.Forum,
            count = statNumber(video.danmakuCountText, "弹幕"),
            label = "弹幕",
            selected = false,
            enabled = false,
            modifier = Modifier.weight(1f),
            onClick = {}
        )
        BiliMiaoVideoStatButton(
            icon = Icons.Default.MonetizationOn,
            count = video.coinCountText.ifBlank { "投币" },
            label = "投币",
            selected = video.userCoin > 0,
            modifier = Modifier.weight(1f),
            onClick = onCoin
        )
        BiliMiaoVideoStatButton(
            icon = Icons.Default.BookmarkBorder,
            count = video.favoriteCountText.ifBlank { "收藏" },
            label = "收藏",
            selected = video.userFavorited,
            modifier = Modifier.weight(1f),
            onClick = onFavorite
        )
        BiliMiaoVideoStatButton(
            icon = Icons.Default.Share,
            count = "分享",
            label = "分享",
            selected = false,
            modifier = Modifier.weight(1f),
            onClick = onShare
        )
    }
}

/** 播放/弹幕字段带着「播放」「弹幕」后缀，数据行只留数字，图标已经说明了含义。 */
private fun statNumber(text: String, fallback: String): String =
    text.substringBefore(' ').trim().ifBlank { fallback }

@Composable
private fun BiliMiaoVideoStatButton(
    icon: ImageVector,
    count: String,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val haptics = rememberAppHaptics()
    // B 站的操作栏是「图标 + 数字」横排，不是图标在上、文字在下的按钮。
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled) {
                haptics.tap()
                onClick()
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(18.dp),
            tint = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = count,
            color = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Native Android port of bilimiao2's VideoUpperBox author row.
 * Upstream: 10miaomiao/bilimiao2, VideoUpperBox.kt
 * Revision: d60a9477e7b3a3d1bfe7570e43ab9370803a8a6b, GPL-3.0.
 */
@Composable
internal fun BiliMiaoUploaderRow(
    name: String,
    subtitle: String,
    avatarUrl: String?,
    onOpenSpace: () -> Unit,
    onFollow: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = biliImageRequest(LocalContext.current, normalizeBiliAvatarUrl(avatarUrl)),
            contentDescription = "UP主头像",
            modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onOpenSpace),
            contentScale = ContentScale.Crop,
            placeholder = painterResource(R.drawable.bili_miao_guest_avatar),
            error = painterResource(R.drawable.bili_miao_guest_avatar)
        )
        Column(
            modifier = Modifier.weight(1f).padding(start = 10.dp).clickable(onClick = onOpenSpace),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = name,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle.ifBlank { "UP主" },
                modifier = Modifier.padding(top = 2.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        // 关注：粉色实心胶囊，固定 76 × 32dp。
        Surface(
            onClick = onFollow,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ) {
            Box(
                modifier = Modifier.size(width = 76.dp, height = 32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("关注", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/**
 * Native Android port of bilimiao2's VideoCoverBox presentation.
 * Upstream: 10miaomiao/bilimiao2, VideoCoverBox.kt
 * Revision: d60a9477e7b3a3d1bfe7570e43ab9370803a8a6b, GPL-3.0.
 */
@Composable
internal fun BiliMiaoVideoCoverPreview(
    coverUrl: String,
    title: String,
    duration: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(12.dp))
    ) {
        AsyncImage(
            model = biliImageRequest(LocalContext.current, coverUrl),
            contentDescription = title,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
            placeholder = painterResource(R.drawable.ic_video_placeholder),
            error = painterResource(R.drawable.ic_video_placeholder)
        )
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                color = Color.White,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (duration.isNotBlank()) {
                Text(
                    text = duration,
                    color = Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }
}

/**
 * Native Android port of bilimiao2's horizontally scrolling VideoPagesBox.
 * Upstream: 10miaomiao/bilimiao2, VideoPagesBox.kt
 * Revision: d60a9477e7b3a3d1bfe7570e43ab9370803a8a6b, GPL-3.0.
 */
@Composable
internal fun BiliMiaoPartStrip(
    pages: List<BiliVdlPage>,
    currentPage: Int,
    onSelectPage: (Int) -> Unit,
    onMoreClick: () -> Unit,
) {
    if (pages.isEmpty()) return
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "分P视频",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onMoreClick, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("全部 ${pages.size} P", color = MaterialTheme.colorScheme.primary)
            }
        }
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(pages, key = { it.pageNumber }) { page ->
                val selected = page.pageNumber == currentPage
                Surface(
                    modifier = Modifier.heightIn(min = 56.dp),
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
                    border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                    onClick = { onSelectPage(page.pageNumber) }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "P${page.pageNumber}",
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        Text(
                            page.part.ifBlank { "第${page.pageNumber}P" },
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
