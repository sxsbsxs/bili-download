package com.sxsbsxs.bilivdl.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.ThumbUpOffAlt
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.happycola233.bilitools.ui.haptics.rememberAppHaptics

/**
 * Direct layout transplant from bilimiao2 ReplyItemBox.kt.
 *
 * Upstream: https://github.com/10miaomiao/bilimiao2
 * Source: bilimiao-compose/src/commonMain/kotlin/cn/a10miaomiao/bilimiao/compose/components/community/ReplyItemBox.kt
 * Upstream revision: d60a9477e7b3a3d1bfe7570e43ab9370803a8a6b
 * Adaptation: maps the original item presentation to BiliDl's BiliVdlComment
 * model and replaces KMP image/icon helpers with the Android module's Coil
 * loader and Material icon resources. Layout hierarchy and interaction roles
 * remain based on the upstream component. GPL-3.0; see third_party/ui-transplants/bilimiao2/LICENSE.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BiliMiaoReplyItem(
    comment: BiliVdlComment,
    onAvatarClick: () -> Unit,
    onLikeClick: () -> Unit,
    onReplyClick: () -> Unit,
    onMoreClick: () -> Unit,
    onLinkClick: (String) -> Unit = {}
) {
    val haptics = rememberAppHaptics()
    val rowInteraction = remember { MutableInteractionSource() }
    val linkColor = MaterialTheme.colorScheme.primary
    val currentOnLinkClick = rememberUpdatedState(onLinkClick)
    val linkedComment = remember(comment.text, linkColor) {
        commentLinkText(comment.text, linkColor) { currentOnLinkClick.value(it) }
    }
    var menuExpanded by remember(comment.id) { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(interactionSource = rowInteraction, indication = null) {
                    haptics.tap()
                    onReplyClick()
                }
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            AsyncImage(
                model = biliImageRequest(androidx.compose.ui.platform.LocalContext.current, comment.avatarUrl),
                contentDescription = "查看 ${comment.user} 的主页",
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(enabled = comment.userMid > 0L, onClick = onAvatarClick),
                placeholder = androidx.compose.ui.res.painterResource(R.drawable.bili_miao_guest_avatar),
                error = androidx.compose.ui.res.painterResource(R.drawable.bili_miao_guest_avatar)
            )
            Column(Modifier.padding(start = 10.dp).weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = comment.user,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.clickable(enabled = comment.userMid > 0L, onClick = onAvatarClick)
                    )
                    if (comment.isUploader) {
                        Text(
                            text = "UP主",
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(vertical = 2.dp, horizontal = 4.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 10.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.MoreHoriz, contentDescription = "更多评论操作", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (menuExpanded) {
                        ModalBottomSheet(
                            onDismissRequest = { menuExpanded = false },
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            tonalElevation = 0.dp,
                            dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outlineVariant) }
                        ) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp)) {
                                Text(
                                    "评论操作",
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 12.dp)
                                )
                                Row(
                                    Modifier.fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { menuExpanded = false; onMoreClick() }
                                        .padding(horizontal = 12.dp, vertical = 15.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (comment.ownedByMe) Icons.Default.DeleteOutline else Icons.Default.Flag,
                                        contentDescription = null,
                                        tint = if (comment.ownedByMe) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        if (comment.ownedByMe) "删除评论" else "举报评论",
                                        modifier = Modifier.padding(start = 12.dp),
                                        color = if (comment.ownedByMe) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }
                }
                if (comment.timeText.isNotBlank() || comment.floor > 0L || comment.location.isNotBlank()) {
                    Row(
                        modifier = Modifier.padding(bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (comment.timeText.isNotBlank()) {
                            Text(
                                text = comment.timeText,
                                maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        if (comment.floor > 0L) {
                            Text(
                                text = "#${comment.floor}",
                                maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        if (comment.location.isNotBlank()) {
                            Text(
                                text = comment.location,
                                maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
                SelectionContainer {
                    Text(
                        text = linkedComment,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                    )
                }
                Row(
                    modifier = Modifier.padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(40.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(
                                onClick = { haptics.tap(); onLikeClick() },
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            )
                            .padding(vertical = 5.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (comment.liked) Icons.Default.ThumbUp else Icons.Default.ThumbUpOffAlt,
                            contentDescription = if (comment.liked) "取消点赞" else "点赞评论",
                            tint = if (comment.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 4.dp).size(14.dp)
                        )
                        Text(
                            text = comment.likes.coerceAtLeast(0).toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(
                                onClick = { haptics.tap(); onReplyClick() },
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            )
                            .padding(vertical = 5.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Forum,
                            contentDescription = "回复评论",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(end = 4.dp).size(14.dp)
                        )
                        Text(
                            text = if (comment.replyCount > 0L) "查看 ${comment.replyCount} 条回复" else "回复",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            thickness = 0.5.dp,
            modifier = Modifier.padding(start = 66.dp)
        )
    }
}

private val commentLinkPattern = Regex(
    """(?i)(https?://[^\s<>"']+|(?:www\.|m\.)?(?:bilibili\.com|b23\.tv)/[^\s<>"']+|(?<![0-9A-Za-z])BV[0-9A-Za-z]{10}(?![0-9A-Za-z])|(?<![0-9A-Za-z])av\d+(?![0-9A-Za-z]))"""
)

private val commentLinkTrailingChars = charArrayOf(
    '.', ',', ';', ':', '!', '?', ')', ']', '}', '>', '，', '。', '；',
    '：', '！', '？', '）', '】', '》', '"', '\''
)

private fun commentLinkText(
    text: String,
    linkColor: androidx.compose.ui.graphics.Color,
    onLinkClick: (String) -> Unit
) = buildAnnotatedString {
    val linkStyles = TextLinkStyles(
        style = SpanStyle(color = linkColor, textDecoration = TextDecoration.None)
    )
    var cursor = 0
    commentLinkPattern.findAll(text).forEach { match ->
        val raw = match.value
        val visible = raw.trimEnd(*commentLinkTrailingChars)
        if (visible.isNotEmpty()) {
            append(text.substring(cursor, match.range.first))
            val target = commentLinkTarget(visible)
            withLink(
                LinkAnnotation.Clickable(
                    tag = target,
                    styles = linkStyles,
                    linkInteractionListener = object : LinkInteractionListener {
                        override fun onClick(link: LinkAnnotation) {
                            onLinkClick(target)
                        }
                    }
                )
            ) {
                append(visible)
            }
            val visibleEnd = match.range.first + visible.length
            if (visibleEnd <= match.range.last) {
                append(text.substring(visibleEnd, match.range.last + 1))
            }
            cursor = match.range.last + 1
        }
    }
    if (cursor < text.length) append(text.substring(cursor))
}

private fun commentLinkTarget(raw: String): String = when {
    raw.startsWith("BV", ignoreCase = true) ->
        "https://www.bilibili.com/video/$raw"
    raw.startsWith("av", ignoreCase = true) && raw.drop(2).all(Char::isDigit) ->
        "https://www.bilibili.com/video/av${raw.drop(2)}"
    raw.startsWith("http", ignoreCase = true) -> raw
    else -> "https://$raw"
}
