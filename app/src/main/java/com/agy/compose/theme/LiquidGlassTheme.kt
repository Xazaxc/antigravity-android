package com.agy.compose.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.agy.theme.ThemeColors

@Immutable
data class LiquidGlassPalette(
    val isDark: Boolean,
    val canvas: Color,
    val glassSurface: Color,
    val glassSurfaceElevated: Color,
    val glassHighlightTop: Color,
    val glassBorder: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val accent: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val divider: Color
)

val DarkOledGlassPalette = LiquidGlassPalette(
    isDark = true,
    canvas = Color(0xFF000000), // Pure OLED Black
    glassSurface = Color(0xCC121216),
    glassSurfaceElevated = Color(0xE01C1C22),
    glassHighlightTop = Color(0x26FFFFFF),
    glassBorder = Color(0x24FFFFFF),
    primaryText = Color(0xFFFFFFFF),
    secondaryText = Color(0xFF98989F),
    accent = Color(0xFF0A84FF),
    success = Color(0xFF30D158),
    warning = Color(0xFFFF9F0A),
    danger = Color(0xFFFF453A),
    divider = Color(0x1FFFFFFF)
)

val LightAppleGlassPalette = LiquidGlassPalette(
    isDark = false,
    canvas = Color(0xFFF2F2F7),
    glassSurface = Color(0xD9FFFFFF),
    glassSurfaceElevated = Color(0xF2FFFFFF),
    glassHighlightTop = Color(0xB3FFFFFF),
    glassBorder = Color(0x16000000),
    primaryText = Color(0xFF000000),
    secondaryText = Color(0xFF636366),
    accent = Color(0xFF007AFF),
    success = Color(0xFF34C759),
    warning = Color(0xFFFF9500),
    danger = Color(0xFFFF3B30),
    divider = Color(0x14000000)
)

val LocalGlassPalette = staticCompositionLocalOf { DarkOledGlassPalette }

private val DarkOledColorScheme = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color.White,
    secondary = Color(0xFF5E5CE6),
    onSecondary = Color.White,
    tertiary = Color(0xFF30D158),
    background = Color(0xFF000000),
    onBackground = Color.White,
    surface = Color(0xFF121216),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C22),
    onSurfaceVariant = Color(0xFF98989F),
    outline = Color(0x33FFFFFF),
    error = Color(0xFFFF453A),
    onError = Color.White
)

private val LightAppleColorScheme = lightColorScheme(
    primary = Color(0xFF007AFF),
    onPrimary = Color.White,
    secondary = Color(0xFF5856D6),
    onSecondary = Color.White,
    tertiary = Color(0xFF34C759),
    background = Color(0xFFF2F2F7),
    onBackground = Color.Black,
    surface = Color(0xFFFFFFFF),
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFE5E5EA),
    onSurfaceVariant = Color(0xFF636366),
    outline = Color(0x22000000),
    error = Color(0xFFFF3B30),
    onError = Color.White
)

private val AppleHigTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun LiquidGlassTheme(
    themeMode: Int,
    content: @Composable () -> Unit
) {
    val dark = when (themeMode) {
        ThemeColors.MODE_DARK -> true
        ThemeColors.MODE_LIGHT -> false
        else -> isSystemInDarkTheme()
    }
    val palette = if (dark) DarkOledGlassPalette else LightAppleGlassPalette
    val colorScheme = if (dark) DarkOledColorScheme else LightAppleColorScheme

    CompositionLocalProvider(LocalGlassPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppleHigTypography,
            content = content
        )
    }
}
