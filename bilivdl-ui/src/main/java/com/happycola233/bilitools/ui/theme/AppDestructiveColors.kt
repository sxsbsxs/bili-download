package com.happycola233.bilitools.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Neutral destructive swipe palette adapted to BiliDl's surface system. */
internal object AppDestructiveColors {
    val container: Color
        @Composable get() = Color(0xFFE9EDF1)
    val onContainer: Color
        @Composable get() = Color(0xFF8E2534)
    val strongContainer: Color
        @Composable get() = Color(0xFFB3261E)
    val onStrongContainer: Color
        @Composable get() = Color.White
}
