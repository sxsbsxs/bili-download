package com.sxsbsxs.bilivdl.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Adapted from BiliTools' ui/PressFeedback.kt (GPL-3.0).
 * Upstream implementation uses the same InteractionSource-driven overlay;
 * this version uses a local tween so it remains compatible with BiliDl's
 * pinned Compose BOM while preserving the original non-layout-affecting draw.
 * Provenance and license: docs/UI_SOURCE_TRANSPLANT.md.
 */
@Composable
internal fun Modifier.biliPressFeedback(
    interactionSource: InteractionSource,
    shape: Shape = MaterialTheme.shapes.medium,
    outset: Dp = 0.dp
): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val opacity by animateFloatAsState(
        targetValue = if (pressed) 0.16f else 0f,
        animationSpec = tween(durationMillis = 75),
        label = "BiliPressFeedbackOpacity"
    )
    val color = androidx.compose.ui.graphics.Color(0xFFFB7299)
    return drawWithCache {
        val expansion = outset.toPx()
        val outline = shape.createOutline(
            Size(size.width + expansion * 2, size.height + expansion * 2),
            layoutDirection,
            this
        )
        onDrawWithContent {
            drawContent()
            translate(-expansion, -expansion) {
                drawOutline(outline, color, alpha = opacity)
            }
        }
    }
}
