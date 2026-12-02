package com.sxsbsxs.bilivdl.ui

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.bumptech.glide.Glide
import com.sxsbsxs.bilivdl.ui.databinding.FragmentProfileBinding

/** BiliVdl profile and download preferences, backed by the host app's settings store. */
class ProfileFragment : Fragment(R.layout.fragment_profile) {
    private var binding: FragmentProfileBinding? = null
    private var currentAccount: BiliVdlAccount? = null

    private val host: BiliVdlUiHost
        get() = requireActivity() as? BiliVdlUiHost
            ?: error("Host Activity must implement BiliVdlUiHost")

    private val qualityOptions = arrayOf("自动（最高可用）", "1080P", "720P", "480P", "360P")
    private val concurrencyOptions = arrayOf("1 连接", "2 连接", "3 连接", "5 连接", "8 连接（高速）")
    private val batchMismatchOptions = arrayOf(
        "自动兼容较低规格",
        "不兼容时逐P选择",
        "不兼容时跳过"
    )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding = FragmentProfileBinding.bind(view)
        binding?.accountCard?.setOnClickListener {
            val account = currentAccount
            if (account?.loggedIn == true) {
                if (account.mid > 0L) host.openUserSpace(account.mid) else refreshAccount()
            } else {
                host.requestLogin()
            }
        }
        binding?.settingAccountCenter?.setOnClickListener { host.openAccountCenter() }
        binding?.settingSearchPage?.setOnClickListener { host.openSearchPage() }
        binding?.settingDanmakuDisplay?.setOnClickListener { host.openDanmakuSettings() }
        binding?.settingDownloadPathRow?.setOnClickListener { host.chooseDownloadDirectory() }
        binding?.accountLogin?.setOnClickListener { host.requestLogin() }
        binding?.accountRefresh?.setOnClickListener { refreshAccount() }
        binding?.accountLogout?.setOnClickListener { host.requestLogout() }
        binding?.settingQualityValue?.setOnClickListener { chooseSetting(
            "优先画质",
            qualityOptions,
            currentQualityIndex
        ) { host.updateSetting("quality", it) } }
        binding?.settingConcurrencyValue?.setOnClickListener { chooseSetting(
            "单文件并发连接数",
            concurrencyOptions,
            currentConcurrencyIndex
        ) { host.updateSetting("concurrent", it) } }
        binding?.settingBatchMismatchValue?.setOnClickListener { chooseSetting(
            "批量分P规格不一致时",
            batchMismatchOptions,
            currentBatchMismatchIndex
        ) { host.updateSetting("batch_quality_mismatch", it) } }
        binding?.settingClearCache?.setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("清理临时缓存")
                .setMessage("仅清除临时下载缓存，不会删除已经下载完成的视频。")
                .setNegativeButton("取消", null)
                .setPositiveButton("清理") { _, _ -> host.clearTemporaryCache() }
                .show()
        }
        binding?.settingRepository?.setOnClickListener { host.openRepository() }
        binding?.settingCheckUpdates?.setOnClickListener { host.checkForUpdates() }
        bindSwitches()
        // onResume performs the initial load and subsequent refreshes;
        // avoid issuing the same account/settings requests twice at startup.
    }

    private var currentQualityIndex = 0
    private var currentConcurrencyIndex = 1
    private var currentBatchMismatchIndex = 0

    private fun bindSwitches() {
        binding?.settingWifiOnly?.setOnCheckedChangeListener { _, checked ->
            host.updateSetting("wifi_only", checked)
        }
        binding?.settingDanmaku?.setOnCheckedChangeListener { _, checked ->
            host.updateSetting("danmaku", checked)
        }
        binding?.settingSubtitles?.setOnCheckedChangeListener { _, checked ->
            host.updateSetting("subtitles", checked)
        }
        binding?.settingAudioOnly?.setOnCheckedChangeListener { _, checked ->
            host.updateSetting("audio_only", checked)
        }
        binding?.settingDownloadCover?.setOnCheckedChangeListener { _, checked ->
            host.updateSetting("download_cover", checked)
        }
    }

    private fun chooseSetting(
        title: String,
        options: Array<String>,
        selectedIndex: Int,
        onSelected: (Int) -> Unit
    ) {
        AlertDialog.Builder(requireContext())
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
            currentConcurrencyIndex =
                settings.concurrencyIndex.coerceIn(concurrencyOptions.indices)
            b.settingQualityValue.text = qualityOptions[currentQualityIndex]
            b.settingConcurrencyValue.text = concurrencyOptions[currentConcurrencyIndex]
            currentBatchMismatchIndex = settings.batchQualityMismatchIndex
                .coerceIn(batchMismatchOptions.indices)
            b.settingBatchMismatchValue.text = batchMismatchOptions[currentBatchMismatchIndex]
            b.settingDownloadPath.text = settings.downloadPath

            // Prevent loading stored values from firing preference writes.
            b.settingWifiOnly.setOnCheckedChangeListener(null)
            b.settingDanmaku.setOnCheckedChangeListener(null)
            b.settingSubtitles.setOnCheckedChangeListener(null)
            b.settingAudioOnly.setOnCheckedChangeListener(null)
            b.settingDownloadCover.setOnCheckedChangeListener(null)
            b.settingWifiOnly.isChecked = settings.wifiOnly
            b.settingDanmaku.isChecked = settings.downloadDanmaku
            b.settingSubtitles.isChecked = settings.downloadSubtitles
            b.settingAudioOnly.isChecked = settings.audioOnly
            b.settingDownloadCover.isChecked = settings.downloadCover
            bindSwitches()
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
            b.accountName.text = account.name
            b.accountStatus.text = account.status
            b.accountSignature.text = account.signature.ifBlank {
                if (account.loggedIn) "Bilibili 账号已连接" else "登录后同步你的账号信息"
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
