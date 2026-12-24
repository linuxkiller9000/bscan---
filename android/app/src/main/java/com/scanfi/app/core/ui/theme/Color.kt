package com.scanfi.app.core.ui.theme

import androidx.compose.ui.graphics.Color

val BscanNavyBackground = Color(0xFF0B1220)
val BscanNavySurface = Color(0xFF121D2D)
val BscanNavySurfaceElevated = Color(0xFF18263B)
val BscanNavySurfaceSubtle = Color(0xFF0E1726)
val BscanBorderDark = Color(0xFF223149)
val BscanBorderStrongDark = Color(0xFF314666)

val BscanCyanAccent = Color(0xFF38BDF8)
val BscanCyanOnAccent = Color(0xFF04131E)
val BscanCyanContainerDark = Color(0xFF102A3E)
val BscanCyanOnContainerDark = Color(0xFFBAE6FD)

val BscanTextPrimaryDark = Color(0xFFF1F5F9)
val BscanTextSecondaryDark = Color(0xFF94A3B8)
/**
 * Muted text (dates, hints). Was #64748B, which measured 3.2:1 on the elevated surface and 3.9:1 on the
 * background - below the 4.5:1 needed for small text. This measures 4.9:1 on the elevated surface, 6.1:1 on
 * the background.
 */
val BscanTextMutedDark = Color(0xFF8394AB)

/** Dimmed text for a control that cannot be used. Deliberately dimmer than the muted colour above. */
val BscanDisabledDark = Color(0xFF64748B)

val BscanErrorDark = Color(0xFFF87171)
val BscanErrorContainerDark = Color(0xFF351820)
val BscanOnErrorContainerDark = Color(0xFFFECACA)

val BscanSuccessDark = Color(0xFF34D399)
val BscanSuccessContainerDark = Color(0xFF112B24)

val BscanWarningDark = Color(0xFFFBBF24)
val BscanWarningContainerDark = Color(0xFF2E2414)

val BscanLightBackground = Color(0xFFF5F7FA)
val BscanLightSurface = Color(0xFFFFFFFF)
val BscanLightSurfaceElevated = Color(0xFFEEF2F7)
val BscanBorderLight = Color(0xFFD5DFEC)

/**
 * Light theme accent used as text. Was #0284C7, which measured 3.8:1 on the light background - below 4.5:1.
 * This measures 5.5:1. The dark theme's accent was already 8.7:1.
 */
val BscanCyanAccentLight = Color(0xFF0369A1)
val BscanCyanOnAccentLight = Color(0xFFFFFFFF)
val BscanCyanContainerLight = Color(0xFFE0F2FE)
val BscanCyanOnContainerLight = Color(0xFF0C4A6E)

val BscanTextPrimaryLight = Color(0xFF0F172A)
val BscanTextSecondaryLight = Color(0xFF475569)
