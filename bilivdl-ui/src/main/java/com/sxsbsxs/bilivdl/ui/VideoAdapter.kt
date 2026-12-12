package com.sxsbsxs.bilivdl.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.sxsbsxs.bilivdl.ui.databinding.ItemVideoBinding
import com.sxsbsxs.bilivdl.ui.databinding.ItemVideoSkeletonBinding

/** Shared poster card adapter for home recommendations and inline search results. */
class VideoAdapter(
    private val onClick: (BiliVdlVideo) -> Unit,
    private val onUserClick: (Long) -> Unit = {},
    private val compact: Boolean = false
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private val items = mutableListOf<BiliVdlVideo>()
    private var skeletonCount = 0

    fun showSkeletons(count: Int = 4) {
        items.clear()
        skeletonCount = count.coerceIn(1, 8)
        notifyDataSetChanged()
    }

    fun submitList(list: List<BiliVdlVideo>) {
        val nextItems = list.toList()
        if (skeletonCount > 0) {
            skeletonCount = 0
            items.clear()
            items.addAll(nextItems)
            notifyDataSetChanged()
            return
        }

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

    override fun getItemCount() = skeletonCount + items.size

    override fun getItemViewType(position: Int) =
        if (position < skeletonCount) VIEW_TYPE_SKELETON else VIEW_TYPE_VIDEO

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == VIEW_TYPE_SKELETON) {
            SkeletonHolder(ItemVideoSkeletonBinding.inflate(inflater, parent, false))
        } else {
            Holder(ItemVideoBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (holder) {
            is SkeletonHolder -> holder.startPulse()
            is Holder -> holder.bind(items[position - skeletonCount])
        }
    }

    override fun onViewAttachedToWindow(holder: RecyclerView.ViewHolder) {
        super.onViewAttachedToWindow(holder)
        (holder as? SkeletonHolder)?.startPulse()
    }

    override fun onViewDetachedFromWindow(holder: RecyclerView.ViewHolder) {
        (holder as? SkeletonHolder)?.stopPulse()
        super.onViewDetachedFromWindow(holder)
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        when (holder) {
            is Holder -> {
                Glide.with(holder.itemView).clear(holder.binding.videoCover)
                Glide.with(holder.itemView).clear(holder.binding.videoAuthorAvatar)
            }
            is SkeletonHolder -> holder.stopPulse()
        }
        super.onViewRecycled(holder)
    }

    class SkeletonHolder(private val binding: ItemVideoSkeletonBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun startPulse() {
            BiliVdlUiKit.updatePosterFrameHeight(itemView, binding.skeletonCoverFrame)
            if (itemView.animation != null) return
            itemView.startAnimation(
                AlphaAnimation(0.76f, 1f).apply {
                    duration = 950L
                    repeatMode = Animation.REVERSE
                    repeatCount = Animation.INFINITE
                }
            )
        }

        fun stopPulse() {
            itemView.clearAnimation()
            itemView.alpha = 1f
        }
    }

    inner class Holder(val binding: ItemVideoBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(video: BiliVdlVideo) {
            BiliVdlUiKit.updatePosterFrameHeight(itemView, binding.videoCoverFrame)
            binding.videoAuthorRow.visibility = if (compact) android.view.View.GONE else android.view.View.VISIBLE
            if (compact) {
                binding.root.cardElevation = 0f
                binding.root.radius = 0f
                binding.root.strokeWidth = 0
                binding.root.setCardBackgroundColor(android.graphics.Color.TRANSPARENT)
            }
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
                LazyHeaders.Builder()
                    .addHeader("Referer", "https://www.bilibili.com/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
                    .build()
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
            binding.videoDuration.text = formatDuration(video.duration)
            binding.videoDuration.visibility = if (video.targetUrl.isNullOrBlank()) {
                android.view.View.VISIBLE
            } else {
                android.view.View.GONE
            }
            binding.videoCover.contentDescription = video.title

            val imageUrl = video.cover.trim().let {
                when {
                    it.startsWith("//") -> "https:" + it
                    it.startsWith("http://") -> "https://" + it.removePrefix("http://")
                    else -> it
                }
            }
            val headers = LazyHeaders.Builder()
                .addHeader("Referer", "https://www.bilibili.com/")
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
                .build()

            binding.videoCover.setImageResource(R.drawable.bg_video_cover)
            Glide.with(binding.videoCover)
                .load(GlideUrl(imageUrl, headers))
                .placeholder(R.drawable.bg_video_cover)
                .error(R.drawable.bg_video_cover)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .override(720, 405)
                .centerCrop()
                .into(binding.videoCover)

            binding.root.setOnClickListener { onClick(video) }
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

    private companion object {
        const val VIEW_TYPE_VIDEO = 0
        const val VIEW_TYPE_SKELETON = 1
    }
}
