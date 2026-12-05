package com.sxsbsxs.bilivdl.ui

import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * BiliDl's single Compose color system.
 *
 * Pink is reserved for the brand accent and selected/primary actions. All
 * dialog, menu, chip-container and tonal surfaces use neutral white/grey.
 */
internal object BiliVdlPalette {
    val Brand = Color(0xFFFB7299)
    val Ink = Color(0xFF18181B)
    val Muted = Color(0xFF777780)
    val Line = Color(0xFFE5E7EB)
    val NeutralSurface = Color(0xFFF4F5F7)
    val Error = Color(0xFFB3261E)
    val ErrorSurface = Color(0xFFF4F5F7)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BiliVdlTheme(content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = BiliVdlPalette.Brand,
        onPrimary = Color.White,
        primaryContainer = BiliVdlPalette.NeutralSurface,
        onPrimaryContainer = BiliVdlPalette.Ink,
        secondary = BiliVdlPalette.Brand,
        onSecondary = Color.White,
        secondaryContainer = BiliVdlPalette.NeutralSurface,
        onSecondaryContainer = BiliVdlPalette.Ink,
        tertiary = BiliVdlPalette.Ink,
        onTertiary = Color.White,
        tertiaryContainer = BiliVdlPalette.NeutralSurface,
        onTertiaryContainer = BiliVdlPalette.Ink,
        background = Color.White,
        onBackground = BiliVdlPalette.Ink,
        surface = Color.White,
        onSurface = BiliVdlPalette.Ink,
        surfaceVariant = BiliVdlPalette.NeutralSurface,
        onSurfaceVariant = BiliVdlPalette.Muted,
        surfaceDim = BiliVdlPalette.NeutralSurface,
        surfaceBright = Color.White,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFCFCFD),
        surfaceContainer = Color(0xFFF8F9FA),
        surfaceContainerHigh = Color.White,
        surfaceContainerHighest = Color.White,
        outline = BiliVdlPalette.Line,
        outlineVariant = BiliVdlPalette.Line,
        error = BiliVdlPalette.Error,
        onError = Color.White,
        errorContainer = BiliVdlPalette.ErrorSurface,
        onErrorContainer = Color(0xFF410E0B),
        inverseSurface = BiliVdlPalette.Ink,
        inverseOnSurface = Color.White,
        inversePrimary = Color(0xFFFFB4C8),
        surfaceTint = Color.White
    )
    MaterialTheme(colorScheme = colors, motionScheme = MotionScheme.expressive()) {
        Surface(color = Color.White, content = content)
    }
}
