package com.sxsbsxs.bilivdl.ui

import android.content.Context
import android.os.Bundle
import android.os.Parcelable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.sxsbsxs.bilivdl.ui.databinding.FragmentHomeBinding

/** Home feed with inline search and content-shaped loading placeholders. */
class HomeFragment : Fragment(R.layout.fragment_home) {
    private var binding: FragmentHomeBinding? = null
    private var page = 0
    private var loading = false
    private var hasMore = true
    private var duplicatePages = 0
    private var requestToken = 0
    private var searchRequestToken = 0
    private var searching = false
    private var searchMode = false
    private var feedStatusShouldShow = false
    private var feedScrollState: Parcelable? = null
    private var selectedSearchOrder = "totalrank"
    private var selectedSearchDuration = 0
    private var updatingSearchFilters = false
    private var selectedSearchCategory = "all"
    private var searchPage = 0
    private var searchHasMore = false
    private var currentSearchQuery = ""
    private val searchAssistHandler = Handler(Looper.getMainLooper())
    private var searchAssistRunnable: Runnable? = null
    private val searchResults = mutableListOf<BiliVdlVideo>()
    private val knownSearchIds = hashSetOf<String>()
    private val videos = mutableListOf<BiliVdlVideo>()
    private lateinit var adapter: VideoAdapter
    private lateinit var searchAdapter: SearchResultAdapter

    private val host: BiliVdlUiHost
        get() = requireActivity() as? BiliVdlUiHost
            ?: error("Host Activity must implement BiliVdlUiHost")

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = FragmentHomeBinding.bind(view)
        binding = b
        adapter = VideoAdapter(host::openVideo, host::openUserSpace)
        searchAdapter = SearchResultAdapter(host::openVideo, host::openUserSpace)
        b.homeRecommendations.layoutManager = feedLayoutManager()
        b.homeRecommendations.adapter = adapter
        b.homeRecommendations.setHasFixedSize(false)
        b.homeRecommendations.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (dy <= 0 || loading || searching) return
                val manager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val lastVisible = manager.findLastVisibleItemPosition()
                if (manager.itemCount == 0 || lastVisible < manager.itemCount - 5) return
                if (searchMode) {
                    if (searchResults.isNotEmpty() && searchHasMore) {
                        loadSearchPage(searchPage + 1, searchRequestToken)
                    }
                } else if (hasMore) {
                    loadPage(page + 1)
                }
            }
        })

        b.homeSearchEntry.setOnClickListener { expandSearch() }
        b.homeSearchPaste.setOnClickListener { pasteClipboardLink() }
        b.homeSearchClose.setOnClickListener { collapseSearch() }
        b.homeSearchButton.setOnClickListener { submitSearch() }
        b.homeSearchHistoryClear.setOnClickListener {
            host.clearSearchHistory()
            renderSearchAssist(getString(R.string.home_search_recent), emptyList(), showClearHistory = false)
        }
        b.homeSearchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(text: Editable?) {
                scheduleSearchAssist(text?.toString().orEmpty())
            }
        })
        scheduleSearchAssist("")
        b.homeSearchCategoryGroup.check(R.id.home_search_category_all)
        b.homeSearchOrderGroup.visibility = View.GONE
        b.homeSearchDurationGroup.visibility = View.GONE
        b.homeSearchCategoryGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedSearchCategory = when (checkedIds.firstOrNull()) {
                R.id.home_search_category_video -> "video"
                R.id.home_search_category_anime -> "media_bangumi"
                R.id.home_search_category_user -> "bili_user"
                R.id.home_search_category_film -> "media_ft"
                else -> "all"
            }
            val supportsVideoSort = selectedSearchCategory == "video"
            b.homeSearchOrderGroup.visibility = if (supportsVideoSort) View.VISIBLE else View.GONE
            b.homeSearchDurationGroup.visibility = if (supportsVideoSort) View.VISIBLE else View.GONE
            if (!supportsVideoSort) {
                updatingSearchFilters = true
                selectedSearchOrder = "totalrank"
                selectedSearchDuration = 0
                b.homeSearchOrderGroup.check(R.id.home_search_order_rank)
                b.homeSearchDurationGroup.check(R.id.home_search_duration_all)
                updatingSearchFilters = false
            }
            if (b.homeSearchInput.text?.isNotBlank() == true) {
                searchRequestToken++
                searching = false
                submitSearch()
            }
        }
        b.homeSearchOrderGroup.check(R.id.home_search_order_rank)
        b.homeSearchOrderGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            if (updatingSearchFilters) return@setOnCheckedStateChangeListener
            selectedSearchOrder = when (checkedIds.firstOrNull()) {
                R.id.home_search_order_play -> "click"
                R.id.home_search_order_new -> "pubdate"
                R.id.home_search_order_danmaku -> "dm"
                R.id.home_search_order_favorite -> "stow"
                else -> "totalrank"
            }
            if (b.homeSearchInput.text?.isNotBlank() == true) {
                searchRequestToken++
                searching = false
                submitSearch()
            }
        }
        b.homeSearchDurationGroup.check(R.id.home_search_duration_all)
        b.homeSearchDurationGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            if (updatingSearchFilters) return@setOnCheckedStateChangeListener
            selectedSearchDuration = when (checkedIds.firstOrNull()) {
                R.id.home_search_duration_short -> 1
                R.id.home_search_duration_medium -> 2
                R.id.home_search_duration_long -> 3
                R.id.home_search_duration_extra_long -> 4
                else -> 0
            }
            if (b.homeSearchInput.text?.isNotBlank() == true) {
                searchRequestToken++
                searching = false
                submitSearch()
            }
        }
        b.homeSearchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                submitSearch()
                true
            } else false
        }
        b.homeSwipe.setOnRefreshListener {
            if (searchMode) refreshSearch() else refresh()
        }
        b.homeFeedRefresh.setOnClickListener { refresh() }
        refresh()
    }

    /** Paste a shared Bilibili URL/BV identifier into the inline parser entry. */
    private fun pasteClipboardLink() {
        val b = binding ?: return
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE)
            as? android.content.ClipboardManager
        val clip = clipboard?.primaryClip
        val pasted = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(requireContext()).toString().trim()
        } else ""
        if (pasted.isBlank()) {
            android.widget.Toast.makeText(requireContext(), getString(R.string.clipboard_empty), android.widget.Toast.LENGTH_SHORT).show()
            expandSearch()
            return
        }
        val normalized = pasted.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        b.homeSearchInput.setText(normalized)
        b.homeSearchInput.setSelection(normalized.length)
        expandSearch()
    }

    /** Open search in place without replacing the feed or losing its scroll position. */
    fun expandSearch() {
        val b = binding ?: return
        b.homeSearchPanel.visibility = View.VISIBLE
        b.homeSearchInput.requestFocus()
        b.homeSearchInput.post {
            val manager = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            manager?.showSoftInput(b.homeSearchInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /** Returns true when Back was consumed by collapsing the inline search panel. */
    fun collapseSearchIfExpanded(): Boolean {
        val b = binding ?: return false
        if (b.homeSearchPanel.visibility != View.VISIBLE) return false
        collapseSearch()
        return true
    }

    private fun collapseSearch() {
        val b = binding ?: return
        val manager = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        manager?.hideSoftInputFromWindow(b.homeSearchInput.windowToken, 0)
        b.homeSearchInput.clearFocus()
        b.homeSearchPanel.visibility = View.GONE
        b.homeSearchInputLayout.error = null
        b.homeSwipe.isRefreshing = false
        searchRequestToken++
        searching = false
        b.homeSearchButton.isEnabled = true
        searchMode = false
        b.homeRecommendations.layoutManager = feedLayoutManager()
        b.homeRecommendations.adapter = adapter
        feedScrollState?.let { saved ->
            b.homeRecommendations.layoutManager?.onRestoreInstanceState(saved)
        }
        feedScrollState = null
        b.homeFeedTitle.text = getString(R.string.home_feed_title)
        b.homeFeedRefresh.visibility = View.VISIBLE
        showFeedStatus(feedStatusShouldShow)
    }

    private fun scheduleSearchAssist(rawQuery: String) {
        val query = rawQuery.trim()
        searchAssistRunnable?.let(searchAssistHandler::removeCallbacks)
        searchAssistRunnable = null
        if (query.isBlank()) {
            host.loadSearchHistory { history ->
                val current = binding?.homeSearchInput?.text?.toString()?.trim().orEmpty()
                if (!isAdded || binding == null || current.isNotBlank()) return@loadSearchHistory
                renderSearchAssist(getString(R.string.home_search_recent), history, showClearHistory = history.isNotEmpty())
            }
            return
        }
        if (query.length > 100) {
            renderSearchAssist(getString(R.string.home_search_suggestions), emptyList(), false)
            return
        }
        val request = Runnable {
            host.loadSearchSuggestions(query) { suggestions ->
                val current = binding?.homeSearchInput?.text?.toString()?.trim().orEmpty()
                if (!isAdded || current != query || searching) return@loadSearchSuggestions
                renderSearchAssist(getString(R.string.home_search_suggestions), suggestions, showClearHistory = false)
            }
        }
        searchAssistRunnable = request
        searchAssistHandler.postDelayed(request, 320L)
    }

    private fun renderSearchAssist(
        label: String,
        values: List<String>,
        showClearHistory: Boolean
    ) {
        val b = binding ?: return
        val items = values.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(8)
        if (items.isEmpty()) {
            b.homeSearchAssistHeader.visibility = View.GONE
            b.homeSearchAssistGroup.visibility = View.GONE
            b.homeSearchAssistGroup.removeAllViews()
            return
        }
        b.homeSearchAssistHeader.visibility = View.VISIBLE
        b.homeSearchAssistLabel.text = label
        b.homeSearchHistoryClear.visibility =
            if (showClearHistory) View.VISIBLE else View.GONE
        b.homeSearchAssistGroup.visibility = View.VISIBLE
        b.homeSearchAssistGroup.removeAllViews()
        items.forEach { value ->
            val chip = Chip(requireContext()).apply {
                text = value
                isCheckable = false
                isClickable = true
                isCloseIconVisible = false
                setOnClickListener {
                    b.homeSearchInput.setText(value)
                    b.homeSearchInput.setSelection(value.length)
                    submitSearch()
                }
            }
            b.homeSearchAssistGroup.addView(chip)
        }
    }

    private fun submitSearch(recordHistory: Boolean = true) {
        val b = binding ?: return
        val query = b.homeSearchInput.text?.toString()?.trim().orEmpty()
        if (query.isBlank()) {
            b.homeSearchInputLayout.error = getString(R.string.home_search_empty_query)
            b.homeSearchInput.requestFocus()
            return
        }
        if (searching) return
        b.homeSearchInputLayout.error = null
        if (recordHistory) host.saveSearchHistory(query)
        searchAssistRunnable?.let(searchAssistHandler::removeCallbacks)
        searchAssistRunnable = null
        renderSearchAssist(getString(R.string.home_search_suggestions), emptyList(), showClearHistory = false)
        val manager = requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        manager?.hideSoftInputFromWindow(b.homeSearchInput.windowToken, 0)
        currentSearchQuery = query
        if (!searchMode) {
            feedScrollState = b.homeRecommendations.layoutManager?.onSaveInstanceState()
        }
        searchPage = 0
        searchHasMore = false
        searchResults.clear()
        knownSearchIds.clear()
        searchAdapter.submitList(emptyList())
        b.homeSwipe.isRefreshing = false
        searchMode = true
        b.homeRecommendations.layoutManager = LinearLayoutManager(requireContext())
        b.homeRecommendations.adapter = searchAdapter
        b.homeRecommendations.scrollToPosition(0)
        b.homeFeedTitle.text = getString(R.string.home_search_results_title)
        b.homeFeedRefresh.visibility = View.GONE
        showFeedStatus(feedStatusShouldShow)
        val token = ++searchRequestToken
        loadSearchPage(1, token)
    }

    private fun loadSearchPage(targetPage: Int, token: Int) {
        val b = binding ?: return
        if (searching || token != searchRequestToken || targetPage < 1) return
        searching = true
        b.homeSearchStatus.text = if (targetPage == 1) getString(R.string.home_search_loading) else getString(R.string.home_search_loading_more)
        if (targetPage == 1) {
            searchAdapter.submitList(emptyList())
            b.homeRecommendations.scrollToPosition(0)
        }
        b.homeSearchButton.isEnabled = false
        host.searchVideos(
            currentSearchQuery,
            targetPage,
            selectedSearchCategory,
            selectedSearchOrder,
            selectedSearchDuration
        ) { outcome ->
            val live = binding ?: return@searchVideos
            if (!isAdded || token != searchRequestToken) return@searchVideos
            outcome.fold(
                onSuccess = { pageResults ->
                    pageResults.forEach { video ->
                        val identity = if (video.kindLabel == "UP主" && video.authorMid > 0L) {
                            "mid:${video.authorMid}"
                        } else {
                            video.targetUrl?.takeIf { it.isNotBlank() }
                                ?: video.bvid.takeIf { it.isNotBlank() }
                                ?: "av${video.aid}"
                        }
                        if (knownSearchIds.add(identity)) searchResults.add(video)
                    }
                    searchPage = targetPage
                    searchHasMore = pageResults.size >= 20
                    searchAdapter.submitList(searchResults.toList())
                    live.homeSearchStatus.text = when {
                        searchResults.isEmpty() && currentSearchQuery.contains("bilibili", ignoreCase = true) ->
                            getString(R.string.home_search_invalid_video_link)
                        searchResults.isEmpty() -> getString(R.string.home_search_no_results)
                        searchHasMore -> getString(R.string.home_search_results_loaded, searchResults.size)
                        else -> getString(R.string.home_search_results_total, searchResults.size)
                    }
                },
                onFailure = { error ->
                    if (targetPage == 1) {
                        searchAdapter.submitList(emptyList())
                    }
                    live.homeSearchStatus.text = if (searchResults.isEmpty()) {
                        getString(R.string.home_search_failed, error.message ?: getString(R.string.network_connection_error))
                    } else {
                        getString(R.string.home_search_more_failed, searchResults.size)
                    }
                    live.homeSearchStatus.setOnClickListener {
                        loadSearchPage(targetPage, token)
                    }
                }
            )
            if (outcome.isSuccess) live.homeSearchStatus.setOnClickListener(null)
            live.homeSearchButton.isEnabled = true
            live.homeSwipe.isRefreshing = false
            searching = false
        }
    }

    private fun refreshSearch() {
        val b = binding ?: return
        if (currentSearchQuery.isBlank()) {
            refresh()
            return
        }
        searchRequestToken++
        searching = false
        searchResults.clear()
        knownSearchIds.clear()
        searchPage = 0
        searchHasMore = false
        searchAdapter.submitList(emptyList())
        b.homeRecommendations.scrollToPosition(0)
        loadSearchPage(1, searchRequestToken)
    }

    private fun feedLayoutManager(): GridLayoutManager = GridLayoutManager(
        requireContext(), BiliVdlUiKit.videoGridSpanCount(requireContext())
    )

    private fun refresh() {
        val b = binding ?: return
        requestToken++
        page = 0
        hasMore = true
        duplicatePages = 0
        loading = false
        // Keep the current feed visible during pull-to-refresh. Only the cold
        // start uses skeleton cards, so refreshing never makes the screen flash empty.
        if (videos.isEmpty()) adapter.showSkeletons(4)
        showFeedStatus(false)
        loadPage(1)
    }

    private fun showFeedStatus(visible: Boolean) {
        feedStatusShouldShow = visible
        val status = binding?.homeFeedStatus ?: return
        status.visibility = if (searchMode || !visible) View.GONE else View.VISIBLE
        status.isClickable = visible
        status.isFocusable = visible
        status.setOnClickListener(
            if (visible) View.OnClickListener { refresh() } else null
        )
    }

    private fun loadPage(target: Int) {
        val b = binding ?: return
        if (loading || (!hasMore && target > 1)) return
        loading = true
        val token = ++requestToken
        if (target == 1 && videos.isEmpty() && adapter.itemCount == 0) {
            adapter.showSkeletons(4)
        }
        host.loadPopular(target) { outcome ->
            if (token != requestToken || binding == null) return@loadPopular
            outcome.fold(
                onSuccess = { result ->
                    val known = videos.mapTo(hashSetOf()) { it.bvid }
                    val fresh = result.filter { it.bvid.isNotBlank() && known.add(it.bvid) }
                    if (target == 1) videos.addAll(0, fresh) else videos.addAll(fresh)
                    page = target
                    duplicatePages = if (fresh.isEmpty() && result.size >= 20) duplicatePages + 1 else 0
                    hasMore = result.size >= 20 && duplicatePages < 3
                    adapter.submitList(videos.toList())
                    if (videos.isEmpty()) {
                        b.homeFeedStatus.text = getString(R.string.home_feed_empty)
                    }
                    showFeedStatus(videos.isEmpty())
                    b.homeRecommendations.post {
                        if (searchMode) return@post
                        val live = binding ?: return@post
                        val needsMore = fresh.isEmpty() || !live.homeRecommendations.canScrollVertically(1)
                        if (!loading && hasMore && needsMore) loadPage(page + 1)
                    }
                },
                onFailure = { error ->
                    if (videos.isEmpty()) adapter.submitList(emptyList())
                    b.homeFeedStatus.text = if (videos.isEmpty()) {
                        getString(R.string.home_feed_load_failed, error.message ?: getString(R.string.network_error))
                    } else {
                        getString(R.string.home_feed_refresh_failed)
                    }
                    showFeedStatus(true)
                }
            )
            b.homeSwipe.isRefreshing = false
            loading = false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        binding?.let { live ->
            outState.putString(STATE_SEARCH_QUERY, live.homeSearchInput.text?.toString().orEmpty())
            outState.putBoolean(STATE_SEARCH_EXPANDED, live.homeSearchPanel.visibility == View.VISIBLE)
            outState.putBoolean(STATE_SEARCH_MODE, searchMode)
            if (searchMode) outState.putParcelable(STATE_FEED_SCROLL, feedScrollState)
        }
        super.onSaveInstanceState(outState)
    }

    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)
        val live = binding ?: return
        savedInstanceState?.getString(STATE_SEARCH_QUERY)?.let { query ->
            live.homeSearchInput.setText(query)
            live.homeSearchInput.setSelection(query.length)
        }
        live.homeSearchPanel.visibility = if (
            savedInstanceState?.getBoolean(STATE_SEARCH_EXPANDED, false) == true
        ) View.VISIBLE else View.GONE
        feedScrollState = savedInstanceState?.getParcelable(STATE_FEED_SCROLL)
        searchMode = savedInstanceState?.getBoolean(STATE_SEARCH_MODE, false) == true
        if (searchMode && live.homeSearchPanel.visibility == View.VISIBLE &&
            live.homeSearchInput.text?.isNotBlank() == true
        ) {
            submitSearch(recordHistory = false)
        } else {
            searchMode = false
            live.homeRecommendations.layoutManager = feedLayoutManager()
            live.homeRecommendations.adapter = adapter
            live.homeFeedTitle.text = getString(R.string.home_feed_title)
            live.homeFeedRefresh.visibility = View.VISIBLE
        }
    }

    override fun onDestroyView() {
        searchAssistRunnable?.let(searchAssistHandler::removeCallbacks)
        searchAssistRunnable = null

        requestToken++
        searchRequestToken++
        binding = null
        loading = false
        searching = false
        super.onDestroyView()
    }

    private companion object {
        const val STATE_SEARCH_QUERY = "home.search.query"
        const val STATE_SEARCH_EXPANDED = "home.search.expanded"
        const val STATE_SEARCH_MODE = "home.search.mode"
        const val STATE_FEED_SCROLL = "home.feed.scroll"
    }
}
