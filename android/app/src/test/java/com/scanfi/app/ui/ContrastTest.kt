package com.scanfi.app.ui

import androidx.compose.ui.graphics.Color
import com.scanfi.app.core.ui.theme.BscanCyanAccent
import com.scanfi.app.core.ui.theme.BscanCyanAccentLight
import com.scanfi.app.core.ui.theme.BscanErrorDark
import com.scanfi.app.core.ui.theme.BscanLightBackground
import com.scanfi.app.core.ui.theme.BscanNavyBackground
import com.scanfi.app.core.ui.theme.BscanNavySurfaceElevated
import com.scanfi.app.core.ui.theme.BscanTextMutedDark
import com.scanfi.app.core.ui.theme.BscanTextPrimaryDark
import com.scanfi.app.core.ui.theme.BscanTextPrimaryLight
import com.scanfi.app.core.ui.theme.BscanTextSecondaryDark
import com.scanfi.app.core.ui.theme.BscanTextSecondaryLight
import com.scanfi.app.core.ui.theme.BscanWarningDark
import com.scanfi.app.core.ui.theme.BscanDisabledDark
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Text has to be readable in daylight, not just on the machine that rendered it. Every colour used as text on a
 * background the app actually uses is checked against WCAG AA for small text, 4.5:1.
 *
 * The tokens that failed this the first time it was run were the muted text (3.2:1 on the elevated surface), the
 * light theme's accent (3.8:1) and its warning colour (3.0:1); they were raised rather than the test relaxed.
 */
class ContrastTest {

    private fun luminance(color: Color): Double {
        fun channel(c: Float): Double {
            val v = c.toDouble()
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) + 0.7152 * channel(color.green) + 0.0722 * channel(color.blue)
    }

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun assertReadable(name: String, text: Color, background: Color) {
        val r = ratio(text, background)
        assertTrue("$name measures %.2f:1, below the 4.5:1 needed for small text".format(r), r >= 4.5)
    }

    @Test
    fun everyTextColourIsReadableOnTheSurfacesItIsUsedOn() {
        listOf(
            "onBackground" to BscanTextPrimaryDark,
            "secondary" to BscanTextSecondaryDark,
            "muted" to BscanTextMutedDark,
            "accent" to BscanCyanAccent,
            "error" to BscanErrorDark,
            "warning" to BscanWarningDark,
        ).forEach { (name, colour) ->
            assertReadable("$name on background", colour, BscanNavyBackground)
            assertReadable("$name on elevated surface", colour, BscanNavySurfaceElevated)
        }
    }

    @Test
    fun aDisabledControlStaysVisiblyDimmerThanALabel() {
        // Disabled controls are exempt from the 4.5:1 rule, but they must still look disabled: raising the
        // muted colour for legibility must not have made a disabled control read as available.
        val darkMuted = ratio(BscanTextMutedDark, BscanNavyBackground)
        val darkDisabled = ratio(BscanDisabledDark, BscanNavyBackground)
        assertTrue(
            "disabled (%.2f:1) must stay dimmer than muted text (%.2f:1)".format(darkDisabled, darkMuted),
            darkDisabled < darkMuted,
        )
        assertTrue("but still visible at all", darkDisabled >= 3.0)
    }

    @Test
    fun theLightThemeIsReadableToo() {
        assertReadable("onBackground", BscanTextPrimaryLight, BscanLightBackground)
        assertReadable("secondary", BscanTextSecondaryLight, BscanLightBackground)
        assertReadable("accent", BscanCyanAccentLight, BscanLightBackground)
    }
}
