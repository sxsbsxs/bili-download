package com.example.bilidl

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import androidx.appcompat.widget.PopupMenu
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.sxsbsxs.bilivdl.ui.BiliVdlUiKit
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.example.bilidl.data.local.entity.DownloadResourceEntity
import com.example.bilidl.data.local.entity.DownloadResourceType
import com.example.bilidl.data.repository.BiliDownloadTaskRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Independent resource library for downloaded videos, audio, danmaku and subtitles. */
class LocalResourceCenterActivity : ComponentActivity() {
    private val repository by lazy { BiliDownloadTaskRepository.getInstance(applicationContext) }
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private lateinit var filters: List<TextView>
    private var filter = 0
    private var pendingExport: DownloadResourceEntity? = null

    private val exportLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val resource = pendingExport
        pendingExport = null
        val target = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && resource != null && target != null) {
            copyToTarget(resource, target)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildPage())
        refresh()
    }

    private fun buildPage(): android.view.View {
        val root = BiliVdlUiKit.pageRoot(this)
        root.addView(
            BiliVdlUiKit.toolbar(
                context = this,
                title = "本地资源",
                onBack = { finish() },
                actionLabel = "刷新",
                onAction = { refresh() }
            )
        )

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), 0, dp(12), dp(8))
        }
        val labels = listOf("全部", "媒体", "弹幕", "字幕")
        filters = labels.mapIndexed { index, label ->
            TextView(this).apply {
                text = label
                textSize = 12f
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(9), dp(8), dp(9))
                setOnClickListener {
                    filter = index
                    styleFilters()
                    refresh()
                }
            }.also { view ->
                filterRow.addView(view, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    if (index > 0) leftMargin = dp(5)
                })
            }
        }
        root.addView(filterRow)
        status = TextView(this).apply {
            text = "正在读取资源…"
            textSize = 13f
            setTextColor(BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(dp(18), dp(6), dp(18), dp(12))
        }
        root.addView(status)

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(2), dp(12), dp(12))
        }
        scroll.addView(list, android.view.ViewGroup.LayoutParams(-1, -2))
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        styleFilters()
        return root
    }

    private fun styleFilters() {
        if (!::filters.isInitialized) return
        filters.forEachIndexed { index, view ->
            val selected = filter == index
            view.background = rounded(
                if (selected) BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                12,
                if (selected) BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            view.setTextColor(if (selected) BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark) else BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            view.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun refresh() {
        status.text = "正在读取已下载资源…"
        lifecycleScope.launch {
            val all = runCatching {
                withContext(Dispatchers.IO) { repository.getAllResources() }
            }.getOrElse { error ->
                status.text = error.message ?: "读取资源失败"
                emptyList()
            }
            if (isFinishing || isDestroyed) return@launch
            val filtered = all.filter { resource ->
                when (filter) {
                    1 -> resource.resourceType == DownloadResourceType.MEDIA
                    2 -> resource.resourceType == DownloadResourceType.DANMAKU_XML
                    3 -> resource.resourceType == DownloadResourceType.SUBTITLE_SRT
                    else -> true
                }
            }
            list.removeAllViews()
            status.text = if (filtered.isEmpty()) "暂无资源" else "共 ${filtered.size} 个资源"
            if (filtered.isEmpty()) {
                val empty = TextView(this@LocalResourceCenterActivity).apply {
                    text = if (all.isEmpty()) {
                        "还没有本地资源\n\n完成下载后，视频、音频、弹幕和字幕会显示在这里"
                    } else {
                        "当前分类暂无资源"
                    }
                    gravity = Gravity.CENTER
                    textSize = 13f
                    setTextColor(BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                    setPadding(dp(24), dp(36), dp(24), dp(36))
                    background = rounded(BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 16, BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
                }
                list.addView(empty, LinearLayout.LayoutParams(-1, -2))
            } else {
                filtered.forEach(::addResource)
            }
        }
    }

    private fun addResource(resource: DownloadResourceEntity) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(
                BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                16,
                BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iconRes = when (resource.resourceType) {
            DownloadResourceType.DANMAKU_XML -> com.sxsbsxs.bilivdl.ui.R.drawable.ic_action_danmaku
            DownloadResourceType.SUBTITLE_SRT -> com.sxsbsxs.bilivdl.ui.R.drawable.ic_subtitles
            else -> if (resource.mimeType.startsWith("audio/")) {
                com.sxsbsxs.bilivdl.ui.R.drawable.ic_audio
            } else {
                com.sxsbsxs.bilivdl.ui.R.drawable.ic_folder_video
            }
        }
        val resourceIcon = android.widget.ImageView(this).apply {
            setImageResource(iconRes)
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(9), dp(9), dp(9), dp(9))
            imageTintList = android.content.res.ColorStateList.valueOf(
                BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark)
            )
            background = rounded(
                BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint),
                12,
                null
            )
            contentDescription = when (resource.resourceType) {
                DownloadResourceType.DANMAKU_XML -> "弹幕文件"
                DownloadResourceType.SUBTITLE_SRT -> "字幕文件"
                else -> if (resource.mimeType.startsWith("audio/")) "音频文件" else "视频文件"
            }
        }
        top.addView(resourceIcon, LinearLayout.LayoutParams(dp(44), dp(44)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = resource.displayName
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(dp(2).toFloat(), 1f)
        })
        copy.addView(TextView(this).apply {
            text = resource.mimeType + " · " + BiliDownloadEngine.formatSize(resource.sizeBytes)
            textSize = 11.5f
            setTextColor(BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(0, dp(4), 0, 0)
        })
        top.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(top)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val primaryLabel = if (resource.resourceType == DownloadResourceType.MEDIA) "播放" else "导出"
        val primaryAction = BiliVdlUiKit.primaryButton(this, primaryLabel) {
            if (resource.resourceType == DownloadResourceType.MEDIA) playResource(resource)
            else exportResource(resource)
        }
        val moreAction = BiliVdlUiKit.outlinedButton(this, "更多") { }.apply {
            icon = getDrawable(com.sxsbsxs.bilivdl.ui.R.drawable.ic_action_more)
            iconTint = android.content.res.ColorStateList.valueOf(
                BiliVdlUiKit.color(this@LocalResourceCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.icon_primary)
            )
            iconPadding = dp(5)
        }
        actions.addView(primaryAction, LinearLayout.LayoutParams(0, dp(48), 1f))
        actions.addView(moreAction, LinearLayout.LayoutParams(dp(104), dp(48)).apply {
            leftMargin = dp(8)
        })
        moreAction.setOnClickListener { anchor ->
            PopupMenu(this@LocalResourceCenterActivity, anchor).apply {
                if (resource.resourceType == DownloadResourceType.MEDIA) {
                    menu.add("媒体信息").setOnMenuItemClickListener {
                        showMediaInfo(resource)
                        true
                    }
                    menu.add("转换 / 提取音轨").setOnMenuItemClickListener {
                        openConversion(resource)
                        true
                    }
                }
                if (resource.resourceType != DownloadResourceType.MEDIA) {
                    menu.add("导出文件").setOnMenuItemClickListener {
                        exportResource(resource)
                        true
                    }
                }
                menu.add("删除资源").setOnMenuItemClickListener {
                    confirmDelete(resource)
                    true
                }
            }.show()
        }
        card.addView(actions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
    }

    private fun openConversion(resource: DownloadResourceEntity) {
        startActivity(Intent(this, MediaConversionActivity::class.java).apply {
            putExtra(MediaConversionActivity.EXTRA_URI, resource.contentUri)
            putExtra(MediaConversionActivity.EXTRA_TITLE, resource.displayName)
            putExtra(MediaConversionActivity.EXTRA_MIME, resource.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }

    private fun showMediaInfo(resource: DownloadResourceEntity) {
        startActivity(Intent(this, MediaInfoActivity::class.java).apply {
            putExtra(MediaInfoActivity.EXTRA_URI, resource.contentUri)
            putExtra(MediaInfoActivity.EXTRA_TITLE, resource.displayName)
            putExtra(MediaInfoActivity.EXTRA_MIME, resource.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        })
    }

    private fun playResource(resource: DownloadResourceEntity) {
        try {
            startActivity(
                LocalPlaybackActivity.intent(
                    Uri.parse(resource.contentUri), resource.displayName, resource.mimeType
                ).setClass(this, LocalPlaybackActivity::class.java)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        } catch (_: Exception) {
            Toast.makeText(this, "无法打开此资源", Toast.LENGTH_SHORT).show()
        }
    }

    private fun exportResource(resource: DownloadResourceEntity) {
        pendingExport = resource
        val create = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = resource.mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_TITLE, resource.displayName)
        }
        exportLauncher.launch(create)
    }

    private fun copyToTarget(resource: DownloadResourceEntity, target: Uri) {
        lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(Uri.parse(resource.contentUri)).use { input ->
                        requireNotNull(input) { "无法读取源文件" }
                        contentResolver.openOutputStream(target, "w").use { output ->
                            requireNotNull(output) { "无法写入目标文件" }
                            input.copyTo(output)
                        }
                    }
                    true
                }.getOrDefault(false)
            }
            Toast.makeText(this@LocalResourceCenterActivity, if (success) "导出成功" else "导出失败", Toast.LENGTH_SHORT).show()
        }
    }

    private fun confirmDelete(resource: DownloadResourceEntity) {
        MaterialAlertDialogBuilder(this)
            .setTitle("删除资源？")
            .setMessage("这会删除本地文件，但保留原下载任务记录。")
            .setNegativeButton("取消", null)
            .setPositiveButton("删除") { _, _ ->
                lifecycleScope.launch {
                    val success = withContext(Dispatchers.IO) {
                        runCatching {
                            contentResolver.delete(Uri.parse(resource.contentUri), null, null)
                            repository.deleteResource(resource.resourceId)
                            true
                        }.getOrDefault(false)
                    }
                    Toast.makeText(this@LocalResourceCenterActivity, if (success) "已删除" else "删除失败", Toast.LENGTH_SHORT).show()
                    refresh()
                }
            }
            .show()
    }

    private fun rounded(color: Int, radius: Int, stroke: Int?): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            stroke?.let { setStroke(dp(1), it) }
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
