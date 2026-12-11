package com.sxsbsxs.bilivdl.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment

class HomeFragment : Fragment() {
    private val searchExpanded = mutableStateOf(false)
    private val refreshVersion = mutableStateOf(0)
    private val pendingSharedLink = mutableStateOf<String?>(null)
    private val host: BiliVdlUiHost
        get() = requireActivity() as? BiliVdlUiHost ?: error("Host Activity must implement BiliVdlUiHost")

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                Box(Modifier.fillMaxSize().biliTabSwipe(host::navigateTabBySwipe)) {
                    BiliVdlTheme { BiliHomeScreen(host, searchExpanded, refreshVersion.value, pendingSharedLink.value) { pendingSharedLink.value = null } }
                }
            }
        }

    override fun onResume() {
        super.onResume()
        refreshVersion.value++
    }

    fun expandSearch() { searchExpanded.value = true }

    fun submitSharedLink(value: String) {
        searchExpanded.value = true
        pendingSharedLink.value = value
    }

    fun collapseSearchIfExpanded(): Boolean {
        if (!searchExpanded.value) return false
        searchExpanded.value = false
        return true
    }
}
