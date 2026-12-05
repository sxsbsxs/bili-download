package com.sxsbsxs.bilivdl.ui

import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.sxsbsxs.bilivdl.ui.databinding.ItemCommentBinding

class CommentAdapter(
    private val onReplies: (BiliVdlComment) -> Unit,
    private val onLike: (BiliVdlComment) -> Unit,
    private val onUserProfile: (BiliVdlComment) -> Unit,
    private val onReport: (BiliVdlComment) -> Unit,
    private val onDelete: (BiliVdlComment) -> Unit
) : RecyclerView.Adapter<CommentAdapter.Holder>() {
    private val data = mutableListOf<BiliVdlComment>()
    private val pendingLikeIds = mutableSetOf<Long>()

    fun setLikePending(commentId: Long, pending: Boolean) {
        val changed = if (pending) pendingLikeIds.add(commentId) else pendingLikeIds.remove(commentId)
        if (!changed) return
        val index = data.indexOfFirst { it.id == commentId }
        if (index >= 0) notifyItemChanged(index)
    }

    fun updateLike(commentId: Long, liked: Boolean) {
        val index = data.indexOfFirst { it.id == commentId }
        if (index < 0) return
        val old = data[index]
        if (old.liked == liked) return
        data[index] = old.copy(
            liked = liked,
            likes = (old.likes + if (liked) 1 else -1).coerceAtLeast(0)
        )
        notifyItemChanged(index)
    }

    fun submit(items: List<BiliVdlComment>, append: Boolean = false) {
        if (!append) data.clear()
        val known = data.mapTo(hashSetOf()) { it.id }
        data.addAll(items.filter { it.id !in known })
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val binding = ItemCommentBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return Holder(binding, onReplies, onLike, onUserProfile, onReport, onDelete) { id ->
            id in pendingLikeIds
        }
    }

    override fun getItemCount(): Int = data.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(data[position])
    }

    override fun onViewRecycled(holder: Holder) {
        holder.clearAvatarRequest()
        super.onViewRecycled(holder)
    }

    class Holder(
        private val binding: ItemCommentBinding,
        private val onReplies: (BiliVdlComment) -> Unit,
        private val onLike: (BiliVdlComment) -> Unit,
        private val onUserProfile: (BiliVdlComment) -> Unit,
        private val onReport: (BiliVdlComment) -> Unit,
        private val onDelete: (BiliVdlComment) -> Unit,
        private val isLikePending: (Long) -> Boolean
    ) : RecyclerView.ViewHolder(binding.root) {
        fun clearAvatarRequest() {
            Glide.with(binding.root).clear(binding.commentAvatar)
        }

        fun bind(comment: BiliVdlComment) {
            binding.commentUser.text = comment.user
            binding.commentMeta.text = comment.timeText
            binding.commentMeta.visibility = if (comment.timeText.isBlank()) View.GONE else View.VISIBLE
            binding.commentUpper.visibility = if (comment.isUploader) View.VISIBLE else View.GONE
            binding.commentText.text = comment.text
            binding.root.setOnClickListener {
                binding.root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onReplies(comment)
            }
            Glide.with(binding.root).clear(binding.commentAvatar)
            val avatarUrl = comment.avatarUrl?.trim().orEmpty()
            if (avatarUrl.isBlank()) {
                binding.commentAvatar.setImageResource(R.drawable.ic_account_placeholder)
            } else {
                val normalizedAvatar = when {
                    avatarUrl.startsWith("//") -> "https:" + avatarUrl
                    avatarUrl.startsWith("http://", true) -> "https://" + avatarUrl.substringAfter("://")
                    else -> avatarUrl
                }
                val avatarRequest = GlideUrl(
                    normalizedAvatar,
                    LazyHeaders.Builder()
                        .addHeader("Referer", "https://www.bilibili.com/")
                        .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
                        .build()
                )
                Glide.with(binding.root)
                    .load(avatarRequest)
                    .circleCrop()
                    .placeholder(R.drawable.ic_account_placeholder)
                    .error(R.drawable.ic_account_placeholder)
                    .into(binding.commentAvatar)
            }

            val canOpenProfile = comment.userMid > 0L
            val openProfile = { if (canOpenProfile) onUserProfile(comment) }
            binding.commentAvatar.contentDescription = if (canOpenProfile) {
                "查看 ${comment.user} 的主页"
            } else {
                "评论者头像"
            }
            binding.commentAvatar.setOnClickListener {
                binding.root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                openProfile()
            }
            binding.commentAvatar.isClickable = canOpenProfile
            binding.commentAvatar.isFocusable = canOpenProfile
            binding.commentUser.setOnClickListener {
                binding.root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                openProfile()
            }
            binding.commentUser.isClickable = canOpenProfile
            binding.commentUser.isFocusable = canOpenProfile
            binding.commentReport.visibility = if (comment.ownedByMe) View.GONE else View.VISIBLE
            binding.commentReport.setCompoundDrawablesWithIntrinsicBounds(
                tintedIcon(R.drawable.ic_flag, R.color.content_secondary), null, null, null
            )
            binding.commentReport.compoundDrawablePadding = dp(4)
            binding.commentReport.setOnClickListener {
                binding.root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onReport(comment)
            }
            binding.commentDelete.visibility = if (comment.ownedByMe) View.VISIBLE else View.GONE
            binding.commentDelete.setCompoundDrawablesWithIntrinsicBounds(
                tintedIcon(R.drawable.ic_trash, R.color.status_error), null, null, null
            )
            binding.commentDelete.compoundDrawablePadding = dp(4)
            binding.commentDelete.setOnClickListener {
                if (comment.ownedByMe) {
                    binding.root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                    onDelete(comment)
                }
            }
            binding.commentLikes.text = (if (comment.liked) "已赞 " else "") + comment.likes
            binding.commentLikes.setCompoundDrawablesWithIntrinsicBounds(
                tintedIcon(
                    R.drawable.ic_action_like,
                    if (comment.liked) R.color.brand else R.color.content_secondary
                ), null, null, null
            )
            binding.commentLikes.compoundDrawablePadding = dp(5)
            binding.commentLikes.setTextColor(
                ContextCompat.getColor(
                    binding.root.context,
                    if (comment.liked) R.color.brand_dark else R.color.content_secondary
                )
            )
            val likePending = isLikePending(comment.id)
            binding.commentLikes.isEnabled = !likePending
            binding.commentLikes.alpha = if (likePending) 0.55f else 1f
            binding.commentLikes.contentDescription = when {
                likePending -> "正在提交评论点赞"
                comment.liked -> "取消评论点赞"
                else -> "点赞评论"
            }
            binding.commentReplies.text =
                if (comment.replyCount > 0) "查看 " + comment.replyCount + " 条回复" else "回复"
            binding.commentReplies.setCompoundDrawablesWithIntrinsicBounds(
                tintedIcon(R.drawable.ic_action_danmaku, R.color.content_secondary), null, null, null
            )
            binding.commentReplies.compoundDrawablePadding = dp(5)
            binding.commentReplies.setOnClickListener {
                binding.root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onReplies(comment)
            }
            binding.commentLikes.setOnClickListener {
                binding.root.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                onLike(comment)
            }
        }

        private fun tintedIcon(resource: Int, color: Int) =
            ContextCompat.getDrawable(binding.root.context, resource)?.mutate()?.also {
                DrawableCompat.setTint(
                    it,
                    ContextCompat.getColor(binding.root.context, color)
                )
            }

        private fun dp(value: Int): Int =
            (value * binding.root.resources.displayMetrics.density + 0.5f).toInt()
    }
}
