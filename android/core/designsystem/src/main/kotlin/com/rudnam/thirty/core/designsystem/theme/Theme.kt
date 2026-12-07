package com.rudnam.thirty.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.rudnam.thirty.core.designsystem.R

/**
 * Ink on paper, and one warm accent, ember, that means "now": the running
 * time, the field being written, today. Nothing else is coloured. The same
 * tokens belong in the website's styles (web/src/styles.css); ThemeTest
 * keeps the pairs readable.
 */
@Immutable
data class ThirtyColors(
    val isDark: Boolean,
    /** Paper. */
    val bg: Color,
    /** A sheet a little lighter than the paper: chips, cards. */
    val surface: Color,
    /** Ink. */
    val text: Color,
    /** Second ink: labels, help. */
    val muted: Color,
    /** Third ink: dates, dots, what's only there if you look. */
    val faint: Color,
    /** Hairlines. */
    val border: Color,
    /** The main action: an ink pill. */
    val accent: Color,
    val accentText: Color,
    /** The warm accent, for "now". */
    val ember: Color,
    /** Deleting an account, and nothing else. Never a day. */
    val danger: Color,
) {
    /** A soft wash of ink: what's picked, a notice. */
    val highlight: Color get() = text.copy(alpha = if (isDark) 0.08f else 0.05f)

    /** A step below the paper: fields, quiet buttons. */
    val sunken: Color get() = text.copy(alpha = if (isDark) 0.07f else 0.05f)
}

val LightThirtyColors = ThirtyColors(
    isDark = false,
    bg = Color(0xFFF4F4F2),
    surface = Color(0xFFFFFFFF),
    text = Color(0xFF111111),
    muted = Color(0xFF5E5E5B),
    faint = Color(0xFF8E8E8A),
    border = Color(0xFFE1E1DC),
    accent = Color(0xFF111111),
    accentText = Color(0xFFF4F4F2),
    ember = Color(0xFFE2401A),
    danger = Color(0xFFB3261E),
)

val DarkThirtyColors = ThirtyColors(
    isDark = true,
    bg = Color(0xFF0B0B0C),
    surface = Color(0xFF18181A),
    text = Color(0xFFF3F3F1),
    muted = Color(0xFFA4A4A0),
    faint = Color(0xFF6E6E72),
    border = Color(0xFF262628),
    accent = Color(0xFFF3F3F1),
    accentText = Color(0xFF0B0B0C),
    ember = Color(0xFFFF5A33),
    danger = Color(0xFFF2B8B5),
)

private val LocalThirtyColors = staticCompositionLocalOf { LightThirtyColors }

private fun ThirtyColors.asColorScheme(): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = accentText,
        primaryContainer = highlight,
        onPrimaryContainer = text,
        secondary = muted,
        onSecondary = bg,
        tertiary = ember,
        onTertiary = Color.White,
        background = bg,
        onBackground = text,
        surface = bg,
        onSurface = text,
        surfaceVariant = surface,
        onSurfaceVariant = muted,
        surfaceTint = Color.Transparent,
        surfaceBright = surface,
        surfaceDim = bg,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surface,
        inverseSurface = text,
        inverseOnSurface = bg,
        outline = border,
        outlineVariant = border,
        error = danger,
        onError = surface,
    )
}

/** Inter Tight, for everything the app says. Latin only: Japanese comes from the phone's own font. */
val InterTight = FontFamily(
    Font(R.font.inter_tight_200, FontWeight.ExtraLight),
    Font(R.font.inter_tight_300, FontWeight.Light),
    Font(R.font.inter_tight_400, FontWeight.Normal),
    Font(R.font.inter_tight_500, FontWeight.Medium),
    Font(R.font.inter_tight_600, FontWeight.SemiBold),
)

/** Newsreader, a reading serif, for the user's own words: the lines in the thread. */
val Newsreader = FontFamily(
    Font(R.font.newsreader_regular, FontWeight.Normal),
    Font(R.font.newsreader_italic, FontWeight.Normal, FontStyle.Italic),
)

private val trim = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private val base = TextStyle(fontFamily = InterTight, letterSpacing = 0.em, lineHeightStyle = trim)

/** The app's own type roles, beyond Material's scale. */
object ThirtyType {
    /** The one thing, large: "Call Lola". */
    val display = base.copy(fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.03).em)

    /** The time while a session runs: thin, wide, tabular. */
    val timer = base.copy(fontSize = 96.sp, lineHeight = 96.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = (-0.045).em, fontFeatureSettings = "tnum")

    /** A small label above what it names: "Today", "Again". */
    val eyebrow = base.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.005.em)

    /** Dates in the thread, times beside the hairline. */
    val meta = base.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum")

    /** The user's own words. */
    val words = TextStyle(fontFamily = Newsreader, fontSize = 18.sp, lineHeight = 25.sp, letterSpacing = (-0.005).em, lineHeightStyle = trim)
}

/** Material's scale in Inter Tight: medium weights, tight tracking for the large sizes. */
val ThirtyTypography = Typography(
    displaySmall = ThirtyType.display,
    headlineMedium = base.copy(fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.03).em),
    headlineSmall = base.copy(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.02).em),
    titleLarge = base.copy(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.015).em),
    titleMedium = base.copy(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.01).em),
    titleSmall = base.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = base.copy(fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = base.copy(fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = base.copy(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = base.copy(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = base.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelSmall = base.copy(fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

private val ThirtyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** The app's theme. [darkTheme] follows Settings › Appearance; by default, the phone. No dynamic colour: the app has its own. */
@Composable
fun ThirtyTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (darkTheme) DarkThirtyColors else LightThirtyColors
    CompositionLocalProvider(LocalThirtyColors provides colors) {
        MaterialTheme(colorScheme = colors.asColorScheme(), typography = ThirtyTypography, shapes = ThirtyShapes, content = content)
    }
}

/** The app's own colours, for what Material's roles don't name. */
object ThirtyTheme {
    val colors: ThirtyColors
        @Composable @ReadOnlyComposable
        get() = LocalThirtyColors.current
}
