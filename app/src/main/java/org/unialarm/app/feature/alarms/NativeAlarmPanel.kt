package org.unialarm.app.feature.alarms

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.unialarm.app.R
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.domain.alarm.AlarmOperation
import org.unialarm.app.domain.alarm.AlarmPhase
import org.unialarm.app.domain.alarm.AlarmSound
import org.unialarm.app.domain.alarm.WakeResult
import org.unialarm.app.domain.alarm.WakeOverride
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.platform.alarm.exactAlarmSettings
import java.time.LocalDate
import java.time.Instant
import kotlin.math.roundToInt

@Composable
internal fun NativeAlarmPanel(services: UniAlarmApplication, day: LocalDate, preview: WakeResult.Ready?) {
    val events by services.nativeAlarms.alarms.collectAsStateWithLifecycle(initialValue = emptyList())
    val sound by services.alarmSound.sound.collectAsStateWithLifecycle(initialValue = AlarmSound())
    val historyFlow = remember(services) { services.database.alarms().history() }
    val history by historyFlow.collectAsStateWithLifecycle(emptyList())
    val failed by services.alarmPlaybackFailed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val notificationManager = remember(context) { context.getSystemService(NotificationManager::class.java) }
    val scope = rememberCoroutineScope()
    var permissions by remember { mutableStateOf(readAlarmAccess(services, notificationManager)) }
    var result by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmation by rememberSaveable { mutableStateOf<String?>(null) }
    val volume = rememberSliderState(value = sound.volume, trackRange = 0.1f..1f)
    LaunchedEffect(sound.volume) { volume.value = sound.volume }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissions = readAlarmAccess(services, notificationManager)
    }
    val ringtone = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            scope.launch { services.alarmSound.tone(it.data?.pickedUri()?.toString()) }
        }
    }
    LifecycleResumeEffect(services) {
        permissions = readAlarmAccess(services, notificationManager)
        scope.launch {
            val restore = services.nativeAlarms.restore()
            if (restore == AlarmOperation.FAILED) result = R.string.native_schedule_failure
        }
        onPauseOrDispose { }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider()
        Text(stringResource(R.string.native_alarm_title), style = MaterialTheme.typography.titleLarge)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !permissions.exact) {
            Text(stringResource(R.string.native_exact_required))
            TextButton(onClick = { context.launchAlarmSettings(context.exactAlarmSettings()) { result = R.string.native_settings_unavailable } }) {
                Text(stringResource(R.string.native_open_settings))
            }
        }
        if (!permissions.notifications) {
            Text(stringResource(R.string.native_notifications_required))
            TextButton(onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    context.launchAlarmSettings(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                    ) { result = R.string.native_settings_unavailable }
                }
            }) { Text(stringResource(R.string.native_open_notification_settings)) }
        }
        if (Build.VERSION.SDK_INT >= 34 && !permissions.fullScreen) {
            TextButton(onClick = {
                context.launchAlarmSettings(
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", context.packageName, null)),
                ) { result = R.string.native_settings_unavailable }
            }) { Text(stringResource(R.string.native_full_screen_settings)) }
        }
        if (failed) Text(stringResource(R.string.native_sound_failure), color = MaterialTheme.colorScheme.error)
        result?.let { Text(stringResource(it)) }

        if (events.isEmpty()) Text(stringResource(R.string.native_none))
        events.forEach { event ->
            val time = event.at.atZone(universityZone).format(alarmDisplayFormat)
            Text(stringResource(
                when {
                    event.phase == AlarmPhase.RINGING -> R.string.native_ringing_at
                    permissions.exact -> R.string.native_planned_at
                    else -> R.string.native_not_armed_at
                }, time,
            ))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    scope.launch {
                        if (event.automatic && event.phase == AlarmPhase.ARMED && event.key.startsWith("study/")) {
                            services.wakeRules.save(LocalDate.parse(event.key.substringAfter('/')), WakeOverride.Disabled)
                        }
                        result = services.nativeAlarms.cancel(event.key, event.revision).label(R.string.native_cancelled)
                    }
                }) { Text(stringResource(if (event.phase == AlarmPhase.RINGING) R.string.native_stop else R.string.native_remove)) }
                if (event.phase == AlarmPhase.RINGING) {
                    TextButton(onClick = {
                        scope.launch { result = services.nativeAlarms.snooze(event.key, event.revision).label(R.string.native_saved) }
                    }) { Text(stringResource(R.string.native_snooze)) }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { confirmation = "study" }, enabled = permissions.exact && preview != null) {
                Text(stringResource(R.string.native_schedule_preview))
            }
            TextButton(onClick = { confirmation = "test" }, enabled = permissions.exact) {
                Text(stringResource(R.string.native_test))
            }
        }
        TextButton(onClick = {
            try {
                ringtone.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, sound.ringtoneUri?.let(Uri::parse))
                })
            } catch (_: ActivityNotFoundException) {
                result = R.string.native_settings_unavailable
            }
        }) {
            Text(stringResource(if (sound.ringtoneUri == null) R.string.native_default_tone else R.string.native_custom_tone))
        }
        Text(stringResource(R.string.native_volume, (volume.value * 100).roundToInt()))
        Slider(
            state = volume,
            onValueChange = { volume.value = it },
            onValueChangeFinished = { scope.launch { services.alarmSound.volume(volume.value) } },
        )
        FilterChip(sound.vibrate, { scope.launch { services.alarmSound.vibration(!sound.vibrate) } }, {
            Text(stringResource(R.string.native_vibration))
        })
        if (history.isNotEmpty()) {
            Text(stringResource(R.string.native_history), style = MaterialTheme.typography.titleMedium)
            history.take(5).forEach { row ->
                val action = when (row.operation) {
                    "armed" -> R.string.native_history_armed
                    "ringing" -> R.string.native_history_ringing
                    "stopped" -> R.string.native_history_stopped
                    else -> R.string.native_history_cancelled
                }
                Text(stringResource(
                    action, Instant.ofEpochMilli(row.triggerAt).atZone(universityZone).format(alarmDisplayFormat),
                ), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    if (confirmation != null) {
        val test = confirmation == "test"
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(stringResource(if (test) R.string.native_test_title else R.string.native_alarm_title)) },
            text = {
                Text(if (test) stringResource(R.string.native_confirm_test) else stringResource(
                    R.string.native_confirm_study,
                    preview?.instant?.atZone(universityZone)?.format(alarmDisplayFormat).orEmpty(),
                ))
            },
            confirmButton = {
                Button(onClick = {
                    confirmation = null
                    val at = if (test) services.clock.instant().plusSeconds(120) else preview?.instant
                    if (at != null) scope.launch {
                        val status = services.nativeAlarms.set(if (test) "test" else "study/$day", at, sound)
                        result = status.label(R.string.native_saved)
                        permissions = readAlarmAccess(services, notificationManager)
                    }
                }, enabled = test || preview != null) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = { TextButton({ confirmation = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private data class AlarmAccess(val exact: Boolean, val notifications: Boolean, val fullScreen: Boolean)

private fun readAlarmAccess(services: UniAlarmApplication, manager: NotificationManager) = AlarmAccess(
    services.alarmScheduler.canSchedule(),
    manager.areNotificationsEnabled(),
    Build.VERSION.SDK_INT < 34 || manager.canUseFullScreenIntent(),
)

private fun AlarmOperation.label(success: Int): Int = when (this) {
    AlarmOperation.APPLIED -> success
    AlarmOperation.EXACT_PERMISSION_REQUIRED -> R.string.native_exact_required
    AlarmOperation.TOO_LATE -> R.string.wake_past
    AlarmOperation.FAILED, AlarmOperation.OBSOLETE -> R.string.native_schedule_failure
}

private fun Intent.pickedUri(): Uri? = if (Build.VERSION.SDK_INT >= 33) {
    getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
} else {
    @Suppress("DEPRECATION")
    getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
}

private fun Context.launchAlarmSettings(intent: Intent, unavailable: () -> Unit) {
    try {
        startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        unavailable()
    }
}
