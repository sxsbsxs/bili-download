package com.sxsbsxs.bilivdl.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.hypot
import java.util.Locale

/**
 * BiliMiao-style touch surface kept above the video picture and below danmaku.
 * The host owns actual playback, system volume and window-brightness operations.
 */
class BiliPlayerGestureView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    enum class DoubleTapTarget { LEFT, CENTER, RIGHT }

    interface Listener {
        fun currentPositionMs(): Long
        fun durationMs(): Long
        fun currentVolumeLevel(): Float
        fun setVolumeLevel(level: Float)
        fun currentBrightnessLevel(): Float
        fun setBrightnessLevel(level: Float)
        fun onSingleTap()
        fun onDoubleTap(target: DoubleTapTarget)
        fun onSeekPreview(positionMs: Long)
        fun onSeekCommit(positionMs: Long)
        fun onVolumeChanged(level: Float)
        fun onBrightnessChanged(level: Float)
    }

    private enum class ActiveGesture { NONE, SEEK, VOLUME, BRIGHTNESS }

    var listener: Listener? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xB8000000.toInt()
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = resources.displayMetrics.scaledDensity * 15f
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }

    private var activeGesture = ActiveGesture.NONE
    private var downX = 0f
    private var downY = 0f
    private var startPositionMs = 0L
    private var startVolume = 0.5f
    private var startBrightness = 0.5f
    private var hint: String? = null
    private var clearHintTask: Runnable? = null

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(event: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(event: MotionEvent): Boolean {
                listener?.onSingleTap()
                performClick()
                return true
            }

            override fun onDoubleTap(event: MotionEvent): Boolean {
                val target = when {
                    event.x < width * 0.40f -> DoubleTapTarget.LEFT
                    event.x > width * 0.60f -> DoubleTapTarget.RIGHT
                    else -> DoubleTapTarget.CENTER
                }
                listener?.onDoubleTap(target)
                return true
            }
        }
    )

    init {
        isClickable = true
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                startPositionMs = listener?.currentPositionMs()?.coerceAtLeast(0L) ?: 0L
                startVolume = listener?.currentVolumeLevel()?.coerceIn(0f, 1f) ?: 0.5f
                startBrightness = listener?.currentBrightnessLevel()?.coerceIn(0f, 1f) ?: 0.5f
                activeGesture = ActiveGesture.NONE
                gestureDetector.onTouchEvent(event)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                gestureDetector.onTouchEvent(event)
                val deltaX = event.x - downX
                val deltaY = event.y - downY
                if (activeGesture == ActiveGesture.NONE &&
                    hypot(deltaX, deltaY) > touchSlop * 1.35f
                ) {
                    activeGesture = when {
                        abs(deltaX) > abs(deltaY) * 1.15f -> ActiveGesture.SEEK
                        abs(deltaY) > abs(deltaX) * 1.15f ->
                            if (downX < width / 2f) ActiveGesture.BRIGHTNESS else ActiveGesture.VOLUME
                        else -> ActiveGesture.NONE
                    }
                }
                when (activeGesture) {
                    ActiveGesture.SEEK -> {
                        val target = BiliPlayerGestureMath.seekTargetPosition(
                            startPositionMs,
                            listener?.durationMs() ?: 0L,
                            deltaX,
                            width
                        )
                        listener?.onSeekPreview(target)
                    }
                    ActiveGesture.VOLUME -> {
                        val level = BiliPlayerGestureMath.adjustedLevel(startVolume, deltaY, height)
                        listener?.setVolumeLevel(level)
                        listener?.onVolumeChanged(level)
                    }
                    ActiveGesture.BRIGHTNESS -> {
                        val level = BiliPlayerGestureMath.adjustedLevel(startBrightness, deltaY, height)
                        listener?.setBrightnessLevel(level)
                        listener?.onBrightnessChanged(level)
                    }
                    ActiveGesture.NONE -> Unit
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                gestureDetector.onTouchEvent(event)
                if (activeGesture == ActiveGesture.SEEK) {
                    val target = BiliPlayerGestureMath.seekTargetPosition(
                        startPositionMs,
                        listener?.durationMs() ?: 0L,
                        event.x - downX,
                        width
                    )
                    listener?.onSeekCommit(target)
                }
                activeGesture = ActiveGesture.NONE
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                gestureDetector.onTouchEvent(event)
                activeGesture = ActiveGesture.NONE
                return true
            }
        }
        gestureDetector.onTouchEvent(event)
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    fun showHint(message: String) {
        hint = message
        clearHintTask?.let(::removeCallbacks)
        val clearTask = Runnable {
            hint = null
            invalidate()
        }
        clearHintTask = clearTask
        postDelayed(clearTask, 1_000L)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val message = hint ?: return
        val halfWidth = (textPaint.measureText(message) / 2f + dp(22f))
            .coerceAtMost(width * 0.42f)
        val centerX = width / 2f
        val centerY = height / 2f
        val bounds = RectF(
            centerX - halfWidth,
            centerY - dp(24f),
            centerX + halfWidth,
            centerY + dp(24f)
        )
        canvas.drawRoundRect(bounds, dp(18f), dp(18f), backgroundPaint)
        canvas.drawText(message, centerX, centerY + textPaint.textSize * 0.34f, textPaint)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    companion object {
        fun formatTime(positionMs: Long): String {
            val totalSeconds = (positionMs.coerceAtLeast(0L) / 1000L)
            val hours = totalSeconds / 3600L
            val minutes = (totalSeconds % 3600L) / 60L
            val seconds = totalSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }
    }
}

/** Pure math separated from Android touch events so edge cases stay unit-tested. */
internal object BiliPlayerGestureMath {
    fun seekTargetPosition(
        startPositionMs: Long,
        durationMs: Long,
        deltaX: Float,
        widthPx: Int,
        maxSeekMs: Long = 120_000L
    ): Long {
        if (durationMs <= 0L || widthPx <= 0 || maxSeekMs <= 0L) {
            return startPositionMs.coerceAtLeast(0L)
        }
        val delta = (deltaX / widthPx.toFloat() * maxSeekMs.toFloat()).toLong()
        return (startPositionMs + delta).coerceIn(0L, durationMs)
    }

    fun adjustedLevel(startLevel: Float, deltaY: Float, heightPx: Int): Float {
        if (heightPx <= 0) return startLevel.coerceIn(0f, 1f)
        return (startLevel - deltaY / heightPx.toFloat()).coerceIn(0f, 1f)
    }
}
