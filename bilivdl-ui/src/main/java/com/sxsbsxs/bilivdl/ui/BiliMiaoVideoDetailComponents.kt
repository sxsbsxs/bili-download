package com.sxsbsxs.bilivdl.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
    onLike: () -> Unit,
    onCoin: () -> Unit,
    onFavorite: () -> Unit,
    onTriple: () -> Unit,
    onShare: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BiliMiaoVideoStatButton(
            icon = Icons.Default.ThumbUp,
            count = video.likeCountText.ifBlank { "点赞" },
            label = "点赞",
            selected = video.userLiked,
            onClick = onLike
        )
        BiliMiaoVideoStatButton(
            icon = Icons.Default.MonetizationOn,
            count = video.coinCountText.ifBlank { "投币" },
            label = "投币",
            selected = video.userCoin > 0,
            onClick = onCoin
        )
        BiliMiaoVideoStatButton(
            icon = Icons.Default.BookmarkBorder,
            count = video.favoriteCountText.ifBlank { "收藏" },
            label = "收藏",
            selected = video.userFavorited,
            onClick = onFavorite
        )
        BiliMiaoVideoStatButton(
            icon = Icons.Default.Favorite,
            count = "三连",
            label = "一键三连",
            selected = video.userLiked && video.userCoin >= 2 && video.userFavorited,
            onClick = onTriple
        )
        BiliMiaoVideoStatButton(
            icon = Icons.Default.Share,
            count = "分享",
            label = "分享",
            selected = false,
            onClick = onShare
        )
    }
}

@Composable
private fun BiliMiaoVideoStatButton(
    icon: ImageVector,
    count: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val haptics = rememberAppHaptics()
    Surface(
        onClick = { haptics.tap(); onClick() },
        modifier = Modifier.heightIn(min = 48.dp),
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) Color(0xFFFB7299).copy(alpha = 0.62f) else Color(0xFFE7E7EB)
        ),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(18.dp),
                tint = if (selected) Color(0xFFFB7299) else Color(0xFF777780)
            )
            Text(
                text = count,
                color = if (selected) Color(0xFFFB7299) else Color(0xFF303036),
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

/**
 * Native Android port of bilimiao2's VideoUpperBox author row.
 * Upstream: 10miaomiao/bilimiao2
 * File: VideoUpperBox.kt
 * Revision: d60a9477e7b3a3d1bfe7570e43ab9370803a8a6b
 * GPL-3.0; see third_party/ui-transplants/bilimiao2/LICENSE.
 */
@Composable
internal fun BiliMiaoUploaderRow(
    name: String,
    avatarUrl: String?,
    onOpenSpace: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .border(1.dp, Color(0xFFE7E7EB), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = biliImageRequest(LocalContext.current, avatarUrl),
            contentDescription = "UP主头像",
            modifier = Modifier.size(44.dp).clip(CircleShape),
            placeholder = painterResource(R.drawable.bili_miao_guest_avatar),
            error = painterResource(R.drawable.bili_miao_guest_avatar)
        )
        Column(
            modifier = Modifier.weight(1f).padding(start = 10.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "UP主",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline
            )
        }
        TextButton(onClick = onOpenSpace, modifier = Modifier.heightIn(min = 48.dp)) {
            Text("进入空间", color = Color(0xFFFB7299), fontSize = 13.sp, fontWeight = FontWeight.Medium)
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
            .clip(RoundedCornerShape(10.dp))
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
                Text("全部 ${pages.size} P", color = Color(0xFFFB7299))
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
                    shape = RoundedCornerShape(9.dp),
                    color = if (selected) Color.White else MaterialTheme.colorScheme.surfaceVariant,
                    border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFB7299)) else null,
                    onClick = { onSelectPage(page.pageNumber) }
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "P${page.pageNumber}",
                            color = if (selected) Color(0xFFFB7299) else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        Text(
                            page.part.ifBlank { "第\${page.pageNumber}P" },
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
