package org.unialarm.app.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import org.unialarm.app.data.settings.Appearance
import org.unialarm.app.data.settings.AppearanceMode

private val lightColors = lightColorScheme(
    primary = Color(0xFF245DAA),
    background = Color(0xFFF9FAFE),
    surface = Color(0xFFF9FAFE),
    surfaceContainerLow = Color(0xFFF0F4FD),
    secondaryContainer = Color(0xFFDCE8FE),
    onSecondaryContainer = Color(0xFF193254),
)

private val darkColors = darkColorScheme(
    primary = Color(0xFFA8C7FA),
    background = Color(0xFF111827),
    surface = Color(0xFF111827),
    surfaceContainerLow = Color(0xFF1A2334),
    secondaryContainer = Color(0xFF303F5A),
    onSecondaryContainer = Color(0xFFDCE8FE),
)

@Composable
internal fun UniAlarmTheme(appearance: Appearance = Appearance(), content: @Composable () -> Unit) {
    val dark = when (appearance.mode) {
        AppearanceMode.SYSTEM -> isSystemInDarkTheme()
        AppearanceMode.LIGHT -> false
        AppearanceMode.DARK -> true
    }
    val context = LocalContext.current
    val colors = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && appearance.dynamic) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) darkColors else lightColors
    MaterialTheme(
        colorScheme = colors,
        content = content,
    )
}
