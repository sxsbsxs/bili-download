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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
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
    onMoreClick: () -> Unit
) {
    val haptics = rememberAppHaptics()
    val rowInteraction = remember { MutableInteractionSource() }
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
                    .size(36.dp)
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
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable(enabled = comment.userMid > 0L, onClick = onAvatarClick)
                    )
                    if (comment.isPinned) {
                        // B 站的置顶标识：主色描边的小标签。
                        Text(
                            text = "置顶",
                            maxLines = 1,
                            modifier = Modifier
                                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 9.sp,
                            lineHeight = 9.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (comment.isUploader) {
                        Text(
                            text = "UP主",
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(vertical = 2.dp, horizontal = 4.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontSize = 9.sp,
                            lineHeight = 9.sp,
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
                // 评论里的「[表情]」按 B 站 的做法内联成小图，取不到图时保留原文。
                val emoteInline = remember(comment.emotes) {
                    comment.emotes.mapValues { (_, url) ->
                        InlineTextContent(
                            Placeholder(18.sp, 18.sp, PlaceholderVerticalAlign.Center)
                        ) {
                            SubcomposeAsyncImage(
                                model = biliImageRequest(
                                    androidx.compose.ui.platform.LocalContext.current,
                                    url
                                ),
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                val bodyText = remember(comment.text, comment.emotes) {
                    buildEmojiAnnotatedString(comment.text, comment.emotes)
                }
                SelectionContainer {
                    Text(
                        text = bodyText,
                        inlineContent = emoteInline,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                    )
                }
                // B 站的评论底部是「时间 · IP 属地」在左、点赞在右。
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val metaText = listOfNotNull(
                        comment.timeText.takeIf { it.isNotBlank() },
                        comment.location.takeIf { it.isNotBlank() }
                    ).joinToString("  ·  ")
                    if (metaText.isNotBlank()) {
                        Text(
                            text = metaText,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(
                                onClick = { haptics.tap(); onLikeClick() },
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            )
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (comment.liked) Icons.Default.ThumbUp else Icons.Default.ThumbUpOffAlt,
                            contentDescription = if (comment.liked) "取消点赞" else "点赞评论",
                            tint = if (comment.liked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 3.dp).size(14.dp)
                        )
                        Text(
                            text = comment.likes.coerceAtLeast(0).toString(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    }
                }
                // 楼中楼入口：浅灰圆角底，和 B 站的回复预览块一致。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .clickable(
                            onClick = { haptics.tap(); onReplyClick() },
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        )
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Forum,
                        contentDescription = "回复评论",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 4.dp).size(14.dp)
                    )
                    Text(
                        text = if (comment.replyCount > 0L) "${comment.replyCount} 条回复" else "回复",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
            }
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            thickness = 1.dp,
            modifier = Modifier.padding(start = 62.dp)
        )
    }
}

/** 把评论正文里的「[表情]」替换成内联图片占位，未知表情保留原文。 */
private fun buildEmojiAnnotatedString(text: String, emotes: Map<String, String>): AnnotatedString {
    if (emotes.isEmpty() || text.isEmpty()) return AnnotatedString(text)
    val builder = AnnotatedString.Builder()
    var index = 0
    while (index < text.length) {
        val start = text.indexOf('[', index)
        val end = if (start >= 0) text.indexOf(']', start) else -1
        if (start < 0 || end < 0) {
            builder.append(text.substring(index))
            break
        }
        val token = text.substring(start, end + 1)
        if (emotes[token] == null) {
            builder.append(text.substring(index, end + 1))
            index = end + 1
            continue
        }
        builder.append(text.substring(index, start))
        builder.appendInlineContent(token, token)
        index = end + 1
    }
    return builder.toAnnotatedString()
}
