package com.aureus.moneytracking.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class ThemeMode(val label: String) {
    SYSTEM("Ikuti sistem"), LIGHT("Terang"), DARK("Gelap")
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF285AA8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE8FA),
    onPrimaryContainer = Color(0xFF18375F),
    secondary = Color(0xFF536477),
    background = Color(0xFFF3F0E9),
    onBackground = Color(0xFF202522),
    surface = Color(0xFFF3F0E9),
    onSurface = Color(0xFF202522),
    surfaceVariant = Color(0xFFE5E5DE),
    onSurfaceVariant = Color(0xFF515A55),
    outline = Color(0xFF747D76),
    outlineVariant = Color(0xFFCCCEC5),
    error = Color(0xFFAF2925),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA9C8FF),
    onPrimary = Color(0xFF123158),
    primaryContainer = Color(0xFF25476E),
    onPrimaryContainer = Color(0xFFD9E7FF),
    secondary = Color(0xFFB7C7DC),
    background = Color(0xFF141916),
    onBackground = Color(0xFFE7E8E0),
    surface = Color(0xFF141916),
    onSurface = Color(0xFFE7E8E0),
    surfaceVariant = Color(0xFF303833),
    onSurfaceVariant = Color(0xFFBEC8BF),
    outline = Color(0xFF89958B),
    outlineVariant = Color(0xFF414C43),
    error = Color(0xFFFFB4AB),
)

@Composable
fun AureusTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = Typography(
            headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 36.sp,
                lineHeight = 44.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
            titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 24.sp,
                lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
            titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp,
                lineHeight = 24.sp, fontWeight = FontWeight.Medium),
            bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp),
            labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 16.sp),
        ),
        content = content,
    )
}
