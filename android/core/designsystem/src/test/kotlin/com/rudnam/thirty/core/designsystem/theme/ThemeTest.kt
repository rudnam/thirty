package com.rudnam.thirty.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ink on paper stays readable in both themes: WCAG contrast of each ink
 * against the paper and the sheet it sits on.
 */
class ThemeTest {
    private fun contrast(a: Color, b: Color): Double {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun check(c: ThirtyColors) {
        for (ground in listOf(c.bg, c.surface)) {
            assertTrue("text", contrast(c.text, ground) >= 12.0)
            assertTrue("muted", contrast(c.muted, ground) >= 4.5)
            // Faint ink is for dates and dots, large enough to read, never for sentences.
            assertTrue("faint", contrast(c.faint, ground) >= 2.8)
        }
        assertTrue("button", contrast(c.accentText, c.accent) >= 12.0)
        assertTrue("ember", contrast(c.ember, c.bg) >= 3.0)
    }

    @Test
    fun `light inks are readable`() = check(LightThirtyColors)

    @Test
    fun `dark inks are readable`() = check(DarkThirtyColors)
}
