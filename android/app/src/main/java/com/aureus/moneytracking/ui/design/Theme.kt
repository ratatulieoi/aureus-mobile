package com.aureus.moneytracking.ui.design

import androidx.compose.ui.text.font.Font
import com.aureus.moneytracking.R
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val PageGutter: Dp
    @Composable get() {
        val width = LocalConfiguration.current.screenWidthDp
        return if (width >= 540) 23.dp else (width * .056f).coerceIn(17f, 26f).dp
    }

internal val Ink = Color(0xFF132D40)
internal val BrandInk = Color(0xFF0D110E)
internal val BrandLime = Color(0xFFD7DF70)
internal val BrandPaper = Color(0xFFF7F5EF)
private val Paper = Color(0xFFFDFDF9)
private val Day = lightColorScheme(
    background = Paper, onBackground = Ink,
    surface = Paper, onSurface = Ink, surfaceTint = Color.Transparent,
    primary = Color(0xFF1459A0), onPrimary = Color.White,
    primaryContainer = Color(0xFF8FC9FC), onPrimaryContainer = Ink,
    secondary = Color(0xFF365976), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD9EDFF), onSecondaryContainer = Ink,
    tertiary = Color(0xFF12745C), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD8F3E8), onTertiaryContainer = Color(0xFF104F3B),
    error = Color(0xFFAD351D), onError = Color.White,
    errorContainer = Color(0xFFFFE2D3), onErrorContainer = Color(0xFF812615),
    surfaceVariant = Color(0xFFEDF2F4), onSurfaceVariant = Color(0xFF516373),
    surfaceBright = Color.White, surfaceDim = Color(0xFFDFE6E7),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Paper,
    surfaceContainer = Color(0xFFF0F6FA), surfaceContainerHigh = Color(0xFFE7F3FD),
    surfaceContainerHighest = Color(0xFFDFEAF1),
    outline = Color(0xFF697F91), outlineVariant = Color(0xFFDFE6E7),
    inverseSurface = Ink, inverseOnSurface = Paper, inversePrimary = Color(0xFF8FC9FC),
)

internal val Headings = FontFamily(Font(R.font.manrope_750, FontWeight.Bold), Font(R.font.manrope_800, FontWeight.ExtraBold))
private val Body = FontFamily(
    Font(R.font.jakarta_550, FontWeight.Normal), Font(R.font.jakarta_500, FontWeight.Medium),
    Font(R.font.jakarta_650, FontWeight.SemiBold), Font(R.font.jakarta_750, FontWeight.Bold),
    Font(R.font.jakarta_800, FontWeight.ExtraBold),
)

private fun type(size: Int, line: Int, weight: FontWeight, tracking: Float = 0f) = TextStyle(
    fontFamily = if (size >= 20) Headings else Body,
    fontWeight = if (size >= 20) FontWeight.ExtraBold else weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
    localeList = LocaleList("id-ID"),
    fontFeatureSettings = "tnum",
)

private val LedgerType = Typography(
    displayLarge = type(52, 60, FontWeight.SemiBold, -1.3f),
    displayMedium = type(46, 54, FontWeight.SemiBold, -1.1f),
    displaySmall = type(40, 48, FontWeight.SemiBold, -0.9f),
    headlineLarge = type(36, 44, FontWeight.SemiBold, -0.7f),
    headlineMedium = type(30, 38, FontWeight.SemiBold, -0.5f),
    headlineSmall = type(24, 32, FontWeight.SemiBold, -0.3f),
    titleLarge = type(21, 25, FontWeight.ExtraBold, -0.9f),
    titleMedium = type(16, 22, FontWeight.SemiBold, -0.1f),
    titleSmall = type(14, 20, FontWeight.SemiBold),
    bodyLarge = type(16, 24, FontWeight.Normal),
    bodyMedium = type(15, 21, FontWeight.Normal),
    bodySmall = type(13, 19, FontWeight.Normal),
    labelLarge = type(15, 21, FontWeight.SemiBold, -0.27f),
    labelMedium = type(13, 18, FontWeight.Medium, 0.1f),
    labelSmall = type(12, 16, FontWeight.Medium, 0.1f),
)

private val LedgerShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun AureusTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Day, typography = LedgerType, shapes = LedgerShapes) {
        CompositionLocalProvider(
            LocalTapSound provides remember { TapSound() },
            LocalRippleConfiguration provides remember { RippleConfiguration(rippleAlpha = controlRippleAlpha) },
        ) {
            Surface(modifier = Modifier.fillMaxSize(), content = content)
        }
    }
}

@Composable
fun motionEnabled(): Boolean = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
