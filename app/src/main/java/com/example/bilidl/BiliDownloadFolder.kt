package com.example.bilidl

/**
 * Keeps downloads inside Android's public Download directory while allowing
 * each user to choose a safe subfolder name.
 */
internal object BiliDownloadFolder {
    const val DEFAULT = "BiliDl"
    const val PREFERENCE_KEY = "download_folder"
    private const val MAX_NAME_LENGTH = 40

    fun sanitize(value: String?): String {
        val normalized = value.orEmpty()
            .trim()
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), " ")
            .take(MAX_NAME_LENGTH)
        return normalized.ifBlank { DEFAULT }
    }

    fun relativePath(downloadsDirectory: String, folderName: String?): String {
        val root = downloadsDirectory.trim().trim('/')
        require(root.isNotEmpty()) { "Download directory name is required" }
        return "$root/${sanitize(folderName)}"
    }
}
