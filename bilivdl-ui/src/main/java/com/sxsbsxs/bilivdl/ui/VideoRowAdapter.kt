package com.sxsbsxs.bilivdl.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.sxsbsxs.bilivdl.ui.databinding.ItemVideoRowBinding

/**
 * 单列投稿列表：封面在左、标题与 UP 主信息在右。
 * B 站/bilimiao 的投稿页都是竖着一条条排，不用网格。
 */
class VideoRowAdapter(
    private val onClick: (BiliVdlVideo) -> Unit,
    private val onUserClick: (Long) -> Unit = {}
) : RecyclerView.Adapter<VideoRowAdapter.Holder>() {
    private val items = mutableListOf<BiliVdlVideo>()

    fun submitList(list: List<BiliVdlVideo>) {
        val nextItems = list.toList()
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = items.size
            override fun getNewListSize() = nextItems.size

            override fun areItemsTheSame(oldPosition: Int, newPosition: Int): Boolean =
                identity(items[oldPosition]) == identity(nextItems[newPosition])

            override fun areContentsTheSame(oldPosition: Int, newPosition: Int): Boolean {
                val old = items[oldPosition]
                val new = nextItems[newPosition]
                return old.title == new.title &&
                    old.author == new.author &&
                    old.authorMid == new.authorMid &&
                    old.authorAvatarUrl == new.authorAvatarUrl &&
                    old.play == new.play &&
                    old.duration == new.duration &&
                    old.cover == new.cover &&
                    old.targetUrl == new.targetUrl
            }
        })
        items.clear()
        items.addAll(nextItems)
        diff.dispatchUpdatesTo(this)
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemVideoRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun onViewRecycled(holder: Holder) {
        Glide.with(holder.itemView).clear(holder.binding.videoCover)
        Glide.with(holder.itemView).clear(holder.binding.videoAuthorAvatar)
        super.onViewRecycled(holder)
    }

    inner class Holder(val binding: ItemVideoRowBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(video: BiliVdlVideo) {
            binding.videoTitle.text = video.title
            binding.videoAuthor.text = video.author
            binding.videoAuthor.contentDescription = "查看 " + video.author + " 的主页"
            binding.videoAuthorAvatar.contentDescription = "查看 " + video.author + " 的主页"
            val openAuthor = {
                if (video.authorMid > 0L) onUserClick(video.authorMid)
            }
            binding.videoAuthor.setOnClickListener { openAuthor() }
            binding.videoAuthor.isClickable = video.authorMid > 0L
            binding.videoAuthorAvatar.setOnClickListener { openAuthor() }
            binding.videoAuthorAvatar.isClickable = video.authorMid > 0L

            val avatarUrl = video.authorAvatarUrl.orEmpty().trim()
            val avatarSource = if (avatarUrl.isBlank()) null else GlideUrl(
                when {
                    avatarUrl.startsWith("//") -> "https:" + avatarUrl
                    avatarUrl.startsWith("http://") -> "https://" + avatarUrl.removePrefix("http://")
                    else -> avatarUrl
                },
                headers()
            )
            Glide.with(binding.videoAuthorAvatar).clear(binding.videoAuthorAvatar)
            if (avatarSource == null) {
                binding.videoAuthorAvatar.setImageResource(R.drawable.ic_account_placeholder)
            } else {
                Glide.with(binding.videoAuthorAvatar)
                    .load(avatarSource)
                    .circleCrop()
                    .placeholder(R.drawable.ic_account_placeholder)
                    .error(R.drawable.ic_account_placeholder)
                    .into(binding.videoAuthorAvatar)
            }

            binding.videoMeta.text = if (video.targetUrl.isNullOrBlank()) {
                "播放 " + video.play
            } else {
                video.play
            }
            binding.videoMeta.visibility =
                if (binding.videoMeta.text.isNullOrBlank()) android.view.View.GONE
                else android.view.View.VISIBLE
            binding.videoDuration.text = formatDuration(video.duration)
            binding.videoDuration.visibility = if (video.targetUrl.isNullOrBlank()) {
                android.view.View.VISIBLE
            } else {
                android.view.View.GONE
            }
            binding.videoCover.contentDescription = video.title

            val imageUrl = normalizeUrl(video.cover)
            binding.videoCover.setImageResource(R.drawable.bg_video_cover)
            Glide.with(binding.videoCover)
                .load(GlideUrl(imageUrl, headers()))
                .placeholder(R.drawable.bg_video_cover)
                .error(R.drawable.bg_video_cover)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .override(720, 405)
                .centerCrop()
                .into(binding.videoCover)

            binding.root.setOnClickListener { onClick(video) }
        }
    }

    private fun headers(): LazyHeaders = LazyHeaders.Builder()
        .addHeader("Referer", "https://www.bilibili.com/")
        .addHeader(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
        )
        .build()

    private fun normalizeUrl(raw: String): String = raw.trim().let {
        when {
            it.startsWith("//") -> "https:" + it
            it.startsWith("http://") -> "https://" + it.removePrefix("http://")
            else -> it
        }
    }

    private fun identity(video: BiliVdlVideo): String =
        video.targetUrl?.takeIf { it.isNotBlank() }
            ?: video.bvid.takeIf { it.isNotBlank() }
            ?: "av${video.aid}"

    private fun formatDuration(raw: String): String {
        val value = raw.trim()
        if (value.isBlank()) return "--:--"
        if (value.contains(':')) return value
        val seconds = value.toLongOrNull() ?: return value
        val safe = seconds.coerceAtLeast(0L)
        val hours = safe / 3600L
        val minutes = (safe % 3600L) / 60L
        val remainder = safe % 60L
        return if (hours > 0L) {
            String.format(java.util.Locale.ROOT, "%d:%02d:%02d", hours, minutes, remainder)
        } else {
            String.format(java.util.Locale.ROOT, "%d:%02d", minutes, remainder)
        }
    }
}
