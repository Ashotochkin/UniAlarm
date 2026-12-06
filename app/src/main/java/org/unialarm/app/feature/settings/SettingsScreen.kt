package org.unialarm.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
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
    val reserveMinutes = reserve.trim().toLongOrNull()?.takeIf { it in 1..120 }
    val fallbackTime = runCatching { LocalTime.parse(fallback.trim()) }.getOrNull()
    val valid = (reserve.isBlank() || reserveMinutes != null) && (fallback.isBlank() || fallbackTime != null)
    val options = AutomationOptions(enable, primary, reserveMinutes, fallbackTime)

    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.headlineMedium) }
        item {
            Text(stringResource(R.string.settings_status))
            FilterChip(enable, { enable = !enable }, label = { Text(stringResource(R.string.settings_automation)) })
        }
        item {
            Text(stringResource(R.string.settings_backend), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(primary == AlarmBackend.NATIVE, { primary = AlarmBackend.NATIVE }, label = { Text(stringResource(R.string.native_alarm_title)) })
                FilterChip(primary == AlarmBackend.SYSTEM_CLOCK, { primary = AlarmBackend.SYSTEM_CLOCK }, label = { Text(stringResource(R.string.clock_title)) })
            }
            Text(stringResource(R.string.settings_existing_clocks))
        }
        item {
            OutlinedTextField(
                reserve, { reserve = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.settings_reserve)) },
                supportingText = { Text(stringResource(R.string.settings_reserve_help)) },
                isError = reserve.isNotBlank() && reserveMinutes == null,
            )
        }
        item {
            OutlinedTextField(
                fallback, { fallback = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.settings_fallback)) },
                supportingText = { Text(stringResource(R.string.settings_fallback_help)) },
                isError = fallback.isNotBlank() && fallbackTime == null,
            )
        }
        item {
            Button(onClick = {
                scope.launch {
                    services.automation.save(options)
                    if (options.primaryBackend != saved.primaryBackend) services.nativeAlarms.cancelStudyPlans()
                    SyncWork.configure(services, options.enabled)
                }
            }, enabled = valid && options != saved) { Text(stringResource(R.string.settings_save)) }
            TextButton(onClick = { SyncWork.request(services) }, enabled = saved.enabled) {
                Text(stringResource(R.string.settings_sync_now))
            }
        }
        item { AppearanceOptions(services) }
        item { Diagnostics(services) }
    }
}

@Composable
private fun AppearanceOptions(services: UniAlarmApplication) {
    val appearance by services.appearance.appearance.collectAsStateWithLifecycle(Appearance())
    val scope = rememberCoroutineScope()
    Column {
        HorizontalDivider()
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
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            FilterChip(appearance.dynamic, { scope.launch { services.appearance.save(appearance.copy(dynamic = !appearance.dynamic)) } },
                label = { Text(stringResource(R.string.appearance_dynamic)) })
        }
    }
}
