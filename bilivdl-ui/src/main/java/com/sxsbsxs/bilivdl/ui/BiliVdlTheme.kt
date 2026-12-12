package com.sxsbsxs.bilivdl.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Color tokens follow Bilibili's own visual language: neutral grey canvas,
 * white content cards, and brand pink reserved for active/emphasis only.
 * Neutrals must stay desaturated — tinting the canvas pink makes every cover
 * image and every secondary label look muddy.
 */
internal object BiliVdlPalette {
    val Brand = Color(0xFFFB7299)
    val BrandPressed = Color(0xFFE85F89)
    val BrandSoft = Color(0xFFFFECF1)
    // Legacy aliases retained for older Fragment/Compose surfaces during staged migration.
    val Ink = Color(0xFF18191C)
    val Muted = Color(0xFF9499A0)
    val Subtle = Color(0xFFC9CCD0)
    val Canvas = Color(0xFFF6F7F8)
    val Surface = Color(0xFFFFFFFF)
    val SurfaceSoft = Color(0xFFF6F7F8)
    val NeutralSurface = Color(0xFFF1F2F3)
    val Line = Color(0xFFE3E5E7)
    val Outline = Color(0xFFE3E5E7)
    val OutlineStrong = Color(0xFFC9CCD0)
    val Success = Color(0xFF2E7D5B)
    val SuccessSoft = Color(0xFFE9F6EF)
    val Warning = Color(0xFF8A6A31)
    val WarningSoft = Color(0xFFFFF5E5)
    val Error = Color(0xFFD5485B)
    val ErrorSoft = Color(0xFFFDECEE)
    val Player = Color(0xFF000000)
}

/** Shared spacing scale; use tokens instead of scattering dp literals through screens. */
internal object Spacing {
    val xxs = 2.dp
    val xs = 4.dp
    val sm = 8.dp
    val list = 12.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
}

/**
 * Only three radius steps are allowed on mobile:
 * small controls (6dp), cards (10dp), and large panels/dialogs (14dp).
 */
private val BiliVdlShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

private val BiliVdlLightColors = lightColorScheme(
    primary = BiliVdlPalette.Brand,
    onPrimary = Color.White,
    primaryContainer = BiliVdlPalette.BrandSoft,
    onPrimaryContainer = Color(0xFF4A1028),
    secondary = Color(0xFF61666D),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF1F2F3),
    onSecondaryContainer = Color(0xFF18191C),
    tertiary = BiliVdlPalette.Success,
    onTertiary = Color.White,
    tertiaryContainer = BiliVdlPalette.SuccessSoft,
    onTertiaryContainer = Color(0xFF06301F),
    background = BiliVdlPalette.Canvas,
    onBackground = BiliVdlPalette.Ink,
    surface = Color(0xFFFFFFFF),
    onSurface = BiliVdlPalette.Ink,
    surfaceVariant = Color(0xFFF1F2F3),
    onSurfaceVariant = BiliVdlPalette.Muted,
    surfaceDim = Color(0xFFE3E5E7),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F7F8),
    surfaceContainer = Color(0xFFF1F2F3),
    surfaceContainerHigh = Color(0xFFEBECEE),
    surfaceContainerHighest = Color(0xFFE3E5E7),
    outline = BiliVdlPalette.OutlineStrong,
    outlineVariant = BiliVdlPalette.Line,
    error = BiliVdlPalette.Error,
    onError = Color.White,
    errorContainer = BiliVdlPalette.ErrorSoft,
    onErrorContainer = Color(0xFF410E0B),
    inverseSurface = Color(0xFF303036),
    inverseOnSurface = Color(0xFFF4F0F4),
    inversePrimary = Color(0xFFFFB4C8),
)

private val BiliVdlDarkColors = darkColorScheme(
    primary = Color(0xFFFF8EAF),
    onPrimary = Color(0xFF4A1028),
    primaryContainer = Color(0xFF5C1B33),
    onPrimaryContainer = Color(0xFFFFD9E3),
    secondary = Color(0xFFB9BCC2),
    onSecondary = Color(0xFF2B2D31),
    secondaryContainer = Color(0xFF2A2B2F),
    onSecondaryContainer = Color(0xFFE3E5E7),
    tertiary = Color(0xFF7FD3AC),
    onTertiary = Color(0xFF003923),
    tertiaryContainer = Color(0xFF005234),
    onTertiaryContainer = Color(0xFF9FF3C5),
    background = Color(0xFF121214),
    onBackground = Color(0xFFE3E5E7),
    surface = Color(0xFF1A1A1D),
    onSurface = Color(0xFFE3E5E7),
    surfaceVariant = Color(0xFF242529),
    onSurfaceVariant = Color(0xFF9BA0A6),
    surfaceDim = Color(0xFF121214),
    surfaceBright = Color(0xFF3A3A40),
    surfaceContainerLowest = Color(0xFF141416),
    surfaceContainerLow = Color(0xFF1A1A1D),
    surfaceContainer = Color(0xFF202024),
    surfaceContainerHigh = Color(0xFF26262B),
    surfaceContainerHighest = Color(0xFF303036),
    outline = Color(0xFF3F4046),
    outlineVariant = Color(0xFF2A2A2F),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE7E1E6),
    inverseOnSurface = Color(0xFF303036),
    inversePrimary = Color(0xFF9B405F),
)

private val BiliVdlTypography: Typography = Typography().let { base ->
    base.copy(
        headlineSmall = base.headlineSmall.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.2).sp),
        titleLarge = base.titleLarge.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.1).sp),
        titleMedium = base.titleMedium.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
        titleSmall = base.titleSmall.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 21.sp),
        bodyLarge = base.bodyLarge.copy(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
        bodyMedium = base.bodyMedium.copy(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
        bodySmall = base.bodySmall.copy(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
        labelLarge = base.labelLarge.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 13.sp),
        labelMedium = base.labelMedium.copy(fontFamily = FontFamily.SansSerif, fontSize = 11.sp, lineHeight = 16.sp)
    )
}

@Composable
internal fun BiliVdlTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) BiliVdlDarkColors else BiliVdlLightColors,
        typography = BiliVdlTypography,
        shapes = BiliVdlShapes
    ) {
        Surface(color = MaterialTheme.colorScheme.background, content = content)
    }
}
