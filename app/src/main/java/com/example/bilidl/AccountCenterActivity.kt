package com.example.bilidl

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sxsbsxs.bilivdl.ui.BiliVdlUiKit
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** BVD-inspired personal content center: uploads, history, watch-later, likes and favorites. */
class AccountCenterActivity : ComponentActivity() {
    private val dataExecutor = Executors.newSingleThreadExecutor()
    private val imageExecutor = Executors.newFixedThreadPool(3)
    private val imageSequence = AtomicInteger()
    private val repository by lazy { BiliRepository { SecureCookieStore.load(applicationContext) } }

    private lateinit var profileName: TextView
    private lateinit var profileMeta: TextView
    private lateinit var profileAvatar: ImageView
    private lateinit var statusText: TextView
    private lateinit var contentList: LinearLayout
    private lateinit var loadMoreButton: TextView
    private lateinit var folderBackButton: TextView
    private lateinit var sectionButtons: List<TextView>
    private lateinit var submissionControls: LinearLayout
    private lateinit var submissionKeywordInput: EditText
    private lateinit var submissionPartitionButton: TextView
    private lateinit var submissionOrderButtons: List<TextView>
    private lateinit var selectionFooter: LinearLayout
    private lateinit var selectionCountText: TextView
    private val selectedUrls = LinkedHashSet<String>()

    private var profile: BiliAccountProfile? = null
    private var section = BiliAccountSection.WATCH_LATER
    private var page = 1
    private var historyCursor: BiliHistoryCursorState? = null
    private var favoriteFolderId = 0L
    private var favoriteFolderTitle = ""
    private var submissionOrder = BiliSubmissionOrder.LATEST
    private var submissionTid = 0L
    private var submissionKeyword = ""
    private var submissionPartitions: List<BiliSubmissionPartition> = emptyList()
    private var isLoading = false
    private var reloadAfterCurrent = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildContent())
        loadProfile()
    }

    private fun buildContent(): android.view.View {
        val root = BiliVdlUiKit.pageRoot(this)
        root.addView(
            BiliVdlUiKit.toolbar(
                context = this,
                title = "我的 B站",
                onBack = { finish() },
                actionLabel = "退出登录",
                onAction = { confirmLogout() }
            )
        )

        val profileCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 16, BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        profileAvatar = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 36, null)
            clipToOutline = true
        }
        profileAvatar.clipToOutline = true
        profileCard.addView(profileAvatar, LinearLayout.LayoutParams(dp(68), dp(68)))
        val profileCopy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        profileName = TextView(this).apply {
            text = "正在读取账号…"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
        }
        profileMeta = TextView(this).apply {
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(0, dp(4), 0, 0)
        }
        profileCopy.addView(profileName)
        profileCopy.addView(profileMeta)
        profileCard.addView(profileCopy, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(profileCard, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = dp(14); rightMargin = dp(14); bottomMargin = dp(12)
        })

        val sectionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), 0, dp(12), dp(8))
        }
        sectionButtons = BiliAccountSection.values().mapIndexed { index, value ->
            TextView(this).apply {
                text = value.title
                textSize = 11f
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(10), dp(4), dp(10))
                setOnClickListener {
                    if (section != value) {
                        section = value
                        favoriteFolderId = 0L
                        favoriteFolderTitle = ""
                        historyCursor = null
                        clearSelection()
                        page = 1
                        updateSubmissionControlsVisibility()
                        styleSectionButtons()
                        loadContent(reset = true)
                    }
                }
            }.also { button ->
                sectionRow.addView(button, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    if (index > 0) leftMargin = dp(4)
                })
            }
        }
        root.addView(sectionRow)

        submissionControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), 0, dp(14), dp(8))
            visibility = android.view.View.GONE
        }
        val submissionSearchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        submissionKeywordInput = EditText(this).apply {
            hint = "搜索我的投稿"
            textSize = 13f
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            setHintTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 10, BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            setPadding(dp(12), 0, dp(12), 0)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    runSubmissionSearch()
                    true
                } else false
            }
        }
        submissionSearchRow.addView(
            submissionKeywordInput,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )
        submissionSearchRow.addView(
            actionButton("搜索", false).apply {
                setOnClickListener { runSubmissionSearch() }
            },
            LinearLayout.LayoutParams(dp(66), dp(48)).apply { leftMargin = dp(7) }
        )
        submissionControls.addView(submissionSearchRow)

        val sortRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(7), 0, dp(6))
        }
        submissionOrderButtons = BiliSubmissionOrder.values().mapIndexed { index, value ->
            TextView(this).apply {
                text = value.title
                textSize = 11f
                gravity = Gravity.CENTER
                setPadding(dp(5), dp(8), dp(5), dp(8))
                setOnClickListener {
                    if (submissionOrder != value) {
                        submissionOrder = value
                        styleSubmissionControls()
                        loadContent(reset = true)
                    }
                }
            }.also { button ->
                sortRow.addView(button, LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                    if (index > 0) leftMargin = dp(6)
                })
            }
        }
        submissionControls.addView(sortRow)

        submissionPartitionButton = TextView(this).apply {
            text = "分区：全部  ▾"
            textSize = 11f
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 9, BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            setPadding(dp(11), 0, dp(11), 0)
            setOnClickListener { showSubmissionPartitionPicker() }
        }
        submissionControls.addView(
            submissionPartitionButton,
            LinearLayout.LayoutParams(-1, dp(48))
        )
        root.addView(submissionControls)

        folderBackButton = TextView(this).apply {
            text = "‹  返回收藏夹"
            textSize = 12f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            setPadding(dp(18), dp(4), dp(18), dp(8))
            visibility = android.view.View.GONE
            setOnClickListener {
                favoriteFolderId = 0L
                favoriteFolderTitle = ""
                clearSelection()
                page = 1
                loadContent(reset = true)
            }
        }
        root.addView(folderBackButton)

        statusText = TextView(this).apply {
            text = "正在连接 B站…"
            textSize = 12f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(dp(18), dp(4), dp(18), dp(8))
        }
        root.addView(statusText)

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        contentList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(2), dp(12), dp(12))
        }
        scroll.addView(contentList, android.view.ViewGroup.LayoutParams(-1, -2))
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        selectionFooter = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 12, BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            visibility = android.view.View.GONE
        }
        selectionCountText = TextView(this).apply {
            textSize = 12f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
        }
        selectionFooter.addView(selectionCountText, LinearLayout.LayoutParams(0, -2, 1f))
        selectionFooter.addView(actionButton("批量下载", false).apply {
            setOnClickListener { submitBatchSelection() }
        }, LinearLayout.LayoutParams(dp(108), dp(48)))
        root.addView(selectionFooter, LinearLayout.LayoutParams(-1, dp(56)).apply {
            leftMargin = dp(16); rightMargin = dp(16); bottomMargin = dp(8)
        })

        loadMoreButton = actionButton("加载更多", false).apply {
            visibility = android.view.View.GONE
            setOnClickListener { loadContent(reset = false) }
        }
        root.addView(loadMoreButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
            leftMargin = dp(16); rightMargin = dp(16)
            topMargin = dp(4); bottomMargin = dp(12)
        })
        styleSectionButtons()
        styleSubmissionControls()
        updateSubmissionControlsVisibility()
        return root
    }

    private fun runSubmissionSearch() {
        submissionKeyword = submissionKeywordInput.text?.toString()?.trim().orEmpty()
        page = 1
        loadContent(reset = true)
    }

    private fun showSubmissionPartitionPicker() {
        val names = listOf("全部分区") + submissionPartitions.map { it.name }
        MaterialAlertDialogBuilder(this)
            .setTitle("选择投稿分区")
            .setItems(names.toTypedArray()) { _, which ->
                submissionTid = if (which == 0) 0L else submissionPartitions[which - 1].tid
                submissionPartitionButton.text =
                    if (which == 0) "分区：全部  ▾" else "分区：${submissionPartitions[which - 1].name}  ▾"
                loadContent(reset = true)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun styleSubmissionControls() {
        if (!::submissionOrderButtons.isInitialized) return
        submissionOrderButtons.forEachIndexed { index, button ->
            val selected = BiliSubmissionOrder.values()[index] == submissionOrder
            button.background = rounded(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                8,
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            button.setTextColor(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary)
            )
            button.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun updateSubmissionControlsVisibility() {
        if (::submissionControls.isInitialized) {
            submissionControls.visibility =
                if (section == BiliAccountSection.SUBMISSIONS) android.view.View.VISIBLE
                else android.view.View.GONE
        }
    }

    private fun formatAccountCount(value: Long): String = when {
        value >= 100_000_000L -> String.format(java.util.Locale.US, "%.1f亿", value / 100_000_000.0)
        value >= 10_000L -> String.format(java.util.Locale.US, "%.1万", value / 10_000.0)
        else -> value.toString()
    }
    private fun loadProfile() {
        statusText.text = "正在读取 B站账号…"
        dataExecutor.execute {
            try {
                val account = repository.getMyAccountProfile()
                val space = runCatching {
                    repository.getUserSpaceProfile(account.mid)
                }.getOrNull()
                runOnUiThread {
                    profile = account
                    profileName.text = account.username.ifBlank { "B站用户" }

                    val meta = mutableListOf("UID ${account.mid}")
                    if (space != null) {
                        if (space.level > 0) meta.add("Lv.${space.level}")
                        if (space.vipLabel.isNotBlank()) meta.add(space.vipLabel)
                        if (space.officialTitle.isNotBlank()) meta.add(space.officialTitle)
                        meta.add("关注 ${formatAccountCount(space.followingCount)}")
                        meta.add("粉丝 ${formatAccountCount(space.followerCount)}")
                    } else if (account.vip) {
                        meta.add("大会员")
                    }
                    profileMeta.text = meta.joinToString("  ·  ")
                    // Logged-in avatar follows the circular, image-first profile treatment;
                    // the separate pre-login avatar in ProfileFragment is intentionally untouched.
                    profileAvatar.background = rounded(
                        BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised),
                        36,
                        BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
                    )
                    profileAvatar.clipToOutline = true
                    loadCover(profileAvatar, account.faceUrl ?: account.avatarUrl)
                    statusText.text = "个人内容"
                    loadContent(reset = true)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    profileName.text = "账号暂不可用"
                    profileMeta.text = "请检查登录状态后重试"
                    statusText.text = error.message ?: "读取账号失败"
                }
            }
        }
    }

    private fun loadContent(reset: Boolean) {
        val account = profile ?: return
        if (isLoading) {
            if (reset) reloadAfterCurrent = true
            return
        }
        val requestedSection = section
        val requestedPage = if (reset) 1 else page + 1
        val requestedCursor = if (reset) null else historyCursor
        val requestedFolderId = favoriteFolderId
        val requestedSubmissionOrder = submissionOrder
        val requestedSubmissionTid = submissionTid
        val requestedSubmissionKeyword = submissionKeyword
        isLoading = true
        loadMoreButton.isEnabled = false
        statusText.text = when {
            requestedSection == BiliAccountSection.FAVORITES && requestedFolderId == 0L -> "正在读取收藏夹…"
            requestedSection == BiliAccountSection.FAVORITES -> "正在读取「$favoriteFolderTitle」…"
            else -> "正在读取" + requestedSection.title + "…"
        }
        dataExecutor.execute {
            try {
                val data = repository.fetchAccountPage(
                    section = requestedSection,
                    mid = account.mid,
                    page = requestedPage,
                    historyCursor = requestedCursor,
                    favoriteFolderId = requestedFolderId,
                    submissionOrder = requestedSubmissionOrder,
                    submissionTid = requestedSubmissionTid,
                    submissionKeyword = requestedSubmissionKeyword
                )
                runOnUiThread {
                    isLoading = false
                    loadMoreButton.isEnabled = true
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadContent(reset = true)
                        return@runOnUiThread
                    }
                    page = requestedPage
                    historyCursor = data.nextHistoryCursor
                    if (reset) contentList.removeAllViews()
                    if (requestedSection == BiliAccountSection.SUBMISSIONS && data.partitions.isNotEmpty()) {
                        submissionPartitions = data.partitions
                    }
                    if (requestedSection == BiliAccountSection.FAVORITES && requestedFolderId == 0L) {
                        data.folders.forEach(::addFavoriteFolder)
                        statusText.text = "收藏夹 · " + data.folders.size + " 个"
                    } else {
                        data.items.forEach(::addContentItem)
                        val total = contentList.childCount
                        statusText.text = if (total == 0) "这里还没有内容"
                            else requestedSection.title + " · 已加载 " + total + " 条"
                    }
                    loadMoreButton.visibility =
                        if (data.hasMore) android.view.View.VISIBLE else android.view.View.GONE
                    if (data.items.isEmpty() && data.folders.isEmpty() && reset) {
                        statusText.text = "暂无内容"
                    }
                    folderBackButton.visibility =
                        if (requestedSection == BiliAccountSection.FAVORITES && requestedFolderId > 0L) {
                            android.view.View.VISIBLE
                        } else android.view.View.GONE
                }
            } catch (error: Exception) {
                runOnUiThread {
                    isLoading = false
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadMoreButton.isEnabled = true
                        loadContent(reset = true)
                        return@runOnUiThread
                    }
                    page = (requestedPage - 1).coerceAtLeast(0)
                    loadMoreButton.isEnabled = true
                    statusText.text = error.message ?: "读取" + requestedSection.title + "失败"
                    loadMoreButton.visibility =
                        if (contentList.childCount > 0) android.view.View.VISIBLE else android.view.View.GONE
                }
            }
        }
    }

    private fun addFavoriteFolder(folder: BiliFavoriteFolder) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 13, BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                favoriteFolderId = folder.id
                favoriteFolderTitle = folder.title
                clearSelection()
                page = 1
                loadContent(reset = true)
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 8, null)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(68), dp(60)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = folder.title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
        })
        copy.addView(TextView(this).apply {
            text = folder.mediaCount.toString() + " 个内容"
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(0, dp(4), 0, 0)
        })
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 24f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
        })
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
        loadCover(cover, folder.coverUrl)
    }

    private fun addContentItem(item: BiliAccountLibraryItem) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(
                if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                13,
                if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            setPadding(dp(10), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            tag = item.url
            setOnClickListener {
                if (selectedUrls.isNotEmpty()) {
                    toggleSelection(item.url)
                } else {
                    setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_SELECTED_URL, item.url))
                    finish()
                }
            }
            setOnLongClickListener {
                toggleSelection(item.url)
                true
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 8, null)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(104), dp(74)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = item.title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        copy.addView(TextView(this).apply {
            text = item.author
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(4), 0, 0)
        })
        if (item.detail.isNotBlank()) {
            copy.addView(TextView(this).apply {
                text = item.detail
                textSize = 10f
                setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            })
        }
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = if (item.url in selectedUrls) "✓" else "○"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            background = if (item.url in selectedUrls) rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand), 16, null) else null
            tag = "selection"
            setOnClickListener { toggleSelection(item.url) }
        }, LinearLayout.LayoutParams(dp(28), dp(34)))
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
        loadCover(cover, item.coverUrl)
    }

    private fun loadCover(view: ImageView, url: String?) {
        if (url.isNullOrBlank()) return
        val tag = imageSequence.incrementAndGet()
        view.tag = tag
        imageExecutor.execute {
            val bitmap = runCatching { repository.fetchCover(url) }.getOrNull()
            if (bitmap != null) runOnUiThread {
                if (view.tag == tag && !isFinishing && !isDestroyed) view.setImageBitmap(bitmap)
            }
        }
    }

    private fun toggleSelection(url: String) {
        val updated = BatchSelectionPolicy.toggle(selectedUrls.toList(), url)
        if (updated == null) {
            android.widget.Toast.makeText(this, "一次最多选择 50 项", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        selectedUrls.clear()
        selectedUrls.addAll(updated)
        updateSelectionUi()
    }

    private fun clearSelection() {
        selectedUrls.clear()
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        if (!::selectionFooter.isInitialized) return
        selectionFooter.visibility = if (selectedUrls.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        selectionCountText.text = "已选 " + selectedUrls.size + " / 50 项"
        for (index in 0 until contentList.childCount) {
            val row = contentList.getChildAt(index) as? LinearLayout ?: continue
            val url = row.tag as? String ?: continue
            val indicator = row.getChildAt(row.childCount - 1) as? TextView ?: continue
            val selected = url in selectedUrls
            indicator.text = if (selected) "✓" else "○"
            indicator.setTextColor(if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            indicator.background = if (selected) rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand), 16, null) else null
            row.background = rounded(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                13,
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
        }
    }

    private fun submitBatchSelection() {
        if (selectedUrls.isEmpty()) return
        setResult(
            Activity.RESULT_OK,
            Intent().putStringArrayListExtra(EXTRA_SELECTED_URLS, ArrayList(selectedUrls))
        )
        finish()
    }

    private fun styleSectionButtons() {
        if (!::sectionButtons.isInitialized) return
        sectionButtons.forEachIndexed { index, button ->
            val selected = BiliAccountSection.values()[index] == section
            button.background = rounded(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                9,
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            button.setTextColor(if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            button.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun confirmLogout() {
        MaterialAlertDialogBuilder(this)
            .setTitle("退出 B站账号？")
            .setMessage("退出后，受账号权限影响的画质和个人内容将不可用。")
            .setNegativeButton("取消", null)
            .setPositiveButton("退出登录") { _, _ ->
                setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_LOGOUT, true))
                finish()
            }
            .show()
    }

    private fun actionButton(label: String, primary: Boolean): TextView =
        if (primary) {
            BiliVdlUiKit.primaryButton(this, label) { }
        } else {
            BiliVdlUiKit.outlinedButton(this, label) { }
        }

    private fun rounded(color: Int, radius: Int, stroke: Int?): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            stroke?.let { setStroke(dp(1), it) }
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        dataExecutor.shutdownNow()
        imageExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SELECTED_URL = "com.example.bilidl.extra.ACCOUNT_CONTENT_URL"
        const val EXTRA_SELECTED_URLS = "com.example.bilidl.extra.ACCOUNT_CONTENT_URLS"
        const val EXTRA_LOGOUT = "com.example.bilidl.extra.ACCOUNT_LOGOUT"
    }
}
}{account.mid}")
                        space?.let { user ->
                            add("Lv.${'
            } catch (error: Exception) {
                runOnUiThread {
                    profileName.text = "账号暂不可用"
                    profileMeta.text = "请检查登录状态后重试"
                    statusText.text = error.message ?: "读取账号失败"
                }
            }
        }
    }

    private fun loadContent(reset: Boolean) {
        val account = profile ?: return
        if (isLoading) {
            if (reset) reloadAfterCurrent = true
            return
        }
        val requestedSection = section
        val requestedPage = if (reset) 1 else page + 1
        val requestedCursor = if (reset) null else historyCursor
        val requestedFolderId = favoriteFolderId
        val requestedSubmissionOrder = submissionOrder
        val requestedSubmissionTid = submissionTid
        val requestedSubmissionKeyword = submissionKeyword
        isLoading = true
        loadMoreButton.isEnabled = false
        statusText.text = when {
            requestedSection == BiliAccountSection.FAVORITES && requestedFolderId == 0L -> "正在读取收藏夹…"
            requestedSection == BiliAccountSection.FAVORITES -> "正在读取「$favoriteFolderTitle」…"
            else -> "正在读取" + requestedSection.title + "…"
        }
        dataExecutor.execute {
            try {
                val data = repository.fetchAccountPage(
                    section = requestedSection,
                    mid = account.mid,
                    page = requestedPage,
                    historyCursor = requestedCursor,
                    favoriteFolderId = requestedFolderId,
                    submissionOrder = requestedSubmissionOrder,
                    submissionTid = requestedSubmissionTid,
                    submissionKeyword = requestedSubmissionKeyword
                )
                runOnUiThread {
                    isLoading = false
                    loadMoreButton.isEnabled = true
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadContent(reset = true)
                        return@runOnUiThread
                    }
                    page = requestedPage
                    historyCursor = data.nextHistoryCursor
                    if (reset) contentList.removeAllViews()
                    if (requestedSection == BiliAccountSection.SUBMISSIONS && data.partitions.isNotEmpty()) {
                        submissionPartitions = data.partitions
                    }
                    if (requestedSection == BiliAccountSection.FAVORITES && requestedFolderId == 0L) {
                        data.folders.forEach(::addFavoriteFolder)
                        statusText.text = "收藏夹 · " + data.folders.size + " 个"
                    } else {
                        data.items.forEach(::addContentItem)
                        val total = contentList.childCount
                        statusText.text = if (total == 0) "这里还没有内容"
                            else requestedSection.title + " · 已加载 " + total + " 条"
                    }
                    loadMoreButton.visibility =
                        if (data.hasMore) android.view.View.VISIBLE else android.view.View.GONE
                    if (data.items.isEmpty() && data.folders.isEmpty() && reset) {
                        statusText.text = "暂无内容"
                    }
                    folderBackButton.visibility =
                        if (requestedSection == BiliAccountSection.FAVORITES && requestedFolderId > 0L) {
                            android.view.View.VISIBLE
                        } else android.view.View.GONE
                }
            } catch (error: Exception) {
                runOnUiThread {
                    isLoading = false
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadMoreButton.isEnabled = true
                        loadContent(reset = true)
                        return@runOnUiThread
                    }
                    page = (requestedPage - 1).coerceAtLeast(0)
                    loadMoreButton.isEnabled = true
                    statusText.text = error.message ?: "读取" + requestedSection.title + "失败"
                    loadMoreButton.visibility =
                        if (contentList.childCount > 0) android.view.View.VISIBLE else android.view.View.GONE
                }
            }
        }
    }

    private fun addFavoriteFolder(folder: BiliFavoriteFolder) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 13, BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                favoriteFolderId = folder.id
                favoriteFolderTitle = folder.title
                clearSelection()
                page = 1
                loadContent(reset = true)
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 8, null)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(68), dp(60)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = folder.title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
        })
        copy.addView(TextView(this).apply {
            text = folder.mediaCount.toString() + " 个内容"
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(0, dp(4), 0, 0)
        })
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 24f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
        })
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
        loadCover(cover, folder.coverUrl)
    }

    private fun addContentItem(item: BiliAccountLibraryItem) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(
                if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                13,
                if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            setPadding(dp(10), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            tag = item.url
            setOnClickListener {
                if (selectedUrls.isNotEmpty()) {
                    toggleSelection(item.url)
                } else {
                    setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_SELECTED_URL, item.url))
                    finish()
                }
            }
            setOnLongClickListener {
                toggleSelection(item.url)
                true
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 8, null)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(104), dp(74)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = item.title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        copy.addView(TextView(this).apply {
            text = item.author
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(4), 0, 0)
        })
        if (item.detail.isNotBlank()) {
            copy.addView(TextView(this).apply {
                text = item.detail
                textSize = 10f
                setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            })
        }
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = if (item.url in selectedUrls) "✓" else "○"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            background = if (item.url in selectedUrls) rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand), 16, null) else null
            tag = "selection"
            setOnClickListener { toggleSelection(item.url) }
        }, LinearLayout.LayoutParams(dp(28), dp(34)))
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
        loadCover(cover, item.coverUrl)
    }

    private fun loadCover(view: ImageView, url: String?) {
        if (url.isNullOrBlank()) return
        val tag = imageSequence.incrementAndGet()
        view.tag = tag
        imageExecutor.execute {
            val bitmap = runCatching { repository.fetchCover(url) }.getOrNull()
            if (bitmap != null) runOnUiThread {
                if (view.tag == tag && !isFinishing && !isDestroyed) view.setImageBitmap(bitmap)
            }
        }
    }

    private fun toggleSelection(url: String) {
        val updated = BatchSelectionPolicy.toggle(selectedUrls.toList(), url)
        if (updated == null) {
            android.widget.Toast.makeText(this, "一次最多选择 50 项", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        selectedUrls.clear()
        selectedUrls.addAll(updated)
        updateSelectionUi()
    }

    private fun clearSelection() {
        selectedUrls.clear()
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        if (!::selectionFooter.isInitialized) return
        selectionFooter.visibility = if (selectedUrls.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        selectionCountText.text = "已选 " + selectedUrls.size + " / 50 项"
        for (index in 0 until contentList.childCount) {
            val row = contentList.getChildAt(index) as? LinearLayout ?: continue
            val url = row.tag as? String ?: continue
            val indicator = row.getChildAt(row.childCount - 1) as? TextView ?: continue
            val selected = url in selectedUrls
            indicator.text = if (selected) "✓" else "○"
            indicator.setTextColor(if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            indicator.background = if (selected) rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand), 16, null) else null
            row.background = rounded(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                13,
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
        }
    }

    private fun submitBatchSelection() {
        if (selectedUrls.isEmpty()) return
        setResult(
            Activity.RESULT_OK,
            Intent().putStringArrayListExtra(EXTRA_SELECTED_URLS, ArrayList(selectedUrls))
        )
        finish()
    }

    private fun styleSectionButtons() {
        if (!::sectionButtons.isInitialized) return
        sectionButtons.forEachIndexed { index, button ->
            val selected = BiliAccountSection.values()[index] == section
            button.background = rounded(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                9,
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            button.setTextColor(if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            button.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun confirmLogout() {
        MaterialAlertDialogBuilder(this)
            .setTitle("退出 B站账号？")
            .setMessage("退出后，受账号权限影响的画质和个人内容将不可用。")
            .setNegativeButton("取消", null)
            .setPositiveButton("退出登录") { _, _ ->
                setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_LOGOUT, true))
                finish()
            }
            .show()
    }

    private fun actionButton(label: String, primary: Boolean): TextView =
        if (primary) {
            BiliVdlUiKit.primaryButton(this, label) { }
        } else {
            BiliVdlUiKit.outlinedButton(this, label) { }
        }

    private fun rounded(color: Int, radius: Int, stroke: Int?): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            stroke?.let { setStroke(dp(1), it) }
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        dataExecutor.shutdownNow()
        imageExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SELECTED_URL = "com.example.bilidl.extra.ACCOUNT_CONTENT_URL"
        const val EXTRA_SELECTED_URLS = "com.example.bilidl.extra.ACCOUNT_CONTENT_URLS"
        const val EXTRA_LOGOUT = "com.example.bilidl.extra.ACCOUNT_LOGOUT"
    }
}
}{user.level}")
                            if (user.vipLabel.isNotBlank()) add(user.vipLabel)
                            if (user.officialTitle.isNotBlank()) add(user.officialTitle)
                        } ?: if (account.vip) add("大会员")
                    }.joinToString("  ·  ")
                    val relations = space?.let { user ->
                        "关注 ${'
            } catch (error: Exception) {
                runOnUiThread {
                    profileName.text = "账号暂不可用"
                    profileMeta.text = "请检查登录状态后重试"
                    statusText.text = error.message ?: "读取账号失败"
                }
            }
        }
    }

    private fun loadContent(reset: Boolean) {
        val account = profile ?: return
        if (isLoading) {
            if (reset) reloadAfterCurrent = true
            return
        }
        val requestedSection = section
        val requestedPage = if (reset) 1 else page + 1
        val requestedCursor = if (reset) null else historyCursor
        val requestedFolderId = favoriteFolderId
        val requestedSubmissionOrder = submissionOrder
        val requestedSubmissionTid = submissionTid
        val requestedSubmissionKeyword = submissionKeyword
        isLoading = true
        loadMoreButton.isEnabled = false
        statusText.text = when {
            requestedSection == BiliAccountSection.FAVORITES && requestedFolderId == 0L -> "正在读取收藏夹…"
            requestedSection == BiliAccountSection.FAVORITES -> "正在读取「$favoriteFolderTitle」…"
            else -> "正在读取" + requestedSection.title + "…"
        }
        dataExecutor.execute {
            try {
                val data = repository.fetchAccountPage(
                    section = requestedSection,
                    mid = account.mid,
                    page = requestedPage,
                    historyCursor = requestedCursor,
                    favoriteFolderId = requestedFolderId,
                    submissionOrder = requestedSubmissionOrder,
                    submissionTid = requestedSubmissionTid,
                    submissionKeyword = requestedSubmissionKeyword
                )
                runOnUiThread {
                    isLoading = false
                    loadMoreButton.isEnabled = true
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadContent(reset = true)
                        return@runOnUiThread
                    }
                    page = requestedPage
                    historyCursor = data.nextHistoryCursor
                    if (reset) contentList.removeAllViews()
                    if (requestedSection == BiliAccountSection.SUBMISSIONS && data.partitions.isNotEmpty()) {
                        submissionPartitions = data.partitions
                    }
                    if (requestedSection == BiliAccountSection.FAVORITES && requestedFolderId == 0L) {
                        data.folders.forEach(::addFavoriteFolder)
                        statusText.text = "收藏夹 · " + data.folders.size + " 个"
                    } else {
                        data.items.forEach(::addContentItem)
                        val total = contentList.childCount
                        statusText.text = if (total == 0) "这里还没有内容"
                            else requestedSection.title + " · 已加载 " + total + " 条"
                    }
                    loadMoreButton.visibility =
                        if (data.hasMore) android.view.View.VISIBLE else android.view.View.GONE
                    if (data.items.isEmpty() && data.folders.isEmpty() && reset) {
                        statusText.text = "暂无内容"
                    }
                    folderBackButton.visibility =
                        if (requestedSection == BiliAccountSection.FAVORITES && requestedFolderId > 0L) {
                            android.view.View.VISIBLE
                        } else android.view.View.GONE
                }
            } catch (error: Exception) {
                runOnUiThread {
                    isLoading = false
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadMoreButton.isEnabled = true
                        loadContent(reset = true)
                        return@runOnUiThread
                    }
                    page = (requestedPage - 1).coerceAtLeast(0)
                    loadMoreButton.isEnabled = true
                    statusText.text = error.message ?: "读取" + requestedSection.title + "失败"
                    loadMoreButton.visibility =
                        if (contentList.childCount > 0) android.view.View.VISIBLE else android.view.View.GONE
                }
            }
        }
    }

    private fun addFavoriteFolder(folder: BiliFavoriteFolder) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 13, BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                favoriteFolderId = folder.id
                favoriteFolderTitle = folder.title
                clearSelection()
                page = 1
                loadContent(reset = true)
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 8, null)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(68), dp(60)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = folder.title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
        })
        copy.addView(TextView(this).apply {
            text = folder.mediaCount.toString() + " 个内容"
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(0, dp(4), 0, 0)
        })
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 24f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
        })
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
        loadCover(cover, folder.coverUrl)
    }

    private fun addContentItem(item: BiliAccountLibraryItem) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(
                if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                13,
                if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            setPadding(dp(10), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            tag = item.url
            setOnClickListener {
                if (selectedUrls.isNotEmpty()) {
                    toggleSelection(item.url)
                } else {
                    setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_SELECTED_URL, item.url))
                    finish()
                }
            }
            setOnLongClickListener {
                toggleSelection(item.url)
                true
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 8, null)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(104), dp(74)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = item.title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        copy.addView(TextView(this).apply {
            text = item.author
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(4), 0, 0)
        })
        if (item.detail.isNotBlank()) {
            copy.addView(TextView(this).apply {
                text = item.detail
                textSize = 10f
                setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            })
        }
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = if (item.url in selectedUrls) "✓" else "○"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            background = if (item.url in selectedUrls) rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand), 16, null) else null
            tag = "selection"
            setOnClickListener { toggleSelection(item.url) }
        }, LinearLayout.LayoutParams(dp(28), dp(34)))
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
        loadCover(cover, item.coverUrl)
    }

    private fun loadCover(view: ImageView, url: String?) {
        if (url.isNullOrBlank()) return
        val tag = imageSequence.incrementAndGet()
        view.tag = tag
        imageExecutor.execute {
            val bitmap = runCatching { repository.fetchCover(url) }.getOrNull()
            if (bitmap != null) runOnUiThread {
                if (view.tag == tag && !isFinishing && !isDestroyed) view.setImageBitmap(bitmap)
            }
        }
    }

    private fun toggleSelection(url: String) {
        val updated = BatchSelectionPolicy.toggle(selectedUrls.toList(), url)
        if (updated == null) {
            android.widget.Toast.makeText(this, "一次最多选择 50 项", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        selectedUrls.clear()
        selectedUrls.addAll(updated)
        updateSelectionUi()
    }

    private fun clearSelection() {
        selectedUrls.clear()
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        if (!::selectionFooter.isInitialized) return
        selectionFooter.visibility = if (selectedUrls.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        selectionCountText.text = "已选 " + selectedUrls.size + " / 50 项"
        for (index in 0 until contentList.childCount) {
            val row = contentList.getChildAt(index) as? LinearLayout ?: continue
            val url = row.tag as? String ?: continue
            val indicator = row.getChildAt(row.childCount - 1) as? TextView ?: continue
            val selected = url in selectedUrls
            indicator.text = if (selected) "✓" else "○"
            indicator.setTextColor(if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            indicator.background = if (selected) rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand), 16, null) else null
            row.background = rounded(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                13,
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
        }
    }

    private fun submitBatchSelection() {
        if (selectedUrls.isEmpty()) return
        setResult(
            Activity.RESULT_OK,
            Intent().putStringArrayListExtra(EXTRA_SELECTED_URLS, ArrayList(selectedUrls))
        )
        finish()
    }

    private fun styleSectionButtons() {
        if (!::sectionButtons.isInitialized) return
        sectionButtons.forEachIndexed { index, button ->
            val selected = BiliAccountSection.values()[index] == section
            button.background = rounded(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                9,
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            button.setTextColor(if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            button.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun confirmLogout() {
        MaterialAlertDialogBuilder(this)
            .setTitle("退出 B站账号？")
            .setMessage("退出后，受账号权限影响的画质和个人内容将不可用。")
            .setNegativeButton("取消", null)
            .setPositiveButton("退出登录") { _, _ ->
                setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_LOGOUT, true))
                finish()
            }
            .show()
    }

    private fun actionButton(label: String, primary: Boolean): TextView =
        if (primary) {
            BiliVdlUiKit.primaryButton(this, label) { }
        } else {
            BiliVdlUiKit.outlinedButton(this, label) { }
        }

    private fun rounded(color: Int, radius: Int, stroke: Int?): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            stroke?.let { setStroke(dp(1), it) }
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        dataExecutor.shutdownNow()
        imageExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SELECTED_URL = "com.example.bilidl.extra.ACCOUNT_CONTENT_URL"
        const val EXTRA_SELECTED_URLS = "com.example.bilidl.extra.ACCOUNT_CONTENT_URLS"
        const val EXTRA_LOGOUT = "com.example.bilidl.extra.ACCOUNT_LOGOUT"
    }
}
}{formatAccountCount(user.followingCount)}  ·  粉丝 ${'
            } catch (error: Exception) {
                runOnUiThread {
                    profileName.text = "账号暂不可用"
                    profileMeta.text = "请检查登录状态后重试"
                    statusText.text = error.message ?: "读取账号失败"
                }
            }
        }
    }

    private fun loadContent(reset: Boolean) {
        val account = profile ?: return
        if (isLoading) {
            if (reset) reloadAfterCurrent = true
            return
        }
        val requestedSection = section
        val requestedPage = if (reset) 1 else page + 1
        val requestedCursor = if (reset) null else historyCursor
        val requestedFolderId = favoriteFolderId
        val requestedSubmissionOrder = submissionOrder
        val requestedSubmissionTid = submissionTid
        val requestedSubmissionKeyword = submissionKeyword
        isLoading = true
        loadMoreButton.isEnabled = false
        statusText.text = when {
            requestedSection == BiliAccountSection.FAVORITES && requestedFolderId == 0L -> "正在读取收藏夹…"
            requestedSection == BiliAccountSection.FAVORITES -> "正在读取「$favoriteFolderTitle」…"
            else -> "正在读取" + requestedSection.title + "…"
        }
        dataExecutor.execute {
            try {
                val data = repository.fetchAccountPage(
                    section = requestedSection,
                    mid = account.mid,
                    page = requestedPage,
                    historyCursor = requestedCursor,
                    favoriteFolderId = requestedFolderId,
                    submissionOrder = requestedSubmissionOrder,
                    submissionTid = requestedSubmissionTid,
                    submissionKeyword = requestedSubmissionKeyword
                )
                runOnUiThread {
                    isLoading = false
                    loadMoreButton.isEnabled = true
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadContent(reset = true)
                        return@runOnUiThread
                    }
                    page = requestedPage
                    historyCursor = data.nextHistoryCursor
                    if (reset) contentList.removeAllViews()
                    if (requestedSection == BiliAccountSection.SUBMISSIONS && data.partitions.isNotEmpty()) {
                        submissionPartitions = data.partitions
                    }
                    if (requestedSection == BiliAccountSection.FAVORITES && requestedFolderId == 0L) {
                        data.folders.forEach(::addFavoriteFolder)
                        statusText.text = "收藏夹 · " + data.folders.size + " 个"
                    } else {
                        data.items.forEach(::addContentItem)
                        val total = contentList.childCount
                        statusText.text = if (total == 0) "这里还没有内容"
                            else requestedSection.title + " · 已加载 " + total + " 条"
                    }
                    loadMoreButton.visibility =
                        if (data.hasMore) android.view.View.VISIBLE else android.view.View.GONE
                    if (data.items.isEmpty() && data.folders.isEmpty() && reset) {
                        statusText.text = "暂无内容"
                    }
                    folderBackButton.visibility =
                        if (requestedSection == BiliAccountSection.FAVORITES && requestedFolderId > 0L) {
                            android.view.View.VISIBLE
                        } else android.view.View.GONE
                }
            } catch (error: Exception) {
                runOnUiThread {
                    isLoading = false
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadMoreButton.isEnabled = true
                        loadContent(reset = true)
                        return@runOnUiThread
                    }
                    page = (requestedPage - 1).coerceAtLeast(0)
                    loadMoreButton.isEnabled = true
                    statusText.text = error.message ?: "读取" + requestedSection.title + "失败"
                    loadMoreButton.visibility =
                        if (contentList.childCount > 0) android.view.View.VISIBLE else android.view.View.GONE
                }
            }
        }
    }

    private fun addFavoriteFolder(folder: BiliFavoriteFolder) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 13, BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                favoriteFolderId = folder.id
                favoriteFolderTitle = folder.title
                clearSelection()
                page = 1
                loadContent(reset = true)
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 8, null)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(68), dp(60)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = folder.title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
        })
        copy.addView(TextView(this).apply {
            text = folder.mediaCount.toString() + " 个内容"
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(0, dp(4), 0, 0)
        })
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 24f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
        })
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
        loadCover(cover, folder.coverUrl)
    }

    private fun addContentItem(item: BiliAccountLibraryItem) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(
                if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                13,
                if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            setPadding(dp(10), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            tag = item.url
            setOnClickListener {
                if (selectedUrls.isNotEmpty()) {
                    toggleSelection(item.url)
                } else {
                    setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_SELECTED_URL, item.url))
                    finish()
                }
            }
            setOnLongClickListener {
                toggleSelection(item.url)
                true
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 8, null)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(104), dp(74)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = item.title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        copy.addView(TextView(this).apply {
            text = item.author
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(4), 0, 0)
        })
        if (item.detail.isNotBlank()) {
            copy.addView(TextView(this).apply {
                text = item.detail
                textSize = 10f
                setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            })
        }
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = if (item.url in selectedUrls) "✓" else "○"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            background = if (item.url in selectedUrls) rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand), 16, null) else null
            tag = "selection"
            setOnClickListener { toggleSelection(item.url) }
        }, LinearLayout.LayoutParams(dp(28), dp(34)))
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
        loadCover(cover, item.coverUrl)
    }

    private fun loadCover(view: ImageView, url: String?) {
        if (url.isNullOrBlank()) return
        val tag = imageSequence.incrementAndGet()
        view.tag = tag
        imageExecutor.execute {
            val bitmap = runCatching { repository.fetchCover(url) }.getOrNull()
            if (bitmap != null) runOnUiThread {
                if (view.tag == tag && !isFinishing && !isDestroyed) view.setImageBitmap(bitmap)
            }
        }
    }

    private fun toggleSelection(url: String) {
        val updated = BatchSelectionPolicy.toggle(selectedUrls.toList(), url)
        if (updated == null) {
            android.widget.Toast.makeText(this, "一次最多选择 50 项", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        selectedUrls.clear()
        selectedUrls.addAll(updated)
        updateSelectionUi()
    }

    private fun clearSelection() {
        selectedUrls.clear()
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        if (!::selectionFooter.isInitialized) return
        selectionFooter.visibility = if (selectedUrls.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        selectionCountText.text = "已选 " + selectedUrls.size + " / 50 项"
        for (index in 0 until contentList.childCount) {
            val row = contentList.getChildAt(index) as? LinearLayout ?: continue
            val url = row.tag as? String ?: continue
            val indicator = row.getChildAt(row.childCount - 1) as? TextView ?: continue
            val selected = url in selectedUrls
            indicator.text = if (selected) "✓" else "○"
            indicator.setTextColor(if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            indicator.background = if (selected) rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand), 16, null) else null
            row.background = rounded(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                13,
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
        }
    }

    private fun submitBatchSelection() {
        if (selectedUrls.isEmpty()) return
        setResult(
            Activity.RESULT_OK,
            Intent().putStringArrayListExtra(EXTRA_SELECTED_URLS, ArrayList(selectedUrls))
        )
        finish()
    }

    private fun styleSectionButtons() {
        if (!::sectionButtons.isInitialized) return
        sectionButtons.forEachIndexed { index, button ->
            val selected = BiliAccountSection.values()[index] == section
            button.background = rounded(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                9,
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            button.setTextColor(if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            button.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun confirmLogout() {
        MaterialAlertDialogBuilder(this)
            .setTitle("退出 B站账号？")
            .setMessage("退出后，受账号权限影响的画质和个人内容将不可用。")
            .setNegativeButton("取消", null)
            .setPositiveButton("退出登录") { _, _ ->
                setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_LOGOUT, true))
                finish()
            }
            .show()
    }

    private fun actionButton(label: String, primary: Boolean): TextView =
        if (primary) {
            BiliVdlUiKit.primaryButton(this, label) { }
        } else {
            BiliVdlUiKit.outlinedButton(this, label) { }
        }

    private fun rounded(color: Int, radius: Int, stroke: Int?): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            stroke?.let { setStroke(dp(1), it) }
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        dataExecutor.shutdownNow()
        imageExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SELECTED_URL = "com.example.bilidl.extra.ACCOUNT_CONTENT_URL"
        const val EXTRA_SELECTED_URLS = "com.example.bilidl.extra.ACCOUNT_CONTENT_URLS"
        const val EXTRA_LOGOUT = "com.example.bilidl.extra.ACCOUNT_LOGOUT"
    }
}
}{formatAccountCount(user.followerCount)}"
                    }.orEmpty()
                    profileMeta.text = listOf(identity, relations).filter { it.isNotBlank() }.joinToString("\\n")
                    if (!account.faceUrl.isNullOrBlank()) loadCover(profileAvatar, account.faceUrl)
                    loadContent(reset = true)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    profileName.text = "账号暂不可用"
                    profileMeta.text = "请检查登录状态后重试"
                    statusText.text = error.message ?: "读取账号失败"
                }
            }
        }
    }

    private fun loadContent(reset: Boolean) {
        val account = profile ?: return
        if (isLoading) {
            if (reset) reloadAfterCurrent = true
            return
        }
        val requestedSection = section
        val requestedPage = if (reset) 1 else page + 1
        val requestedCursor = if (reset) null else historyCursor
        val requestedFolderId = favoriteFolderId
        val requestedSubmissionOrder = submissionOrder
        val requestedSubmissionTid = submissionTid
        val requestedSubmissionKeyword = submissionKeyword
        isLoading = true
        loadMoreButton.isEnabled = false
        statusText.text = when {
            requestedSection == BiliAccountSection.FAVORITES && requestedFolderId == 0L -> "正在读取收藏夹…"
            requestedSection == BiliAccountSection.FAVORITES -> "正在读取「$favoriteFolderTitle」…"
            else -> "正在读取" + requestedSection.title + "…"
        }
        dataExecutor.execute {
            try {
                val data = repository.fetchAccountPage(
                    section = requestedSection,
                    mid = account.mid,
                    page = requestedPage,
                    historyCursor = requestedCursor,
                    favoriteFolderId = requestedFolderId,
                    submissionOrder = requestedSubmissionOrder,
                    submissionTid = requestedSubmissionTid,
                    submissionKeyword = requestedSubmissionKeyword
                )
                runOnUiThread {
                    isLoading = false
                    loadMoreButton.isEnabled = true
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadContent(reset = true)
                        return@runOnUiThread
                    }
                    page = requestedPage
                    historyCursor = data.nextHistoryCursor
                    if (reset) contentList.removeAllViews()
                    if (requestedSection == BiliAccountSection.SUBMISSIONS && data.partitions.isNotEmpty()) {
                        submissionPartitions = data.partitions
                    }
                    if (requestedSection == BiliAccountSection.FAVORITES && requestedFolderId == 0L) {
                        data.folders.forEach(::addFavoriteFolder)
                        statusText.text = "收藏夹 · " + data.folders.size + " 个"
                    } else {
                        data.items.forEach(::addContentItem)
                        val total = contentList.childCount
                        statusText.text = if (total == 0) "这里还没有内容"
                            else requestedSection.title + " · 已加载 " + total + " 条"
                    }
                    loadMoreButton.visibility =
                        if (data.hasMore) android.view.View.VISIBLE else android.view.View.GONE
                    if (data.items.isEmpty() && data.folders.isEmpty() && reset) {
                        statusText.text = "暂无内容"
                    }
                    folderBackButton.visibility =
                        if (requestedSection == BiliAccountSection.FAVORITES && requestedFolderId > 0L) {
                            android.view.View.VISIBLE
                        } else android.view.View.GONE
                }
            } catch (error: Exception) {
                runOnUiThread {
                    isLoading = false
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadMoreButton.isEnabled = true
                        loadContent(reset = true)
                        return@runOnUiThread
                    }
                    page = (requestedPage - 1).coerceAtLeast(0)
                    loadMoreButton.isEnabled = true
                    statusText.text = error.message ?: "读取" + requestedSection.title + "失败"
                    loadMoreButton.visibility =
                        if (contentList.childCount > 0) android.view.View.VISIBLE else android.view.View.GONE
                }
            }
        }
    }

    private fun addFavoriteFolder(folder: BiliFavoriteFolder) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface), 13, BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                favoriteFolderId = folder.id
                favoriteFolderTitle = folder.title
                clearSelection()
                page = 1
                loadContent(reset = true)
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 8, null)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(68), dp(60)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = folder.title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
        })
        copy.addView(TextView(this).apply {
            text = folder.mediaCount.toString() + " 个内容"
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(0, dp(4), 0, 0)
        })
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 24f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
        })
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
        loadCover(cover, folder.coverUrl)
    }

    private fun addContentItem(item: BiliAccountLibraryItem) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(
                if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                13,
                if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            setPadding(dp(10), dp(10), dp(10), dp(10))
            isClickable = true
            isFocusable = true
            tag = item.url
            setOnClickListener {
                if (selectedUrls.isNotEmpty()) {
                    toggleSelection(item.url)
                } else {
                    setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_SELECTED_URL, item.url))
                    finish()
                }
            }
            setOnLongClickListener {
                toggleSelection(item.url)
                true
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 8, null)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(104), dp(74)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = item.title
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        copy.addView(TextView(this).apply {
            text = item.author
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(4), 0, 0)
        })
        if (item.detail.isNotBlank()) {
            copy.addView(TextView(this).apply {
                text = item.detail
                textSize = 10f
                setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            })
        }
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = if (item.url in selectedUrls) "✓" else "○"
            textSize = 17f
            gravity = Gravity.CENTER
            setTextColor(if (item.url in selectedUrls) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            background = if (item.url in selectedUrls) rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand), 16, null) else null
            tag = "selection"
            setOnClickListener { toggleSelection(item.url) }
        }, LinearLayout.LayoutParams(dp(28), dp(34)))
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(8)
        })
        loadCover(cover, item.coverUrl)
    }

    private fun loadCover(view: ImageView, url: String?) {
        if (url.isNullOrBlank()) return
        val tag = imageSequence.incrementAndGet()
        view.tag = tag
        imageExecutor.execute {
            val bitmap = runCatching { repository.fetchCover(url) }.getOrNull()
            if (bitmap != null) runOnUiThread {
                if (view.tag == tag && !isFinishing && !isDestroyed) view.setImageBitmap(bitmap)
            }
        }
    }

    private fun toggleSelection(url: String) {
        val updated = BatchSelectionPolicy.toggle(selectedUrls.toList(), url)
        if (updated == null) {
            android.widget.Toast.makeText(this, "一次最多选择 50 项", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        selectedUrls.clear()
        selectedUrls.addAll(updated)
        updateSelectionUi()
    }

    private fun clearSelection() {
        selectedUrls.clear()
        updateSelectionUi()
    }

    private fun updateSelectionUi() {
        if (!::selectionFooter.isInitialized) return
        selectionFooter.visibility = if (selectedUrls.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        selectionCountText.text = "已选 " + selectedUrls.size + " / 50 项"
        for (index in 0 until contentList.childCount) {
            val row = contentList.getChildAt(index) as? LinearLayout ?: continue
            val url = row.tag as? String ?: continue
            val indicator = row.getChildAt(row.childCount - 1) as? TextView ?: continue
            val selected = url in selectedUrls
            indicator.text = if (selected) "✓" else "○"
            indicator.setTextColor(if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            indicator.background = if (selected) rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand), 16, null) else null
            row.background = rounded(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                13,
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
        }
    }

    private fun submitBatchSelection() {
        if (selectedUrls.isEmpty()) return
        setResult(
            Activity.RESULT_OK,
            Intent().putStringArrayListExtra(EXTRA_SELECTED_URLS, ArrayList(selectedUrls))
        )
        finish()
    }

    private fun styleSectionButtons() {
        if (!::sectionButtons.isInitialized) return
        sectionButtons.forEachIndexed { index, button ->
            val selected = BiliAccountSection.values()[index] == section
            button.background = rounded(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                9,
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            button.setTextColor(if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark) else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            button.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun confirmLogout() {
        MaterialAlertDialogBuilder(this)
            .setTitle("退出 B站账号？")
            .setMessage("退出后，受账号权限影响的画质和个人内容将不可用。")
            .setNegativeButton("取消", null)
            .setPositiveButton("退出登录") { _, _ ->
                setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_LOGOUT, true))
                finish()
            }
            .show()
    }

    private fun actionButton(label: String, primary: Boolean): TextView =
        if (primary) {
            BiliVdlUiKit.primaryButton(this, label) { }
        } else {
            BiliVdlUiKit.outlinedButton(this, label) { }
        }

    private fun rounded(color: Int, radius: Int, stroke: Int?): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            stroke?.let { setStroke(dp(1), it) }
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        dataExecutor.shutdownNow()
        imageExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_SELECTED_URL = "com.example.bilidl.extra.ACCOUNT_CONTENT_URL"
        const val EXTRA_SELECTED_URLS = "com.example.bilidl.extra.ACCOUNT_CONTENT_URLS"
        const val EXTRA_LOGOUT = "com.example.bilidl.extra.ACCOUNT_LOGOUT"
    }
}
