package com.sxsbsxs.bilivdl.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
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
    private var searchQuery = ""
    private var sortMode = SORT_NEWEST
    private var selectionMode = false
    private val selectedTaskIds = linkedSetOf<String>()
    private var renderedOrder: List<String> = emptyList()
    private val taskCards = linkedMapOf<String, TaskCard>()
    private var taskListAdapter: TaskListAdapter? = null
    private var lastStats = ""
    private var refreshInFlight = false
    private var refreshGeneration = 0L

    private sealed class DownloadListRow {
        data class Section(val title: String, val count: Int) : DownloadListRow()
        data class Task(val value: BiliVdlDownloadTask) : DownloadListRow()
    }

    private data class TaskCard(
        val root: MaterialCardView,
        val selection: MaterialCheckBox,
        val cover: ImageView,
        var boundCoverUrl: String? = null,
        val title: TextView,
        val quality: TextView,
        val meta: TextView,
        val status: TextView,
        val percent: TextView,
        val progress: LinearProgressIndicator,
        val detail: TextView,
        val primary: MaterialButton,
        val share: MaterialButton,
        val more: MaterialButton
    )

    private val refreshRunnable = object : Runnable {
        override fun run() {
            if (binding == null || isHidden || !isAdded) return
            refreshTasks()
            // Active transfers need responsive progress; an idle queue does not need
            // a database query every second.
            val interval = if (allTasks.any {
                    it.status == "downloading" || it.status == "queued"
                }
            ) ACTIVE_REFRESH_INTERVAL_MS else IDLE_REFRESH_INTERVAL_MS
            handler.postDelayed(this, interval)
        }
    }

    private val host: BiliVdlUiHost
        get() = requireActivity() as? BiliVdlUiHost
            ?: error("Host Activity must implement BiliVdlUiHost")

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentDownloadBinding.bind(view)
        binding = b
        selectedFilter = savedInstanceState?.getInt(STATE_FILTER, FILTER_ALL) ?: FILTER_ALL
        searchQuery = savedInstanceState?.getString(STATE_QUERY).orEmpty()
        sortMode = savedInstanceState?.getInt(STATE_SORT, SORT_NEWEST) ?: SORT_NEWEST
        selectionMode = savedInstanceState?.getBoolean(STATE_SELECTION_MODE, false) ?: false
        selectedTaskIds.clear()
        selectedTaskIds.addAll(savedInstanceState?.getStringArrayList(STATE_SELECTED_IDS).orEmpty())
        taskListAdapter = TaskListAdapter()
        b.downloadTaskControls.layoutManager = LinearLayoutManager(requireContext())
        b.downloadTaskControls.adapter = taskListAdapter
        b.downloadTaskControls.setHasFixedSize(false)
        b.downloadLocalResources.setOnClickListener { host.openLocalResourceCenter() }
        b.clearCompleted.setOnClickListener { host.clearCompletedDownloads() }
        b.retryFailed.setOnClickListener { host.retryFailedDownloads() }
        b.clearHistory.contentDescription = "下载管理操作"
        b.clearHistory.setOnClickListener { anchor ->
            PopupMenu(requireContext(), anchor).apply {
                menu.add("暂停所有进行中任务").setOnMenuItemClickListener {
                    allTasks.filter { it.status == "downloading" || it.status == "queued" }
                        .forEach { host.pauseDownload(it.id) }
                    true
                }
                menu.add("继续所有暂停/失败任务").setOnMenuItemClickListener {
                    allTasks.filter { it.status == "paused" || it.status == "failed" }
                        .forEach { host.resumeDownload(it.id) }
                    true
                }
                menu.add("重试所有失败任务").setOnMenuItemClickListener {
                    host.retryFailedDownloads()
                    true
                }
                menu.add("清理已完成任务").setOnMenuItemClickListener {
                    host.clearCompletedDownloads()
                    true
                }
                menu.add("清理历史记录").setOnMenuItemClickListener {
                    host.clearDownloadHistory()
                    true
                }
            }.show()
        }
        b.downloadSelectMode.setOnClickListener {
            selectionMode = !selectionMode
            if (!selectionMode) selectedTaskIds.clear()
            updateBatchControls()
            renderVisibleTasks()
        }
        b.downloadBatchSelectAll.setOnClickListener {
            val visibleIds = renderedOrder.filter { it.startsWith("task:") }
                .map { it.removePrefix("task:") }
            if (visibleIds.isNotEmpty() && visibleIds.all { it in selectedTaskIds }) {
                selectedTaskIds.removeAll(visibleIds.toSet())
            } else {
                selectedTaskIds.addAll(visibleIds)
            }
            renderVisibleTasks()
        }
        b.downloadBatchPause.setOnClickListener {
            allTasks.filter {
                it.id in selectedTaskIds && (it.status == "downloading" || it.status == "queued")
            }.forEach { host.pauseDownload(it.id) }
            selectedTaskIds.clear()
            selectionMode = false
            updateBatchControls()
            renderVisibleTasks()
        }
        b.downloadBatchResume.setOnClickListener {
            allTasks.filter {
                it.id in selectedTaskIds && (it.status == "paused" || it.status == "failed")
            }.forEach { host.resumeDownload(it.id) }
            selectedTaskIds.clear()
            selectionMode = false
            updateBatchControls()
            renderVisibleTasks()
        }
        b.downloadBatchCancel.setOnClickListener {
            val selected = allTasks.filter { it.id in selectedTaskIds }
            val cancellable = selected.filter {
                it.status in setOf("downloading", "queued", "paused")
            }
            val completed = selected.filter { it.status == "completed" }
            if (cancellable.isEmpty() && completed.isEmpty()) return@setOnClickListener
            val message = buildString {
                if (cancellable.isNotEmpty()) append("取消 ${cancellable.size} 个未完成任务")
                if (cancellable.isNotEmpty() && completed.isNotEmpty()) append("；")
                if (completed.isNotEmpty()) append("删除 ${completed.size} 个已下载文件及其记录")
                append("。")
            }
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("处理选中的任务？")
                .setMessage(message)
                .setNegativeButton("保留") { _, _ -> }
                .setPositiveButton("确认") { _, _ ->
                    cancellable.forEach { host.cancelDownload(it.id) }
                    completed.forEach { host.deleteDownload(it.id, true) }
                    selectedTaskIds.clear()
                    selectionMode = false
                    updateBatchControls()
                    renderVisibleTasks()
                }
                .show()
        }

        when (selectedFilter) {
            FILTER_ACTIVE -> b.downloadFilterActive.isChecked = true
            FILTER_ATTENTION -> b.downloadFilterAttention.isChecked = true
            FILTER_COMPLETED -> b.downloadFilterCompleted.isChecked = true
            else -> b.downloadFilterAll.isChecked = true
        }
        b.downloadTaskSearchInput.setText(searchQuery)
        b.downloadTaskSort.text = when (sortMode) {
            SORT_OLDEST -> "最早优先"
            SORT_TITLE -> "标题排序"
            else -> "最新优先"
        }
        b.downloadTaskSearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                renderVisibleTasks()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        b.downloadTaskSort.setOnClickListener { anchor ->
            PopupMenu(requireContext(), anchor).apply {
                listOf("最新优先" to SORT_NEWEST, "最早优先" to SORT_OLDEST, "标题排序" to SORT_TITLE)
                    .forEach { (label, mode) ->
                        menu.add(label).setOnMenuItemClickListener {
                            sortMode = mode
                            b.downloadTaskSort.text = label
                            renderVisibleTasks()
                            true
                        }
                    }
            }.show()
        }
        b.downloadFilterGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedFilter = when (checkedIds.firstOrNull()) {
                b.downloadFilterActive.id -> FILTER_ACTIVE
                b.downloadFilterAttention.id -> FILTER_ATTENTION
                b.downloadFilterCompleted.id -> FILTER_COMPLETED
                else -> FILTER_ALL
            }
            renderVisibleTasks()
        }
        startPolling(refreshImmediately = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_FILTER, selectedFilter)
        outState.putString(STATE_QUERY, searchQuery)
        outState.putInt(STATE_SORT, sortMode)
        outState.putBoolean(STATE_SELECTION_MODE, selectionMode)
        outState.putStringArrayList(STATE_SELECTED_IDS, ArrayList(selectedTaskIds))
        super.onSaveInstanceState(outState)
    }

    private fun startPolling(refreshImmediately: Boolean) {
        handler.removeCallbacks(refreshRunnable)
        if (binding == null || isHidden || !isAdded) return
        if (refreshImmediately) refreshTasks()
        handler.postDelayed(refreshRunnable, nextRefreshInterval())
    }

    private fun nextRefreshInterval(): Long =
        if (allTasks.any { it.status == "downloading" || it.status == "queued" }) {
            ACTIVE_REFRESH_INTERVAL_MS
        } else {
            IDLE_REFRESH_INTERVAL_MS
        }

    private fun stopPolling() {
        handler.removeCallbacks(refreshRunnable)
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) {
            stopPolling()
        } else {
            // Refresh once when returning, then resume the appropriate active/idle polling interval.
            startPolling(refreshImmediately = true)
        }
    }

    private fun refreshTasks() {
        if (binding == null || refreshInFlight) return
        refreshInFlight = true
        val requestGeneration = refreshGeneration
        try {
            host.loadDownloadTasks { tasks ->
                // Ignore callbacks from an older view/request. A delayed database
                // response must never overwrite the state of a newly-created page.
                if (requestGeneration != refreshGeneration) return@loadDownloadTasks
                refreshInFlight = false
                if (binding == null || !isAdded) return@loadDownloadTasks
                allTasks = tasks.toList()
                updateSummaryAndStats()
                renderVisibleTasks()
            }
        } catch (error: RuntimeException) {
            if (requestGeneration == refreshGeneration) refreshInFlight = false
            throw error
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
            addStat(b.downloadStats, "进行中", active, R.color.brand_dark)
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
        if (parent.childCount > 0) {
            parent.addView(View(context).apply {
                setBackgroundColor(context.getColor(R.color.outline_subtle))
            }, LinearLayout.LayoutParams(dp(1), dp(30)).apply {
                marginStart = dp(5)
                marginEnd = dp(5)
            })
        }
        val cell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(5), dp(4), dp(5))
        }
        cell.addView(TextView(context).apply {
            text = count.toString()
            textSize = 18f
            includeFontPadding = false
            typeface = android.graphics.Typeface.create(
                "sans-serif-medium",
                android.graphics.Typeface.BOLD
            )
            setTextColor(context.getColor(accent))
        })
        cell.addView(TextView(context).apply {
            text = label
            textSize = 12f
            includeFontPadding = false
            setPadding(0, dp(3), 0, 0)
            setTextColor(context.getColor(R.color.content_secondary))
        })
        parent.addView(cell, LinearLayout.LayoutParams(0, dp(58), 1f))
    }

    private fun renderVisibleTasks() {
        val b = binding ?: return
        val query = searchQuery.lowercase()
        val matching = allTasks.filter { task ->
            val passesFilter = when (selectedFilter) {
                FILTER_ACTIVE -> task.status == "downloading" || task.status == "queued"
                FILTER_ATTENTION -> task.status == "failed" || task.status == "paused"
                FILTER_COMPLETED -> task.status == "completed"
                else -> true
            }
            val passesSearch = query.isBlank() || listOf(
                task.title, task.uploader, task.quality, task.detail
            ).any { it.contains(query, ignoreCase = true) }
            passesFilter && passesSearch
        }
        val ordered = when (sortMode) {
            SORT_OLDEST -> matching
            SORT_TITLE -> matching.sortedBy { it.title.lowercase() }
            else -> matching.asReversed()
        }
        val groups = listOf(
            "正在进行" to ordered.filter { it.status == "downloading" || it.status == "queued" },
            "需要处理" to ordered.filter { it.status == "paused" || it.status == "failed" },
            "已完成" to ordered.filter { it.status == "completed" },
            "已取消" to ordered.filter { it.status == "cancelled" }
        ).filter { it.second.isNotEmpty() }

        val liveIds = allTasks.mapTo(hashSetOf()) { it.id }
        selectedTaskIds.retainAll(liveIds)
        taskCards.keys.filterNot { it in liveIds }.forEach { id ->
            taskCards.remove(id)?.let { Glide.with(it.cover).clear(it.cover) }
        }
        val nextOrder = groups.flatMap { (heading, tasks) ->
            listOf("section:$heading") + tasks.map { "task:${it.id}" }
        }
        renderedOrder = nextOrder
        val rows = buildList {
            groups.forEach { (heading, tasks) ->
                add(DownloadListRow.Section(heading, tasks.size))
                tasks.forEach { task -> add(DownloadListRow.Task(task)) }
            }
        }
        taskListAdapter?.submitRows(rows)

        if (ordered.isEmpty()) {
            b.downloadTasks.visibility = View.VISIBLE
            b.downloadTaskControls.visibility = View.GONE
            b.downloadTasks.text = when {
                allTasks.isEmpty() -> "还没有下载任务\\n\\n打开首页视频，在播放页选择画质后点击下载"
                query.isNotBlank() -> "没有找到匹配的下载任务"
                selectedFilter == FILTER_ACTIVE -> "当前没有进行中的任务"
                selectedFilter == FILTER_ATTENTION -> "没有需要处理的任务"
                selectedFilter == FILTER_COMPLETED -> "还没有已完成的下载"
                else -> "没有符合条件的任务"
            }
        } else {
            b.downloadTasks.visibility = View.GONE
            b.downloadTaskControls.visibility = View.VISIBLE
        }
        updateBatchControls()
    }

    private fun updateBatchControls() {
        val b = binding ?: return
        b.downloadSelectMode.text = if (selectionMode) {
            "完成 (${selectedTaskIds.size})"
        } else {
            "选择"
        }
        b.downloadBatchActions.visibility = if (selectionMode) View.VISIBLE else View.GONE
        val visibleIds = renderedOrder.filter { it.startsWith("task:") }
            .map { it.removePrefix("task:") }
        val allVisibleSelected = visibleIds.isNotEmpty() &&
            visibleIds.all { it in selectedTaskIds }
        b.downloadBatchSelectAll.text = if (allVisibleSelected) "取消全选" else "全选"
        val selected = allTasks.filter { it.id in selectedTaskIds }
        b.downloadBatchPause.isEnabled = selected.any {
            it.status == "downloading" || it.status == "queued"
        }
        val hasPaused = selected.any { it.status == "paused" }
        val hasFailed = selected.any { it.status == "failed" }
        b.downloadBatchResume.isEnabled = hasPaused || hasFailed
        b.downloadBatchResume.text = when {
            hasPaused && hasFailed -> "继续/重试"
            hasFailed -> "重试"
            else -> "继续"
        }
        val hasCancellable = selected.any {
            it.status == "downloading" || it.status == "queued" || it.status == "paused"
        }
        val hasCompleted = selected.any { it.status == "completed" }
        b.downloadBatchCancel.isEnabled = hasCancellable || hasCompleted
        b.downloadBatchCancel.text = if (!hasCancellable && hasCompleted) "删除" else "取消"
    }

    private inner class TaskListAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private val rows = mutableListOf<DownloadListRow>()

        fun submitRows(nextRows: List<DownloadListRow>) {
            val next = nextRows.toList()
            val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize() = rows.size
                override fun getNewListSize() = next.size

                override fun areItemsTheSame(oldPosition: Int, newPosition: Int): Boolean {
                    return when (val old = rows[oldPosition]) {
                        is DownloadListRow.Section -> {
                            val fresh = next[newPosition]
                            fresh is DownloadListRow.Section && old.title == fresh.title
                        }
                        is DownloadListRow.Task -> {
                            val fresh = next[newPosition]
                            fresh is DownloadListRow.Task && old.value.id == fresh.value.id
                        }
                    }
                }

                override fun areContentsTheSame(oldPosition: Int, newPosition: Int): Boolean =
                    rows[oldPosition] == next[newPosition]
            })
            rows.clear()
            rows.addAll(next)
            diff.dispatchUpdatesTo(this)
        }

        override fun getItemCount(): Int = rows.size

        override fun getItemViewType(position: Int): Int = when (rows[position]) {
            is DownloadListRow.Section -> VIEW_TYPE_SECTION
            is DownloadListRow.Task -> VIEW_TYPE_TASK
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return if (viewType == VIEW_TYPE_SECTION) {
                val heading = createGroupHeading("", 0)
                heading.layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                SectionHolder(heading)
            } else {
                TaskHolder(createTaskCard())
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val row = rows[position]) {
                is DownloadListRow.Section -> (holder as SectionHolder).heading.text =
                    "${row.title}  ·  ${row.count}"
                is DownloadListRow.Task -> bindTaskCard((holder as TaskHolder).card, row.value)
            }
        }

        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            if (holder is TaskHolder) {
                val card = holder.card
                val id = card.root.tag as? String
                if (id != null && taskCards[id] === card) taskCards.remove(id)
                Glide.with(card.cover).clear(card.cover)
                card.boundCoverUrl = null
                card.root.tag = null
            }
            super.onViewRecycled(holder)
        }
    }

    private class SectionHolder(val heading: TextView) : RecyclerView.ViewHolder(heading)
    private class TaskHolder(val card: TaskCard) : RecyclerView.ViewHolder(card.root)

    private fun createGroupHeading(title: String, count: Int): TextView {
        return TextView(requireContext()).apply {
            text = "$title  ·  $count"
            textSize = 14f
            typeface = android.graphics.Typeface.create(
                "sans-serif-medium",
                android.graphics.Typeface.BOLD
            )
            setTextColor(requireContext().getColor(R.color.text_primary))
            setPadding(dp(2), dp(12), dp(2), dp(8))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
    }

    private fun createTaskCard(): TaskCard {
        val context = requireContext()
        val root = MaterialCardView(context).apply {
            radius = dp(16).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(context.getColor(R.color.surface))
            strokeWidth = dp(1)
            setStrokeColor(context.getColor(R.color.outline_subtle))
            layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val selection = MaterialCheckBox(context).apply {
            minWidth = dp(48)
            minHeight = dp(48)
            buttonTintList = ColorStateList.valueOf(context.getColor(R.color.brand_dark))
            visibility = if (selectionMode) View.VISIBLE else View.GONE
            contentDescription = "选择此下载任务"
            setOnCheckedChangeListener { _, checked ->
                val taskId = root.tag as? String ?: return@setOnCheckedChangeListener
                if (checked) selectedTaskIds.add(taskId) else selectedTaskIds.remove(taskId)
                taskCards[taskId]?.root?.let { selectedCard ->
                    selectedCard.strokeWidth = if (checked) dp(2) else dp(1)
                    selectedCard.setStrokeColor(context.getColor(
                        if (checked) R.color.brand else R.color.outline_subtle
                    ))
                }
                updateBatchControls()
            }
        }
        header.addView(selection, LinearLayout.LayoutParams(dp(48), dp(48)).apply {
            marginEnd = dp(8)
        })
        val cover = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = context.getDrawable(R.drawable.bg_video_cover)
            contentDescription = "视频封面"
        }
        header.addView(cover, LinearLayout.LayoutParams(dp(120), dp(68)))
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
            textSize = 16f
            setLineSpacing(dp(2).toFloat(), 1f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(context.getColor(R.color.text_primary))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val quality = TextView(context).apply {
            textSize = 12f
            setTextColor(context.getColor(R.color.content_primary))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = context.getDrawable(R.drawable.bg_quality_pill)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(8) }
        }
        heading.addView(title)
        heading.addView(quality)
        textColumn.addView(heading)
        val meta = TextView(context).apply {
            textSize = 12f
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
            setPadding(0, dp(12), 0, dp(8))
        }
        val status = TextView(context).apply {
            textSize = 12f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        val spacer = View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        val percent = TextView(context).apply {
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(context.getColor(R.color.content_primary))
        }
        statusRow.addView(status)
        statusRow.addView(spacer)
        statusRow.addView(percent)
        content.addView(statusRow)

        val progress = LinearProgressIndicator(context).apply {
            max = 100
            this.progress = 0
            isIndeterminate = false
            trackCornerRadius = dp(2)
            trackThickness = dp(4)
            trackColor = context.getColor(R.color.surface_elevated)
            setIndicatorColor(context.getColor(R.color.brand))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(4)
            ).apply { bottomMargin = dp(12) }
        }
        content.addView(progress)

        val detail = TextView(context).apply {
            textSize = 14f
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
        val primary = createActionButton("暂停")
        val share = createActionButton("分享").apply {
            visibility = View.GONE
            icon = ContextCompat.getDrawable(context, android.R.drawable.ic_menu_share)
            contentDescription = "分享已下载视频"
        }
        val more = createOverflowButton()
        actions.addView(primary, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            marginEnd = dp(8)
        })
        actions.addView(share, LinearLayout.LayoutParams(0, dp(48), 0.72f).apply {
            marginEnd = dp(8)
        })
        actions.addView(more, LinearLayout.LayoutParams(dp(48), dp(48)))
        content.addView(actions)
        root.addView(content)
        root.setOnClickListener {
            if (root.tag !is String) return@setOnClickListener
            if (selectionMode) selection.isChecked = !selection.isChecked
        }
        root.isClickable = true
        root.isFocusable = true

        primary.setOnClickListener {
            val taskId = root.tag as? String ?: return@setOnClickListener
            val current = allTasks.firstOrNull { it.id == taskId } ?: return@setOnClickListener
            when (current.status) {
                "downloading", "queued" -> host.pauseDownload(taskId)
                "paused", "failed" -> host.resumeDownload(taskId)
                "completed" -> host.openDownloadedTask(taskId)
            }
        }
        share.setOnClickListener {
            val taskId = root.tag as? String ?: return@setOnClickListener
            host.shareDownloadedTask(taskId)
        }
        more.setOnClickListener { anchor ->
            val taskId = root.tag as? String ?: return@setOnClickListener
            showTaskOverflowMenu(anchor, taskId)
        }
        return TaskCard(root, selection, cover, null, title, quality, meta, status, percent, progress, detail,
            primary, share, more)
    }

    private fun bindTaskCard(card: TaskCard, task: BiliVdlDownloadTask) {
        val context = requireContext()
        val previousId = card.root.tag as? String
        if (previousId != null && previousId != task.id && taskCards[previousId] === card) {
            taskCards.remove(previousId)
        }
        card.root.tag = task.id
        taskCards[task.id] = card
        card.title.text = task.title
        card.selection.visibility = if (selectionMode) View.VISIBLE else View.GONE
        card.root.isClickable = selectionMode
        card.root.isFocusable = selectionMode
        card.selection.isChecked = task.id in selectedTaskIds
        val selected = task.id in selectedTaskIds
        card.root.strokeWidth = if (selected) dp(2) else dp(1)
        card.root.setStrokeColor(context.getColor(
            if (selected) R.color.brand else R.color.outline_subtle
        ))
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
        val metaParts = listOf(task.uploader, task.sizeText)
            .filterNot { it.isNullOrBlank() }
        card.meta.text = metaParts.joinToString(" · ")
        card.meta.visibility = if (metaParts.isEmpty()) View.GONE else View.VISIBLE
        val progress = task.progress.coerceIn(0, 100)
        val statusPair = when (task.status) {
            "downloading" -> "正在下载" to R.color.brand_dark
            "queued" -> "等待下载" to R.color.status_warning
            "paused" -> "已暂停" to R.color.status_warning
            "failed" -> "下载失败" to R.color.status_error
            "completed" -> "已完成" to R.color.status_success
            "cancelled" -> "已取消" to R.color.text_secondary
            else -> "等待处理" to R.color.text_secondary
        }
        val detailText = task.detail
        // MediaStore/SAF publication copies the verified temporary file after
        // muxing. The worker keeps the overall task at 98%, while its detail
        // carries the real copy percentage; surface that instead of an endless spinner.
        val copyPercent = DownloadTaskProgressPolicy.copyPercent(detailText)
        val sidecarProgress = DownloadTaskProgressPolicy.sidecarPercent(detailText)
        val processingLabel = when {
            detailText.contains("封装") -> "正在封装"
            detailText.contains("合并") -> "正在合并"
            detailText.contains("校验") -> "正在校验"
            detailText.contains("保存") -> "正在保存"
            detailText.contains("获取弹幕") -> "正在获取弹幕"
            detailText.contains("获取字幕") -> "正在获取字幕"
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
        val statusContainer = when (task.status) {
            "downloading" -> R.color.brand_tint
            "completed" -> R.color.surface_raised
            "failed" -> R.color.status_error_tint
            else -> R.color.surface_raised
        }
        card.status.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(context.getColor(statusContainer))
        }
        card.percent.text = when (task.status) {
            "completed" -> "100%"
            "downloading" -> when {
                copyPercent != null -> "保存 $copyPercent%"
                sidecarProgress != null -> "资源 $sidecarProgress%"
                isPostProcessing -> "处理中"
                else -> "$progress%"
            }
            "paused", "failed" -> "$progress%"
            else -> ""
        }
        card.progress.progress = copyPercent ?: sidecarProgress ?: progress
        card.progress.isIndeterminate =
            task.status == "downloading" && isPostProcessing &&
                copyPercent == null && sidecarProgress == null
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

        val cancelled = task.status == "cancelled"
        card.primary.visibility = if (cancelled) View.GONE else View.VISIBLE
        card.share.visibility = if (task.status == "completed") View.VISIBLE else View.GONE
        card.primary.text = when (task.status) {
            "downloading", "queued" -> "暂停"
            "paused" -> "继续"
            "failed" -> "重试"
            "completed" -> "播放"
            else -> ""
        }
        val primaryIcon = when (task.status) {
            "downloading", "queued" -> R.drawable.ic_pause
            "failed" -> R.drawable.ic_refresh
            else -> R.drawable.ic_play
        }
        card.primary.icon = ContextCompat.getDrawable(context, primaryIcon)
        val primaryIsEmphasized = task.status in setOf("paused", "failed", "completed")
        card.primary.backgroundTintList = ColorStateList.valueOf(
            context.getColor(
                if (primaryIsEmphasized) R.color.action_primary_bg else R.color.action_secondary_bg
            )
        )
        card.primary.strokeWidth = if (primaryIsEmphasized) 0 else dp(1)
        card.primary.strokeColor = ColorStateList.valueOf(context.getColor(R.color.outline_subtle))
        card.primary.iconTint = ColorStateList.valueOf(
            context.getColor(
                if (primaryIsEmphasized) R.color.action_primary_text else R.color.icon_primary
            )
        )
        card.primary.setTextColor(
            context.getColor(
                if (primaryIsEmphasized) R.color.action_primary_text else R.color.action_secondary_text
            )
        )

        card.more.visibility = View.VISIBLE
        card.more.contentDescription = when (task.status) {
            "completed" -> "分享或删除本地视频"
            "failed", "cancelled" -> "删除下载记录"
            else -> "取消下载任务"
        }
        val accessibleProgress = when {
            task.status == "downloading" && copyPercent != null -> "保存 $copyPercent%"
            task.status == "downloading" && sidecarProgress != null -> "附加资源 $sidecarProgress%"
            task.status == "downloading" && isPostProcessing -> "处理中"
            else -> "$progress%"
        }
        card.root.contentDescription = task.title + "，" + visibleStatus + "，" + accessibleProgress +
            (task.uploader.takeIf { it.isNotBlank() }?.let { "，UP主 $it" } ?: "")
    }

    private fun createActionButton(label: String): MaterialButton {
        val context = requireContext()
        return MaterialButton(context).apply {
            text = label
            isAllCaps = false
            textSize = 14f
            minHeight = dp(48)
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(12)
            backgroundTintList = ColorStateList.valueOf(context.getColor(R.color.action_secondary_bg))
            strokeWidth = dp(1)
            strokeColor = ColorStateList.valueOf(context.getColor(R.color.outline_control))
            rippleColor = ColorStateList.valueOf(context.getColor(R.color.ripple_neutral))
            setTextColor(context.getColor(R.color.action_secondary_text))
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            icon = ContextCompat.getDrawable(context, R.drawable.ic_pause)
            iconTint = ColorStateList.valueOf(context.getColor(R.color.icon_primary))
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            iconPadding = dp(8)
            iconSize = dp(16)
        }
    }

    private fun createOverflowButton(): MaterialButton {
        val context = requireContext()
        return MaterialButton(
            context,
            null,
            com.google.android.material.R.attr.materialButtonOutlinedStyle
        ).apply {
            text = ""
            isAllCaps = false
            minWidth = dp(48)
            minHeight = dp(48)
            insetTop = 0
            insetBottom = 0
            cornerRadius = dp(12)
            strokeWidth = dp(1)
            strokeColor = ColorStateList.valueOf(context.getColor(R.color.outline_subtle))
            backgroundTintList = ColorStateList.valueOf(context.getColor(R.color.surface))
            icon = ContextCompat.getDrawable(context, R.drawable.ic_action_more)
            iconTint = ColorStateList.valueOf(context.getColor(R.color.icon_primary))
            iconPadding = 0
            iconSize = dp(20)
            contentDescription = "更多操作"
        }
    }

    private fun showTaskOverflowMenu(anchor: View, taskId: String) {
        val current = allTasks.firstOrNull { it.id == taskId } ?: return
        val popup = PopupMenu(requireContext(), anchor)

        fun addAction(label: String, action: () -> Unit) {
            popup.menu.add(label).setOnMenuItemClickListener {
                action()
                true
            }
        }

        when (current.status) {
            "downloading", "queued", "paused" -> {
                addAction("取消任务") { host.cancelDownload(taskId) }
            }
            "failed" -> {
                addAction("重试下载") { host.resumeDownload(taskId) }
                addAction("查看失败详情") {
                    val message = current.detail.ifBlank { "没有保存可用的错误详情" }
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle("下载失败详情")
                        .setMessage(message)
                        .setNeutralButton("复制详情") { _, _ ->
                            val clipboard = requireContext()
                                .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("下载失败详情", message))
                            Toast.makeText(requireContext(), "错误详情已复制", Toast.LENGTH_SHORT).show()
                        }
                        .setPositiveButton("关闭", null)
                        .show()
                }
                addAction("删除记录") { host.deleteDownload(taskId, false) }
            }
            "cancelled" -> addAction("删除记录") { host.deleteDownload(taskId, false) }
            "completed" -> {
                addAction("分享视频") { host.shareDownloadedTask(taskId) }
                addAction("删除本地视频") {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle("删除已下载视频？")
                        .setMessage("将同时删除本地视频文件和这条下载记录，此操作无法撤销。")
                        .setNegativeButton("取消", null)
                        .setPositiveButton("删除") { _, _ -> host.deleteDownload(taskId, true) }
                        .show()
                }
            }
            else -> addAction("删除记录") { host.deleteDownload(taskId, false) }
        }
        popup.show()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    override fun onDestroyView() {
        stopPolling()
        refreshGeneration += 1L
        refreshInFlight = false
        binding?.downloadTaskControls?.adapter = null
        taskListAdapter = null
        binding = null
        selectedTaskIds.clear()
        selectionMode = false
        allTasks = emptyList()
        taskCards.values.forEach { card -> Glide.with(card.cover).clear(card.cover) }
        taskCards.clear()
        renderedOrder = emptyList()
        lastStats = ""
        super.onDestroyView()
    }

    private companion object {
        const val STATE_FILTER = "downloads.filter"
        const val STATE_QUERY = "downloads.query"
        const val STATE_SORT = "downloads.sort"
        const val STATE_SELECTION_MODE = "downloads.selection_mode"
        const val STATE_SELECTED_IDS = "downloads.selected_ids"
        const val VIEW_TYPE_SECTION = 0
        const val VIEW_TYPE_TASK = 1
        const val FILTER_ALL = 0
        const val FILTER_ACTIVE = 1
        const val FILTER_ATTENTION = 2
        const val FILTER_COMPLETED = 3
        const val SORT_NEWEST = 0
        const val SORT_OLDEST = 1
        const val SORT_TITLE = 2
        const val ACTIVE_REFRESH_INTERVAL_MS = 1_000L
        const val IDLE_REFRESH_INTERVAL_MS = 5_000L
    }
}
