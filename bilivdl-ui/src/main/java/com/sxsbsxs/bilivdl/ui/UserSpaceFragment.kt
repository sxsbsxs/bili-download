package com.sxsbsxs.bilivdl.ui

import android.graphics.Typeface
import android.os.Bundle
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.sxsbsxs.bilivdl.ui.databinding.FragmentUserSpaceBinding

/** In-app Bilibili creator space with public profile details and a paged video archive. */
class UserSpaceFragment : Fragment(R.layout.fragment_user_space) {
    private var binding: FragmentUserSpaceBinding? = null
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
    private lateinit var adapter: VideoAdapter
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
        adapter = VideoAdapter(host::openVideo, host::openUserSpace)
        b.userSpaceVideos.layoutManager = GridLayoutManager(requireContext(), BiliVdlUiKit.videoGridSpanCount(requireContext()))
        b.userSpaceVideos.adapter = adapter
        b.userSpaceVideos.setHasFixedSize(false)

        b.userSpaceToolbar.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }
        b.userSpaceFollowButton.setOnClickListener { onFollowClicked() }
        b.userSpaceBatchButton.isEnabled = false
        b.userSpaceBatchButton.setOnClickListener {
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
                val manager = recyclerView.layoutManager as? GridLayoutManager ?: return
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
        profileAvatarUrl = null
        adapter.submitList(emptyList())
        b.userSpaceVideos.scrollToPosition(0)
        b.userSpaceProgress.visibility = View.VISIBLE
        b.userSpaceFollowButton.visibility = View.GONE
        b.userSpaceFollowButton.isEnabled = false
        b.userSpaceStatus.text = ""
        b.userSpaceStatus.visibility = View.GONE
        b.userSpaceStatus.setOnClickListener(null)
        b.userSpaceStatus.isClickable = false
        b.userSpaceStatus.isFocusable = false

        host.loadUserSpace(userMid) { outcome ->
            if (token != requestToken || binding == null) return@loadUserSpace
            outcome.fold(
                onSuccess = { profile ->
                    profileLoaded = true
                    bindProfile(profile)
                    loadVideos(1, token)
                },
                onFailure = { error ->
                    b.userSpaceProgress.visibility = View.GONE
                    b.userSpaceRefresh.isRefreshing = false
                    showStatus(
                        "用户资料加载失败：${error.message ?: "网络异常"}\n点击重试"
                    ) { refresh() }
                }
            )
        }
    }

    private fun bindProfile(profile: BiliVdlUserSpace) {
        val b = binding ?: return
        currentProfile = profile
        profileAvatarUrl = profile.avatarUrl
        b.userSpaceBatchButton.isEnabled = true
        b.userSpaceName.text = profile.name
        b.userSpaceAvatar.contentDescription = "${profile.name} 的头像"
        b.userSpaceMid.text = "UID  ${profile.mid}  ·  LV${profile.level.coerceIn(0, 6)}"
        b.userSpaceSignature.text = profile.signature.ifBlank { "这个 UP 主还没有填写简介" }
        val badges = listOf(profile.vipLabel, profile.officialTitle)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        b.userSpaceBadges.text = badges.joinToString("  ·  ")
        b.userSpaceBadges.visibility = if (badges.isEmpty()) View.GONE else View.VISIBLE
        b.userSpaceFollowers.text = statText(formatCount(profile.followerCount), "粉丝")
        b.userSpaceFollowing.text = statText(formatCount(profile.followingCount), "关注")
        b.userSpaceVideoCount.text = statText("—", "投稿")
        renderFollowButton()
        Glide.with(this)
            .load(profile.avatarUrl)
            .circleCrop()
            .fallback(R.drawable.ic_account_placeholder)
            .placeholder(R.drawable.ic_account_placeholder)
            .error(R.drawable.ic_account_placeholder)
            .into(b.userSpaceAvatar)
    }

    private fun renderFollowButton() {
        val b = binding ?: return
        val profile = currentProfile ?: return
        b.userSpaceFollowButton.visibility = if (profile.isSelf) View.GONE else View.VISIBLE
        b.userSpaceFollowButton.isEnabled = !followPending
        b.userSpaceFollowButton.text = when {
            followPending -> "处理中…"
            !host.isInteractionReady() -> if (profile.isFollowed) "登录后管理关注" else "登录后关注"
            profile.isFollowed -> "已关注"
            else -> "关注"
        }
        b.userSpaceFollowButton.alpha = if (followPending) 0.65f else 1f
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
        if (loading || !hasMore || targetPage <= 0) return
        loading = true
        b.userSpaceProgress.visibility = if (videos.isEmpty()) View.VISIBLE else View.GONE
        showStatus("")

        host.loadUserSpaceVideos(userMid, cursor, targetPage) { outcome ->
            if (token != requestToken || binding == null) return@loadUserSpaceVideos
            loading = false
            b.userSpaceProgress.visibility = View.GONE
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
                    b.userSpaceVideoCount.text = statText(formatCount(result.totalCount), "投稿")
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

    private fun showStatus(message: String, retry: (() -> Unit)? = null) {
        val b = binding ?: return
        b.userSpaceStatus.text = message
        b.userSpaceStatus.visibility = if (message.isBlank()) View.GONE else View.VISIBLE
        b.userSpaceStatus.isClickable = retry != null
        b.userSpaceStatus.isFocusable = retry != null
        b.userSpaceStatus.setOnClickListener(if (retry == null) null else View.OnClickListener {
            retry()
        })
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
        binding?.let { viewBinding ->
            Glide.with(this).clear(viewBinding.userSpaceAvatar)
            viewBinding.userSpaceVideos.adapter = null
        }
        if (::adapter.isInitialized) adapter.submitList(emptyList())
        binding = null
        videos.clear()
        knownVideoIds.clear()
        currentProfile = null
        followPending = false
        super.onDestroyView()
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
