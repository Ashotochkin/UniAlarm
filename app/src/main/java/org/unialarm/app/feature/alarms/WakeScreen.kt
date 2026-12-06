package org.unialarm.app.feature.alarms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.unialarm.app.R
import org.unialarm.app.core.designsystem.ContentCard
import org.unialarm.app.core.designsystem.CalendarDateDialog
import org.unialarm.app.domain.alarm.WakeCondition
import org.unialarm.app.domain.alarm.WakeOverride
import org.unialarm.app.domain.alarm.WakeProblem
import org.unialarm.app.domain.alarm.WakeResult
import org.unialarm.app.domain.alarm.WakeRule
import org.unialarm.app.domain.schedule.universityZone
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val alarmDisplayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT)

@Composable
internal fun WakeScreen(
    model: WakeViewModel,
    lessonDraft: LessonConditionDraft? = null,
    closeDraft: () -> Unit = {},
    controls: @Composable (LocalDate, WakeResult.Ready?) -> Unit = { _, _ -> },
) {
    val day by model.day.collectAsStateWithLifecycle()
    val rule by model.rule.collectAsStateWithLifecycle()
    val exception by model.exception.collectAsStateWithLifecycle()
    val datedPreview by model.preview.collectAsStateWithLifecycle()
    val conditions by model.conditions.collectAsStateWithLifecycle()
    val subjects by model.subjects.collectAsStateWithLifecycle()
    val preview = datedPreview.second.takeIf { datedPreview.first == day }
    var editing by rememberSaveable { mutableStateOf(false) }
    var managingDay by rememberSaveable { mutableStateOf(false) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var addingCondition by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var exceptionId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(model) { model.open() }

    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text(stringResource(R.string.nav_alarms), style = MaterialTheme.typography.displaySmall) }
        item {
            ContentCard(emphasized = true) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { model.day.value = day.minusDays(1) }) { Text(stringResource(R.string.schedule_previous)) }
                    TextButton(onClick = { pickingDate = true }, modifier = Modifier.testTag("alarm-date")) { Text(day.toString()) }
                    TextButton(onClick = { model.day.value = day.plusDays(1) }) { Text(stringResource(R.string.schedule_next)) }
                }
                WakePreview(preview)
            }
        }
        item {
            ContentCard {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(onClick = { editing = true }) { Text(stringResource(R.string.wake_edit_rule)) }
                    TextButton(onClick = { managingDay = true }) { Text(stringResource(R.string.wake_override)) }
                }
                Button(onClick = { addingCondition = true }) { Text(stringResource(R.string.condition_add)) }
                if (conditions.isNotEmpty()) Text(stringResource(R.string.conditions_priority))
            }
        }
        itemsIndexed(conditions, key = { _, condition -> condition.id }) { index, condition ->
            ConditionCard(condition, index > 0, index < conditions.lastIndex,
                edit = { editingId = condition.id },
                makeException = { exceptionId = condition.id },
                shift = { step -> model.editConditions { existing -> existing.moveCondition(condition.id, step) } },
                toggle = { model.editConditions { existing -> existing.map { if (it.id == condition.id) it.copy(enabled = !it.enabled) else it } } },
            )
        }
        item { controls(day, preview as? WakeResult.Ready) }
    }

    if (editing) RuleEditor(rule, { editing = false }) {
        model.save(it)
        editing = false
    }
    if (pickingDate) CalendarDateDialog(day, { pickingDate = false }) { model.day.value = it }
    if (managingDay) {
        val saved = exception.takeIf { it.first == day }?.second
        OverrideEditor(day, saved, { managingDay = false }) {
            model.save(it)
            managingDay = false
        }
    }
    val existing = conditions.firstOrNull { it.id == editingId }
    val exceptionPreset = conditions.firstOrNull { it.id == exceptionId }?.exceptionFor(day)
    if (lessonDraft != null || addingCondition || existing != null || exceptionPreset != null) {
        val close = {
            addingCondition = false
            editingId = null
            exceptionId = null
            if (lessonDraft != null) closeDraft()
        }
        ConditionEditor(existing ?: exceptionPreset, lessonDraft, day, model.today(), close, save = { replacement ->
            model.editConditions { current ->
                if (existing == null) listOf(replacement) + current
                else current.map { if (it.id == replacement.id) replacement else it }
            }
            close()
        }, remove = {
            model.editConditions { current -> current.filterNot { it.id == existing?.id } }
            close()
        }, asException = exceptionPreset != null, availableSubjects = subjects)
    }
}

private fun List<WakeCondition>.moveCondition(id: String, step: Int): List<WakeCondition> {
    val index = indexOfFirst { it.id == id }
    val destination = index + step
    if (index < 0 || destination !in indices) return this
    return toMutableList().apply { add(destination, removeAt(index)) }
}

@Composable
private fun WakePreview(preview: WakeResult?) {
    when (preview) {
        null -> Text(stringResource(R.string.alarms_status))
        is WakeResult.Unavailable -> Text(stringResource(preview.problem.label()))
        is WakeResult.Ready -> {
            val moscow = preview.instant.atZone(universityZone).format(alarmDisplayFormat)
            Text(stringResource(R.string.wake_preview_moscow, moscow), style = MaterialTheme.typography.titleLarge)
            val zone = ZoneId.systemDefault()
            if (zone != universityZone) {
                Text(stringResource(R.string.wake_preview_device, preview.instant.atZone(zone).format(alarmDisplayFormat)))
            }
            if (preview.provisional) Text(stringResource(R.string.wake_provisional))
        }
    }
}

private fun WakeProblem.label(): Int = when (this) {
    WakeProblem.DISABLED -> R.string.wake_day_disabled
    WakeProblem.NO_SCHEDULE -> R.string.wake_no_schedule
    WakeProblem.UNVERIFIED_DAY -> R.string.schedule_no_confirmed_day
    WakeProblem.NO_LESSONS -> R.string.schedule_empty_day
    WakeProblem.MISSING_FIXED_RULE -> R.string.wake_fixed_missing
    WakeProblem.INVALID_INTERVAL -> R.string.wake_interval_invalid
    WakeProblem.IN_PAST -> R.string.wake_past
    WakeProblem.AT_OR_AFTER_LESSON -> R.string.wake_after_lesson
    WakeProblem.NONEXISTENT_TIME, WakeProblem.AMBIGUOUS_TIME -> R.string.wake_wall_time_invalid
}

private enum class Mode(val label: Int) {
    RELATIVE(R.string.wake_relative), PREPARATION(R.string.wake_preparation), FIXED(R.string.wake_fixed),
}

@Composable
private fun RuleEditor(rule: WakeRule?, dismiss: () -> Unit, save: (WakeRule) -> Unit) {
    val initialMode = when (rule) {
        is WakeRule.Preparation -> Mode.PREPARATION
        is WakeRule.Fixed -> Mode.FIXED
        else -> Mode.RELATIVE
    }
    var mode by rememberSaveable { mutableStateOf(initialMode) }
    var relative by rememberSaveable { mutableStateOf((rule as? WakeRule.Relative)?.minutes?.toString().orEmpty()) }
    var ready by rememberSaveable { mutableStateOf((rule as? WakeRule.Preparation)?.gettingReady?.toString().orEmpty()) }
    var travel by rememberSaveable { mutableStateOf((rule as? WakeRule.Preparation)?.travel?.toString().orEmpty()) }
    var buffer by rememberSaveable { mutableStateOf((rule as? WakeRule.Preparation)?.buffer?.toString().orEmpty()) }
    var fixed by rememberSaveable {
        mutableStateOf((rule as? WakeRule.Fixed)?.times?.toSortedMap()?.entries?.joinToString("\n") { "${it.key} ${it.value}" }.orEmpty())
    }
    var fallback by rememberSaveable { mutableStateOf((rule as? WakeRule.Fixed)?.fallbackMinutes?.toString().orEmpty()) }
    val candidate = when (mode) {
        Mode.RELATIVE -> relative.minutes()?.let { WakeRule.Relative(it) }
        Mode.PREPARATION -> parsePreparation(ready, travel, buffer)
        Mode.FIXED -> parseFixed(fixed, fallback)
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.wake_edit_rule)) },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Mode.entries.forEach {
                        FilterChip(mode == it, { mode = it }, label = { Text(stringResource(it.label)) })
                    }
                }
                when (mode) {
                    Mode.RELATIVE -> Input(relative, { relative = it }, R.string.wake_minutes_before)
                    Mode.PREPARATION -> {
                        Input(ready, { ready = it }, R.string.wake_ready_minutes)
                        Input(travel, { travel = it }, R.string.wake_travel_minutes)
                        Input(buffer, { buffer = it }, R.string.wake_buffer_minutes)
                    }
                    Mode.FIXED -> {
                        OutlinedTextField(
                            fixed, { fixed = it }, label = { Text(stringResource(R.string.wake_fixed_format)) },
                            modifier = Modifier.fillMaxWidth(), minLines = 2,
                        )
                        Input(fallback, { fallback = it }, R.string.wake_fallback_minutes)
                    }
                }
            }
        },
        confirmButton = { Button({ candidate?.let(save) }, enabled = candidate != null) { Text(stringResource(R.string.action_confirm)) } },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun OverrideEditor(day: LocalDate, current: WakeOverride?, dismiss: () -> Unit, save: (WakeOverride?) -> Unit) {
    val savedTime = (current as? WakeOverride.At)?.time
    var time by rememberSaveable { mutableStateOf(savedTime?.toLocalTime()?.toString().orEmpty()) }
    var previousDay by rememberSaveable { mutableStateOf(savedTime?.toLocalDate()?.isBefore(day) == true) }
    val localTime = runCatching { LocalTime.parse(time.trim()) }.getOrNull()
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(R.string.wake_override_day, day.toString())) },
        text = {
            Column {
                if (current == WakeOverride.Disabled) Text(stringResource(R.string.wake_day_disabled))
                Input(time, { time = it }, R.string.wake_manual_time)
                FilterChip(previousDay, { previousDay = !previousDay }, label = { Text(stringResource(R.string.wake_previous_evening)) })
                TextButton({ save(WakeOverride.Disabled) }) { Text(stringResource(R.string.wake_disable_day)) }
                if (current != null) TextButton({ save(null) }) { Text(stringResource(R.string.wake_clear_override)) }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (localTime != null) save(WakeOverride.At((if (previousDay) day.minusDays(1) else day).atTime(localTime)))
            }, enabled = localTime != null) { Text(stringResource(R.string.action_confirm)) }
        },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun Input(value: String, edit: (String) -> Unit, label: Int) {
    OutlinedTextField(value, edit, label = { Text(stringResource(label)) }, modifier = Modifier.fillMaxWidth(), singleLine = true)
}

private fun String.minutes() = trim().toLongOrNull()?.takeIf { it >= 0L }

private fun parsePreparation(ready: String, travel: String, buffer: String): WakeRule.Preparation? {
    val gettingReady = ready.minutes() ?: return null
    val timeOnRoad = travel.minutes() ?: return null
    return WakeRule.Preparation(gettingReady, timeOnRoad, buffer.minutes() ?: return null)
}

private fun parseFixed(text: String, fallback: String): WakeRule.Fixed? {
    val result = mutableMapOf<Int, LocalTime>()
    for (line in text.lineSequence().map(String::trim).filter(String::isNotEmpty)) {
        val values = line.split(Regex("\\s+"))
        if (values.size != 2) return null
        val number = values[0].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val time = runCatching { LocalTime.parse(values[1]) }.getOrNull() ?: return null
        if (result.put(number, time) != null) return null
    }
    val minutes = fallback.minutes()
    if ((fallback.isNotBlank() && minutes == null) || (result.isEmpty() && minutes == null)) return null
    return WakeRule.Fixed(result, minutes)
}
