package com.sxsbsxs.bilivdl.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.sxsbsxs.bilivdl.ui.databinding.ItemVideoBinding

/** Shared video poster card used by both home recommendations and search results. */
class VideoAdapter(
    private val onClick: (BiliVdlVideo) -> Unit,
    private val onUserClick: (Long) -> Unit = {}
) : RecyclerView.Adapter<VideoAdapter.Holder>() {
    private val items = mutableListOf<BiliVdlVideo>()

    fun submitList(list: List<BiliVdlVideo>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemVideoBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(items[position])

    override fun onViewRecycled(holder: Holder) {
        Glide.with(holder.itemView).clear(holder.binding.videoCover)
        Glide.with(holder.itemView).clear(holder.binding.videoAuthorAvatar)
        super.onViewRecycled(holder)
    }

    inner class Holder(val binding: ItemVideoBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(video: BiliVdlVideo) {
            binding.videoTitle.text = video.title
            binding.videoAuthor.text = video.author
            binding.videoAuthor.contentDescription = "查看 ${video.author} 的主页"
            binding.videoAuthorAvatar.contentDescription = "查看 ${video.author} 的主页"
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
                    avatarUrl.startsWith("//") -> "https:$avatarUrl"
                    avatarUrl.startsWith("http://") -> "https://${avatarUrl.removePrefix("http://")}"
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

            binding.videoMeta.text = "播放 " + video.play
            binding.videoDuration.text = video.duration
            binding.videoCover.contentDescription = video.title

            val imageUrl = video.cover.trim().let {
                when {
                    it.startsWith("//") -> "https:$it"
                    it.startsWith("http://") -> "https://" + it.removePrefix("http://")
                    else -> it
                }
            }
            val headers = LazyHeaders.Builder()
                .addHeader("Referer", "https://www.bilibili.com/")
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
                .build()

            binding.videoCover.setImageResource(R.drawable.bg_empty_card)
            Glide.with(binding.videoCover)
                .load(GlideUrl(imageUrl, headers))
                .placeholder(R.drawable.bg_empty_card)
                .error(R.drawable.bg_empty_card)
                .diskCacheStrategy(DiskCacheStrategy.ALL)
                .override(720, 405)
                .centerCrop()
                .into(binding.videoCover)

            binding.root.setOnClickListener { onClick(video) }
        }
    }
}
