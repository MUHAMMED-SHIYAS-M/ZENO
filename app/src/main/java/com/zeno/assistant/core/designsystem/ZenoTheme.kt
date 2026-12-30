package com.zeno.assistant.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Palette extracted directly from the official ZENO Cosmic Logo:
 * - Obsidian void canvas (#000000 / #030510)
 * - Electric nebula blue (#3090F0 / #A8F0FF)
 * - Cosmic plasma violet (#9048F0 / #C060F0 / #F0C0FF)
 * - Deep sapphire glass (#0E1733)
 */
object ZenoColors {
    val BackgroundPrimary = Color(0xFF030510)
    val BackgroundDeep = Color(0xFF000000)
    val BackgroundElevated = Color(0xFF080C1E)
    val SurfaceGlass = Color(0x9E0E1733)
    val SurfaceGlassStrong = Color(0xCC121E42)
    val GlassBorder = Color(0x70344F94)
    val GlassBorderActive = Color(0xB83090F0)
    val GlassBorderViolet = Color(0x8A9048F0)

    // Primary cosmic accents (mapped from logo highlights)
    val AccentCyan = Color(0xFF48A8FF)        // Electric blue-cyan primary
    val AccentCyanDim = Color(0xFF2060E0)     // Deep electric sapphire
    val AccentViolet = Color(0xFF9048F0)      // Nebula plasma violet
    val AccentMagenta = Color(0xFFC060F0)     // Starlight magenta highlight
    val GlowIce = Color(0xFFA8F0FF)           // Brightest blue glow peak
    val GlowOrchid = Color(0xFFF0C0FF)        // Brightest violet glow peak

    val AccentBlueMuted = Color(0xFF5A73B0)
    val AccentIndigo = Color(0xFF221A54)

    val TextPrimary = Color(0xFFEDF6FF)       // Crisp ice white
    val TextSecondary = Color(0xFF9EB4D8)     // Starlight mist
    val TextMuted = Color(0xFF6A7EA6)

    val StatusLocal = Color(0xFF42E8C2)       // Aurora teal (offline/local)
    val StatusCloud = Color(0xFF48A8FF)       // Nebula blue (Gemini cloud)
    val StatusWarning = Color(0xFFFBBF24)
    val StatusDanger = Color(0xFFFF5C8A)

    val BrandGradient: Brush = Brush.linearGradient(
        colors = listOf(AccentViolet, AccentCyan, GlowIce)
    )

    val BrandBorderGradient: Brush = Brush.linearGradient(
        colors = listOf(AccentMagenta.copy(alpha = 0.65f), AccentCyan.copy(alpha = 0.65f))
    )
}

private val ZenoColorScheme = darkColorScheme(
    primary = ZenoColors.AccentCyan,
    onPrimary = ZenoColors.BackgroundDeep,
    secondary = ZenoColors.AccentViolet,
    onSecondary = ZenoColors.TextPrimary,
    tertiary = ZenoColors.AccentMagenta,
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
        letterSpacing = 2.0.sp,
        color = ZenoColors.TextPrimary
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.2.sp,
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
        letterSpacing = 0.9.sp,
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
