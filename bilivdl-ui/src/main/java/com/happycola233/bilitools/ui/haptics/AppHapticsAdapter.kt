package com.happycola233.bilitools.ui.haptics

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * Android compatibility adapter for the directly transplanted BiliTools download UI.
 * The upstream screen calls these semantic haptics from tap, toggle and swipe threshold
 * interactions. BiliDl maps those intents to the platform view without importing the
 * upstream app's settings container.
 */
internal class AppHaptics(private val view: View) {
    fun tap() = view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    fun toggle(enabled: Boolean = true) = view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
    fun tick() = view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    fun longPress() = view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    fun thresholdActivate() = view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    fun thresholdDeactivate() = view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
}

@Composable
internal fun rememberAppHaptics(): AppHaptics {
    val view = LocalView.current
    return remember(view) { AppHaptics(view) }
}
