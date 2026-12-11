package com.example.bilidl

import android.app.PictureInPictureParams
import android.graphics.Color
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Rational
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.sxsbsxs.bilivdl.ui.BiliVdlUiKit
import java.util.Locale

/** Built-in Media3 playback with shared speed, seek and PiP controls. */
@androidx.annotation.OptIn(UnstableApi::class)
class LocalPlaybackActivity : ComponentActivity() {

    private var mediaPlayer: ExoPlayer? = null
    private var playerView: PlayerView? = null
    private var isVideoMode = false
    private var isPrepared = false
    private var playbackSpeed = 1f
    private var pipAspectRatio = Rational(16, 9)

    private var progressBar: SeekBar? = null
    private var playButton: Button? = null
    private var durationText: TextView? = null
    private var speedLabel: TextView? = null

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var resumeAfterTransientFocusLoss = false

    private val handler = Handler(Looper.getMainLooper())
    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        val player = mediaPlayer
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                player?.volume = 1f
                if (resumeAfterTransientFocusLoss && isPrepared) {
                    runCatching { player?.play() }
                    applyPlaybackSpeed()
                    playButton?.text = "暂停"
                    handler.removeCallbacks(progressUpdater)
                    handler.post(progressUpdater)
                }
                resumeAfterTransientFocusLoss = false
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                resumeAfterTransientFocusLoss = player?.isPlaying == true
                if (resumeAfterTransientFocusLoss) {
                    runCatching { player?.pause() }
                    playButton?.text = "继续播放"
                    handler.removeCallbacks(progressUpdater)
                } else {
                    player?.volume = 0.2f
                }
            }

            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeAfterTransientFocusLoss = false
                if (player?.isPlaying == true) runCatching { player.pause() }
                playButton?.text = "播放"
                handler.removeCallbacks(progressUpdater)
                abandonAudioFocus()
            }
        }
    }

    private val progressUpdater = object : Runnable {
        override fun run() {
            val player = mediaPlayer
            if (player != null && isPrepared && player.isPlaying) {
                progressBar?.progress = player.currentPosition.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                durationText?.text =
                    formatTime(player.currentPosition) + " / " + formatTime(player.duration.coerceAtLeast(0L))
                handler.postDelayed(this, 500)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.getStringExtra(EXTRA_URI)?.let(Uri::parse)
        if (uri == null) {
            finish()
            return
        }
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "BiliDl 播放器" }
        val mime = intent.getStringExtra(EXTRA_MIME).orEmpty()
        isVideoMode = !mime.startsWith("audio/")
        setContentView(
            if (isVideoMode) buildVideoPlayer(title, uri)
            else buildAudioPlayer(title, uri)
        )
    }

    private fun buildVideoPlayer(title: String, uri: Uri): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }
        root.addView(buildToolbar(title, dark = true))

        val videoPlayerView = PlayerView(this).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(Color.BLACK)
            setBackgroundColor(Color.BLACK)
        }
        playerView = videoPlayerView
        root.addView(videoPlayerView, LinearLayout.LayoutParams(-1, 0, 1f))
        createVideoPlayer(uri)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(8))
            setBackgroundColor(Color.rgb(18, 20, 24))
        }
        progressBar = SeekBar(this).apply {
            progressTintList = android.content.res.ColorStateList.valueOf(
                BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.brand)
            )
            thumbTintList = android.content.res.ColorStateList.valueOf(
                BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.brand)
            )
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(
                BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised)
            )
        }
        durationText = TextView(this).apply {
            text = "00:00 / 00:00"
            textSize = 11f
            gravity = Gravity.END
            setTextColor(Color.LTGRAY)
        }
        playButton = BiliVdlUiKit.primaryButton(this, "正在加载…") {
            togglePlayback()
        }.apply {
            isEnabled = false
        }
        controls.addView(progressBar, LinearLayout.LayoutParams(-1, -2))
        controls.addView(durationText, LinearLayout.LayoutParams(-1, -2))
        controls.addView(playButton, LinearLayout.LayoutParams(-1, dp(48)).apply {
            topMargin = dp(4)
        })
        root.addView(controls, LinearLayout.LayoutParams(-1, -2))
        return root
    }

    private fun buildAudioPlayer(title: String, uri: Uri): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.app_background))
        }
        root.addView(buildToolbar(title, dark = false))
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }
        body.addView(android.widget.ImageView(this).apply {
            setImageResource(com.sxsbsxs.bilivdl.ui.R.drawable.ic_audio)
            imageTintList = android.content.res.ColorStateList.valueOf(
                BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_dark)
            )
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(54), dp(54), dp(54), dp(54))
            contentDescription = "音频播放器"
            background = rounded(BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.brand_tint), 28)
        }, LinearLayout.LayoutParams(dp(180), dp(180)).apply {
            bottomMargin = dp(26)
        })
        body.addView(TextView(this).apply {
            text = title
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary))
            gravity = Gravity.CENTER
            maxLines = 2
        }, LinearLayout.LayoutParams(-1, -2))
        progressBar = SeekBar(this).apply {
            progressTintList = android.content.res.ColorStateList.valueOf(
                BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.brand)
            )
            thumbTintList = android.content.res.ColorStateList.valueOf(
                BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.brand)
            )
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(
                BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.surface_raised)
            )
        }
        durationText = TextView(this).apply {
            text = "00:00 / 00:00"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.content_secondary))
        }
        body.addView(progressBar, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(24)
        })
        body.addView(durationText, LinearLayout.LayoutParams(-1, -2))
        playButton = BiliVdlUiKit.primaryButton(this, "正在加载…") {
            togglePlayback()
        }.apply {
            isEnabled = false
        }
        body.addView(playButton, LinearLayout.LayoutParams(dp(160), dp(48)).apply {
            topMargin = dp(20)
        })
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        createAudioPlayer(uri)
        return root
    }

    private fun buildToolbar(title: String, dark: Boolean): View {
        val toolbar = BiliVdlUiKit.toolbar(
            context = this,
            title = title,
            onBack = { finish() },
            dark = dark
        )
        speedLabel = TextView(this).apply {
            text = PlaybackSpeedPolicy.label(playbackSpeed)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(
                if (dark) Color.WHITE
                else BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.content_primary)
            )
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = rounded(
                if (dark) Color.argb(34, 255, 255, 255) else BiliVdlUiKit.color(this@LocalPlaybackActivity, com.sxsbsxs.bilivdl.ui.R.color.surface),
                12
            )
            minWidth = dp(54)
            setOnClickListener { showPlaybackSpeedMenu(this) }
            contentDescription = "播放速度"
        }
        toolbar.menu.add("").apply {
            setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS)
            actionView = speedLabel
        }
        return toolbar
    }

    private fun createVideoPlayer(uri: Uri) {
        createPlayer(uri, autoPlay = true)
    }

    private fun createAudioPlayer(uri: Uri) {
        createPlayer(uri, autoPlay = false)
    }

    /**
     * Media3/ExoPlayer handles the common MP4, fragmented MP4, WebM and supported
     * audio containers more consistently than the platform MediaPlayer.
     * Playback is local: the saved MediaStore URI is read directly, no network
     * request or temporary duplicate file is created.
     */
    private fun createPlayer(uri: Uri, autoPlay: Boolean) {
        val player = ExoPlayer.Builder(this).build()
        mediaPlayer = player
        try {
            if (isVideoMode) playerView?.player = player
            player.addListener(object : Player.Listener {
                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                    val rotated = videoSize.unappliedRotationDegrees % 180 != 0
                    val sourceWidth = if (rotated) videoSize.height else videoSize.width
                    val sourceHeight = if (rotated) videoSize.width else videoSize.height
                    val displayWidth = (sourceWidth * videoSize.pixelWidthHeightRatio)
                        .toInt().coerceAtLeast(1)
                    val displayHeight = sourceHeight.coerceAtLeast(1)
                    val ratio = displayWidth.toFloat() / displayHeight.toFloat()
                    if (ratio in (1f / 2.39f)..2.39f) {
                        pipAspectRatio = Rational(displayWidth, displayHeight)
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_READY -> {
                            isPrepared = true
                            val duration = player.duration.takeIf { it != C.TIME_UNSET }
                                ?.coerceAtLeast(0L) ?: 0L
                            progressBar?.max = duration.coerceAtMost(Int.MAX_VALUE.toLong())
                                .toInt().coerceAtLeast(1)
                            durationText?.text = "00:00 / " + formatTime(duration)
                            installSeekBarListener(player)
                            if (autoPlay && requestAudioFocus()) {
                                applyPlaybackSpeed()
                                player.play()
                                playButton?.text = "暂停"
                                handler.removeCallbacks(progressUpdater)
                                handler.post(progressUpdater)
                            } else {
                                playButton?.text = "播放"
                            }
                            playButton?.isEnabled = true
                        }

                        Player.STATE_ENDED -> {
                            playButton?.text = "播放"
                            progressBar?.progress = 0
                            handler.removeCallbacks(progressUpdater)
                            abandonAudioFocus()
                        }

                        else -> Unit
                    }
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    isPrepared = false
                    playButton?.text = "无法播放"
                    playButton?.isEnabled = false
                    handler.removeCallbacks(progressUpdater)
                    Toast.makeText(
                        this@LocalPlaybackActivity,
                        "媒体解码失败：" + (error.localizedMessage ?: "当前格式或编码不受支持"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            })
            player.setMediaItem(MediaItem.fromUri(uri))
            player.prepare()
            playButton?.text = "正在加载…"
            playButton?.isEnabled = false
        } catch (error: Exception) {
            player.release()
            mediaPlayer = null
            playButton?.text = if (isVideoMode) "无法打开视频" else "无法打开音频"
            playButton?.isEnabled = false
            Toast.makeText(this, error.message ?: "无法打开媒体文件", Toast.LENGTH_LONG).show()
        }
    }

    private fun installSeekBarListener(player: ExoPlayer) {
        progressBar?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser && isPrepared) {
                    val duration = player.duration.takeIf { it != C.TIME_UNSET }?.coerceAtLeast(0L) ?: 0L
                    durationText?.text = formatTime(progress.toLong()) + " / " + formatTime(duration)
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                if (isPrepared) runCatching { player.seekTo((seekBar?.progress ?: 0).toLong()) }
            }
        })
    }

    private fun togglePlayback() {
        val player = mediaPlayer ?: return
        if (!isPrepared) return
        if (player.isPlaying) {
            player.pause()
            playButton?.text = "继续播放"
            handler.removeCallbacks(progressUpdater)
            abandonAudioFocus()
        } else {
            if (!requestAudioFocus()) {
                Toast.makeText(this, "当前无法获取音频焦点", Toast.LENGTH_SHORT).show()
                return
            }
            runCatching { player.play() }.onFailure {
                Toast.makeText(this, "媒体暂时无法播放", Toast.LENGTH_SHORT).show()
                abandonAudioFocus()
                return
            }
            applyPlaybackSpeed()
            playButton?.text = "暂停"
            handler.removeCallbacks(progressUpdater)
            handler.post(progressUpdater)
        }
    }

    private fun showPlaybackSpeedMenu(anchor: View) {
        PopupMenu(this, anchor).apply {
            PlaybackSpeedPolicy.SUPPORTED.forEach { speed ->
                menu.add(PlaybackSpeedPolicy.label(speed)).setOnMenuItemClickListener {
                    setPlaybackSpeed(speed)
                    true
                }
            }
            show()
        }
    }

    private fun setPlaybackSpeed(speed: Float) {
        playbackSpeed = speed
        speedLabel?.text = PlaybackSpeedPolicy.label(speed)
        applyPlaybackSpeed()
    }

    private fun applyPlaybackSpeed() {
        val player = mediaPlayer ?: return
        if (!isPrepared) return
        runCatching {
            player.playbackParameters = PlaybackParameters(playbackSpeed)
        }.onFailure {
            Toast.makeText(this, "当前媒体不支持调整速度", Toast.LENGTH_SHORT).show()
        }
    }

    private fun requestAudioFocus(): Boolean {
        val manager = getSystemService(AudioManager::class.java) ?: return true
        audioManager = manager
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(
                        if (isVideoMode) AudioAttributes.CONTENT_TYPE_MOVIE
                        else AudioAttributes.CONTENT_TYPE_MUSIC
                    )
                    .build()
            )
            .setOnAudioFocusChangeListener(audioFocusListener, handler)
            .setWillPauseWhenDucked(true)
            .build()
        audioFocusRequest = request
        return manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        val request = audioFocusRequest ?: return
        runCatching { manager.abandonAudioFocusRequest(request) }
        audioFocusRequest = null
        resumeAfterTransientFocusLoss = false
    }

    private fun rounded(color: Int, radius: Int): android.graphics.drawable.Drawable =
        android.graphics.drawable.GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun formatTime(milliseconds: Long): String {
        val seconds = (milliseconds.coerceAtLeast(0L) / 1000L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val player = mediaPlayer
        val enabled = getSharedPreferences("ui", MODE_PRIVATE)
            .getBoolean("picture_in_picture", true)
        val supported = packageManager.hasSystemFeature(
            android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE
        )
        if (
            PictureInPicturePolicy.shouldEnter(
                enabled = enabled,
                systemSupported = supported,
                isVideo = isVideoMode,
                isPlaying = player?.isPlaying == true
            ) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        ) {
            runCatching {
                enterPictureInPictureMode(
                    PictureInPictureParams.Builder().setAspectRatio(pipAspectRatio).build()
                )
            }
        }
    }

    override fun onStop() {
        val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode
        if (!inPip) {
            mediaPlayer?.let { player ->
                if (player.isPlaying) runCatching { player.pause() }
            }
            handler.removeCallbacks(progressUpdater)
            abandonAudioFocus()
        }
        super.onStop()
    }

    override fun onDestroy() {
        handler.removeCallbacks(progressUpdater)
        abandonAudioFocus()
        playerView?.player = null
        mediaPlayer?.release()
        mediaPlayer = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URI = "com.example.bilidl.extra.PLAYER_URI"
        const val EXTRA_TITLE = "com.example.bilidl.extra.PLAYER_TITLE"
        const val EXTRA_MIME = "com.example.bilidl.extra.PLAYER_MIME"

        fun intent(uri: Uri, title: String, mimeType: String): android.content.Intent =
            android.content.Intent().apply {
                putExtra(EXTRA_URI, uri.toString())
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_MIME, mimeType)
            }
    }
}
