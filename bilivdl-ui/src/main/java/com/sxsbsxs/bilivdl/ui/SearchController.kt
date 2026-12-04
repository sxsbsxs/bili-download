package com.sxsbsxs.bilivdl.ui

import android.content.Context
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.sxsbsxs.bilivdl.ui.databinding.FragmentSearchBinding

class SearchController(
    private val fragment: DiscoverFragment,
    private val binding: FragmentSearchBinding
) {
    private lateinit var adapter: VideoAdapter
    private var requestToken = 0
    private var currentQuery = ""
    private var currentPage = 0
    private var loading = false
    private var hasMore = false
    private var selectedCategory = "video"
    private var selectedOrder = "totalrank"
    private val results = mutableListOf<BiliVdlVideo>()
    private val knownIds = hashSetOf<String>()

    private val host: BiliVdlUiHost
        get() = fragment.requireActivity() as? BiliVdlUiHost
            ?: error("Host Activity must implement BiliVdlUiHost")

    fun bind() {
        adapter = VideoAdapter(host::openVideo, host::openUserSpace)
        binding.searchResults.layoutManager = GridLayoutManager(
            fragment.requireContext(),
            BiliVdlUiKit.videoGridSpanCount(fragment.requireContext())
        )
        binding.searchResults.adapter = adapter
        binding.searchResults.setHasFixedSize(false)

        binding.searchCategoryGroup.check(R.id.search_category_video)
        binding.searchCategoryGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedCategory = when (checkedIds.firstOrNull()) {
                R.id.search_category_anime -> "media_bangumi"
                R.id.search_category_film -> "media_ft"
                else -> "video"
            }
            if (binding.searchInput.text?.isNotBlank() == true) search()
        }

        binding.searchOrderGroup.check(R.id.search_order_rank)
        binding.searchOrderGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedOrder = when (checkedIds.firstOrNull()) {
                R.id.search_order_play -> "click"
                R.id.search_order_new -> "pubdate"
                else -> "totalrank"
            }
            if (binding.searchInput.text?.isNotBlank() == true) search()
        }

        binding.searchButton.setOnClickListener { search() }
        binding.searchInput.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEARCH) {
                search()
                true
            } else false
        }

        binding.searchResults.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (dy <= 0 || loading || !hasMore) return
                val manager = recyclerView.layoutManager as? GridLayoutManager ?: return
                if (manager.itemCount > 0 &&
                    manager.findLastVisibleItemPosition() >= manager.itemCount - 5
                ) {
                    loadPage(currentPage + 1, requestToken)
                }
            }
        })
    }

    private fun search() {
        val query = binding.searchInput.text?.toString()?.trim().orEmpty()
        if (query.isBlank()) {
            binding.searchInputLayout.error = "请输入搜索内容"
            return
        }
        binding.searchInputLayout.error = null
        (fragment.requireContext().getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(binding.searchInput.windowToken, 0)

        requestToken++
        currentQuery = query
        currentPage = 0
        hasMore = false
        results.clear()
        knownIds.clear()
        adapter.submitList(emptyList())
        loadPage(1, requestToken)
    }

    private fun loadPage(page: Int, token: Int) {
        if (loading || token != requestToken || page < 1) return
        loading = true
        binding.searchProgress.visibility = View.VISIBLE
        binding.searchButton.isEnabled = false
        binding.searchStatus.setOnClickListener(null)
        binding.searchStatus.text = if (page == 1) "正在搜索…" else "正在加载更多结果…"

        host.searchVideos(currentQuery, page, selectedCategory, selectedOrder, 0) { outcome ->
            if (!fragment.isAdded || token != requestToken) return@searchVideos
            loading = false
            binding.searchProgress.visibility = View.GONE
            binding.searchButton.isEnabled = true
            outcome.fold(
                onSuccess = { pageResults ->
                    pageResults.forEach { video ->
                        val identity = video.targetUrl?.takeIf { it.isNotBlank() }
                            ?: video.bvid.takeIf { it.isNotBlank() }
                            ?: "av${video.aid}"
                        if (knownIds.add(identity)) results.add(video)
                    }
                    currentPage = page
                    hasMore = pageResults.size >= PAGE_SIZE
                    adapter.submitList(results.toList())
                    binding.searchStatus.text = when {
                        results.isEmpty() -> "没有找到相关结果"
                        hasMore -> "已找到 ${results.size} 条 · 继续上滑加载"
                        else -> "共找到 ${results.size} 条结果"
                    }
                },
                onFailure = { error ->
                    val message = "搜索失败：${error.message ?: "网络连接异常"}"
                    binding.searchStatus.text = if (results.isEmpty()) {
                        "$message · 点击重试"
                    } else {
                        "已加载 ${results.size} 条 · 加载失败，点击重试"
                    }
                    binding.searchStatus.setOnClickListener { loadPage(page, token) }
                }
            )
        }
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}
