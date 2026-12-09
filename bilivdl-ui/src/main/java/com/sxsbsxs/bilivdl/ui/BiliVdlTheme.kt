package com.sxsbsxs.bilivdl.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Shared visual language for every Compose surface in BiliDl.
 * Brand pink is an action/selection color, never a page background.
 */
internal object BiliVdlPalette {
    val Brand = Color(0xFFFB7299)
    val BrandPressed = Color(0xFFE85F89)
    val BrandSoft = Color(0xFFFFF1F5)

    val Ink = Color(0xFF18181B)
    val Muted = Color(0xFF747985)
    val Subtle = Color(0xFF9A9DA5)

    val Canvas = Color(0xFFF7F8FA)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceSoft = Color(0xFFFAFAFB)
    val NeutralSurface = Color(0xFFF2F3F5)
    val Line = Color(0xFFE7E8EC)
    val Outline = Color(0xFFD9DCE2)
    val OutlineStrong = Color(0xFFC7CBD2)

    val Success = Color(0xFF16845B)
    val SuccessSoft = Color(0xFFEDF8F2)
    val Warning = Color(0xFF946200)
    val WarningSoft = Color(0xFFFFF7E8)
    val Error = Color(0xFFD5485B)
    val ErrorSoft = Color(0xFFFFF0F1)

    val Player = Color(0xFF000000)
}

private val BiliVdlTypography: Typography = Typography().let { base ->
    base.copy(
        headlineSmall = base.headlineSmall.copy(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            fontSize = 22.sp,
            lineHeight = 28.sp,
            letterSpacing = (-0.35).sp
        ),
        titleLarge = base.titleLarge.copy(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            lineHeight = 24.sp,
            letterSpacing = (-0.2).sp
        ),
        titleMedium = base.titleMedium.copy(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp
        ),
        titleSmall = base.titleSmall.copy(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            lineHeight = 20.sp
        ),
        bodyLarge = base.bodyLarge.copy(
            fontFamily = FontFamily.SansSerif,
            fontSize = 15.sp,
            lineHeight = 23.sp
        ),
        bodyMedium = base.bodyMedium.copy(
            fontFamily = FontFamily.SansSerif,
            fontSize = 14.sp,
            lineHeight = 22.sp
        ),
        bodySmall = base.bodySmall.copy(
            fontFamily = FontFamily.SansSerif,
            fontSize = 12.sp,
            lineHeight = 18.sp
        ),
        labelLarge = base.labelLarge.copy(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp
        ),
        labelMedium = base.labelMedium.copy(
            fontFamily = FontFamily.SansSerif,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
    )
}

@Composable
internal fun BiliVdlTheme(content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = BiliVdlPalette.Brand,
        onPrimary = Color.White,
        primaryContainer = BiliVdlPalette.BrandSoft,
        onPrimaryContainer = BiliVdlPalette.Ink,
        secondary = BiliVdlPalette.Ink,
        onSecondary = Color.White,
        secondaryContainer = BiliVdlPalette.NeutralSurface,
        onSecondaryContainer = BiliVdlPalette.Ink,
        tertiary = BiliVdlPalette.Muted,
        onTertiary = Color.White,
        tertiaryContainer = BiliVdlPalette.NeutralSurface,
        onTertiaryContainer = BiliVdlPalette.Ink,
        background = BiliVdlPalette.Canvas,
        onBackground = BiliVdlPalette.Ink,
        surface = BiliVdlPalette.Surface,
        onSurface = BiliVdlPalette.Ink,
        surfaceVariant = BiliVdlPalette.NeutralSurface,
        onSurfaceVariant = BiliVdlPalette.Muted,
        surfaceDim = BiliVdlPalette.NeutralSurface,
        surfaceBright = Color.White,
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = BiliVdlPalette.SurfaceSoft,
        surfaceContainer = BiliVdlPalette.Canvas,
        surfaceContainerHigh = BiliVdlPalette.NeutralSurface,
        surfaceContainerHighest = Color.White,
        outline = BiliVdlPalette.Outline,
        outlineVariant = BiliVdlPalette.Line,
        error = BiliVdlPalette.Error,
        onError = Color.White,
        errorContainer = BiliVdlPalette.ErrorSoft,
        onErrorContainer = Color(0xFF410E0B),
        inverseSurface = BiliVdlPalette.Ink,
        inverseOnSurface = Color.White,
        inversePrimary = Color(0xFFFFB4C8),
        surfaceTint = Color.White
    )
    MaterialTheme(
        colorScheme = colors,
        typography = BiliVdlTypography
    ) {
        Surface(color = Color.White, content = content)
    }
}
