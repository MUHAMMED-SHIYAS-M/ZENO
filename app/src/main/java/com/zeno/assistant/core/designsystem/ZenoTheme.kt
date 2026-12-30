package com.zeno.assistant.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object ZenoColors {
    val BackgroundPrimary = Color(0xFF050B18)
    val BackgroundDeep = Color(0xFF030712)
    val BackgroundElevated = Color(0xFF0B152A)
    val SurfaceGlass = Color(0x8C112240)
    val SurfaceGlassStrong = Color(0xB814294D)
    val GlassBorder = Color(0x732A4A7A)
    val GlassBorderActive = Color(0xB300E5FF)

    val AccentCyan = Color(0xFF00E5FF)
    val AccentCyanDim = Color(0xFF009FB8)
    val AccentBlueMuted = Color(0xFF4D7EA8)
    val AccentIndigo = Color(0xFF224066)

    val TextPrimary = Color(0xFFEAF2FF)
    val TextSecondary = Color(0xFF9BB2CE)
    val TextMuted = Color(0xFF6B82A1)

    val StatusLocal = Color(0xFF3CE8B5)
    val StatusCloud = Color(0xFF60A5FA)
    val StatusWarning = Color(0xFFFBBF24)
    val StatusDanger = Color(0xFFFF5C7A)
}

private val ZenoColorScheme = darkColorScheme(
    primary = ZenoColors.AccentCyan,
    onPrimary = ZenoColors.BackgroundPrimary,
    secondary = ZenoColors.AccentBlueMuted,
    onSecondary = ZenoColors.TextPrimary,
    tertiary = ZenoColors.StatusLocal,
    background = ZenoColors.BackgroundPrimary,
    onBackground = ZenoColors.TextPrimary,
    surface = ZenoColors.BackgroundElevated,
    onSurface = ZenoColors.TextPrimary,
    surfaceVariant = ZenoColors.SurfaceGlass,
    onSurfaceVariant = ZenoColors.TextSecondary,
    error = ZenoColors.StatusDanger,
    outline = ZenoColors.GlassBorder
)

private val ZenoTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp,
        color = ZenoColors.TextPrimary
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
        color = ZenoColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = ZenoColors.TextPrimary
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp,
        color = ZenoColors.TextSecondary
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = ZenoColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = ZenoColors.TextSecondary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.8.sp,
        color = ZenoColors.TextSecondary
    )
)

@Composable
fun ZenoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ZenoColorScheme,
        typography = ZenoTypography,
        content = content
    )
}
