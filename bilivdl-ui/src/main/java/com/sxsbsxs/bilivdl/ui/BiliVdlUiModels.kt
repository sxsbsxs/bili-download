package com.sxsbsxs.bilivdl.ui

data class BiliVdlPage(
    val pageNumber: Int,
    val cid: Long,
    val part: String,
    val durationSeconds: Int
)

data class BiliVdlVideo(
    val title: String,
    val cover: String,
    val author: String,
    val play: String,
    val duration: String,
    val bvid: String,
    val aid: Long,
    val description: String = "",
    val authorMid: Long = 0L,
    val authorAvatarUrl: String? = null,
    val targetUrl: String? = null,
    val kindLabel: String = "视频",
    val danmaku: String = "",
    val publishTime: Long = 0L,
    val viewCountText: String = "",
    val danmakuCountText: String = "",
    val likeCountText: String = "",
    val coinCountText: String = "",
    val favoriteCountText: String = "",
    val publishTimeText: String = "",
    val userLiked: Boolean = false,
    val userCoin: Int = 0,
    val userFavorited: Boolean = false,
    val pageCount: Int = 1,
    val currentPage: Int = 1,
    val pages: List<BiliVdlPage> = emptyList(),
    val tags: List<String> = emptyList(),
    val categoryName: String = ""
)

data class BiliVdlComment(
    val id: Long,
    val user: String,
    val text: String,
    val likes: Long,
    val replyCount: Long,
    val liked: Boolean = false,
    val avatarUrl: String? = null,
    val userMid: Long = 0L,
    val ownedByMe: Boolean = false,
    val timeText: String = "",
    val isUploader: Boolean = false,
    val isPinned: Boolean = false,
    val floor: Long = 0L,
    val location: String = "",
    /** 「[表情]」占位文本 → 图片地址。 */
    val emotes: Map<String, String> = emptyMap()
)

data class BiliVdlDanmaku(
    val text: String,
    val timeMs: Long,
    val color: Int = 0xFFFFFF,
    val fontSize: Int = 25,
    val mode: Int = 1
)

data class BiliVdlDownloadTask(
    val id: String,
    val title: String,
    val quality: String,
    val status: String,
    val progress: Int,
    val detail: String = "",
    val coverUrl: String? = null,
    val uploader: String = "",
    val durationSeconds: Int = 0,
    val sizeText: String = "",
    val savedUri: String? = null,
    val mimeType: String = "",
    /** 本次传输已写入的字节数；未知时为 0。 */
    val downloadedBytes: Long = 0L,
    /** 视频流与音频流合计的传输总量；未知时为 0。 */
    val totalBytes: Long = 0L,
    /** 双流合并后的实时速度；暂停或未开始时为 0。 */
    val speedBytesPerSec: Long = 0L,
    /** 保存后的成品字节数，用于完成态显示。 */
    val outputSizeBytes: Long = 0L,
    /** 任务完成时间（毫秒）；未完成或老记录为 0。 */
    val completedAtMillis: Long = 0L
)

data class BiliVdlAccount(
    val name: String,
    val status: String,
    val loggedIn: Boolean,
    val avatarUrl: String? = null,
    val signature: String = "",
    val mid: Long = 0L
)

data class BiliVdlUserSpace(
    val mid: Long,
    val name: String,
    val avatarUrl: String?,
    val signature: String,
    val level: Int,
    val vipLabel: String,
    val officialTitle: String,
    val followerCount: Long,
    val followingCount: Long,
    val likeCount: Long = 0L,
    val coverUrl: String? = null,
    val isFollowed: Boolean = false,
    val isSelf: Boolean = false
)

data class BiliVdlUserSpaceVideosPage(
    val videos: List<BiliVdlVideo>,
    val page: Int,
    val pageSize: Int,
    val totalCount: Long,
    val hasMore: Boolean,
    val nextCursor: String = ""
)

data class BiliVdlSettings(
    val qualityIndex: Int,
    val wifiOnly: Boolean,
    val downloadPath: String,
    val batchQualityMismatchIndex: Int = 0,
    val downloadSourceMode: Int = 1,
    val downloadSourceHost: String = "",
    val downloadSourcePresets: List<String> = emptyList(),
    val autoRefreshExpiredUrls: Boolean = true,
    val downloadRetryCount: Int = 3,
    val videoNameTemplate: String = "视频-{视频标题}-{分P标题}",
    val audioNameTemplate: String = "音频-{视频标题}-{分P标题}",
    val mixedNameTemplate: String = "{视频标题}-{分P标题}",
    val duplicateFilePolicyIndex: Int = 0,
    val preferredVideoCodecIndex: Int = 0,
    val defaultDownloadCover: Boolean = false,
    val defaultDownloadDanmaku: Boolean = false,
    val defaultDownloadSubtitles: Boolean = false,
    val mp4OutputExtension: String = "mp4",
    val flvOutputExtension: String = "flv",
    val concurrencyIndex: Int = 8,
    val autoCheckUpdate: Boolean = true
)
