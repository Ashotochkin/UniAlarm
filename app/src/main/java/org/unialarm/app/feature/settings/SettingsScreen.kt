package org.unialarm.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.unialarm.app.R
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.domain.alarm.AlarmBackend
import org.unialarm.app.domain.alarm.AutomationOptions
import org.unialarm.app.data.settings.Appearance
import org.unialarm.app.data.settings.AppearanceMode
import org.unialarm.app.data.settings.AppearancePalette
import org.unialarm.app.core.designsystem.ContentCard
import org.unialarm.app.platform.sync.SyncWork
import java.time.LocalTime

@Composable
internal fun SettingsScreen(services: UniAlarmApplication) {
    val saved by services.automation.options.collectAsStateWithLifecycle(AutomationOptions())
    val scope = rememberCoroutineScope()
    var enable by remember(saved) { mutableStateOf(saved.enabled) }
    var primary by remember(saved) { mutableStateOf(saved.primaryBackend) }
    var reserve by remember(saved) { mutableStateOf(saved.reserveMinutes?.toString().orEmpty()) }
    var fallback by remember(saved) { mutableStateOf(saved.fallbackTime?.toString().orEmpty()) }
    var checkTimes by remember(saved) { mutableStateOf(saved.checkTimes.joinToString(", ")) }
    val reserveMinutes = reserve.trim().toLongOrNull()?.takeIf { it in 1..120 }
    val fallbackTime = runCatching { LocalTime.parse(fallback.trim()) }.getOrNull()
    val times = parseCheckTimes(checkTimes)
    val valid = (reserve.isBlank() || reserveMinutes != null) && (fallback.isBlank() || fallbackTime != null) && times != null
    val options = AutomationOptions(enable, primary, reserveMinutes, fallbackTime, times ?: saved.checkTimes)

    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.displaySmall) }
        item {
            ContentCard(emphasized = true) {
                Text(stringResource(R.string.settings_status))
                FilterChip(enable, { enable = !enable }, label = { Text(stringResource(R.string.settings_automation)) })
            }
        }
        item {
            ContentCard {
                Text(stringResource(R.string.settings_backend), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(primary == AlarmBackend.NATIVE, { primary = AlarmBackend.NATIVE }, label = { Text(stringResource(R.string.native_alarm_title)) })
                    FilterChip(primary == AlarmBackend.SYSTEM_CLOCK, { primary = AlarmBackend.SYSTEM_CLOCK }, label = { Text(stringResource(R.string.clock_title)) })
                }
                Text(stringResource(R.string.settings_existing_clocks))
                OutlinedTextField(
                    reserve, { reserve = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.settings_reserve)) },
                    supportingText = { Text(stringResource(R.string.settings_reserve_help)) },
                    isError = reserve.isNotBlank() && reserveMinutes == null,
                )
            }
        }
        item {
            ContentCard {
                Text(stringResource(R.string.settings_check_title), style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    checkTimes, { checkTimes = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.settings_check_times)) },
                    supportingText = { Text(stringResource(R.string.settings_check_help)) },
                    isError = times == null,
                )
                Text(stringResource(R.string.settings_check_fallback))
                OutlinedTextField(
                    fallback, { fallback = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.settings_fallback)) },
                    supportingText = { Text(stringResource(R.string.settings_fallback_help)) },
                    isError = fallback.isNotBlank() && fallbackTime == null,
                )
            }
        }
        item {
            Button(onClick = {
                scope.launch {
                    services.automation.save(options)
                    if (options.primaryBackend != saved.primaryBackend || options.usesNative != saved.usesNative) {
                        services.nativeAlarms.cancelAutomatic()
                    }
                    SyncWork.configure(services, options.enabled, replacePlanned = options.copy(fallbackTime = saved.fallbackTime) != saved)
                }
            }, enabled = valid && options != saved) { Text(stringResource(R.string.settings_save)) }
            TextButton(onClick = { SyncWork.request(services, force = true) }, enabled = saved.enabled) {
                Text(stringResource(R.string.settings_sync_now))
            }
        }
        item { AppearanceOptions(services) }
        item { ContentCard { Diagnostics(services) } }
    }
}

@Composable
private fun AppearanceOptions(services: UniAlarmApplication) {
    val appearance by services.appearance.appearance.collectAsStateWithLifecycle(Appearance())
    val scope = rememberCoroutineScope()
    ContentCard {
        Text(stringResource(R.string.appearance_title), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppearanceMode.entries.forEach { mode ->
                val label = when (mode) {
                    AppearanceMode.SYSTEM -> R.string.appearance_system
                    AppearanceMode.LIGHT -> R.string.appearance_light
                    AppearanceMode.DARK -> R.string.appearance_dark
                }
                FilterChip(appearance.mode == mode, { scope.launch { services.appearance.save(appearance.copy(mode = mode)) } },
                    label = { Text(stringResource(label)) })
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppearancePalette.entries.forEach { palette ->
                val label = when (palette) {
                    AppearancePalette.CLASSIC -> R.string.appearance_classic
                    AppearancePalette.WINTER -> R.string.appearance_winter
                    AppearancePalette.NEW_YEAR -> R.string.appearance_new_year
                }
                FilterChip(appearance.palette == palette, { scope.launch { services.appearance.save(appearance.copy(palette = palette)) } },
                    label = { Text(stringResource(label)) })
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 31 && appearance.palette == AppearancePalette.CLASSIC) {
            FilterChip(appearance.dynamic, { scope.launch { services.appearance.save(appearance.copy(dynamic = !appearance.dynamic)) } },
                label = { Text(stringResource(R.string.appearance_dynamic)) })
        }
    }
}

private fun parseCheckTimes(value: String): List<LocalTime>? {
    val raw = value.split(',').map(String::trim)
    if (raw.size !in 1..8 || raw.any { !it.matches(Regex("[0-9]{2}:[0-9]{2}")) }) return null
    val times = raw.map { runCatching { LocalTime.parse(it) }.getOrNull() ?: return null }
    return times.distinct().sorted().takeIf { it.size == times.size }
}
