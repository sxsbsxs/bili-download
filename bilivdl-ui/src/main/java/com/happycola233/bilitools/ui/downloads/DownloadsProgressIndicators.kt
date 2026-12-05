package com.happycola233.bilitools.ui.downloads

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * BiliTools' two progress roles are kept: a compact circular group summary and a
 * full-width per-task progress line. This project uses the Material3 components
 * available in its Compose BOM instead of upstream's newer wavy indicators.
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
        modifier = modifier.size(30.dp),
        animationSpec = tween(durationMillis = 150),
        label = "downloadsGroupProgressMode",
    ) { unknown ->
        if (unknown) {
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                color = color,
                trackColor = trackColor,
                strokeWidth = 3.dp,
            )
        } else {
            CircularProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.size(24.dp),
                color = color,
                trackColor = trackColor,
                strokeWidth = 3.dp,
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
