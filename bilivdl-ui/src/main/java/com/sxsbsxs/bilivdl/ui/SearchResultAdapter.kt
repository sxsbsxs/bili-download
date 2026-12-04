package com.sxsbsxs.bilivdl.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.sxsbsxs.bilivdl.ui.databinding.ItemSearchResultBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Search-specific, information-dense rows; the home feed keeps its poster grid. */
class SearchResultAdapter(
    private val onClick: (BiliVdlVideo) -> Unit,
    private val onUserClick: (Long) -> Unit = {}
) : RecyclerView.Adapter<SearchResultAdapter.Holder>() {
    private val items = mutableListOf<BiliVdlVideo>()

    fun submitList(list: List<BiliVdlVideo>) {
        val next = list.toList()
        val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = items.size
            override fun getNewListSize() = next.size

            override fun areItemsTheSame(oldPosition: Int, newPosition: Int): Boolean =
                identity(items[oldPosition]) == identity(next[newPosition])

            override fun areContentsTheSame(oldPosition: Int, newPosition: Int): Boolean =
                items[oldPosition] == next[newPosition]
        })
        items.clear()
        items.addAll(next)
        diff.dispatchUpdatesTo(this)
    }

    override fun getItemCount() = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(ItemSearchResultBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: Holder, position: Int) =
        holder.bind(items[position])

    override fun onViewRecycled(holder: Holder) {
        Glide.with(holder.itemView).clear(holder.binding.searchVideoCover)
        super.onViewRecycled(holder)
    }

    inner class Holder(val binding: ItemSearchResultBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(video: BiliVdlVideo) {
            binding.searchVideoTitle.text = video.title
            binding.searchVideoKind.text = video.kindLabel.ifBlank { "视频" }
            binding.searchVideoAuthor.text = video.author.ifBlank { "未知 UP 主" }
            binding.searchVideoAuthor.contentDescription = "查看 ${video.author} 的主页"
            binding.searchVideoAuthor.setOnClickListener {
                if (video.authorMid > 0L) onUserClick(video.authorMid)
            }
            binding.searchVideoAuthor.isClickable = video.authorMid > 0L
            binding.searchVideoDuration.text = video.duration
            binding.searchVideoDuration.visibility =
                if (video.duration.isBlank()) android.view.View.GONE else android.view.View.VISIBLE

            val metadata = if (video.kindLabel == "视频") {
                buildList {
                    video.play.takeIf { it.isNotBlank() }?.let { add("播放 $it") }
                    video.danmaku.takeIf { it.isNotBlank() && it != "0" }?.let { add("弹幕 $it") }
                    if (video.publishTime > 0L) {
                        add(
                            SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                .format(Date(video.publishTime * 1000L))
                        )
                    }
                }
            } else {
                listOf(video.play.takeIf { it.isNotBlank() } ?: "B站内容")
            }
            binding.searchVideoMeta.text = metadata.joinToString(" · ")

            val coverUrl = video.cover.trim().let {
                when {
                    it.isBlank() -> ""
                    it.startsWith("//") -> "https:$it"
                    it.startsWith("http://") -> "https://${it.removePrefix("http://")}"
                    else -> it
                }
            }
            if (coverUrl.isBlank()) {
                Glide.with(binding.searchVideoCover).clear(binding.searchVideoCover)
                binding.searchVideoCover.setImageResource(R.drawable.bg_video_cover)
            } else {
                val source = GlideUrl(
                    coverUrl,
                    LazyHeaders.Builder()
                        .addHeader("Referer", "https://www.bilibili.com/")
                        .addHeader(
                            "User-Agent",
                            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
                        )
                        .build()
                )
                Glide.with(binding.searchVideoCover)
                    .load(source)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .centerCrop()
                    .placeholder(R.drawable.bg_video_cover)
                    .error(R.drawable.bg_video_cover)
                    .into(binding.searchVideoCover)
            }
            binding.root.contentDescription =
                "${video.kindLabel}，${video.title}，${video.author}，${binding.searchVideoMeta.text}"
            binding.root.setOnClickListener { onClick(video) }
        }
    }

    private fun identity(video: BiliVdlVideo): String =
        if (video.kindLabel == "UP主" && video.authorMid > 0L) {
            "mid:${video.authorMid}"
        } else {
            video.targetUrl?.takeIf { it.isNotBlank() }
                ?: video.bvid.takeIf { it.isNotBlank() }
                ?: "av${video.aid}"
        }
}
