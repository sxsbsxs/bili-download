package com.sxsbsxs.bilivdl.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.sxsbsxs.bilivdl.ui.databinding.ItemCommentBinding

class CommentAdapter(
    private val onReplies: (BiliVdlComment) -> Unit,
    private val onLike: (BiliVdlComment) -> Unit,
    private val onUserProfile: (BiliVdlComment) -> Unit,
    private val onReport: (BiliVdlComment) -> Unit
) : RecyclerView.Adapter<CommentAdapter.Holder>() {
    private val data = mutableListOf<BiliVdlComment>()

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
        return Holder(binding, onReplies, onLike, onUserProfile, onReport)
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
        private val onReport: (BiliVdlComment) -> Unit
    ) : RecyclerView.ViewHolder(binding.root) {
        fun clearAvatarRequest() {
            Glide.with(binding.root).clear(binding.commentAvatar)
        }

        fun bind(comment: BiliVdlComment) {
            binding.commentUser.text = comment.user
            binding.commentText.text = comment.text
            Glide.with(binding.root).clear(binding.commentAvatar)
            val avatarUrl = comment.avatarUrl?.trim().orEmpty()
            if (avatarUrl.isBlank()) {
                binding.commentAvatar.setImageResource(R.drawable.ic_account_placeholder)
            } else {
                Glide.with(binding.root)
                    .load(avatarUrl)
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
            binding.commentAvatar.setOnClickListener { openProfile() }
            binding.commentAvatar.isClickable = canOpenProfile
            binding.commentAvatar.isFocusable = canOpenProfile
            binding.commentUser.setOnClickListener { openProfile() }
            binding.commentUser.isClickable = canOpenProfile
            binding.commentUser.isFocusable = canOpenProfile
            binding.commentReport.setOnClickListener { onReport(comment) }
            binding.commentLikes.text =
                (if (comment.liked) "👍 已赞 " else "👍 ") + comment.likes
            binding.commentReplies.text =
                if (comment.replyCount > 0) "查看 " + comment.replyCount + " 条回复" else "回复"
            binding.commentReplies.setOnClickListener { onReplies(comment) }
            binding.commentLikes.setOnClickListener { onLike(comment) }
        }
    }
}
