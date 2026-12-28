package com.aureus.moneytracking.ui.design

import androidx.compose.ui.text.font.Font
import com.aureus.moneytracking.R
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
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

internal data class FlowColors(val fill: Color, val edge: Color, val label: Color, val amount: Color = Ink)

private val dayIncome = FlowColors(Color(0xFFCCF1DE), Color(0xFF94D3B6), Color(0xFF175A49))
private val dayExpense = FlowColors(Color(0xFFFFE0CB), Color(0xFFF4B68F), Color(0xFF8F3D20))

internal object Mist {
    val income = FlowColors(Color(0xFF153B4D), Color(0xFF225569), Color(0xFF86E8DE), Color(0xFFEFFCFF))
    val expense = FlowColors(Color(0xFF293557), Color(0xFF3D4E7B), Color(0xFFB9C9FF), Color(0xFFF6F7FF))
    val incomeTab = income.fill to income.label
    val expenseTab = Color(0xFF2B395E) to Color(0xFFC0CEFF)
    val transferTab = Color(0xFF243F60) to Color(0xFF8ACBFF)
    val selection = Color(0xFF2A4669)
    val selectionBorder = Color(0xFF9ECFFF)
    val link = Color(0xFFA8D6FF)
    val add = Color(0xFF10243A)
    val plus = Color(0xFFCCE6FF)
    val raised = Color(0xFF203753)
}

@Composable
internal fun flowColors(income: Boolean): FlowColors = when {
    isNight -> if (income) Mist.income else Mist.expense
    income -> dayIncome
    else -> dayExpense
}

private val Midnight = Color(0xFF0C1522)
private val NightPaper = Color(0xFF101C2B)
private val Panel = Color(0xFF19293D)
private val Moonlight = Color(0xFFF0F6FF)
private val Night = darkColorScheme(
    background = Midnight, onBackground = Moonlight,
    surface = NightPaper, onSurface = Moonlight, surfaceTint = Color.Transparent,
    primary = Color(0xFF89C9FF), onPrimary = Color(0xFF09243D),
    primaryContainer = Mist.selection, onPrimaryContainer = Moonlight,
    secondary = Mist.link, onSecondary = Color(0xFF09243D),
    secondaryContainer = Color(0xFF1D4060), onSecondaryContainer = Color(0xFF8ACBFF),
    tertiary = Color(0xFF70E1B0), onTertiary = Color(0xFF092A1F),
    tertiaryContainer = Color(0xFF153F39), onTertiaryContainer = Mist.income.label,
    error = Color(0xFFFF9484), onError = Color(0xFF3C0E08),
    errorContainer = Color(0xFF472D29), onErrorContainer = Color(0xFFFFD7CD),
    surfaceVariant = Color(0xFF203146), onSurfaceVariant = Color(0xFFB3C4D7),
    surfaceBright = Panel, surfaceDim = Midnight,
    surfaceContainerLowest = Panel, surfaceContainerLow = NightPaper,
    surfaceContainer = Panel, surfaceContainerHigh = Midnight, surfaceContainerHighest = Color(0xFF213449),
    outline = Color(0xFF98AFC7), outlineVariant = Color(0xFF354B61),
    inverseSurface = Moonlight, inverseOnSurface = NightPaper, inversePrimary = Day.primary,
)

private val LocalNight = staticCompositionLocalOf { false }
internal val isNight: Boolean
    @Composable get() = LocalNight.current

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
fun AureusTheme(night: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (night) Night else Day, typography = LedgerType, shapes = LedgerShapes) {
        CompositionLocalProvider(
            LocalNight provides night,
            LocalNightArt provides if (night) rememberNightArt() else null,
            LocalTapSound provides remember { TapSound() },
            LocalRippleConfiguration provides remember { RippleConfiguration(rippleAlpha = controlRippleAlpha) },
        ) {
            Surface(modifier = Modifier.fillMaxSize(), content = content)
        }
    }
}

@Composable
fun motionEnabled(): Boolean = rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor != 0f
