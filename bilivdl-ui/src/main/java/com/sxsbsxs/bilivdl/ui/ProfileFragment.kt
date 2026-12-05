package com.sxsbsxs.bilivdl.ui

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.bumptech.glide.Glide
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sxsbsxs.bilivdl.ui.databinding.FragmentProfileBinding

private const val DOWNLOAD_SOURCE_MODE_CUSTOM_HOST = 2
private const val DEFAULT_VIDEO_NAME_TEMPLATE = "Video-{VideoName}-{PartName}"
private const val DEFAULT_AUDIO_NAME_TEMPLATE = "Audio-{VideoName}-{PartName}"
private const val DEFAULT_MIXED_NAME_TEMPLATE = "{VideoName}-{PartName}"
private val duplicateFilePolicyOptions = arrayOf("自动添加序号", "保留同名文件")

/** BiliVdl profile and download preferences, backed by the host app's settings store. */
class ProfileFragment : Fragment(R.layout.fragment_profile) {
    private var binding: FragmentProfileBinding? = null
    private var currentAccount: BiliVdlAccount? = null

    private val host: BiliVdlUiHost
        get() = requireActivity() as? BiliVdlUiHost
            ?: error("Host Activity must implement BiliVdlUiHost")

    private val qualityOptions = arrayOf("自动（最高可用）", "1080P", "720P", "480P", "360P")
    private val concurrencyOptions = arrayOf("1 连接", "2 连接", "3 连接", "5 连接", "8 连接（推荐）", "16 连接（高并发）")
    private val batchMismatchOptions = arrayOf(
        "自动兼容较低规格",
        "不兼容时逐P选择",
        "不兼容时跳过"
    )
    private val videoCodecOptions = if (android.os.Build.VERSION.SDK_INT >= 34) {
        arrayOf(
            "自动（兼容性优先）",
            "AVC（兼容性优先）",
            "HEVC（压缩效率）",
            "AV1（Android 14+）"
        )
    } else {
        arrayOf(
            "自动（兼容性优先）",
            "AVC（兼容性优先）",
            "HEVC（压缩效率）"
        )
    }
    private val downloadSourceOptions = arrayOf("默认线路顺序", "自动测速选择较快线路", "指定 CDN Host")
    private val retryCountValues = intArrayOf(0, 1, 3, 5)
    private val retryCountOptions = arrayOf("关闭", "1 次", "3 次", "5 次")
    private val mp4OutputExtensions = arrayOf("mp4", "m4v", "mpeg4")
    private val mp4OutputExtensionOptions = arrayOf(".mp4（推荐）", ".m4v", ".mpeg4")
    private val flvOutputExtensions = arrayOf("flv", "blv", "hlv")
    private val flvOutputExtensionOptions = arrayOf(".flv（推荐）", ".blv", ".hlv")

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding = FragmentProfileBinding.bind(view)
        binding?.accountCard?.setOnClickListener {
            val account = currentAccount
            if (account?.loggedIn == true) {
                host.openAccountCenter()
            } else {
                host.requestLogin()
            }
        }
        binding?.settingsSectionGroup?.setOnCheckedStateChangeListener { _, checkedIds ->
            val targetId = when (checkedIds.firstOrNull()) {
                R.id.settings_anchor_default -> R.id.settings_heading_default
                R.id.settings_anchor_batch -> R.id.settings_heading_batch
                R.id.settings_anchor_network -> R.id.settings_heading_network
                R.id.settings_anchor_traffic -> R.id.settings_heading_traffic
                R.id.settings_anchor_storage -> R.id.settings_heading_storage
                R.id.settings_anchor_filenames -> R.id.settings_heading_filenames
                R.id.settings_anchor_about -> R.id.settings_heading_about
                else -> return@setOnCheckedStateChangeListener
            }
            val current = binding ?: return@setOnCheckedStateChangeListener
            val target = current.root.findViewById<View>(targetId)
                ?: return@setOnCheckedStateChangeListener
            current.root.post {
                current.root.smoothScrollTo(0, (target.top - 8).coerceAtLeast(0))
            }
        }
        binding?.settingDownloadPathRow?.setOnClickListener { host.chooseDownloadDirectory() }
        binding?.accountLogin?.setOnClickListener { host.requestLogin() }
        binding?.accountRefresh?.setOnClickListener { refreshAccount() }
        binding?.accountLogout?.setOnClickListener { host.requestLogout() }
        binding?.settingQualityValue?.setOnClickListener { chooseSetting(
            "优先画质",
            qualityOptions,
            currentQualityIndex
        ) { host.updateSetting("quality", it) } }
        binding?.settingConcurrencyRow?.setOnClickListener { chooseConcurrency() }
        binding?.settingConcurrencyValue?.setOnClickListener { chooseConcurrency() }
        binding?.settingBatchMismatchValue?.setOnClickListener { chooseSetting(
            "批量分P规格不一致时",
            batchMismatchOptions,
            currentBatchMismatchIndex
        ) { host.updateSetting("batch_quality_mismatch", it) } }
        binding?.settingVideoCodecRow?.setOnClickListener { chooseVideoCodecPreference() }
        binding?.settingVideoCodecValue?.setOnClickListener { chooseVideoCodecPreference() }
        binding?.settingMp4OutputExtensionRow?.setOnClickListener { chooseMp4OutputExtension() }
        binding?.settingMp4OutputExtensionValue?.setOnClickListener { chooseMp4OutputExtension() }
        binding?.settingFlvOutputExtensionRow?.setOnClickListener { chooseFlvOutputExtension() }
        binding?.settingFlvOutputExtensionValue?.setOnClickListener { chooseFlvOutputExtension() }
        binding?.settingDownloadSourceValue?.setOnClickListener { chooseDownloadSource() }
        binding?.settingRetryCountValue?.setOnClickListener {
            val selected = retryCountValues.indexOf(currentRetryCount).takeIf { it >= 0 } ?: 2
            chooseSetting("失败自动重试次数", retryCountOptions, selected) {
                currentRetryCount = retryCountValues[it]
                host.updateSetting("download_retry_count", currentRetryCount)
            }
        }
        binding?.settingClearCache?.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle("清理临时缓存")
                .setMessage("仅清除临时下载缓存，不会删除已经下载完成的视频。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清理") { _, _ -> host.clearTemporaryCache() }
                .show()
        }
        binding?.settingRepository?.setOnClickListener { host.openRepository() }
        binding?.settingCheckUpdates?.setOnClickListener { host.checkForUpdates() }
        binding?.settingVideoNameTemplateRow?.setOnClickListener {
            editFileNameTemplate(
                "视频文件名模板",
                "file_name_template_video",
                currentVideoNameTemplate,
                DEFAULT_VIDEO_NAME_TEMPLATE
            )
        }
        binding?.settingAudioNameTemplateRow?.setOnClickListener {
            editFileNameTemplate(
                "音频文件名模板",
                "file_name_template_audio",
                currentAudioNameTemplate,
                DEFAULT_AUDIO_NAME_TEMPLATE
            )
        }
        binding?.settingMixedNameTemplateRow?.setOnClickListener {
            editFileNameTemplate(
                "音视频合并文件名模板",
                "file_name_template_mixed",
                currentMixedNameTemplate,
                DEFAULT_MIXED_NAME_TEMPLATE
            )
        }
        binding?.settingDuplicateFilePolicyRow?.setOnClickListener {
            chooseSetting(
                "同名文件处理",
                duplicateFilePolicyOptions,
                currentDuplicateFilePolicyIndex
            ) {
                currentDuplicateFilePolicyIndex = it
                host.updateSetting("duplicate_file_policy", it)
            }
        }
        bindNetworkSwitches()
        bindDownloadDefaultSwitches()
        // onResume performs the initial load and subsequent refreshes;
        // avoid issuing the same account/settings requests twice at startup.
    }

    private var currentQualityIndex = 0
    private var currentConcurrencyIndex = 4
    private var currentBatchMismatchIndex = 0
    private var currentVideoCodecIndex = 0
    private var currentMp4OutputExtension = "mp4"
    private var currentFlvOutputExtension = "flv"
    private var currentDownloadSourceMode = 1
    private var currentDownloadSourceHost = ""
    private var currentDownloadSourcePresets: List<String> = emptyList()
    private var currentRetryCount = 3
    private var currentVideoNameTemplate = DEFAULT_VIDEO_NAME_TEMPLATE
    private var currentAudioNameTemplate = DEFAULT_AUDIO_NAME_TEMPLATE
    private var currentMixedNameTemplate = DEFAULT_MIXED_NAME_TEMPLATE
    private var currentDuplicateFilePolicyIndex = 0

    private fun editFileNameTemplate(
        title: String,
        key: String,
        currentValue: String,
        defaultValue: String
    ) {
        val input = android.widget.EditText(requireContext()).apply {
            setSingleLine(true)
            hint = "{VideoName}-{PartName}"
            setText(currentValue)
            setSelection(text.length)
        }
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setMessage(
                "可用变量：{VideoName} 视频标题、{PartName} 分P标题、{BVID} BV号、{UPName} UP主、{Page} 分P序号"
            )
            .setView(input)
            .setNegativeButton("取消", null)
            .setNeutralButton("恢复默认", null)
            .setPositiveButton("保存", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = input.text.toString().trim()
                val error = validateNameTemplate(value)
                if (error != null) {
                    android.widget.Toast.makeText(
                        requireContext(),
                        error,
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                } else {
                    host.updateSetting(key, value.ifBlank { defaultValue })
                    dialog.dismiss()
                    refreshSettings()
                }
            }
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                host.updateSetting(key, defaultValue)
                dialog.dismiss()
                refreshSettings()
            }
        }
        dialog.show()
    }

    private fun validateNameTemplate(value: String): String? {
        if (value.isBlank()) return null
        val pattern = Regex("""\{([^{}]+)}""")
        val matches = pattern.findAll(value).toList()
        val remainder = pattern.replace(value, "")
        if ('{' in remainder || '}' in remainder) return "命名模板中的变量括号不完整"
        val allowed = setOf("VideoName", "PartName", "BVID", "UPName", "Page")
        val unknown = matches.map { it.groupValues[1] }.firstOrNull { it !in allowed }
        return unknown?.let { "不支持的命名变量：{$it}" }
    }

    private fun bindNetworkSwitches() {
        binding?.settingWifiOnly?.setOnCheckedChangeListener { _, checked ->
            host.updateSetting("wifi_only", checked)
        }
        binding?.settingAutoRefreshExpiredUrls?.setOnCheckedChangeListener { _, checked ->
            host.updateSetting("auto_refresh_expired_urls", checked)
        }
    }

    private fun bindDownloadDefaultSwitches() {
        binding?.settingDefaultDownloadCover?.setOnCheckedChangeListener { _, checked ->
            host.updateSetting("default_download_cover", checked)
        }
        binding?.settingDefaultDownloadDanmaku?.setOnCheckedChangeListener { _, checked ->
            host.updateSetting("default_download_danmaku", checked)
        }
        binding?.settingDefaultDownloadSubtitles?.setOnCheckedChangeListener { _, checked ->
            host.updateSetting("default_download_subtitles", checked)
        }
    }

    private fun chooseConcurrency() {
        chooseSetting(
            "单文件并发连接数",
            concurrencyOptions,
            currentConcurrencyIndex
        ) {
            currentConcurrencyIndex = it
            host.updateSetting("concurrent", it)
        }
    }

    private fun chooseVideoCodecPreference() {
        chooseSetting(
            "默认视频编码偏好",
            videoCodecOptions,
            currentVideoCodecIndex
        ) {
            currentVideoCodecIndex = it
            host.updateSetting("preferred_video_codec", it)
        }
    }

    private fun chooseMp4OutputExtension() {
        val selected = mp4OutputExtensions.indexOf(currentMp4OutputExtension)
            .takeIf { it >= 0 } ?: 0
        chooseSetting(
            "MP4 容器默认后缀",
            mp4OutputExtensionOptions,
            selected
        ) {
            currentMp4OutputExtension = mp4OutputExtensions[it]
            host.updateSetting("mp4_output_extension", currentMp4OutputExtension)
        }
    }

    private fun chooseFlvOutputExtension() {
        val selected = flvOutputExtensions.indexOf(currentFlvOutputExtension)
            .takeIf { it >= 0 } ?: 0
        chooseSetting(
            "FLV 容器默认后缀",
            flvOutputExtensionOptions,
            selected
        ) {
            currentFlvOutputExtension = flvOutputExtensions[it]
            host.updateSetting("flv_output_extension", currentFlvOutputExtension)
        }
    }

    private fun chooseDownloadSource() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("下载线路策略")
            .setSingleChoiceItems(downloadSourceOptions, currentDownloadSourceMode) { dialog, which ->
                dialog.dismiss()
                if (which == DOWNLOAD_SOURCE_MODE_CUSTOM_HOST) {
                    chooseCustomDownloadHost()
                } else {
                    host.updateSetting("download_source_mode", which)
                    refreshSettings()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun chooseCustomDownloadHost() {
        val hosts = currentDownloadSourcePresets.ifEmpty {
            listOf("upos-sz-mirrorali.bilivideo.com")
        }
        val choices = (hosts + "手动输入 Host…").toTypedArray()
        val selected = hosts.indexOf(currentDownloadSourceHost).coerceAtLeast(0)
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("选择 B 站 CDN Host")
            .setSingleChoiceItems(choices, selected) { dialog, which ->
                dialog.dismiss()
                if (which == hosts.size) {
                    enterCustomDownloadHost()
                } else {
                    host.updateSetting("download_source_custom_host", hosts[which])
                    host.updateSetting("download_source_mode", DOWNLOAD_SOURCE_MODE_CUSTOM_HOST)
                    refreshSettings()
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun enterCustomDownloadHost() {
        val input = android.widget.EditText(requireContext()).apply {
            setSingleLine(true)
            hint = "upos-sz-mirrorali.bilivideo.com"
            setText(currentDownloadSourceHost)
            setSelection(text.length)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle("手动输入 CDN Host")
            .setMessage("只接受 Bilibili CDN 域名（bilivideo.com / akamaized.net），不需要填写 https://")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("使用此 Host") { _, _ ->
                val hostValue = input.text.toString().trim()
                val normalized = hostValue.lowercase()
                val valid = hostValue.isNotBlank() &&
                    !hostValue.any { it.isWhitespace() || it in "/?#@:" } &&
                    (normalized.endsWith(".bilivideo.com") ||
                        normalized.endsWith(".akamaized.net"))
                if (!valid) {
                    android.widget.Toast.makeText(
                        requireContext(),
                        "请输入有效的 B 站 CDN Host，不要填写协议或路径",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    return@setPositiveButton
                }
                host.updateSetting("download_source_custom_host", hostValue)
                host.updateSetting("download_source_mode", DOWNLOAD_SOURCE_MODE_CUSTOM_HOST)
                refreshSettings()
            }
            .show()
    }

    private fun chooseSetting(
        title: String,
        options: Array<String>,
        selectedIndex: Int,
        onSelected: (Int) -> Unit
    ) {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setSingleChoiceItems(options, selectedIndex.coerceIn(options.indices)) { dialog, which ->
                onSelected(which)
                dialog.dismiss()
                refreshSettings()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    fun refreshSettings() {
        host.loadSettings { settings ->
            val b = binding ?: return@loadSettings
            currentQualityIndex = settings.qualityIndex.coerceIn(qualityOptions.indices)
            b.settingQualityValue.text = qualityOptions[currentQualityIndex]
            currentConcurrencyIndex = settings.concurrencyIndex.coerceIn(concurrencyOptions.indices)
            b.settingConcurrencyValue.text = concurrencyOptions[currentConcurrencyIndex]
            currentBatchMismatchIndex = settings.batchQualityMismatchIndex
                .coerceIn(batchMismatchOptions.indices)
            b.settingBatchMismatchValue.text = batchMismatchOptions[currentBatchMismatchIndex]
            currentVideoCodecIndex = settings.preferredVideoCodecIndex
                .coerceIn(videoCodecOptions.indices)
            b.settingVideoCodecValue.text = videoCodecOptions[currentVideoCodecIndex]
            currentMp4OutputExtension = settings.mp4OutputExtension
                .takeIf { it in mp4OutputExtensions } ?: "mp4"
            val extensionIndex = mp4OutputExtensions.indexOf(currentMp4OutputExtension)
                .coerceAtLeast(0)
            b.settingMp4OutputExtensionValue.text = mp4OutputExtensionOptions[extensionIndex]
            currentFlvOutputExtension = settings.flvOutputExtension
                .takeIf { it in flvOutputExtensions } ?: "flv"
            val flvExtensionIndex = flvOutputExtensions.indexOf(currentFlvOutputExtension)
                .coerceAtLeast(0)
            b.settingFlvOutputExtensionValue.text = flvOutputExtensionOptions[flvExtensionIndex]
            currentDownloadSourceMode = settings.downloadSourceMode.coerceIn(downloadSourceOptions.indices)
            currentDownloadSourceHost = settings.downloadSourceHost
            currentDownloadSourcePresets = settings.downloadSourcePresets
            b.settingDownloadSourceValue.text = when (currentDownloadSourceMode) {
                0 -> "默认线路"
                1 -> "自动测速"
                else -> "指定 CDN"
            }
            currentRetryCount = settings.downloadRetryCount
            val retryIndex = retryCountValues.indexOf(currentRetryCount).takeIf { it >= 0 } ?: 2
            b.settingRetryCountValue.text = retryCountOptions[retryIndex]
            b.settingDownloadPath.text = settings.downloadPath
            currentVideoNameTemplate = settings.videoNameTemplate.ifBlank { DEFAULT_VIDEO_NAME_TEMPLATE }
            currentAudioNameTemplate = settings.audioNameTemplate.ifBlank { DEFAULT_AUDIO_NAME_TEMPLATE }
            currentMixedNameTemplate = settings.mixedNameTemplate.ifBlank { DEFAULT_MIXED_NAME_TEMPLATE }
            b.settingVideoNameTemplate.text = currentVideoNameTemplate
            b.settingAudioNameTemplate.text = currentAudioNameTemplate
            b.settingMixedNameTemplate.text = currentMixedNameTemplate
            currentDuplicateFilePolicyIndex = settings.duplicateFilePolicyIndex
                .coerceIn(duplicateFilePolicyOptions.indices)
            b.settingDuplicateFilePolicy.text =
                duplicateFilePolicyOptions[currentDuplicateFilePolicyIndex]

            // Prevent loading stored values from firing preference writes.
            b.settingWifiOnly.setOnCheckedChangeListener(null)
            b.settingAutoRefreshExpiredUrls.setOnCheckedChangeListener(null)
            b.settingDefaultDownloadCover.setOnCheckedChangeListener(null)
            b.settingDefaultDownloadDanmaku.setOnCheckedChangeListener(null)
            b.settingDefaultDownloadSubtitles.setOnCheckedChangeListener(null)
            b.settingWifiOnly.isChecked = settings.wifiOnly
            b.settingAutoRefreshExpiredUrls.isChecked = settings.autoRefreshExpiredUrls
            b.settingDefaultDownloadCover.isChecked = settings.defaultDownloadCover
            b.settingDefaultDownloadDanmaku.isChecked = settings.defaultDownloadDanmaku
            b.settingDefaultDownloadSubtitles.isChecked = settings.defaultDownloadSubtitles
            bindNetworkSwitches()
            bindDownloadDefaultSwitches()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAccount()
        refreshSettings()
    }

    fun refreshAccount() {
        host.loadAccount { account ->
            val b = binding ?: return@loadAccount
            currentAccount = account
            b.accountName.text = if (account.loggedIn) account.name else "未登录 · 游客模式"
            b.accountStatus.text = if (account.loggedIn) account.status else "登录 B 站账号，解锁个人内容同步"
            b.accountSignature.text = account.signature.ifBlank {
                if (account.loggedIn) "Bilibili 账号已连接" else "基础解析与下载无需登录；登录后同步收藏、历史和稍后再看"
            }
            b.accountAvatar.contentDescription = if (account.loggedIn) {
                "B站账号头像"
            } else {
                "未登录用户头像"
            }
            Glide.with(this).clear(b.accountAvatar)
            val avatarUrl = account.avatarUrl?.trim().orEmpty()
            if (!account.loggedIn || avatarUrl.isBlank()) {
                // Do not leave Android's default app/robot image visible for guest accounts.
                b.accountAvatar.setImageResource(R.drawable.ic_account_placeholder)
            } else {
                Glide.with(this)
                    .load(avatarUrl)
                    .circleCrop()
                    .placeholder(R.drawable.ic_account_placeholder)
                    .error(R.drawable.ic_account_placeholder)
                    .into(b.accountAvatar)
            }
            b.accountLogin.visibility = if (account.loggedIn) View.GONE else View.VISIBLE
            b.accountLogout.visibility = if (account.loggedIn) View.VISIBLE else View.GONE
        }
    }

    override fun onDestroyView() {
        binding?.let { viewBinding ->
            Glide.with(this).clear(viewBinding.accountAvatar)
        }
        binding = null
        super.onDestroyView()
    }
}
