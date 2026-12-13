package com.sxsbsxs.bilivdl.ui

import android.graphics.Typeface
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.sxsbsxs.bilivdl.ui.databinding.FragmentUserSpaceBinding
import com.sxsbsxs.bilivdl.ui.databinding.ViewUserSpaceFooterBinding
import com.sxsbsxs.bilivdl.ui.databinding.ViewUserSpaceHeaderBinding

/** In-app Bilibili creator space with public profile details and a paged video archive. */
class UserSpaceFragment : Fragment(R.layout.fragment_user_space) {
    private var binding: FragmentUserSpaceBinding? = null
    private var header: ViewUserSpaceHeaderBinding? = null
    private var footer: ViewUserSpaceFooterBinding? = null
    private var requestToken = 0
    private var page = 0
    private var cursor = ""
    private var hasMore = true
    private var duplicatePageStreak = 0
    private var loading = false
    private var profileLoaded = false
    private var currentProfile: BiliVdlUserSpace? = null
    private var followPending = false
    private var profileAvatarUrl: String? = null
    private lateinit var adapter: VideoRowAdapter
    private val videos = mutableListOf<BiliVdlVideo>()
    private val knownVideoIds = hashSetOf<String>()

    private val host: BiliVdlUiHost
        get() = requireActivity() as? BiliVdlUiHost
            ?: error("Host Activity must implement BiliVdlUiHost")

    private val userMid: Long
        get() = arguments?.getLong(ARG_MID, 0L) ?: 0L

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentUserSpaceBinding.bind(view)
        binding = b
        // 头部与底部各只有一项，和投稿列表一起放在同一个 RecyclerView 里，
        // 这样头图、头像、数据区会跟着投稿一起滚走，和 bilimiao 一致。
        val headerBinding = ViewUserSpaceHeaderBinding.inflate(layoutInflater, b.userSpaceVideos, false)
        val footerBinding = ViewUserSpaceFooterBinding.inflate(layoutInflater, b.userSpaceVideos, false)
        header = headerBinding
        footer = footerBinding
        adapter = VideoRowAdapter(host::openVideo, host::openUserSpace)
        b.userSpaceVideos.layoutManager = LinearLayoutManager(requireContext())
        b.userSpaceVideos.adapter = ConcatAdapter(
            StaticAdapter(headerBinding.root),
            adapter,
            StaticAdapter(footerBinding.root)
        )
        b.userSpaceVideos.setHasFixedSize(false)

        b.userSpaceToolbar.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        headerBinding.userSpaceFollowButton.setOnClickListener { onFollowClicked() }
        headerBinding.userSpaceBatchButton.isEnabled = false
        headerBinding.userSpaceBatchButton.setOnClickListener {
            val profile = currentProfile ?: return@setOnClickListener
            host.openUploaderActions(profile.mid, profile.name)
        }
        b.userSpaceRefresh.setOnRefreshListener { refresh() }
        b.userSpaceRefresh.setOnChildScrollUpCallback { _, _ ->
            b.userSpaceVideos.canScrollVertically(-1)
        }
        b.userSpaceVideos.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (dy <= 0 || loading || !profileLoaded || !hasMore) return
                val manager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                if (manager.itemCount > 0 &&
                    manager.findLastVisibleItemPosition() >= manager.itemCount - 5
                ) {
                    loadVideos(page + 1, requestToken)
                }
            }
        })

        if (userMid <= 0L) {
            showStatus("用户 UID 无效，无法打开主页")
            return
        }
        refresh()
    }

    fun refreshProfile() = refresh()

    private fun refresh() {
        val b = binding ?: return
        val h = header ?: return
        requestToken++
        val token = requestToken
        page = 0
        cursor = ""
        hasMore = true
        duplicatePageStreak = 0
        loading = false
        profileLoaded = false
        profileAvatarUrl = null
        currentProfile = null
        followPending = false
        videos.clear()
        knownVideoIds.clear()
        adapter.submitList(emptyList())
        b.userSpaceVideos.scrollToPosition(0)
        h.userSpaceName.text = "正在加载…"
        h.userSpaceMid.text = ""
        h.userSpaceSignature.text = ""
        h.userSpaceLevel.visibility = View.GONE
        h.userSpaceFollowers.text = statText("—", "粉丝")
        h.userSpaceFollowing.text = statText("—", "关注")
        h.userSpaceLikeCount.text = statText("—", "获赞")
        h.userSpaceVideoCount.text = "投稿"
        h.userSpaceFollowButton.visibility = View.GONE
        h.userSpaceFollowButton.isEnabled = false
        h.userSpaceBatchButton.isEnabled = false
        loadSpaceCover(null)
        showStatus("")
        setProgress(true)

        host.loadUserSpace(userMid) { outcome ->
            if (token != requestToken || binding == null) return@loadUserSpace
            outcome.fold(
                onSuccess = { profile ->
                    profileLoaded = true
                    bindProfile(profile)
                    loadVideos(1, token)
                },
                onFailure = { error ->
                    setProgress(false)
                    b.userSpaceRefresh.isRefreshing = false
                    showStatus(
                        "用户资料加载失败：${error.message ?: "网络异常"}\n点击重试"
                    ) { refresh() }
                }
            )
        }
    }

    private fun bindProfile(profile: BiliVdlUserSpace) {
        val h = header ?: return
        currentProfile = profile
        profileAvatarUrl = profile.avatarUrl
        h.userSpaceBatchButton.isEnabled = true
        h.userSpaceName.text = profile.name
        h.userSpaceAvatar.contentDescription = "${profile.name} 的头像"
        val level = profile.level.coerceIn(0, 6)
        h.userSpaceLevel.text = "LV$level"
        h.userSpaceLevel.visibility = if (level > 0) View.VISIBLE else View.GONE
        val identity = mutableListOf("UID  ${profile.mid}")
        if (profile.vipLabel.isNotBlank()) identity.add(profile.vipLabel)
        if (profile.officialTitle.isNotBlank()) identity.add(profile.officialTitle)
        h.userSpaceMid.text = identity.joinToString("  ·  ")
        h.userSpaceSignature.text = profile.signature.ifBlank { "这个 UP 主还没有填写简介" }
        h.userSpaceFollowers.text = statText(formatCount(profile.followerCount), "粉丝")
        h.userSpaceFollowing.text = statText(formatCount(profile.followingCount), "关注")
        h.userSpaceLikeCount.text = statText(formatCount(profile.likeCount), "获赞")
        loadSpaceCover(profile.coverUrl)
        renderFollowButton()
        // 圆形由 ShapeableImageView 的 shapeAppearanceOverlay 负责，这里不再 circleCrop()，
        // 否则两种圆形裁剪叠加会把头像缩掉一圈、并留出一圈白边。
        val avatarUrl = normalizeBiliAvatarUrl(profile.avatarUrl, resize = null)
        if (avatarUrl == null) {
            Glide.with(this).clear(h.userSpaceAvatar)
            h.userSpaceAvatar.setImageResource(R.drawable.ic_account_placeholder)
        } else {
            Glide.with(this)
                .load(GlideUrl(avatarUrl, imageHeaders("https://space.bilibili.com/")))
                .placeholder(R.drawable.ic_account_placeholder)
                .error(R.drawable.ic_account_placeholder)
                .into(h.userSpaceAvatar)
        }
    }

    private fun loadSpaceCover(coverUrl: String?) {
        val h = header ?: return
        val raw = coverUrl.orEmpty().trim()
        // 先清掉上一张（可能是别的用户/上次刷新的），避免旧图盖住新图。
        Glide.with(this).clear(h.userSpaceCover)
        h.userSpaceCover.setImageDrawable(null)
        val url = when {
            raw.isBlank() -> return
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("http://") -> "https://" + raw.removePrefix("http://")
            else -> raw
        }
        // 渐变由头图下方的 fallback View 负责，这里加载中/失败都不画占位，
        // 图片成功时整块盖住渐变，失败时保持透明，不会出现一整片纯色遮住图片。
        Glide.with(this)
            .load(GlideUrl(url, imageHeaders("https://space.bilibili.com/")))
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .override(1080, 360)
            .centerCrop()
            .into(h.userSpaceCover)
    }

    private fun imageHeaders(referer: String): LazyHeaders = LazyHeaders.Builder()
        .addHeader("Referer", referer)
        .addHeader(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124 Mobile Safari/537.36"
        )
        .build()

    private fun renderFollowButton() {
        val h = header ?: return
        val profile = currentProfile ?: return
        h.userSpaceFollowButton.visibility = if (profile.isSelf) View.GONE else View.VISIBLE
        h.userSpaceFollowButton.isEnabled = !followPending
        h.userSpaceFollowButton.text = when {
            followPending -> "处理中…"
            !host.isInteractionReady() -> if (profile.isFollowed) "登录后管理关注" else "登录后关注"
            profile.isFollowed -> "已关注"
            else -> "关注"
        }
        h.userSpaceFollowButton.alpha = if (followPending) 0.65f else 1f
        val params = h.userSpaceBatchButton.layoutParams as? LinearLayout.LayoutParams ?: return
        val margin = if (profile.isSelf) 0 else (10 * resources.displayMetrics.density).toInt()
        if (params.marginStart != margin) {
            params.marginStart = margin
            h.userSpaceBatchButton.layoutParams = params
        }
    }

    private fun onFollowClicked() {
        val profile = currentProfile ?: return
        if (profile.isSelf || followPending) return
        if (!host.isInteractionReady()) {
            host.requestLogin()
            return
        }
        val follow = !profile.isFollowed
        val requestTokenAtStart = requestToken
        val targetMid = profile.mid
        followPending = true
        renderFollowButton()
        host.modifyUserRelation(targetMid, follow) { result ->
            if (requestTokenAtStart != requestToken || currentProfile?.mid != targetMid || binding == null) {
                return@modifyUserRelation
            }
            val currentBinding = binding ?: return@modifyUserRelation
            followPending = false
            result.fold(
                onSuccess = {
                    val latest = currentProfile ?: return@fold
                    val nextProfile = latest.copy(
                        isFollowed = follow,
                        followerCount = (latest.followerCount + if (follow) 1L else -1L).coerceAtLeast(0L)
                    )
                    currentProfile = nextProfile
                    bindProfile(nextProfile)
                    com.google.android.material.snackbar.Snackbar.make(
                        currentBinding.root,
                        if (follow) "已关注 ${profile.name}" else "已取消关注 ${profile.name}",
                        com.google.android.material.snackbar.Snackbar.LENGTH_SHORT
                    ).show()
                },
                onFailure = { error ->
                    renderFollowButton()
                    com.google.android.material.snackbar.Snackbar.make(
                        currentBinding.root,
                        "操作失败：${error.message ?: "请稍后重试"}",
                        com.google.android.material.snackbar.Snackbar.LENGTH_LONG
                    ).show()
                }
            )
        }
    }

    private fun loadVideos(targetPage: Int, token: Int) {
        val b = binding ?: return
        val h = header ?: return
        if (loading || !hasMore || targetPage <= 0) return
        loading = true
        setProgress(videos.isEmpty())
        showStatus("")

        host.loadUserSpaceVideos(userMid, cursor, targetPage) { outcome ->
            if (token != requestToken || binding == null) return@loadUserSpaceVideos
            loading = false
            setProgress(false)
            outcome.fold(
                onSuccess = { result ->
                    val fresh = result.videos.filter { video ->
                        video.bvid.isNotBlank() && knownVideoIds.add(video.bvid)
                    }.map { video ->
                        if (video.authorAvatarUrl.isNullOrBlank() && !profileAvatarUrl.isNullOrBlank()) {
                            video.copy(authorAvatarUrl = profileAvatarUrl)
                        } else {
                            video
                        }
                    }
                    videos.addAll(fresh)
                    duplicatePageStreak = if (fresh.isEmpty()) {
                        duplicatePageStreak + 1
                    } else {
                        0
                    }
                    page = result.page
                    cursor = result.nextCursor
                    hasMore = result.hasMore &&
                        cursor.isNotBlank() &&
                        duplicatePageStreak < MAX_DUPLICATE_PAGE_STREAK
                    adapter.submitList(videos.toList())
                    h.userSpaceVideoCount.text = "投稿 ${formatCount(result.totalCount)}"
                    when {
                        videos.isEmpty() -> showStatus("这个用户还没有公开投稿")
                        result.hasMore && duplicatePageStreak >= MAX_DUPLICATE_PAGE_STREAK ->
                            showStatus("连续收到重复投稿，已暂停分页；可下拉刷新重试")
                        // B 站不展示「已加载 N 条」这类过程文案，列表本身说明一切。
                        else -> showStatus("")
                    }
                    b.userSpaceRefresh.isRefreshing = false
                    if (hasMore) loadAnotherPageIfListCannotScroll(token)
                },
                onFailure = { error ->
                    val message = if (videos.isEmpty()) {
                        "投稿加载失败：${error.message ?: "网络异常"}\n点击重试"
                    } else {
                        "加载更多失败，点击重试"
                    }
                    showStatus(message) {
                        if (videos.isEmpty()) refresh() else loadVideos(targetPage, token)
                    }
                    b.userSpaceRefresh.isRefreshing = false
                }
            )
        }
    }

    /**
     * Fill a short first page so an account with only a few rows can still reach
     * the remaining cursor pages without needing a scroll gesture.
     */
    private fun loadAnotherPageIfListCannotScroll(token: Int) {
        val b = binding ?: return
        b.userSpaceVideos.post {
            if (token != requestToken || binding == null || loading || !hasMore) return@post
            if (!b.userSpaceVideos.canScrollVertically(1)) {
                loadVideos(page + 1, token)
            }
        }
    }

    private fun setProgress(visible: Boolean) {
        val f = footer ?: return
        f.userSpaceProgress.visibility = if (visible) View.VISIBLE else View.GONE
        updateFooterVisibility()
    }

    private fun showStatus(message: String, retry: (() -> Unit)? = null) {
        val f = footer ?: return
        f.userSpaceStatus.text = message
        f.userSpaceStatus.visibility = if (message.isBlank()) View.GONE else View.VISIBLE
        f.userSpaceStatus.isClickable = retry != null
        f.userSpaceStatus.isFocusable = retry != null
        f.userSpaceStatus.setOnClickListener(if (retry == null) null else View.OnClickListener {
            retry()
        })
        updateFooterVisibility()
    }

    private fun updateFooterVisibility() {
        val f = footer ?: return
        f.root.visibility =
            if (f.userSpaceProgress.visibility == View.VISIBLE ||
                f.userSpaceStatus.visibility == View.VISIBLE
            ) View.VISIBLE else View.GONE
    }

    /** 数字加粗在上、灰色标签在下，是 B 站个人空间的数据排布。 */
    private fun statText(value: String, label: String): SpannableStringBuilder {
        val density = resources.displayMetrics.scaledDensity
        return SpannableStringBuilder().apply {
            append(value)
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(
                AbsoluteSizeSpan((16 * density).toInt()),
                0,
                length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            append('\n')
            val labelStart = length
            append(label)
            setSpan(
                AbsoluteSizeSpan((11 * density).toInt()),
                labelStart,
                length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
            setSpan(
                ForegroundColorSpan(
                    BiliVdlUiKit.color(requireContext(), R.color.content_secondary)
                ),
                labelStart,
                length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    private fun formatCount(value: Long): String {
        val count = value.coerceAtLeast(0L)
        return when {
            count >= 100_000_000L -> String.format(
                java.util.Locale.getDefault(), "%.1f亿", count / 100_000_000.0
            )
            count >= 10_000L -> String.format(
                java.util.Locale.getDefault(), "%.1f万", count / 10_000.0
            )
            else -> count.toString()
        }
    }

    override fun onDestroyView() {
        requestToken++
        loading = false
        binding?.userSpaceVideos?.adapter = null
        header?.let { h ->
            Glide.with(this).clear(h.userSpaceAvatar)
            Glide.with(this).clear(h.userSpaceCover)
        }
        if (::adapter.isInitialized) adapter.submitList(emptyList())
        binding = null
        header = null
        footer = null
        videos.clear()
        knownVideoIds.clear()
        currentProfile = null
        followPending = false
        super.onDestroyView()
    }

    /** 头部/底部只有一项，直接复用同一个 view，不参与回收。 */
    private class StaticAdapter(private val content: View) :
        RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            // RecyclerView 有时会为同一个 position 再创建一次 holder，
            // 直接复用已有 parent 的 view 会抛 "already has a parent"。
            // 这里先把它从旧容器里摘出来，再放进新的容器。
            val container = android.widget.FrameLayout(parent.context)
            container.layoutParams = RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            (content.parent as? ViewGroup)?.removeView(content)
            container.addView(content)
            return object : RecyclerView.ViewHolder(container) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
    }

    companion object {
        private const val ARG_MID = "user_space_mid"
        private const val MAX_DUPLICATE_PAGE_STREAK = 3

        fun newInstance(mid: Long): UserSpaceFragment =
            UserSpaceFragment().apply {
                arguments = Bundle().apply { putLong(ARG_MID, mid) }
            }
    }
}
