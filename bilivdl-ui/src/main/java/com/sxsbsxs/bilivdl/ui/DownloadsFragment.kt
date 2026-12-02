package com.sxsbsxs.bilivdl.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.sxsbsxs.bilivdl.ui.databinding.FragmentDownloadBinding

/** BiliVdl download-management presentation backed by the host WorkManager/Room queue. */
class DownloadsFragment : Fragment(R.layout.fragment_download) {
    private var binding: FragmentDownloadBinding? = null
    private val handler = Handler(Looper.getMainLooper())
    private var allTasks: List<BiliVdlDownloadTask> = emptyList()
    private var selectedFilter = FILTER_ALL
    private var renderedOrder: List<String> = emptyList()
    private val taskCards = linkedMapOf<String, TaskCard>()
    private var lastStats = ""

    private data class TaskCard(
        val root: MaterialCardView,
        val cover: ImageView,
        var boundCoverUrl: String? = null,
        val title: TextView,
        val quality: TextView,
        val meta: TextView,
        val status: TextView,
        val percent: TextView,
        val progress: ProgressBar,
        val detail: TextView,
        val primary: MaterialButton,
        val secondary: MaterialButton,
        val tertiary: MaterialButton
    )

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshTasks()
            if (binding != null) handler.postDelayed(this, 1000L)
        }
    }

    private val host: BiliVdlUiHost
        get() = requireActivity() as? BiliVdlUiHost
            ?: error("Host Activity must implement BiliVdlUiHost")

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentDownloadBinding.bind(view)
        binding = b
        b.downloadLocalResources.setOnClickListener { host.openLocalResourceCenter() }
        b.clearCompleted.setOnClickListener { host.clearCompletedDownloads() }
        b.retryFailed.setOnClickListener { host.retryFailedDownloads() }
        b.clearHistory.setOnClickListener { host.clearDownloadHistory() }
        selectedFilter = FILTER_ALL
        b.downloadFilterAll.isChecked = true
        b.downloadFilterGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedFilter = when (checkedIds.firstOrNull()) {
                b.downloadFilterActive.id -> FILTER_ACTIVE
                b.downloadFilterAttention.id -> FILTER_ATTENTION
                b.downloadFilterCompleted.id -> FILTER_COMPLETED
                else -> FILTER_ALL
            }
            renderVisibleTasks()
        }
        refreshTasks()
        handler.postDelayed(refreshRunnable, 1000L)
    }

    private fun refreshTasks() {
        if (binding == null) return
        host.loadDownloadTasks { tasks ->
            if (binding == null) return@loadDownloadTasks
            allTasks = tasks.toList()
            updateSummaryAndStats()
            renderVisibleTasks()
        }
    }

    private fun updateSummaryAndStats() {
        val b = binding ?: return
        val active = allTasks.count { it.status == "downloading" || it.status == "queued" }
        val completed = allTasks.count { it.status == "completed" }
        val attention = allTasks.count { it.status == "failed" || it.status == "paused" }
        b.downloadSummary.text = "共 " + allTasks.size + " 个任务  ·  " + active + " 个进行中"

        val statsKey = "$active:$completed:$attention"
        if (lastStats != statsKey) {
            lastStats = statsKey
            b.downloadStats.removeAllViews()
            addStat(b.downloadStats, "进行中", active, R.color.content_primary)
            addStat(b.downloadStats, "已完成", completed, R.color.status_success)
            addStat(b.downloadStats, "需处理", attention, R.color.status_warning)
        }

        b.downloadFilterAll.text = "全部 " + allTasks.size
        b.downloadFilterActive.text = "进行中 " + active
        b.downloadFilterAttention.text = "需处理 " + attention
        b.downloadFilterCompleted.text = "已完成 " + completed
    }

    private fun addStat(parent: LinearLayout, label: String, count: Int, accent: Int) {
        val context = requireContext()
        val card = MaterialCardView(context).apply {
            radius = dp(14).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(context.getColor(R.color.surface_elevated))
            strokeWidth = 0
            layoutParams = LinearLayout.LayoutParams(0, dp(74), 1f).apply {
                if (parent.childCount > 0) marginStart = dp(8)
            }
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(8), dp(8))
        }
        content.addView(TextView(context).apply {
            text = count.toString()
            textSize = 21f
            includeFontPadding = false
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(context.getColor(accent))
        })
        content.addView(TextView(context).apply {
            text = label
            textSize = 11f
            setPadding(0, dp(3), 0, 0)
            setTextColor(context.getColor(R.color.text_secondary))
        })
        card.addView(content)
        parent.addView(card)
    }

    private fun renderVisibleTasks() {
        val b = binding ?: return
        val filtered = allTasks.asReversed().filter { task ->
            when (selectedFilter) {
                FILTER_ACTIVE -> task.status == "downloading" || task.status == "queued"
                FILTER_ATTENTION -> task.status == "failed" || task.status == "paused"
                FILTER_COMPLETED -> task.status == "completed"
                else -> true
            }
        }

        val liveIds = allTasks.mapTo(hashSetOf()) { it.id }
        taskCards.keys.filterNot { it in liveIds }.forEach { id ->
            taskCards.remove(id)?.let { Glide.with(it.cover).clear(it.cover) }
        }
        val nextOrder = filtered.map { it.id }
        if (renderedOrder != nextOrder) {
            val scrollY = b.root.scrollY
            b.downloadTaskControls.removeAllViews()
            filtered.forEach { task ->
                val card = taskCards.getOrPut(task.id) { createTaskCard(task.id) }
                b.downloadTaskControls.addView(card.root)
            }
            renderedOrder = nextOrder
            b.root.post { b.root.scrollTo(0, scrollY) }
        }

        if (filtered.isEmpty()) {
            b.downloadTasks.visibility = View.VISIBLE
            b.downloadTasks.text = when {
                allTasks.isEmpty() ->
                    "还没有下载任务\n\n打开首页视频，在播放页选择画质后点击下载"
                selectedFilter == FILTER_ACTIVE -> "当前没有进行中的任务"
                selectedFilter == FILTER_ATTENTION -> "没有需要处理的任务"
                selectedFilter == FILTER_COMPLETED -> "还没有已完成的下载"
                else -> "没有符合条件的任务"
            }
        } else {
            b.downloadTasks.visibility = View.GONE
        }

        filtered.forEach { task ->
            taskCards[task.id]?.let { bindTaskCard(it, task) }
        }
    }

    private fun createTaskCard(taskId: String): TaskCard {
        val context = requireContext()
        val root = MaterialCardView(context).apply {
            radius = dp(14).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(context.getColor(R.color.surface))
            strokeWidth = dp(1)
            setStrokeColor(context.getColor(R.color.outline_subtle))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(11) }
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(14), dp(15), dp(13))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val cover = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = context.getDrawable(R.drawable.bg_video_cover)
            contentDescription = "视频封面"
        }
        header.addView(cover, LinearLayout.LayoutParams(dp(104), dp(64)))
        val textColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { marginStart = dp(12) }
        }
        val heading = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            textSize = 14f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(context.getColor(R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val quality = TextView(context).apply {
            textSize = 11f
            setTextColor(context.getColor(R.color.content_primary))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = context.getDrawable(R.drawable.bg_quality_pill)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(7) }
        }
        heading.addView(title)
        heading.addView(quality)
        textColumn.addView(heading)
        val meta = TextView(context).apply {
            textSize = 10.5f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(context.getColor(R.color.text_secondary))
            setPadding(0, dp(5), 0, 0)
        }
        textColumn.addView(meta)
        header.addView(textColumn)
        content.addView(header)

        val statusRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(8))
        }
        val status = TextView(context).apply {
            textSize = 12f
            setTextColor(context.getColor(R.color.text_secondary))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val percent = TextView(context).apply {
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(context.getColor(R.color.content_primary))
        }
        statusRow.addView(status)
        statusRow.addView(percent)
        content.addView(statusRow)

        val progress = ProgressBar(
            context,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progressTintList = ColorStateList.valueOf(context.getColor(R.color.content_primary))
            progressBackgroundTintList =
                ColorStateList.valueOf(context.getColor(R.color.surface_elevated))
            this.progress = 0
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(6)
            ).apply { bottomMargin = dp(8) }
        }
        content.addView(progress)

        val detail = TextView(context).apply {
            textSize = 11f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            setTextColor(context.getColor(R.color.text_secondary))
            setPadding(0, dp(1), 0, dp(8))
        }
        content.addView(detail)

        val actions = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val primary = createActionButton("暂停", true)
        val secondary = createActionButton("取消任务", false)
        val tertiary = createActionButton("删除", false)
        actions.addView(primary, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
            marginEnd = dp(7)
        })
        actions.addView(secondary, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
            marginEnd = dp(7)
        })
        actions.addView(tertiary, LinearLayout.LayoutParams(0, dp(44), 1f))
        content.addView(actions)
        root.addView(content)

        primary.setOnClickListener {
            val current = allTasks.firstOrNull { it.id == taskId } ?: return@setOnClickListener
            when (current.status) {
                "downloading", "queued" -> host.pauseDownload(taskId)
                "paused", "failed" -> host.resumeDownload(taskId)
                "completed" -> host.openDownloadedTask(taskId)
            }
        }
        secondary.setOnClickListener {
            val current = allTasks.firstOrNull { it.id == taskId } ?: return@setOnClickListener
            when (current.status) {
                "completed" -> host.shareDownloadedTask(taskId)
                "failed", "cancelled" -> host.deleteDownload(taskId, false)
                else -> host.cancelDownload(taskId)
            }
        }
        tertiary.setOnClickListener {
            val current = allTasks.firstOrNull { it.id == taskId } ?: return@setOnClickListener
            if (current.status != "completed") return@setOnClickListener
            AlertDialog.Builder(requireContext())
                .setTitle("删除已下载文件？")
                .setMessage("将同时删除本地视频文件和这条下载记录，此操作无法撤销。")
                .setNegativeButton("取消", null)
                .setPositiveButton("删除") { _, _ -> host.deleteDownload(taskId, true) }
                .show()
        }
        return TaskCard(root, cover, null, title, quality, meta, status, percent, progress, detail,
            primary, secondary, tertiary)
    }

    private fun bindTaskCard(card: TaskCard, task: BiliVdlDownloadTask) {
        val context = requireContext()
        card.title.text = task.title
        card.quality.text = task.quality
        val rawCoverUrl = task.coverUrl?.trim()?.takeIf { it.isNotBlank() }
        if (card.boundCoverUrl != rawCoverUrl) {
            card.boundCoverUrl = rawCoverUrl
            val coverUrl = rawCoverUrl.orEmpty().let {
                when {
                    it.startsWith("//") -> "https:" + it
                    it.startsWith("http://") -> "https://" + it.removePrefix("http://")
                    else -> it
                }
            }
            if (coverUrl.isBlank()) {
                Glide.with(card.cover).clear(card.cover)
                card.cover.setImageResource(R.drawable.bg_video_cover)
            } else {
                val headers = LazyHeaders.Builder()
                    .addHeader("Referer", "https://www.bilibili.com/")
                    .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36")
                    .build()
                Glide.with(card.cover)
                    .load(GlideUrl(coverUrl, headers))
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .override(320, 180)
                    .centerCrop()
                    .placeholder(R.drawable.bg_video_cover)
                    .error(R.drawable.bg_video_cover)
                    .into(card.cover)
            }
        }
        val metaParts = listOf(
            task.uploader,
            task.durationSeconds.takeIf { it > 0 }?.let(::formatDuration),
            task.sizeText
        ).filterNot { it.isNullOrBlank() }
        card.meta.text = metaParts.joinToString(" · ")
        card.meta.visibility = if (metaParts.isEmpty()) View.GONE else View.VISIBLE
        val progress = task.progress.coerceIn(0, 100)
        val statusPair = when (task.status) {
            "downloading" -> "正在下载" to R.color.content_primary
            "queued" -> "等待下载" to R.color.status_warning
            "paused" -> "已暂停" to R.color.status_warning
            "failed" -> "下载失败" to R.color.status_error
            "completed" -> "已完成" to R.color.status_success
            "cancelled" -> "已取消" to R.color.text_secondary
            else -> "等待处理" to R.color.text_secondary
        }
        val detailText = task.detail
        val processingLabel = when {
            detailText.contains("封装") -> "正在封装"
            detailText.contains("合并") -> "正在合并"
            detailText.contains("校验") -> "正在校验"
            detailText.contains("保存") -> "正在保存"
            detailText.contains("获取弹幕") || detailText.contains("获取字幕") -> "正在整理资源"
            else -> null
        }
        val isPostProcessing = processingLabel != null
        val visibleStatus = if (task.status == "downloading") {
            processingLabel ?: statusPair.first
        } else {
            statusPair.first
        }
        card.status.text = visibleStatus
        card.status.setTextColor(context.getColor(statusPair.second))
        card.percent.text = when (task.status) {
            "completed" -> "100%"
            "downloading" -> if (isPostProcessing) "处理中" else "$progress%"
            "paused", "failed" -> "$progress%"
            else -> ""
        }
        card.progress.progress = progress
        card.progress.isIndeterminate = task.status == "downloading" && isPostProcessing
        card.progress.visibility = if (
            task.status in setOf("downloading", "queued", "paused", "failed")
        ) View.VISIBLE else View.GONE

        card.detail.text = when {
            task.detail.isNotBlank() -> task.detail
            task.status == "paused" -> "暂停状态已保存；继续时优先恢复可用断点，不支持安全续传的源会重新下载必要数据"
            task.status == "failed" -> "下载没有完成，可以重试"
            task.status == "queued" -> "任务将在网络条件满足后开始"
            task.status == "completed" -> ""
            else -> "正在准备下载资源"
        }
        card.detail.visibility = if (card.detail.text.isNullOrBlank()) View.GONE else View.VISIBLE

        val isCompleted = task.status == "completed"
        val hasPrimary = task.status in setOf("downloading", "queued", "paused", "failed", "completed")
        val hasSecondary = task.status in setOf(
            "downloading", "queued", "paused", "failed", "completed", "cancelled"
        )
        card.primary.visibility = if (hasPrimary) View.VISIBLE else View.GONE
        card.primary.text = when (task.status) {
            "downloading", "queued" -> "暂停"
            "paused", "failed" -> "继续"
            "completed" -> "播放"
            else -> ""
        }
        val primaryIcon = if (task.status == "downloading" || task.status == "queued") {
            R.drawable.ic_pause
        } else {
            R.drawable.ic_play
        }
        card.primary.icon = ContextCompat.getDrawable(context, primaryIcon)
        card.primary.backgroundTintList = ColorStateList.valueOf(
            context.getColor(if (isCompleted) R.color.action_secondary_bg else R.color.action_primary_bg)
        )
        card.primary.iconTint = ColorStateList.valueOf(
            context.getColor(if (isCompleted) R.color.icon_primary else R.color.action_primary_text)
        )
        card.primary.setTextColor(
            context.getColor(if (isCompleted) R.color.action_secondary_text else R.color.action_primary_text)
        )

        card.secondary.visibility = if (hasSecondary) View.VISIBLE else View.GONE
        card.secondary.text = when (task.status) {
            "completed" -> "分享"
            "failed", "cancelled" -> "删记录"
            else -> "取消"
        }
        val secondaryIcon = when (task.status) {
            "completed" -> R.drawable.ic_send
            "failed", "cancelled" -> R.drawable.ic_trash
            else -> R.drawable.ic_cancel
        }
        card.secondary.icon = ContextCompat.getDrawable(context, secondaryIcon)
        val secondaryIsDelete = task.status in setOf("failed", "cancelled")
        val secondaryTint = context.getColor(
            if (secondaryIsDelete) R.color.status_error else R.color.icon_primary
        )
        card.secondary.backgroundTintList = ColorStateList.valueOf(
            context.getColor(if (secondaryIsDelete) R.color.status_error_tint else R.color.action_secondary_bg)
        )
        card.secondary.iconTint = ColorStateList.valueOf(secondaryTint)
        card.secondary.setTextColor(secondaryTint)
        card.tertiary.visibility = if (isCompleted) View.VISIBLE else View.GONE
        card.tertiary.text = "删除"
        card.tertiary.icon = ContextCompat.getDrawable(context, R.drawable.ic_trash)
        card.tertiary.backgroundTintList = ColorStateList.valueOf(context.getColor(R.color.status_error_tint))
        card.tertiary.iconTint = ColorStateList.valueOf(context.getColor(R.color.status_error))
        card.tertiary.setTextColor(context.getColor(R.color.status_error))

        val visibleButtons = listOf(card.primary, card.secondary, card.tertiary)
            .filter { it.visibility == View.VISIBLE }
        visibleButtons.forEachIndexed { index, button ->
            val params = button.layoutParams as LinearLayout.LayoutParams
            params.width = if (visibleButtons.size == 1) ViewGroup.LayoutParams.MATCH_PARENT else 0
            params.weight = if (visibleButtons.size == 1) 0f else 1f
            params.marginEnd = if (index == visibleButtons.lastIndex) 0 else dp(7)
            button.layoutParams = params
        }
        val accessibleProgress = if (task.status == "downloading" && isPostProcessing) {
            "处理中"
        } else {
            "$progress%"
        }
        card.root.contentDescription = task.title + "，" + visibleStatus + "，" + accessibleProgress +
            (task.uploader.takeIf { it.isNotBlank() }?.let { "，UP主 $it" } ?: "")
    }

    private fun createActionButton(label: String, primary: Boolean): MaterialButton {
        val context = requireContext()
        return MaterialButton(context).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            minHeight = dp(48)
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(12)
            if (primary) {
                backgroundTintList = ColorStateList.valueOf(context.getColor(R.color.action_primary_bg))
                setTextColor(context.getColor(R.color.action_primary_text))
                icon = ContextCompat.getDrawable(context, R.drawable.ic_pause)
                iconTint = ColorStateList.valueOf(context.getColor(R.color.action_primary_text))
            } else {
                backgroundTintList = ColorStateList.valueOf(context.getColor(R.color.action_secondary_bg))
                strokeWidth = 0
                setTextColor(context.getColor(R.color.action_secondary_text))
                icon = ContextCompat.getDrawable(context, R.drawable.ic_cancel)
                iconTint = ColorStateList.valueOf(context.getColor(R.color.icon_primary))
            }
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            iconPadding = dp(6)
            iconSize = dp(16)
        }
    }

    private fun formatDuration(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        val remainder = safe % 60
        return if (hours > 0) {
            String.format(java.util.Locale.ROOT, "%d:%02d:%02d", hours, minutes, remainder)
        } else {
            String.format(java.util.Locale.ROOT, "%d:%02d", minutes, remainder)
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroyView() {
        handler.removeCallbacks(refreshRunnable)
        binding = null
        allTasks = emptyList()
        taskCards.values.forEach { card -> Glide.with(card.cover).clear(card.cover) }
        taskCards.clear()
        renderedOrder = emptyList()
        lastStats = ""
        super.onDestroyView()
    }

    private companion object {
        const val FILTER_ALL = 0
        const val FILTER_ACTIVE = 1
        const val FILTER_ATTENTION = 2
        const val FILTER_COMPLETED = 3
    }
}
