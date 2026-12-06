package org.unialarm.app.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.darkColorScheme
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.unialarm.app.data.settings.AppearancePalette

class PaletteContrastTest {
    @Test
    fun textAndActionColorsReachContrastTargetInEveryPalette() {
        assertEquals(34, AppearancePalette.entries.size)
        assertEquals(0x10B981, AppearancePalette.CLASSIC.light.accent)
        for (palette in AppearancePalette.entries) for (dark in listOf(false, true)) {
            val colors = paletteColors(palette, dark)
            val pairs = listOf(
                colors.onSurface to colors.surfaceContainerLow,
                colors.onSurfaceVariant to colors.surfaceContainerLow,
                colors.primary to colors.surfaceContainerLow,
                colors.onPrimary to colors.primary,
                colors.onPrimaryContainer to colors.primaryContainer,
                colors.onSecondaryContainer to colors.secondaryContainer,
                colors.onTertiaryContainer to colors.tertiaryContainer,
            )
            pairs.forEach { (text, background) ->
                val ratio = contrast(text, background)
                assertTrue("$palette dark=$dark contrast=$ratio for $text on $background", ratio >= 4.5f)
            }
        }
    }

    private fun contrast(first: Color, second: Color): Float {
        val a = first.luminance()
        val b = second.luminance()
        return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
    }

    @Test
    fun everyDarkPaletteAndDynamicColorsUsePureBlackOnlyForTheBase() {
        for (palette in AppearancePalette.entries) {
            val colors = paletteColors(palette, dark = true)
            assertEquals(Color.Black, colors.background)
            assertEquals(Color.Black, colors.surface)
            assertEquals(Color.Black, colors.surfaceContainerLowest)
            assertTrue(colors.surfaceContainerLow != Color.Black)
        }
        val dynamic = darkColorScheme(surface = Color.DarkGray, surfaceContainerLow = Color.Gray)
        assertEquals(Color.Black, dynamic.withBlackBackground().background)
        assertEquals(Color.Gray, dynamic.withBlackBackground().surfaceContainerLow)
    }
}
