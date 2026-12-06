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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.core.view.WindowCompat
import org.unialarm.app.data.settings.Appearance
import org.unialarm.app.data.settings.AppearanceMode
import org.unialarm.app.data.settings.AppearancePalette
import org.unialarm.app.core.designsystem.LocalAppearancePalette

private val lightColors = lightColorScheme(
    primary = Color(0xFF245DAA),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE9FF),
    onPrimaryContainer = Color(0xFF0D315B),
    background = Color(0xFFF9FAFE),
    surface = Color(0xFFF9FAFE),
    surfaceContainerLow = Color(0xFFF0F4FD),
    secondaryContainer = Color(0xFFDCE8FE),
    onSecondaryContainer = Color(0xFF193254),
)

private val darkColors = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    onPrimary = Color(0xFF122F55),
    primaryContainer = Color(0xFF223E65),
    onPrimaryContainer = Color(0xFFE2EDFF),
    background = Color(0xFF111827),
    surface = Color(0xFF111827),
    surfaceContainerLow = Color(0xFF1A2334),
    secondaryContainer = Color(0xFF303F5A),
    onSecondaryContainer = Color(0xFFDCE8FE),
)

private val winterLight = lightColors.copy(
    primary = Color(0xFF00596B), primaryContainer = Color(0xFFC9EEF4), onPrimaryContainer = Color(0xFF113E49),
    background = Color(0xFFF4FAFD), surface = Color(0xFFF4FAFD), surfaceContainerLow = Color(0xFFE5F0F7),
    secondaryContainer = Color(0xFFDDE7FA), onSecondaryContainer = Color(0xFF25375D),
    tertiary = Color(0xFF51448C), tertiaryContainer = Color(0xFFE8E1FE), onTertiaryContainer = Color(0xFF332363),
)
private val winterDark = darkColors.copy(
    primary = Color(0xFF9DE5EE), onPrimary = Color(0xFF103942),
    primaryContainer = Color(0xFF164856), onPrimaryContainer = Color(0xFFD0F6FA),
    background = Color(0xFF0D1923), surface = Color(0xFF0D1923), surfaceContainerLow = Color(0xFF172936),
    secondaryContainer = Color(0xFF2C415E), onSecondaryContainer = Color(0xFFE2ECFF),
    tertiary = Color(0xFFCFBDFF), tertiaryContainer = Color(0xFF42376B), onTertiaryContainer = Color(0xFFEFE6FF),
)
private val newYearLight = lightColors.copy(
    primary = Color(0xFF185945), primaryContainer = Color(0xFFCFEAD9), onPrimaryContainer = Color(0xFF183D32),
    background = Color(0xFFFFF8EE), surface = Color(0xFFFFF8EE), surfaceContainerLow = Color(0xFFF5ECE2),
    secondaryContainer = Color(0xFFF8DDE0), onSecondaryContainer = Color(0xFF642C3A),
    tertiary = Color(0xFF765222), tertiaryContainer = Color(0xFFF7E4B6), onTertiaryContainer = Color(0xFF533812),
)
private val newYearDark = darkColors.copy(
    primary = Color(0xFFA1DEC0), onPrimary = Color(0xFF133C31),
    primaryContainer = Color(0xFF1E4A3C), onPrimaryContainer = Color(0xFFDBF5E6),
    background = Color(0xFF131D19), surface = Color(0xFF131D19), surfaceContainerLow = Color(0xFF202C26),
    secondaryContainer = Color(0xFF5C3039), onSecondaryContainer = Color(0xFFFFDFE4),
    tertiary = Color(0xFFF0CB8B), tertiaryContainer = Color(0xFF533F23), onTertiaryContainer = Color(0xFFFFE9C0),
)

internal fun paletteColors(palette: AppearancePalette, dark: Boolean): ColorScheme = when (palette) {
    AppearancePalette.CLASSIC -> if (dark) darkColors else lightColors
    AppearancePalette.WINTER -> if (dark) winterDark else winterLight
    AppearancePalette.NEW_YEAR -> if (dark) newYearDark else newYearLight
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
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else paletteColors(appearance.palette, dark)
    CompositionLocalProvider(LocalAppearancePalette provides appearance.palette) {
        MaterialTheme(
            colorScheme = colors,
            shapes = Shapes(medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(22.dp), extraLarge = RoundedCornerShape(28.dp)),
            content = content,
        )
    }
}
