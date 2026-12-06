package org.unialarm.app.feature.settings

import android.app.NotificationManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import org.unialarm.app.R
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.feature.alarms.alarmDisplayFormat
import org.unialarm.app.platform.sync.SyncOutcome
import org.unialarm.app.platform.sync.SyncWork
import java.time.Instant

@Composable
internal fun Diagnostics(services: UniAlarmApplication) {
    val report by services.automation.lastReport.collectAsStateWithLifecycle(null)
    val stateFlow = remember(services) { SyncWork.immediateStatus(services) }
    val work by stateFlow.collectAsStateWithLifecycle(emptyList())
    val audioFailed by services.alarmPlaybackFailed.collectAsStateWithLifecycle()
    val version = remember(services) { services.packageManager.getPackageInfo(services.packageName, 0).versionName.orEmpty() }
    var permissions by remember { mutableStateOf(diagnosticPermissions(services)) }
    LifecycleResumeEffect(services) {
        permissions = diagnosticPermissions(services)
        onPauseOrDispose { }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        HorizontalDivider()
        Text(stringResource(R.string.diagnostics_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.diagnostics_version, version, Build.VERSION.SDK_INT))
        Text(Build.MODEL)
        PermissionLine(R.string.diagnostics_exact, permissions.exact)
        PermissionLine(R.string.diagnostics_notifications, permissions.notifications)
        PermissionLine(R.string.diagnostics_full_screen, permissions.fullScreen)
        if (permissions.powerSaving) Text(stringResource(R.string.diagnostics_power_saving))
        if (audioFailed) Text(stringResource(R.string.native_sound_failure))
        val workState = work.firstOrNull { !it.state.isFinished }?.state ?: work.firstOrNull()?.state
        val workLabel = when (workState) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> R.string.diagnostics_pending
            WorkInfo.State.RUNNING -> R.string.diagnostics_running
            WorkInfo.State.SUCCEEDED -> R.string.diagnostics_complete
            WorkInfo.State.FAILED -> R.string.diagnostics_error
            WorkInfo.State.CANCELLED, null -> R.string.diagnostics_unknown
        }
        Text(stringResource(R.string.diagnostics_work, stringResource(workLabel)))
        report?.let {
            val date = runCatching { Instant.parse(it.substringBefore('|')).atZone(universityZone).format(alarmDisplayFormat) }.getOrNull()
            val outcome = SyncOutcome.entries.firstOrNull { item -> item.name == it.substringAfter('|') }
            if (date != null) Text(stringResource(R.string.diagnostics_sync, date, stringResource(syncLabel(outcome))))
        }
    }
}

@Composable
private fun PermissionLine(label: Int, granted: Boolean) {
    val state = stringResource(if (granted) R.string.diagnostics_granted else R.string.diagnostics_denied)
    Text(stringResource(label, state))
}

private data class DiagnosticPermissions(
    val exact: Boolean, val notifications: Boolean, val fullScreen: Boolean, val powerSaving: Boolean,
)

private fun diagnosticPermissions(services: UniAlarmApplication): DiagnosticPermissions {
    val notifications = services.getSystemService(NotificationManager::class.java)
    return DiagnosticPermissions(
        services.alarmScheduler.canSchedule(),
        notifications.areNotificationsEnabled(),
        Build.VERSION.SDK_INT < 34 || notifications.canUseFullScreenIntent(),
        services.getSystemService(PowerManager::class.java).isPowerSaveMode,
    )
}

private fun syncLabel(outcome: SyncOutcome?): Int = when (outcome) {
    SyncOutcome.COMPLETE -> R.string.diagnostics_complete
    SyncOutcome.DISABLED -> R.string.diagnostics_automation_off
    SyncOutcome.NO_PROFILE -> R.string.wake_no_schedule
    SyncOutcome.CACHED -> R.string.diagnostics_cached
    SyncOutcome.EXACT_ACCESS -> R.string.native_exact_required
    SyncOutcome.SCHEDULER_ERROR -> R.string.native_schedule_failure
    SyncOutcome.RETRYABLE -> R.string.schedule_network_error
    SyncOutcome.WAITING_CHECKS -> R.string.clock_waiting_checks
    SyncOutcome.CHECKS_FAILED -> R.string.sync_checks_failed
    SyncOutcome.FALLBACK_ARMED -> R.string.sync_fallback_armed
    SyncOutcome.FALLBACK_PRESERVED -> R.string.sync_fallback_preserved
    SyncOutcome.CHANGED, null -> R.string.diagnostics_unknown
}
