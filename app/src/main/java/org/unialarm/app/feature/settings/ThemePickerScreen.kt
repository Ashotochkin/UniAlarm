package org.unialarm.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import org.unialarm.app.R
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.data.settings.Appearance
import org.unialarm.app.data.settings.AppearanceMode
import org.unialarm.app.data.settings.AppearancePalette
import org.unialarm.app.theme.UniAlarmTheme

@Composable
internal fun AppearanceOptions(services: UniAlarmApplication, chooseTheme: () -> Unit) {
    val appearance by services.appearance.appearance.collectAsStateWithLifecycle(Appearance())
    val scope = rememberCoroutineScope()
    Text(stringResource(R.string.appearance_title), style = MaterialTheme.typography.titleMedium)
    Button(onClick = chooseTheme) { Text(stringResource(R.string.appearance_choose)) }
    Text(stringResource(R.string.appearance_favorites), style = MaterialTheme.typography.titleSmall)
    if (appearance.favorites.isEmpty()) Text(stringResource(R.string.appearance_no_favorites))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        appearance.favorites.sorted().forEach { palette ->
            FilterChip(appearance.palette == palette, {
                scope.launch { services.appearance.save(appearance.copy(palette = palette)) }
            }, label = { Text(stringResource(palette.label)) })
        }
    }
}

@Composable
internal fun ThemePickerScreen(appearance: Appearance, close: () -> Unit, confirm: (Appearance) -> Unit) {
    var palette by rememberSaveable(appearance.palette) { mutableStateOf(appearance.palette) }
    var mode by rememberSaveable(appearance.mode) { mutableStateOf(appearance.mode) }
    var dynamic by rememberSaveable(appearance.dynamic) { mutableStateOf(appearance.dynamic) }
    var favorites by rememberSaveable(appearance.favorites) { mutableStateOf(appearance.favorites.map(AppearancePalette::name)) }
    val draft = Appearance(mode, dynamic, palette, AppearancePalette.entries.filter { it.name in favorites }.toSet())
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.appearance_choose), style = MaterialTheme.typography.headlineSmall)
        ThemePreview(draft)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AppearanceMode.entries.forEach { available ->
                val label = when (available) {
                    AppearanceMode.SYSTEM -> R.string.appearance_system
                    AppearanceMode.LIGHT -> R.string.appearance_light
                    AppearanceMode.DARK -> R.string.appearance_dark
                }
                FilterChip(mode == available, { mode = available }, label = { Text(stringResource(label)) })
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 31 && palette == AppearancePalette.CLASSIC) {
            FilterChip(dynamic, { dynamic = !dynamic }, label = { Text(stringResource(R.string.appearance_dynamic)) })
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(AppearancePalette.entries, key = AppearancePalette::name) { option ->
                val pinned = option.name in favorites
                PaletteRow(option, palette == option, pinned, { palette = option }) {
                    favorites = if (pinned) favorites - option.name else favorites + option.name
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = close) { Text(stringResource(R.string.action_cancel)) }
            Button(onClick = { confirm(draft) }, enabled = draft != appearance) { Text(stringResource(R.string.action_confirm)) }
        }
    }
}

@Composable
private fun ThemePreview(appearance: Appearance) {
    UniAlarmTheme(appearance) {
        val colors = MaterialTheme.colorScheme
        Surface(Modifier.fillMaxWidth().testTag("theme-preview"), shape = MaterialTheme.shapes.large,
            color = colors.background, contentColor = colors.onBackground, tonalElevation = 1.dp) {
            Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.primary,
                    contentColor = colors.onPrimary) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                        Text(stringResource(R.string.home_tomorrow), style = MaterialTheme.typography.labelLarge)
                        Text("08:30", style = MaterialTheme.typography.headlineSmall)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow,
                        contentColor = colors.onSurface) {
                        Text(stringResource(R.string.schedule_lesson_slot, 1, "08:30–10:05"), Modifier.padding(9.dp),
                            style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Surface(shape = CircleShape, color = colors.secondary, contentColor = colors.onSecondary) {
                        Text(stringResource(R.string.nav_schedule), Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun PaletteRow(palette: AppearancePalette, selected: Boolean, pinned: Boolean, select: () -> Unit, pin: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val swatches = paletteColorsForRow(palette)
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainerLow,
        contentColor = if (selected) colors.onSecondaryContainer else colors.onSurface) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).selectable(selected, role = Role.RadioButton, onClick = select)
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                SwatchPreview(swatches.first, swatches.second)
                Column {
                    Text(stringResource(palette.label), style = MaterialTheme.typography.bodyLarge)
                    if (palette == AppearancePalette.CLASSIC) {
                        Text(stringResource(R.string.palette_classic_hint), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            val label = stringResource(if (pinned) R.string.appearance_unpin else R.string.appearance_pin, stringResource(palette.label))
            IconToggleButton(pinned, { pin() }, Modifier.semantics { contentDescription = label }) {
                Text(if (pinned) "★" else "☆", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { hideFromAccessibility() })
            }
        }
    }
}

@Composable
private fun SwatchPreview(first: Color, second: Color) {
    Row {
        Surface(shape = CircleShape, color = first) { Box(Modifier.padding(6.dp)) }
        Surface(shape = CircleShape, color = second) { Box(Modifier.padding(6.dp)) }
    }
}

private fun paletteColorsForRow(palette: AppearancePalette) =
    Color(0xFF000000L or palette.light.primary.toLong()) to Color(0xFF000000L or palette.light.accent.toLong())
