package com.scanfi.app.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * ScanFi's own design language: warm paper, ink, and one clay accent.
 *
 * It is deliberately not the old app in new colours. The old app was a dark navy surface with outlined pill
 * buttons and a dense card list. This is a light, printed-page language: a paper canvas, near-black ink, a single
 * clay accent for the one action that matters on each screen, and shapes that are either a soft card or a full
 * pill - nothing outlined, nothing with a border standing in for hierarchy.
 */
@Immutable
data class ScanFiColors(
    /** The page the app is drawn on: warm paper, not white and not grey. */
    val canvas: Color,
    /** A card or sheet lifted off the paper. */
    val surface: Color,
    /** Ink: headings and body. */
    val ink: Color,
    /** Second-level text: dates, counts, hints. */
    val inkSoft: Color,
    /** The one action on the screen. */
    val accent: Color,
    val onAccent: Color,
    /** A wash of the accent, for selected states and quiet emphasis. */
    val accentWash: Color,
    /** A hairline: only where two surfaces of the same tone meet. */
    val hairline: Color,
    /** Something the person must fix before going on. */
    val warn: Color,
    val warnWash: Color,
)

val ScanFiPalette = ScanFiColors(
    canvas = Color(0xFFF6F1E8),
    surface = Color(0xFFFFFDF9),
    ink = Color(0xFF1B1815),
    inkSoft = Color(0xFF6E665C),
    accent = Color(0xFFB4471F),
    onAccent = Color(0xFFFFF8F4),
    accentWash = Color(0xFFF6E1D6),
    hairline = Color(0xFFE6DCCC),
    warn = Color(0xFF9A3412),
    warnWash = Color(0xFFFBE7DC),
)

val LocalScanFiColors = staticCompositionLocalOf { ScanFiPalette }

/** The design tokens a screen reaches for: spacing and the two shapes. */
@Immutable
data class ScanFiTokens(
    val gapXs: androidx.compose.ui.unit.Dp = 4.dp,
    val gapS: androidx.compose.ui.unit.Dp = 8.dp,
    val gapM: androidx.compose.ui.unit.Dp = 16.dp,
    val gapL: androidx.compose.ui.unit.Dp = 24.dp,
    val gapXl: androidx.compose.ui.unit.Dp = 36.dp,
    /** The margin the whole app keeps from the edge of the screen. */
    val margin: androidx.compose.ui.unit.Dp = 20.dp,
    /** Cards and sheets. */
    val card: Shape = RoundedCornerShape(22.dp),
    /** The one action on a screen, and anything else that should feel pressable rather than boxed. */
    val pill: Shape = RoundedCornerShape(percent = 50),
    val thumb: Shape = RoundedCornerShape(14.dp),
)

val LocalScanFiTokens = staticCompositionLocalOf { ScanFiTokens() }

private val ScanFiColorScheme = lightColorScheme(
    primary = ScanFiPalette.accent,
    onPrimary = ScanFiPalette.onAccent,
    primaryContainer = ScanFiPalette.accentWash,
    onPrimaryContainer = ScanFiPalette.ink,
    background = ScanFiPalette.canvas,
    onBackground = ScanFiPalette.ink,
    surface = ScanFiPalette.surface,
    onSurface = ScanFiPalette.ink,
    surfaceVariant = ScanFiPalette.canvas,
    onSurfaceVariant = ScanFiPalette.inkSoft,
    outline = ScanFiPalette.hairline,
    outlineVariant = ScanFiPalette.hairline,
    error = ScanFiPalette.warn,
    onError = ScanFiPalette.onAccent,
    errorContainer = ScanFiPalette.warnWash,
    onErrorContainer = ScanFiPalette.ink,
)

/**
 * One type scale, three sizes that carry everything: a display line for the one thing a screen is about, a title
 * for a row, and body text. Nothing smaller than 13 sp, because 11 sp was unreadable in Arabic on his phone.
 */
private val ScanFiTypography = Typography(
    displaySmall = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 23.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
)

private val ScanFiShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(percent = 50),
)

@Composable
fun ScanFiTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalScanFiColors provides ScanFiPalette,
        LocalScanFiTokens provides ScanFiTokens(),
    ) {
        MaterialTheme(
            colorScheme = ScanFiColorScheme,
            typography = ScanFiTypography,
            shapes = ScanFiShapes,
            content = content,
        )
    }
}

/** Shortcut so screens read `ScanFi.colors.accent` rather than a long provider call. */
object ScanFi {
    val colors: ScanFiColors
        @Composable get() = LocalScanFiColors.current
    val tokens: ScanFiTokens
        @Composable get() = LocalScanFiTokens.current
}
