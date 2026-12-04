package com.example.bilidl

enum class BiliSearchCategory(
    val apiType: String,
    val displayName: String
) {
    ALL("all", "综合"),
    VIDEO("video", "视频"),
    ANIME("media_bangumi", "番剧"),
    USER("bili_user", "UP主"),
    FILM_TV("media_ft", "影视")
}

data class BiliSearchResult(
    val url: String,
    val title: String,
    val author: String,
    val coverUrl: String?,
    val detail: String,
    val kindLabel: String = "视频",
    val authorMid: Long = 0L
)
