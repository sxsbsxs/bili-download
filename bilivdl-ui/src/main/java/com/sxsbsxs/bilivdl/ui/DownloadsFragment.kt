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

class DownloadsFragment : Fragment() {
    private val refreshVersion = mutableStateOf(0)
    private val host: BiliVdlUiHost
        get() = requireActivity() as? BiliVdlUiHost ?: error("Host Activity must implement BiliVdlUiHost")

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                Box(Modifier.fillMaxSize().biliTabSwipe(host::navigateTabBySwipe)) {
                    BiliVdlTheme { BiliToolsDownloadsScreen(host, refreshVersion.value) }
                }
            }
        }

    fun refreshTasks() {
        refreshVersion.value++
    }

    override fun onResume() {
        super.onResume()
        refreshTasks()
    }

    // Tabs are retained with FragmentTransaction.hide/show, so onResume is not
    // called when the user returns to this page. Refresh on every reveal.
    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (!hidden && isAdded) refreshTasks()
    }
}
