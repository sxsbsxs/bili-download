package com.happycola233.bilitools.ui.downloads

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Ported from happycola233/BiliTools（GPL-3.0）的 DownloadsProgressIndicators.kt：
 * 组进度使用 Material 3 Expressive 的波浪圆环（外圈底轨 + 起伏的进度弧），
 * 单个任务使用同款波浪线性进度，替代原先普通的 Circular/LinearProgressIndicator。
 *
 * 与上游的差异：上游用 Transition.Crossfade + MaterialTheme.motionScheme 做交接，
 * 这里沿用本项目已有的 Crossfade + tween，避免引入额外的实验性 API。
 */

/** 确定进度：运动中按原生规则起伏（接近起点与终点时收平），暂停后收平。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun determinateAmplitude(moving: Boolean): (progress: Float) -> Float =
    if (moving) WavyProgressIndicatorDefaults.indicatorAmplitude else { _ -> 0f }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadsGroupProgressIndicator(
    presentation: DownloadsGroupPresentation,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = presentation.progressFraction,
        animationSpec = spring(stiffness = 600f),
        label = "downloadsGroupProgress",
    )
    Crossfade(
        targetState = presentation.progressUnknown,
        modifier = modifier.size(32.dp),
        animationSpec = tween(durationMillis = 150),
        label = "downloadsGroupProgressMode",
    ) { unknown ->
        if (unknown) {
            CircularWavyProgressIndicator(
                modifier = Modifier.fillMaxSize(),
                color = color,
                trackColor = trackColor,
            )
        } else {
            CircularWavyProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxSize(),
                color = color,
                trackColor = trackColor,
                amplitude = determinateAmplitude(moving = presentation.executing),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadsTaskProgressIndicator(
    progress: Float,
    indeterminate: Boolean,
    transferring: Boolean,
    modifier: Modifier = Modifier,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = if (transferring) 550f else 700f),
        label = "downloadsTaskProgress",
    )
    Crossfade(
        targetState = indeterminate,
        modifier = modifier.fillMaxWidth(),
        animationSpec = tween(durationMillis = 150),
        label = "downloadsTaskProgressMode",
    ) { unknown ->
        if (unknown) {
            LinearWavyProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearWavyProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth(),
                amplitude = determinateAmplitude(moving = transferring),
            )
        }
    }
}

/** 任务行首的圆环：只表达比例，不承担操作，因此比组头部的圆环更小。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DownloadsTaskCircularIndicator(
    progress: Float,
    indeterminate: Boolean,
    transferring: Boolean,
    modifier: Modifier = Modifier,
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = if (transferring) 550f else 700f),
        label = "downloadsTaskCircularProgress",
    )
    Crossfade(
        targetState = indeterminate,
        modifier = modifier,
        animationSpec = tween(durationMillis = 150),
        label = "downloadsTaskCircularMode",
    ) { unknown ->
        if (unknown) {
            CircularWavyProgressIndicator(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        } else {
            CircularWavyProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                amplitude = determinateAmplitude(moving = transferring),
            )
        }
    }
}
