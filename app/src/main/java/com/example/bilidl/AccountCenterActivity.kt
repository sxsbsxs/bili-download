package com.example.bilidl

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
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
    private lateinit var profileCover: ImageView
    private lateinit var profileLevel: TextView
    private lateinit var statFollowers: TextView
    private lateinit var statFollowing: TextView
    private lateinit var statLikes: TextView
    private lateinit var profileSignature: TextView
    private lateinit var statusText: TextView
    private lateinit var contentList: LinearLayout
    private lateinit var loadMoreButton: TextView
    private lateinit var folderBackButton: TextView
    private lateinit var sectionButtons: List<TextView>
    private lateinit var sectionUnderlines: List<android.view.View>
    private lateinit var submissionControls: LinearLayout
    private lateinit var submissionKeywordInput: EditText
    private lateinit var submissionPartitionButton: TextView
    private lateinit var submissionOrderButtons: List<TextView>
    private lateinit var selectionFooter: LinearLayout
    private lateinit var selectionCountText: TextView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private val selectedUrls = LinkedHashSet<String>()

    /** Activity 级内存缓存：同一 key 5 分钟内直接复用，切换页面不再全量请求。 */
    private data class CacheEntry(val value: Any, val expiresAt: Long)
    private val memoryCache = HashMap<String, CacheEntry>()
    private var lastRenderedHomeMid = 0L
    private var showingCardPage = false
    private var currentCardPageTitle = ""
    private var currentCardPageKey: String? = null
    private var currentCardPageAsTab = false
    private var currentCardPageLoader: (() -> List<BiliSpaceCard>)? = null

    private var profile: BiliAccountProfile? = null
    private var section = BiliAccountSection.SUBMISSIONS
    private var homeMode = true
    private var dynamicMode = false
    private var spaceSubSection = false
    private var cardPageToken = 0
    private var page = 1
    private var historyCursor: BiliHistoryCursorState? = null
    private var favoriteFolderId = 0L
    private var favoriteFolderTitle = ""
    private var collectionId = 0L
    private var collectionIsSeries = false
    private var collectionTitle = ""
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

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> cacheGet(key: String): T? {
        synchronized(memoryCache) {
            val entry = memoryCache[key] ?: return null
            if (entry.expiresAt <= System.currentTimeMillis()) {
                memoryCache.remove(key)
                return null
            }
            return entry.value as T
        }
    }

    private fun cachePut(key: String, value: Any) {
        synchronized(memoryCache) {
            memoryCache[key] = CacheEntry(value, System.currentTimeMillis() + CACHE_TTL_MS)
        }
    }

    private fun stopRefresh() {
        if (::swipeRefresh.isInitialized) swipeRefresh.isRefreshing = false
        if (::loadMoreButton.isInitialized) loadMoreButton.isEnabled = true
    }

    /** 用户主动下拉时才带 force=true，绕过 5 分钟缓存重新请求。 */
    private fun refreshCurrent() {
        when {
            homeMode -> renderHome(force = true)
            showingCardPage -> renderCurrentCardPage()
            dynamicMode -> stopRefresh()
            else -> loadContent(reset = true, force = true)
        }
    }

    private fun renderCurrentCardPage() {
        val loader = currentCardPageLoader ?: return stopRefresh()
        renderSpaceCardPage(
            currentCardPageTitle,
            asTab = currentCardPageAsTab,
            cacheKey = currentCardPageKey,
            force = true,
            loader = loader
        )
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

        // 头图铺满整宽，头像压边，数据靠右，和 bilimiao 的空间页一致。
        val headerBox = FrameLayout(this).apply {
            setBackgroundColor(
                BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface)
            )
        }
        val coverHeight = dp(150)
        profileCover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = androidx.core.content.ContextCompat.getDrawable(
                this@AccountCenterActivity,
                com.sxsbsxs.bilivdl.ui.R.drawable.bg_space_banner
            )
            contentDescription = "个人空间头图"
        }
        headerBox.addView(profileCover, FrameLayout.LayoutParams(-1, coverHeight, Gravity.TOP))

        val headerInfo = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(102), dp(10), dp(12), 0)
            isClickable = true
            isFocusable = true
            setOnClickListener { showRelationPicker() }
        }
        statFollowers = statColumn()
        statFollowing = statColumn()
        statLikes = statColumn()
        updateStat(statFollowers, "—", "粉丝")
        updateStat(statFollowing, "—", "关注")
        updateStat(statLikes, "—", "获赞")
        val statDividerColor = BiliVdlUiKit.color(
            this@AccountCenterActivity,
            com.sxsbsxs.bilivdl.ui.R.color.outline_subtle
        )
        statsRow.addView(statFollowers, LinearLayout.LayoutParams(0, -2, 1f))
        statsRow.addView(
            android.view.View(this).apply { setBackgroundColor(statDividerColor) },
            LinearLayout.LayoutParams(dp(1), dp(20))
        )
        statsRow.addView(statFollowing, LinearLayout.LayoutParams(0, -2, 1f))
        statsRow.addView(
            android.view.View(this).apply { setBackgroundColor(statDividerColor) },
            LinearLayout.LayoutParams(dp(1), dp(20))
        )
        statsRow.addView(statLikes, LinearLayout.LayoutParams(0, -2, 1f))
        headerInfo.addView(statsRow, LinearLayout.LayoutParams(-1, -2))

        val nameRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(6), dp(16), 0)
        }
        profileName = TextView(this).apply {
            text = "正在读取账号…"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        profileName.maxWidth = (resources.displayMetrics.widthPixels * 0.62f).toInt()
        nameRow.addView(profileName, LinearLayout.LayoutParams(-2, -2))
        profileLevel = TextView(this).apply {
            text = "LV6"
            textSize = 9f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(5), dp(1), dp(5), dp(1))
            background = androidx.core.content.ContextCompat.getDrawable(
                this@AccountCenterActivity,
                com.sxsbsxs.bilivdl.ui.R.drawable.bg_level_badge
            )
            visibility = android.view.View.GONE
        }
        nameRow.addView(profileLevel, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(6) })
        nameRow.addView(android.view.View(this), LinearLayout.LayoutParams(0, 1, 1f))
        headerInfo.addView(nameRow)

        profileMeta = TextView(this).apply {
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(dp(16), dp(4), dp(16), 0)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        headerInfo.addView(profileMeta)

        profileSignature = TextView(this).apply {
            textSize = 12f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(16), dp(6), dp(16), dp(4))
        }
        headerInfo.addView(profileSignature)

        // 主 tab：选中项粉色下划线，和 bilimiao 的空间页一致。
        val tabStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(2), dp(4), 0)
        }
        val tabLabels = mutableListOf<TextView>()
        val tabUnderlines = mutableListOf<android.view.View>()
        fun buildTab(text: String, onSelect: () -> Unit) {
            val label = TextView(this).apply {
                this.text = text
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(11), dp(9), dp(11), dp(7))
                setOnClickListener { onSelect() }
            }
            val underline = android.view.View(this).apply {
                setBackgroundColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand))
                visibility = android.view.View.INVISIBLE
            }
            tabLabels.add(label)
            tabUnderlines.add(underline)
            val tab = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(label, LinearLayout.LayoutParams(-2, -2))
                addView(underline, LinearLayout.LayoutParams(dp(26), dp(3)).apply { bottomMargin = dp(3) })
            }
            tabStrip.addView(tab, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(4) })
        }
        buildTab("主页") {
            if (!homeMode || dynamicMode || spaceSubSection) {
                cardPageToken++
                homeMode = true
                dynamicMode = false
                spaceSubSection = false
                clearSelection()
                styleSectionButtons()
                updateSubmissionControlsVisibility()
                renderHome()
            }
        }
        buildTab("投稿") {
            val mid = profile?.mid
            if (homeMode || dynamicMode || spaceSubSection) {
                homeMode = false
                dynamicMode = false
                spaceSubSection = false
                section = BiliAccountSection.SUBMISSIONS
                page = 1
                clearSelection()
                styleSectionButtons()
                updateSubmissionControlsVisibility()
            }
            if (mid != null && mid > 0L) {
                renderSpaceCardPage("投稿", asTab = true, cacheKey = "cards:video:$mid") {
                    repository.fetchSpaceSectionCards(mid, "video")
                }
            } else {
                statusText.text = "正在读取账号信息…"
            }
        }
        buildTab("动态") {
            if (!dynamicMode || spaceSubSection) {
                cardPageToken++
                homeMode = false
                dynamicMode = true
                spaceSubSection = false
                clearSelection()
                styleSectionButtons()
                updateSubmissionControlsVisibility()
                renderDynamic()
            }
        }
        sectionButtons = tabLabels
        sectionUnderlines = tabUnderlines
        val tabScroll = android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = android.view.View.OVER_SCROLL_NEVER
            addView(tabStrip, android.view.ViewGroup.LayoutParams(-2, -2))
        }
        headerInfo.addView(tabScroll, LinearLayout.LayoutParams(-1, -2))

        headerBox.addView(headerInfo, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
            topMargin = coverHeight
        })

        profileAvatar = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(
                BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                36,
                Color.WHITE
            )
            clipToOutline = true
            contentDescription = "B站账号头像"
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        headerBox.addView(
            profileAvatar,
            FrameLayout.LayoutParams(dp(72), dp(72), Gravity.TOP or Gravity.START).apply {
                leftMargin = dp(16)
                topMargin = coverHeight - dp(38)
            }
        )

        root.addView(headerBox, LinearLayout.LayoutParams(-1, -2))
        root.addView(
            android.view.View(this).apply {
                setBackgroundColor(
                    BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
                )
            },
            LinearLayout.LayoutParams(-1, dp(1))
        )

        submissionControls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(6))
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
                isSingleLine = true
                textSize = 13f
                setOnClickListener { runSubmissionSearch() }
            },
            LinearLayout.LayoutParams(dp(78), dp(48)).apply { leftMargin = dp(7) }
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
        submissionPartitionButton.visibility = android.view.View.GONE
        root.addView(submissionControls)

        folderBackButton = TextView(this).apply {
            text = "‹  返回上一级"
            textSize = 12f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark))
            setPadding(dp(18), dp(4), dp(18), dp(8))
            visibility = android.view.View.GONE
            setOnClickListener {
                if (spaceSubSection && favoriteFolderId == 0L) {
                    cardPageToken++
                    spaceSubSection = false
                    homeMode = true
                    dynamicMode = false
                    styleSectionButtons()
                    updateSubmissionControlsVisibility()
                    renderHome()
                    return@setOnClickListener
                }
                favoriteFolderId = 0L
                favoriteFolderTitle = ""
                collectionId = 0L
                collectionTitle = ""
                collectionIsSeries = false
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
        // 下拉刷新是唯一强制绕过缓存重新请求的入口。
        swipeRefresh = SwipeRefreshLayout(this).apply {
            setColorSchemeColors(
                BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand)
            )
            setOnRefreshListener { refreshCurrent() }
            addView(scroll, android.view.ViewGroup.LayoutParams(-1, -1))
        }
        root.addView(swipeRefresh, LinearLayout.LayoutParams(-1, 0, 1f))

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
            submissionControls.visibility = android.view.View.GONE
        }
    }

    private fun statColumn(): TextView = TextView(this).apply {
        gravity = Gravity.CENTER
        setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
    }

    /** 数字加粗在上、灰色小字在下，和 bilimiao 的空间数据一致。 */
    private fun updateStat(view: TextView, value: String, label: String) {
        val text = android.text.SpannableStringBuilder(value)
            .append('\n')
            .append(label)
        val start = value.length + 1
        val end = text.length
        text.setSpan(
            android.text.style.StyleSpan(Typeface.NORMAL),
            start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        text.setSpan(
            android.text.style.RelativeSizeSpan(0.7f),
            start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        text.setSpan(
            android.text.style.ForegroundColorSpan(
                BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary)
            ),
            start, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        view.text = text
    }

    private fun formatAccountCount(value: Long): String = when {
        value >= 100_000_000L -> String.format(java.util.Locale.US, "%.1f亿", value / 100_000_000.0)
        value >= 10_000L -> String.format(java.util.Locale.US, "%.1万", value / 10_000.0)
        else -> value.toString()
    }
    private fun loadProfile(force: Boolean = false) {
        statusText.text = "正在读取 B站账号…"
        dataExecutor.execute {
            try {
                val cached = if (force) null else cacheGet<Pair<BiliAccountProfile, BiliUserSpaceProfile?>>(KEY_PROFILE)
                val pair = cached ?: run {
                    val account = repository.getMyAccountProfile()
                    val space = runCatching { repository.getUserSpaceProfile(account.mid, enrich = true) }.getOrNull()
                    (account to space).also { cachePut(KEY_PROFILE, it) }
                }
                val account = pair.first
                val space = pair.second
                runOnUiThread {
                    profile = account
                    profileName.text = account.username.ifBlank { "B站用户" }
                    val identity = mutableListOf("UID ${account.mid}")
                    if (space != null) {
                        if (space.vipLabel.isNotBlank()) identity.add(space.vipLabel)
                        if (space.officialTitle.isNotBlank()) identity.add(space.officialTitle)
                        profileMeta.text = identity.joinToString("  ·  ")
                        profileLevel.text = "LV${space.level.coerceIn(0, 6)}"
                        profileLevel.visibility =
                            if (space.level > 0) android.view.View.VISIBLE else android.view.View.GONE
                        updateStat(statFollowers, formatAccountCount(space.followerCount), "粉丝")
                        updateStat(statFollowing, formatAccountCount(space.followingCount), "关注")
                        updateStat(statLikes, formatAccountCount(space.likeCount), "获赞")
                        profileSignature.text = space.signature.ifBlank { "这个人很神秘，还没有填写个性签名" }
                        profileSignature.visibility = android.view.View.VISIBLE
                        loadCover(profileCover, space.coverUrl)
                    } else {
                        if (account.vip) identity.add("大会员")
                        profileMeta.text = identity.joinToString("  ·  ")
                        profileLevel.visibility = android.view.View.GONE
                        updateStat(statFollowers, "—", "粉丝")
                        updateStat(statFollowing, "—", "关注")
                        updateStat(statLikes, "—", "获赞")
                        profileSignature.text = "B站个人资料"
                    }
                    val avatarUrl = space?.avatarUrl ?: account.faceUrl ?: account.avatarUrl
                    profileAvatar.background = rounded(
                        BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                        36,
                        null
                    )
                    profileAvatar.clipToOutline = true
                    loadCover(profileAvatar, avatarUrl)
                    statusText.text = ""
                    stopRefresh()
                    when {
                        homeMode -> renderHome()
                        dynamicMode -> renderDynamic()
                        else -> loadContent(reset = true)
                    }
                }
            } catch (error: Exception) {
                runOnUiThread {
                    stopRefresh()
                    profileName.text = "账号暂不可用"
                    profileMeta.text = "请检查登录状态后重试"
                    profileLevel.visibility = android.view.View.GONE
                    updateStat(statFollowers, "—", "粉丝")
                    updateStat(statFollowing, "—", "关注")
                    updateStat(statLikes, "—", "获赞")
                    profileSignature.text = error.message ?: "读取账号失败"
                    statusText.text = "账号资料加载失败"
                }
            }
        }
    }

    private fun showRelationPicker() {
        val account = profile ?: return
        MaterialAlertDialogBuilder(this)
            .setTitle("B站关系")
            .setItems(arrayOf("关注列表", "粉丝列表")) { _, which ->
                loadRelationList(account.mid, followers = which == 1)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun loadRelationList(mid: Long, followers: Boolean) {
        val title = if (followers) "粉丝列表" else "关注列表"
        statusText.text = "正在加载$title…"
        dataExecutor.execute {
            val result = runCatching { repository.getUserRelationNames(mid, followers) }
            runOnUiThread {
                val names = result.getOrNull()
                if (names == null) {
                    statusText.text = "${title}加载失败"
                    MaterialAlertDialogBuilder(this)
                        .setTitle(title)
                        .setMessage(result.exceptionOrNull()?.message ?: "暂时无法读取列表")
                        .setPositiveButton("知道了", null)
                        .show()
                } else {
                    statusText.text = ""
                    MaterialAlertDialogBuilder(this)
                        .setTitle("$title（${names.size}）")
                        .setItems(names.toTypedArray(), null)
                        .setPositiveButton("关闭", null)
                        .show()
                }
            }
        }
    }

    private fun loadContent(reset: Boolean, force: Boolean = false) {
        val account = profile ?: return
        if (isLoading) {
            if (reset) reloadAfterCurrent = true
            return
        }
        val requestedSection = section
        val requestedPage = if (reset) 1 else page + 1
        val requestedCursor = if (reset) null else historyCursor
        val requestedFolderId = favoriteFolderId
        val requestedCollectionId = collectionId
        val requestedCollectionIsSeries = collectionIsSeries
        val requestedSubmissionOrder = submissionOrder
        val requestedSubmissionTid = submissionTid
        val requestedSubmissionKeyword = submissionKeyword
        val cacheKey = "page:${requestedSection.name}:$requestedPage:${account.mid}:" +
            "$requestedFolderId:$requestedCollectionId:$requestedCollectionIsSeries:" +
            "${requestedSubmissionOrder.name}:$requestedSubmissionTid:$requestedSubmissionKeyword:" +
            "${requestedCursor?.max}:${requestedCursor?.viewAt}:${requestedCursor?.business}"
        isLoading = true
        lastRenderedHomeMid = 0L
        showingCardPage = false
        loadMoreButton.isEnabled = false
        statusText.text = when {
            requestedSection == BiliAccountSection.FAVORITES && requestedFolderId == 0L -> "正在读取收藏夹…"
            requestedSection == BiliAccountSection.FAVORITES -> "正在读取「$favoriteFolderTitle」…"
            else -> "正在读取" + requestedSection.title + "…"
        }
        dataExecutor.execute {
            try {
                val cached = if (force) null else cacheGet<BiliAccountLibraryPage>(cacheKey)
                val data = cached ?: repository.fetchAccountPage(
                    section = requestedSection,
                    mid = account.mid,
                    page = requestedPage,
                    historyCursor = requestedCursor,
                    favoriteFolderId = requestedFolderId,
                    submissionOrder = requestedSubmissionOrder,
                    submissionTid = requestedSubmissionTid,
                    submissionKeyword = requestedSubmissionKeyword,
                    collectionId = requestedCollectionId,
                    collectionIsSeries = requestedCollectionIsSeries
                ).also { cachePut(cacheKey, it) }
                runOnUiThread {
                    isLoading = false
                    loadMoreButton.isEnabled = true
                    stopRefresh()
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadContent(reset = true, force = force)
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
                    } else if (requestedSection == BiliAccountSection.COLLECTIONS && requestedCollectionId == 0L) {
                        data.collections.forEach(::addCreatorCollection)
                        statusText.text = "合集与视频列表 · " + data.collections.size + " 个"
                    } else {
                        data.items.forEach(::addContentItem)
                        // B 站列表页不显示「N 条内容」这类计数过程文案。
                        statusText.text = if (contentList.childCount == 0) "这里还没有内容" else ""
                    statusText.setOnClickListener(null)
                    }
                    loadMoreButton.visibility =
                        if (data.hasMore) android.view.View.VISIBLE else android.view.View.GONE
                    if (data.items.isEmpty() && data.folders.isEmpty() && data.collections.isEmpty() && reset) {
                        statusText.text = "暂无内容"
                    }
                    val inFavoritesFolder =
                        requestedSection == BiliAccountSection.FAVORITES && requestedFolderId > 0L
                    val inCollection =
                        requestedSection == BiliAccountSection.COLLECTIONS && requestedCollectionId > 0L
                    folderBackButton.visibility =
                        if (spaceSubSection || inFavoritesFolder || inCollection) {
                            android.view.View.VISIBLE
                        } else android.view.View.GONE
                    folderBackButton.text =
                        if (spaceSubSection && !inFavoritesFolder && !inCollection) "‹  返回主页"
                        else "‹  返回上一级"
                }
            } catch (error: Exception) {
                runOnUiThread {
                    isLoading = false
                    stopRefresh()
                    if (reloadAfterCurrent) {
                        reloadAfterCurrent = false
                        loadMoreButton.isEnabled = true
                        loadContent(reset = true, force = force)
                        return@runOnUiThread
                    }
                    page = (requestedPage - 1).coerceAtLeast(0)
                    loadMoreButton.isEnabled = true
                    statusText.text = (error.message ?: "读取" + requestedSection.title + "失败") +
                        "\n点击这里重试"
                    statusText.setOnClickListener { loadContent(reset = true, force = true) }
                    loadMoreButton.visibility =
                        if (contentList.childCount > 0) android.view.View.VISIBLE else android.view.View.GONE
                }
            }
        }
    }

    private fun addCreatorCollection(collection: BiliCreatorCollection) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(
                BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                14,
                BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.outline_subtle)
            )
            setPadding(dp(12), dp(12), dp(12), dp(12))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                collectionId = collection.id
                collectionIsSeries = collection.isSeries
                collectionTitle = collection.title
                page = 1
                clearSelection()
                folderBackButton.text = "‹  返回合集列表"
                loadContent(reset = true)
            }
        }
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised), 9, null)
        }
        row.addView(cover, LinearLayout.LayoutParams(dp(76), dp(60)))
        val copy = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        copy.addView(TextView(this).apply {
            text = collection.title
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        copy.addView(TextView(this).apply {
            text = (if (collection.isSeries) "视频列表" else "合集") + "  ·  ${collection.videoCount} 个视频"
            textSize = 11f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
            setPadding(0, dp(5), 0, 0)
        })
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply {
            text = "›"
            textSize = 24f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
        })
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        loadCover(cover, collection.coverUrl)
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

    /** bilimiao 式主页：视频 / 收藏 / 追番 / 最近投币 / 最近点赞，每段横滑卡片。 */
    private fun renderHome(force: Boolean = false) {
        cardPageToken++
        val account = profile ?: return
        showingCardPage = false
        // 从视频返回或切回主页时保留已渲染的列表与滚动位置，不 clear + reload。
        if (!force && lastRenderedHomeMid == account.mid && contentList.childCount > 0) return
        contentList.removeAllViews()
        lastRenderedHomeMid = 0L
        if (::loadMoreButton.isInitialized) loadMoreButton.visibility = android.view.View.GONE
        if (::folderBackButton.isInitialized) folderBackButton.visibility = android.view.View.GONE
        statusText.setOnClickListener(null)
        statusText.text = "正在读取主页…"
        val cacheKey = "home:${account.mid}"
        dataExecutor.execute {
            val cached = if (force) null else cacheGet<List<BiliSpaceSectionData>>(cacheKey)
            val result = if (cached != null) {
                Result.success(cached)
            } else {
                runCatching { repository.fetchSpaceHomeSections(account.mid) }
                    .onSuccess { cachePut(cacheKey, it) }
            }
            runOnUiThread {
                if (!homeMode) return@runOnUiThread
                contentList.removeAllViews()
                val sections = result.getOrNull()
                if (sections == null) {
                    stopRefresh()
                    statusText.text = (result.exceptionOrNull()?.message ?: "主页读取失败") + "\n点击这里重试"
                    statusText.setOnClickListener { renderHome(force = true) }
                    return@runOnUiThread
                }
                statusText.text = if (sections.isEmpty()) "暂无内容" else ""
                stopRefresh()
                sections.forEach {
                    // 让「查看更多」直接复用主页这一段的数据。
                    cachePut("cards:${it.key}:${account.mid}", it.cards)
                    addHomeSection(it)
                }
                lastRenderedHomeMid = account.mid
            }
        }
    }

    private fun addHomeSection(data: BiliSpaceSectionData) {
        val block = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(12), dp(4), dp(8))
        }
        header.addView(
            TextView(this).apply {
                text = data.title + "  " + data.total
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        if (data.cards.isNotEmpty()) {
            header.addView(TextView(this).apply {
                text = "查看更多 ›"
                textSize = 12f
                setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand))
                setPadding(dp(8), dp(4), 0, dp(4))
                setOnClickListener { openHomeSection(data.key) }
            })
        }
        block.addView(header)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        data.cards.forEach { card ->
            row.addView(
                buildHomeCard(card),
                LinearLayout.LayoutParams(if (card.poster) dp(100) else dp(158), -2).apply {
                    rightMargin = dp(10)
                }
            )
        }
        block.addView(
            android.widget.HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = android.view.View.OVER_SCROLL_NEVER
                addView(row, android.view.ViewGroup.LayoutParams(-2, -2))
            }
        )
        contentList.addView(block, LinearLayout.LayoutParams(-1, -2))
    }

    private fun buildHomeCard(card: BiliSpaceCard): LinearLayout {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            setOnClickListener {
                openCard(card)
            }
            setOnLongClickListener {
                toggleSelection(card.url)
                true
            }
        }
        val coverBox = FrameLayout(this)
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(
                BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised),
                8,
                null
            )
            clipToOutline = true
        }
        coverBox.addView(cover, FrameLayout.LayoutParams(-1, -1))
        if (card.badge.isNotBlank()) {
            coverBox.addView(
                TextView(this).apply {
                    text = card.badge
                    textSize = 9f
                    setTextColor(Color.WHITE)
                    background = rounded(Color.parseColor("#99000000"), 4, null)
                    setPadding(dp(4), dp(1), dp(4), dp(1))
                },
                FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply {
                    rightMargin = dp(4)
                    bottomMargin = dp(4)
                }
            )
        }
        column.addView(coverBox, LinearLayout.LayoutParams(-1, if (card.poster) dp(133) else dp(88)))
        column.addView(TextView(this).apply {
            text = card.title
            textSize = 12f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(6), 0, 0)
        })
        if (card.subtitle.isNotBlank()) {
            column.addView(TextView(this).apply {
                text = card.subtitle
                textSize = 10f
                setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            })
        }
        if (card.coverUrl.isNullOrBlank()) fillCoverPlaceholder(coverBox, cover, card.title)
        loadCover(cover, card.coverUrl)
        return column
    }

    /** 没有封面时给一个渐变 + 首字的占位，避免大片灰块。 */
    private fun fillCoverPlaceholder(box: FrameLayout, view: ImageView, title: String) {
        view.background = androidx.core.content.ContextCompat.getDrawable(
            this,
            com.sxsbsxs.bilivdl.ui.R.drawable.bg_space_banner
        )
        box.addView(TextView(this).apply {
            text = title.trim().take(1).ifBlank { "内" }
            textSize = 20f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }, FrameLayout.LayoutParams(-1, -1))
    }

    /** 卡片统一入口：收藏夹文件夹 → 文件夹内容；番剧 → 番剧详情；其它 → 视频解析。 */
    private fun openCard(card: BiliSpaceCard) {
        val fid = Regex("fid=(\\d+)").find(card.url)?.groupValues?.getOrNull(1)?.toLongOrNull()
        if (fid != null && fid > 0L) {
            openFavoriteFolder(fid, card.title)
            return
        }
        val seasonId = Regex("""bangumi/play/ss(\d+)""")
            .find(card.url)?.groupValues?.getOrNull(1)?.toLongOrNull()
        val epId = Regex("""bangumi/play/ep(\d+)""")
            .find(card.url)?.groupValues?.getOrNull(1)?.toLongOrNull()
        if (seasonId != null || epId != null) {
            startActivity(BangumiDetailActivity.intent(this, seasonId ?: 0L, epId ?: 0L, card.title))
            return
        }
        openContentUrl(card.url)
    }

    private fun openHomeSection(key: String) {
        val title = when (key) {
            "video" -> "投稿"
            "favorite" -> "收藏夹"
            "bangumi" -> "追番"
            "coin" -> "最近投币"
            "like" -> "最近点赞"
            else -> return
        }
        val mid = profile?.mid ?: return
        renderSpaceCardPage(title, cacheKey = "cards:$key:$mid") {
            repository.fetchSpaceSectionCards(mid, key)
        }
    }

    private fun openFavoriteFolder(fid: Long, title: String) {
        renderSpaceCardPage(title, cacheKey = "folder:$fid") {
            repository.fetchFavoriteFolderContents(fid)
        }
    }

    /** 分段展开页 / 投稿页：纯卡片列表，不出现旧版那种带单选圈的行。 */
    private fun renderSpaceCardPage(
        title: String,
        asTab: Boolean = false,
        cacheKey: String? = null,
        force: Boolean = false,
        loader: () -> List<BiliSpaceCard>
    ) {
        val token = ++cardPageToken
        lastRenderedHomeMid = 0L
        showingCardPage = true
        currentCardPageTitle = title
        currentCardPageKey = cacheKey
        currentCardPageAsTab = asTab
        currentCardPageLoader = loader
        spaceSubSection = !asTab
        homeMode = asTab.not()
        dynamicMode = false
        updateSubmissionControlsVisibility()
        contentList.removeAllViews()
        if (::loadMoreButton.isInitialized) loadMoreButton.visibility = android.view.View.GONE
        if (::folderBackButton.isInitialized) {
            folderBackButton.text = "‹  返回主页"
            folderBackButton.visibility =
                if (asTab) android.view.View.GONE else android.view.View.VISIBLE
        }
        statusText.setOnClickListener(null)
        statusText.text = "正在读取$title…"
        dataExecutor.execute {
            val cached = if (force) null else cacheKey?.let { cacheGet<List<BiliSpaceCard>>(it) }
            val result = if (cached != null) {
                Result.success(cached)
            } else {
                runCatching { loader() }.onSuccess { cards ->
                    if (cacheKey != null) cachePut(cacheKey, cards)
                }
            }
            runOnUiThread {
                if (token != cardPageToken) return@runOnUiThread
                contentList.removeAllViews()
                val cards = result.getOrNull()
                if (cards == null) {
                    stopRefresh()
                    statusText.text = (result.exceptionOrNull()?.message ?: "读取失败") + "\n点击这里重试"
                    statusText.setOnClickListener {
                        renderSpaceCardPage(title, asTab, cacheKey, force = true, loader = loader)
                    }
                    return@runOnUiThread
                }
                stopRefresh()
                if (cards.isEmpty()) {
                    statusText.text = "这里还没有内容"
                    return@runOnUiThread
                }
                statusText.text = ""
                cards.forEach { addSpaceCardRow(it) }
            }
        }
    }

    private fun addSpaceCardRow(card: BiliSpaceCard) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                openCard(card)
            }
        }
        val coverBox = FrameLayout(this)
        val cover = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = rounded(
                BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised),
                6,
                null
            )
            clipToOutline = true
        }
        coverBox.addView(cover, FrameLayout.LayoutParams(dp(120), dp(68)))
        if (card.badge.isNotBlank()) {
            coverBox.addView(
                TextView(this).apply {
                    text = card.badge
                    textSize = 9f
                    setTextColor(Color.WHITE)
                    background = rounded(Color.parseColor("#99000000"), 3, null)
                    setPadding(dp(4), dp(1), dp(4), dp(1))
                },
                FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply {
                    rightMargin = dp(4)
                    bottomMargin = dp(4)
                }
            )
        }
        row.addView(coverBox, LinearLayout.LayoutParams(-2, -2))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
        }
        texts.addView(TextView(this).apply {
            text = card.title
            textSize = 14f
            setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (card.subtitle.isNotBlank()) {
            texts.addView(TextView(this).apply {
                text = card.subtitle
                textSize = 11f
                setTextColor(BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            })
        }
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        if (card.coverUrl.isNullOrBlank()) fillCoverPlaceholder(coverBox, cover, card.title)
        loadCover(cover, card.coverUrl)
        contentList.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun renderDynamic() {
        lastRenderedHomeMid = 0L
        showingCardPage = false
        contentList.removeAllViews()
        if (::loadMoreButton.isInitialized) loadMoreButton.visibility = android.view.View.GONE
        if (::folderBackButton.isInitialized) folderBackButton.visibility = android.view.View.GONE
        statusText.setOnClickListener(null)
        statusText.text = "暂时没有动态"
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun openContentUrl(url: String) {
        if (selectedUrls.isNotEmpty()) {
            toggleSelection(url)
            return
        }
        // 不结束本页，直接把链接交给主界面的播放/解析流程，返回键还能回到本页。
        val intent = Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = android.net.Uri.parse(url)
            // 复用已有的主界面实例并让它回到前台，但不 CLEAR_TOP，避免把本页一起结束掉。
            addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        startActivity(intent)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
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
                    // 直接交给主界面解析，不 setResult + finish，避免先闪回主页。
                    openContentUrl(item.url)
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
            val selected = when (index) {
                0 -> homeMode
                1 -> !homeMode && !dynamicMode
                else -> dynamicMode
            }
            button.setTextColor(
                if (selected) BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.brand)
                else BiliVdlUiKit.color(this@AccountCenterActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary)
            )
            button.typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            sectionUnderlines.getOrNull(index)?.visibility =
                if (selected) android.view.View.VISIBLE else android.view.View.INVISIBLE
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
        private const val CACHE_TTL_MS = 5 * 60 * 1000L
        private const val KEY_PROFILE = "profile"
        const val EXTRA_SELECTED_URL = "com.example.bilidl.extra.ACCOUNT_CONTENT_URL"
        const val EXTRA_SELECTED_URLS = "com.example.bilidl.extra.ACCOUNT_CONTENT_URLS"
        const val EXTRA_LOGOUT = "com.example.bilidl.extra.ACCOUNT_LOGOUT"
    }
}
