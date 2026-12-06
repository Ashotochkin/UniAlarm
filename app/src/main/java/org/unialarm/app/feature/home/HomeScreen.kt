package org.unialarm.app.feature.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.unialarm.app.R
import org.unialarm.app.core.designsystem.SectionScreen
import org.unialarm.app.core.designsystem.ContentCard
import org.unialarm.app.feature.schedule.ScheduleViewModel
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.domain.alarm.AlarmPhase
import org.unialarm.app.domain.alarm.AutomationOptions
import org.unialarm.app.domain.alarm.AlarmBackend
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.feature.alarms.alarmDisplayFormat
import androidx.compose.ui.unit.dp

@Composable
internal fun HomeScreen(
    model: ScheduleViewModel,
    services: UniAlarmApplication,
    openSchedule: () -> Unit,
    openAlarms: () -> Unit,
    openSettings: () -> Unit,
) {
    val group by model.primaryDetails.collectAsStateWithLifecycle()
    val primary by model.primary.collectAsStateWithLifecycle()
    val weeks by model.homeWeeks.collectAsStateWithLifecycle()
    val alarms by services.nativeAlarms.alarms.collectAsStateWithLifecycle(emptyList())
    val options by services.automation.options.collectAsStateWithLifecycle(AutomationOptions())
    val rule by services.wakeRules.rule.collectAsStateWithLifecycle(null)

    LaunchedEffect(primary?.key) { model.refreshHome() }
    val today = model.today()
    val matching = weeks.filter { it.group.key == primary?.key }
    val next = matching.flatMap { it.lessonsOn(today) }.filter { !it.graphEntry && !it.cycleEntry }
        .filter { !it.cancelled && it.end.atZone(universityZone).toInstant() > model.now() }.minByOrNull { it.start }
    val tomorrow = matching.flatMap { it.lessonsOn(today.plusDays(1)) }
        .filter { !it.cancelled && !it.graphEntry && !it.cycleEntry }.minByOrNull { it.start }
    val wake = alarms.firstOrNull { it.phase == AlarmPhase.ARMED && it.at > model.now() }
    val received = matching.maxOfOrNull { it.receivedAt }
    SectionScreen(
        title = stringResource(R.string.nav_home),
        description = group?.let { stringResource(R.string.schedule_primary_group, it.name) }
            ?: stringResource(R.string.home_status),
    ) {
        if (group == null) {
            Button(onClick = {
                model.requestPicker()
                openSchedule()
            }) { Text(stringResource(R.string.schedule_find_group)) }
        } else {
            ContentCard {
                Text(stringResource(R.string.home_today), style = MaterialTheme.typography.titleMedium)
                if (next != null) {
                    Text(next.start.toLocalTime().toString(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    Text(next.subject)
                } else Text(stringResource(R.string.home_no_upcoming))
            }
            ContentCard {
                Text(stringResource(R.string.home_tomorrow), style = MaterialTheme.typography.titleMedium)
                if (tomorrow != null) {
                    Text(tomorrow.start.toLocalTime().toString(), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
                    Text(tomorrow.subject)
                } else Text(stringResource(R.string.schedule_no_confirmed_day))
                if (received != null) Text(stringResource(R.string.schedule_cached, received.atZone(universityZone).format(alarmDisplayFormat)),
                    style = MaterialTheme.typography.labelMedium)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { model.showPrimary(); openSchedule() }) { Text(stringResource(R.string.nav_schedule)) }
                TextButton(onClick = { model.refreshHome(force = true) }) { Text(stringResource(R.string.schedule_refresh)) }
            }
        }
        ContentCard {
            Text(stringResource(if (options.primaryBackend == AlarmBackend.NATIVE) R.string.native_alarm_title else R.string.clock_title),
                style = MaterialTheme.typography.titleMedium)
            if (wake != null) Text(stringResource(R.string.native_planned_at, wake.at.atZone(universityZone).format(alarmDisplayFormat)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = openAlarms) {
                    Text(stringResource(if (rule == null && group != null) R.string.wake_edit_rule else R.string.nav_alarms))
                }
                TextButton(onClick = openSettings) { Text(stringResource(R.string.nav_settings)) }
            }
        }
    }
}
