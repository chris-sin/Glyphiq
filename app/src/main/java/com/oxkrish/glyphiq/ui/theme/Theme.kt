package com.oxkrish.glyphiq.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.ColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.app.Activity
import com.oxkrish.glyphiq.ui.AppSettings
import com.oxkrish.glyphiq.ui.LocalAppSettings
import com.oxkrish.glyphiq.ui.ThemeMode
import com.oxkrish.glyphiq.ui.TitleFont
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Nothing's design language on top of Material 3, so stock components restyle without custom
 * replacements:
 * - Dark (neutral greys, or pure black), Light, or following the system.
 * - The primary colour for actions: white on dark, black on light.
 * - Filled grey groups split by thin gaps, as in Nothing's Settings. Flat: no shadows, no tint.
 * - One red ([NothingRed]) used sparingly as a signal.
 * - Pill buttons and chips.
 * - Nothing's type (see [NothingFonts]), with the title face chosen in the app's Settings.
 */
val NothingRed = Color(0xFFD71921)

/** Text on dark pages, as in Nothing's Glyph app: a soft white, not pure white. */
private val OffWhite = Color(0xFFF2F2F2)

private fun nothingDark(pureBlack: Boolean): ColorScheme {
    // Dark greys with the slight cool cast of Nothing's own apps (Glyph app: page #181C1E, cards #2D3132).
    val bg = if (pureBlack) Color.Black else Color(0xFF181C1E)
    val group = if (pureBlack) Color(0xFF141414) else Color(0xFF2D3132)
    return darkColorScheme(
        primary = Color.White,
        onPrimary = Color.Black,
        primaryContainer = Color(0xFF3A3F40),
        onPrimaryContainer = Color.White,
        inversePrimary = Color.Black,
        secondary = Color(0xFFBDBDBD),
        onSecondary = Color.Black,
        secondaryContainer = Color(0xFF414647),
        onSecondaryContainer = Color.White,
        tertiary = NothingRed,
        onTertiary = Color.White,
        error = NothingRed,
        onError = Color.White,
        errorContainer = NothingRed,
        onErrorContainer = Color.White,
        background = bg,
        onBackground = OffWhite,
        surface = bg,
        onSurface = OffWhite,
        surfaceVariant = group,
        onSurfaceVariant = Color(0xFF929292), // the Glyph app's grey (labels, summaries)
        surfaceTint = Color.Transparent, // no tonal tint on "elevated" surfaces
        surfaceDim = bg,
        surfaceBright = Color(0xFF414647),
        surfaceContainerLowest = bg,
        surfaceContainerLow = group,
        surfaceContainer = group, // groups and cards
        surfaceContainerHigh = if (pureBlack) Color(0xFF1C1C1C) else Color(0xFF34393A), // sheets, menus
        surfaceContainerHighest = if (pureBlack) Color(0xFF242424) else Color(0xFF3E4344), // text fields
        inverseSurface = Color(0xFFEDEDED), // snackbars: light pill on dark
        inverseOnSurface = Color.Black,
        outline = Color(0xFF5A5A5A),
        outlineVariant = Color(0xFF333333),
        scrim = Color.Black,
    )
}

private val NothingLight = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE2E2E2),
    onPrimaryContainer = Color.Black,
    inversePrimary = Color.White,
    secondary = Color(0xFF505050),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDADADA),
    onSecondaryContainer = Color.Black,
    tertiary = NothingRed,
    onTertiary = Color.White,
    error = NothingRed,
    onError = Color.White,
    errorContainer = NothingRed,
    onErrorContainer = Color.White,
    background = Color(0xFFF2F2F2),
    onBackground = Color.Black,
    surface = Color(0xFFF2F2F2),
    onSurface = Color.Black,
    surfaceVariant = Color.White,
    onSurfaceVariant = Color(0xFF6A6A6A),
    surfaceTint = Color.Transparent,
    surfaceDim = Color(0xFFE6E6E6),
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF8F8F8),
    surfaceContainerHighest = Color(0xFFEAEAEA),
    inverseSurface = Color(0xFF1C1C1C),
    inverseOnSurface = Color.White,
    outline = Color(0xFFB0B0B0),
    outlineVariant = Color(0xFFDDDDDD),
    scrim = Color.Black,
)

private val Pill = RoundedCornerShape(percent = 50)

private val NothingShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp), // text fields, menus
    small = Pill, // chips, segmented buttons
    medium = RoundedCornerShape(20.dp), // cards
    large = RoundedCornerShape(24.dp), // groups
    extraLarge = RoundedCornerShape(28.dp), // dialogs, sheets
)

private fun style(family: FontFamily, size: Int, line: Int, spacing: TextUnit = 0.sp) =
    TextStyle(fontFamily = family, fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing)

/**
 * As in Nothing's Glyph app: [title] (NType 82 Regular by default, "Classic") for display and screen titles,
 * the system sans (Roboto on Nothing OS) for everything you read, Lettera Mono for small labels and numbers.
 */
private fun nothingTypography(title: FontFamily) = Typography(
    displayLarge = style(title, 57, 60),
    displayMedium = style(title, 45, 50),
    displaySmall = style(title, 32, 38),
    headlineLarge = style(title, 32, 38),
    headlineMedium = style(title, 28, 34),
    headlineSmall = style(title, 24, 30),
    titleLarge = style(title, 22, 28, 0.02.em),
    titleMedium = style(Reading, 16, 22),
    titleSmall = style(Reading, 14, 19, 0.01.em),
    bodyLarge = style(Reading, 15, 22),
    bodyMedium = style(Reading, 13, 18),
    bodySmall = style(Reading, 12, 16),
    labelLarge = style(Reading, 14, 20, 0.01.em), // buttons
    labelMedium = style(NothingFonts.mono, 12, 16, 0.02.em),
    labelSmall = style(NothingFonts.mono, 11, 14, 0.03.em),
)

/** Reading text: the system sans, as Nothing's own apps use. */
private val Reading = FontFamily.SansSerif

private val typographies = HashMap<TitleFont, Typography>()

fun titleFamily(font: TitleFont): FontFamily = when (font) {
    TitleFont.DOT -> NothingFonts.dot
    TitleFont.DOT_LIGHT -> NothingFonts.dotLight
    TitleFont.HEADLINE -> NothingFonts.text // NType 82 Regular: the light serif of Nothing's Glyph app
}

/** Whether the app is dark: the theme chosen in Settings, or the system's. */
@Composable
fun AppSettings.isDark(): Boolean = when (theme) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun GlyphiqTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = settings.isDark()
    val colors = if (dark) nothingDark(settings.pureBlack) else NothingLight
    val typography = typographies.getOrPut(settings.titleFont) { nothingTypography(titleFamily(settings.titleFont)) }
    // Status and navigation bar icons follow the theme, not the system.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    CompositionLocalProvider(LocalAppSettings provides settings) {
        MaterialTheme(colorScheme = colors, shapes = NothingShapes, typography = typography, content = content)
    }
}
