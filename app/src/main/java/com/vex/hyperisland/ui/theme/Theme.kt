package com.vex.hyperisland.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** HyperOS-like palette: near-black surfaces with a cyan accent. */
object HyperColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF0E0E11)
    val SurfaceElevated = Color(0xFF16161A)
    val CardStroke = Color(0xFF26262C)
    val Accent = Color(0xFF00D4FF)
    val AccentDim = Color(0xFF0A7C99)
    val TextPrimary = Color(0xFFF2F2F5)
    val TextSecondary = Color(0xFF9A9AA5)
    val Success = Color(0xFF32D74B)
    val Warning = Color(0xFFFFD60A)
}

private val HyperDarkColors = darkColorScheme(
    primary = HyperColors.Accent,
    onPrimary = Color(0xFF00202A),
    primaryContainer = HyperColors.AccentDim,
    onPrimaryContainer = Color(0xFFDBF7FF),
    secondary = HyperColors.Accent,
    onSecondary = Color(0xFF00202A),
    background = HyperColors.Background,
    onBackground = HyperColors.TextPrimary,
    surface = HyperColors.Surface,
    onSurface = HyperColors.TextPrimary,
    surfaceVariant = HyperColors.SurfaceElevated,
    onSurfaceVariant = HyperColors.TextSecondary,
    outline = HyperColors.CardStroke,
    error = Color(0xFFFF453A),
    onError = Color(0xFF3A0000),
)

private val HyperTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.5.sp,
    ),
)

@Composable
fun HyperIslandTheme(
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    // The dashboard is intentionally always dark to match HyperOS.
    MaterialTheme(
        colorScheme = HyperDarkColors,
        typography = HyperTypography,
        content = content,
    )
}
