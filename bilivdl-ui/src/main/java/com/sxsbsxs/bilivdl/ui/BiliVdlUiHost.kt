package com.sxsbsxs.bilivdl.ui

/**
 * Boundary between the BiliVdl UI component and the host application's real
 * repository, account and WorkManager implementations.
 */
interface BiliVdlUiHost {
    /** Navigate between the three retained top-level tabs with a horizontal swipe. */
    fun navigateTabBySwipe(delta: Int)
    fun loadPopular(page: Int, callback: (Result<List<BiliVdlVideo>>) -> Unit)
    /** 首页「推荐」流，对应 B 站 App 首页的个性化推荐。 */
    fun loadRecommend(page: Int, callback: (Result<List<BiliVdlVideo>>) -> Unit)
    /** 首页分区 tab（番剧/影视/动画…），一次返回整个排行榜。 */
    fun loadRanking(rid: Int, callback: (Result<List<BiliVdlVideo>>) -> Unit)
    fun searchVideos(query: String, page: Int, category: String, order: String, duration: Int, callback: (Result<List<BiliVdlVideo>>) -> Unit)
    fun loadSearchHistory(callback: (List<String>) -> Unit)
    fun saveSearchHistory(query: String)
    fun clearSearchHistory()
    fun loadSearchSuggestions(query: String, callback: (List<String>) -> Unit)
    fun openVideo(video: BiliVdlVideo)
    fun openUserSpace(mid: Long)
    fun openUploaderActions(mid: Long, uploader: String)
    fun loadUserSpace(mid: Long, callback: (Result<BiliVdlUserSpace>) -> Unit)
    fun isInteractionReady(): Boolean
    fun modifyUserRelation(mid: Long, follow: Boolean, callback: (Result<Unit>) -> Unit)
    fun loadUserSpaceVideos(
        mid: Long,
        cursor: String,
        page: Int,
        callback: (Result<BiliVdlUserSpaceVideosPage>) -> Unit
    )
    fun openDanmakuSettings()
    fun chooseDownloadDirectory()
    fun navigateToDiscover()
    fun loadDownloadTasks(callback: (List<BiliVdlDownloadTask>) -> Unit)
    fun pauseDownload(taskId: String)
    fun resumeDownload(taskId: String)
    fun cancelDownload(taskId: String)
    fun deleteDownload(taskId: String, deleteSavedFile: Boolean)
    fun openDownloadedTask(taskId: String)
    fun shareDownloadedTask(taskId: String)
    fun clearCompletedDownloads()
    fun retryFailedDownloads()
    fun reparseDownload(taskId: String)
    fun openDownloadDetails(taskId: String)
    fun clearDownloadHistory()
    fun loadAccount(callback: (BiliVdlAccount) -> Unit)
    fun loadSettings(callback: (BiliVdlSettings) -> Unit)
    fun updateSetting(key: String, value: Any)
    fun clearTemporaryCache()
    fun openAccountCenter()
    fun openSearchPage()
    fun openLocalResourceCenter()
    fun requestLogin()
    fun requestLogout()
    fun openRepository()
    fun checkForUpdates()
}
