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

/** Brand and semantic colors not represented by Material color roles. */
internal object BiliVdlPalette {
    val Brand = Color(0xFFFB7299)
    val BrandPressed = Color(0xFFE85F89)
    val BrandSoft = Color(0xFFFFF1F5)
    // Legacy aliases retained for older Fragment/Compose surfaces during staged migration.
    val Ink = Color(0xFF18181B)
    val Muted = Color(0xFF747985)
    val Subtle = Color(0xFF9A9DA5)
    val Canvas = Color(0xFFFFFFFF)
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

private val BiliVdlShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

private val BiliVdlLightColors = lightColorScheme(
    primary = BiliVdlPalette.Brand,
    onPrimary = Color.White,
    primaryContainer = BiliVdlPalette.BrandSoft,
    onPrimaryContainer = Color(0xFF3A1724),
    secondary = Color(0xFF45464F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECECF1),
    onSecondaryContainer = Color(0xFF191A20),
    tertiary = Color(0xFF16845B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDCF5E8),
    onTertiaryContainer = Color(0xFF062D1D),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF18181B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF18181B),
    surfaceVariant = Color(0xFFF2F3F5),
    onSurfaceVariant = Color(0xFF747985),
    surfaceDim = Color(0xFFE7E8EC),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFB),
    surfaceContainer = Color(0xFFF7F7F9),
    surfaceContainerHigh = Color(0xFFF2F3F5),
    surfaceContainerHighest = Color(0xFFE9EAEE),
    outline = Color(0xFFD9DCE2),
    outlineVariant = Color(0xFFE7E8EC),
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
    primaryContainer = Color(0xFF70233F),
    onPrimaryContainer = Color(0xFFFFD9E3),
    secondary = Color(0xFFC7C6D0),
    onSecondary = Color(0xFF2D2D35),
    secondaryContainer = Color(0xFF44434C),
    onSecondaryContainer = Color(0xFFE4E1EC),
    tertiary = Color(0xFF83D6AC),
    onTertiary = Color(0xFF003923),
    tertiaryContainer = Color(0xFF005234),
    onTertiaryContainer = Color(0xFF9FF3C5),
    background = Color(0xFF111114),
    onBackground = Color(0xFFE7E1E6),
    surface = Color(0xFF17171B),
    onSurface = Color(0xFFE7E1E6),
    surfaceVariant = Color(0xFF29292F),
    onSurfaceVariant = Color(0xFFC1BEC8),
    surfaceDim = Color(0xFF111114),
    surfaceBright = Color(0xFF393940),
    surfaceContainerLowest = Color(0xFF0C0C0F),
    surfaceContainerLow = Color(0xFF1B1B20),
    surfaceContainer = Color(0xFF202026),
    surfaceContainerHigh = Color(0xFF29292F),
    surfaceContainerHighest = Color(0xFF34343B),
    outline = Color(0xFF777680),
    outlineVariant = Color(0xFF45454D),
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
        headlineSmall = base.headlineSmall.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.35).sp),
        titleLarge = base.titleLarge.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.2).sp),
        titleMedium = base.titleMedium.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
        titleSmall = base.titleSmall.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
        bodyLarge = base.bodyLarge.copy(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.Normal),
        bodyMedium = base.bodyMedium.copy(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
        bodySmall = base.bodySmall.copy(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
        labelLarge = base.labelLarge.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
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
