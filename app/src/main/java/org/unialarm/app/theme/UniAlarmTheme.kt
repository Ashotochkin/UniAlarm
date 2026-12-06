package org.unialarm.app.theme

import android.os.Build
import android.view.Window
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.core.view.WindowCompat
import org.unialarm.app.data.settings.Appearance
import org.unialarm.app.data.settings.AppearanceMode
import org.unialarm.app.data.settings.AppearancePalette
import org.unialarm.app.core.designsystem.LocalAppearancePalette

internal fun paletteColors(palette: AppearancePalette, dark: Boolean): ColorScheme {
    val swatches = if (dark) palette.dark else palette.light
    val background = if (dark) Color.Black else opaque(swatches.background)
    val surface = opaque(swatches.surface)
    val brand = opaque(swatches.primary)
    val accent = opaque(swatches.accent)
    val ink = opaque(swatches.text)
    val primary = readableOn(readableOn(brand, background), surface)
    val muted = readableOn(lerp(ink, surface, 0.22f), surface)
    val selected = lerp(surface, accent, if (dark) 0.27f else 0.25f)
    val highlighted = lerp(surface, if (palette == AppearancePalette.CLASSIC) accent else brand, 0.16f)
    val tertiaryContainer = lerp(surface, ink, 0.09f)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = strongestInk(primary),
        primaryContainer = highlighted,
        onPrimaryContainer = readableOn(ink, highlighted),
        secondary = readableOn(accent, surface),
        onSecondary = strongestInk(readableOn(accent, surface)),
        secondaryContainer = selected,
        onSecondaryContainer = readableOn(ink, selected),
        tertiary = readableOn(accent, background),
        onTertiary = strongestInk(readableOn(accent, background)),
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = readableOn(ink, tertiaryContainer),
        background = background,
        onBackground = readableOn(ink, background),
        surface = background,
        onSurface = readableOn(readableOn(ink, background), surface),
        onSurfaceVariant = muted,
        surfaceVariant = surface,
        outline = readableOn(lerp(ink, surface, 0.47f), surface, target = 3.05f),
        outlineVariant = lerp(surface, ink, 0.20f),
        surfaceTint = brand,
        surfaceContainerLowest = background,
        surfaceContainerLow = surface,
        surfaceContainer = lerp(background, surface, 0.65f),
        surfaceContainerHigh = lerp(surface, ink, 0.06f),
        surfaceContainerHighest = lerp(surface, ink, 0.12f),
    )
}

internal fun ColorScheme.withBlackBackground(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    onBackground = readableOn(onBackground, Color.Black),
)

private fun opaque(rgb: Int) = Color(0xFF000000L or rgb.toLong())

private fun ratio(first: Color, second: Color): Float {
    val a = first.luminance()
    val b = second.luminance()
    return (maxOf(a, b) + 0.05f) / (minOf(a, b) + 0.05f)
}

private fun strongestInk(background: Color) =
    if (ratio(Color.Black, background) >= ratio(Color.White, background)) Color.Black else Color.White

private fun readableOn(color: Color, background: Color, target: Float = 4.55f): Color {
    if (ratio(color, background) >= target) return color
    val ink = strongestInk(background)
    var low = 0f
    var high = 1f
    repeat(10) {
        val fraction = (low + high) / 2f
        if (ratio(lerp(color, ink, fraction), background) >= target) high = fraction else low = fraction
    }
    return lerp(color, ink, high)
}

@Composable
internal fun UniAlarmTheme(appearance: Appearance = Appearance(), window: Window? = null, content: @Composable () -> Unit) {
    val dark = when (appearance.mode) {
        AppearanceMode.SYSTEM -> isSystemInDarkTheme()
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
    }
    val context = LocalContext.current
    SideEffect {
        if (window != null) {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    val colors = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && appearance.dynamic && appearance.palette == AppearancePalette.CLASSIC) {
        if (dark) dynamicDarkColorScheme(context).withBlackBackground() else dynamicLightColorScheme(context)
    } else remember(appearance.palette, dark) { paletteColors(appearance.palette, dark) }
    CompositionLocalProvider(LocalAppearancePalette provides appearance.palette) {
        MaterialTheme(
            colorScheme = colors,
            shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp)),
            content = content,
        )
    }
}
