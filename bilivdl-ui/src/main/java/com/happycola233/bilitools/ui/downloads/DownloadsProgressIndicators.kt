package com.happycola233.bilitools.ui.downloads

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * 下载进度指示器的统一实现。
 *
 * 参考 happycola233/BiliTools（GPL-3.0）的 DownloadsProgressIndicators.kt 的形态：
 * 圆环是「外圈底轨 + 一段进度弧」，线性进度条同样带底轨。
 * 这里用 Material 3 稳定版 API 实现，不依赖 Expressive 的波浪进度（本项目锁定的
 * material3 版本还没有那套 API，CI 上会直接 Unresolved reference）。
 */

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
            CircularProgressIndicator(
                modifier = Modifier.fillMaxSize(),
                color = color,
                trackColor = trackColor,
            )
        } else {
            CircularProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxSize(),
                color = color,
                trackColor = trackColor,
            )
        }
    }
}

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
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 任务行首的圆环：只表达比例，不承担操作，因此比组头部的圆环更小。 */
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
            CircularProgressIndicator(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        } else {
            CircularProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        }
    }
}
