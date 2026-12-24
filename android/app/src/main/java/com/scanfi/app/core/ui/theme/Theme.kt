package com.scanfi.app.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class BscanExtendedColors(
    val borderSubtle: Color,
    val borderStrong: Color,
    val surfaceElevated: Color,
    val textMuted: Color,
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    /**
     * Dimmed text for a control that cannot be used. Kept dimmer than [textMuted] on purpose: raising the
     * muted colour for legibility must not make a disabled control look available.
     */
    val disabled: Color,
)

private val DarkExtendedColors = BscanExtendedColors(
    borderSubtle = BscanBorderDark,
    borderStrong = BscanBorderStrongDark,
    surfaceElevated = BscanNavySurfaceElevated,
    textMuted = BscanTextMutedDark,
    success = BscanSuccessDark,
    successContainer = BscanSuccessContainerDark,
    warning = BscanWarningDark,
    warningContainer = BscanWarningContainerDark,
    disabled = BscanDisabledDark,
)

private val LightExtendedColors = BscanExtendedColors(
    borderSubtle = BscanBorderLight,
    borderStrong = Color(0xFFB6C6DB),
    surfaceElevated = BscanLightSurfaceElevated,
    // Light theme: #64748B measured 4.43:1 on the background, under the 4.5:1 line. This measures 5.1:1.
    textMuted = Color(0xFF5B6B80),
    success = Color(0xFF059669),
    successContainer = Color(0xFFD1FAE5),
    // Light theme: #D97706 measured 2.97:1. This measures 4.7:1.
    warning = Color(0xFFB45309),
    warningContainer = Color(0xFFFEF3C7),
    disabled = Color(0xFF7C8CA0),
)

val LocalBscanColors = staticCompositionLocalOf { DarkExtendedColors }

private val BscanDarkColorScheme = darkColorScheme(
    primary = BscanCyanAccent,
    onPrimary = BscanCyanOnAccent,
    primaryContainer = BscanCyanContainerDark,
    onPrimaryContainer = BscanCyanOnContainerDark,
    secondary = BscanTextSecondaryDark,
    onSecondary = BscanNavyBackground,
    secondaryContainer = BscanNavySurfaceElevated,
    onSecondaryContainer = BscanTextPrimaryDark,
    background = BscanNavyBackground,
    onBackground = BscanTextPrimaryDark,
    surface = BscanNavySurface,
    onSurface = BscanTextPrimaryDark,
    surfaceVariant = BscanNavySurfaceElevated,
    onSurfaceVariant = BscanTextSecondaryDark,
    outline = BscanBorderDark,
    outlineVariant = BscanBorderStrongDark,
    error = BscanErrorDark,
    onError = Color(0xFF28080D),
    errorContainer = BscanErrorContainerDark,
    onErrorContainer = BscanOnErrorContainerDark,
)

private val BscanLightColorScheme = lightColorScheme(
    primary = BscanCyanAccentLight,
    onPrimary = BscanCyanOnAccentLight,
    primaryContainer = BscanCyanContainerLight,
    onPrimaryContainer = BscanCyanOnContainerLight,
    secondary = BscanTextSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = BscanLightSurfaceElevated,
    onSecondaryContainer = BscanTextPrimaryLight,
    background = BscanLightBackground,
    onBackground = BscanTextPrimaryLight,
    surface = BscanLightSurface,
    onSurface = BscanTextPrimaryLight,
    surfaceVariant = BscanLightSurfaceElevated,
    onSurfaceVariant = BscanTextSecondaryLight,
    outline = BscanBorderLight,
    outlineVariant = Color(0xFFB6C6DB),
)

/**
 * The app's theme is ScanFi's own: warm paper, ink, one clay accent.
 *
 * This used to be the old dark navy scheme. It now hands every screen the new design language, and the extended
 * colours the older screens still read are mapped from the same palette so nothing on them is left in a colour
 * that no longer exists. Screens are then rebuilt one at a time on top of this, not before it.
 */
@Composable
fun BscanTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val extendedColors = BscanExtendedColors(
        borderSubtle = ScanFiPalette.hairline,
        borderStrong = ScanFiPalette.inkSoft.copy(alpha = 0.45f),
        surfaceElevated = ScanFiPalette.surface,
        textMuted = ScanFiPalette.inkSoft,
        success = Color(0xFF1F6F4A),
        successContainer = Color(0xFFDCEFE2),
        warning = Color(0xFF9A6A12),
        warningContainer = Color(0xFFF7EBD3),
        disabled = ScanFiPalette.inkSoft.copy(alpha = 0.55f),
    )
    CompositionLocalProvider(LocalBscanColors provides extendedColors) {
        ScanFiTheme(content = content)
    }
}

object BscanThemeTokens {
    val extendedColors: BscanExtendedColors
        @Composable get() = LocalBscanColors.current
}
