package com.bubbleapps.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val CosmicNight = Color(0xFF070B22)
val CosmicNavy = Color(0xFF0C1538)
val CosmicIndigo = Color(0xFF13235E)
val CyanGlow = Color(0xFF7FE7FF)
val VioletGlow = Color(0xFF8B5CFF)
val MintGlow = Color(0xFF8AFFC9)
val GlassSurface = Color(0x1EFFFFFF)
val GlassSurfaceStrong = Color(0x2EFFFFFF)
val GlassBorder = Color(0x38FFFFFF)
val TextPrimary = Color(0xFFFFFFFF)
val TextSecondary = Color(0xB3FFFFFF)

private val BubbleColorScheme = darkColorScheme(
    primary = CyanGlow,
    onPrimary = CosmicNight,
    primaryContainer = Color(0x337FE7FF),
    onPrimaryContainer = CyanGlow,
    secondary = VioletGlow,
    onSecondary = TextPrimary,
    secondaryContainer = Color(0x338B5CFF),
    onSecondaryContainer = Color(0xFFD9C7FF),
    tertiary = MintGlow,
    background = CosmicNight,
    onBackground = TextPrimary,
    surface = CosmicNavy,
    onSurface = TextPrimary,
    surfaceVariant = Color(0x241B2958),
    onSurfaceVariant = TextSecondary,
    outline = GlassBorder
)

private val BubbleTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold
    )
)

@Composable
fun BubbleAppsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BubbleColorScheme,
        typography = BubbleTypography,
        content = content
    )
}
