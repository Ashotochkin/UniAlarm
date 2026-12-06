package org.unialarm.app.feature.alarms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.unialarm.app.R
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.domain.alarm.ExternalAlarmReceipt
import org.unialarm.app.domain.alarm.ExternalAlarmState
import org.unialarm.app.domain.alarm.nextRepresentableClockTime
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun ExternalClockPanel(
    services: UniAlarmApplication,
    day: LocalDate,
    target: Instant?,
    waitingForChecks: Boolean = false,
    canTransfer: suspend (Instant) -> Boolean = { true },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val receiptFlow = remember(services, day) { services.externalAlarmPreferences.receipt(day) }
    val receipt by receiptFlow.collectAsStateWithLifecycle(null)
    var capabilities by remember { mutableStateOf(services.systemClock.capabilities()) }
    var confirming by remember(day, target) { mutableStateOf(false) }
    var submitting by remember(day) { mutableStateOf(false) }
    var launchError by remember(day) { mutableStateOf(false) }
    val zone = ZoneId.systemDefault()
    val localTime = target?.let { nextRepresentableClockTime(it, services.clock.instant(), zone) }
    val previous = receipt?.takeUnless { it.state == ExternalAlarmState.FAILED }

    LifecycleResumeEffect(services) {
        capabilities = services.systemClock.capabilities()
        onPauseOrDispose { }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.clock_title), style = MaterialTheme.typography.titleLarge)
        if (!capabilities.canSet && !capabilities.canShow) Text(stringResource(R.string.clock_no_handler))
        if (waitingForChecks) Text(stringResource(R.string.clock_waiting_checks))
        if (previous != null) {
            Text(stringResource(
                if (previous.state == ExternalAlarmState.CONFIRMED) R.string.clock_user_confirmed else R.string.clock_sent,
                previous.instant.atZone(zone).format(alarmDisplayFormat),
            ))
            if (previous.instant != target) Text(stringResource(R.string.clock_changed))
            if (previous.state == ExternalAlarmState.REQUESTED) {
                TextButton(onClick = {
                    scope.launch {
                        services.externalAlarmPreferences.save(day, previous.copy(state = ExternalAlarmState.CONFIRMED))
                    }
                }) { Text(stringResource(R.string.clock_confirm_saved)) }
            }
        } else if (target != null) {
            if (capabilities.canSet && localTime != null) {
                Button(onClick = { confirming = true }, enabled = !submitting) {
                    Text(stringResource(R.string.clock_send))
                }
            } else if (capabilities.canShow) {
                Text(stringResource(R.string.clock_requires_manual, target.atZone(zone).format(alarmDisplayFormat)))
            }
        }
        if (launchError || receipt?.state == ExternalAlarmState.FAILED) Text(stringResource(R.string.clock_failed))
        if (capabilities.canShow) TextButton(onClick = { launchError = !services.systemClock.open(context) }) {
            Text(stringResource(R.string.clock_open))
        }
    }
    if (confirming && target != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.clock_send)) },
            text = { Text(stringResource(R.string.clock_confirm, target.atZone(zone).format(alarmDisplayFormat))) },
            confirmButton = {
                Button(onClick = {
                    confirming = false
                    submitting = true
                    scope.launch {
                        try {
                            val slot = nextRepresentableClockTime(target, services.clock.instant(), ZoneId.systemDefault())
                            if (slot == null || !canTransfer(target)) {
                                launchError = true
                                return@launch
                            }
                            services.externalAlarmPreferences.save(day, ExternalAlarmReceipt(target, ExternalAlarmState.REQUESTED))
                            if (!services.systemClock.set(context, day, slot)) {
                                services.externalAlarmPreferences.save(day, ExternalAlarmReceipt(target, ExternalAlarmState.FAILED))
                            }
                        } finally {
                            submitting = false
                        }
                    }
                }) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = { TextButton({ confirming = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}
