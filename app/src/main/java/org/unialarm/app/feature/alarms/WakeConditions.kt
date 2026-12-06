package org.unialarm.app.feature.alarms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.unialarm.app.R
import org.unialarm.app.core.designsystem.ContentCard
import org.unialarm.app.domain.alarm.WakeAction
import org.unialarm.app.domain.alarm.WakeCondition
import org.unialarm.app.domain.schedule.searchKey
import org.unialarm.app.domain.schedule.weekStart
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

internal data class LessonConditionDraft(val subject: String, val date: LocalDate)

private val russian = Locale.forLanguageTag("ru-RU")
private enum class ConditionScope(val label: Int) {
    CALENDAR(R.string.conditions_calendar), DATE(R.string.conditions_date), WEEK(R.string.schedule_week),
}

internal fun WakeAction.label(): Int = when (this) {
    WakeAction.SKIP_LESSON -> R.string.condition_skip
    WakeAction.INCLUDE_LESSON -> R.string.condition_include
    WakeAction.MINUTES_BEFORE -> R.string.condition_before
    WakeAction.AT_TIME -> R.string.condition_at
    WakeAction.DISABLE -> R.string.condition_disable
    WakeAction.USE_BASE -> R.string.condition_use_base
}

@Composable
internal fun ConditionCard(
    condition: WakeCondition,
    canRaise: Boolean,
    canLower: Boolean,
    edit: () -> Unit,
    makeException: () -> Unit,
    shift: (Int) -> Unit,
    toggle: () -> Unit,
) {
    ContentCard {
        val title = when (condition.action) {
            WakeAction.MINUTES_BEFORE -> stringResource(R.string.condition_before_amount, condition.minutes ?: 0L)
            WakeAction.AT_TIME -> stringResource(R.string.condition_at_value, condition.time.toString())
            else -> stringResource(condition.action.label())
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
        val from = condition.from
        val through = condition.through
        val scope = when {
            from == null -> stringResource(R.string.conditions_calendar)
            from == through || through == null -> from.toString()
            else -> stringResource(R.string.conditions_range, from.toString(), through.toString())
        }
        val details = listOfNotNull(
            scope,
            condition.weekdays.sorted().takeIf { it.isNotEmpty() }?.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, russian) },
            condition.subjects.takeIf { it.isNotEmpty() }?.joinToString(", "),
            condition.lessonNumber?.let { stringResource(R.string.condition_pair_number, it) },
            if (condition.onlyFirst) stringResource(R.string.condition_first) else null,
        )
        Text(details.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(edit) { Text(stringResource(R.string.condition_edit)) }
            TextButton(makeException) { Text(stringResource(R.string.condition_exception)) }
            TextButton(toggle) { Text(stringResource(if (condition.enabled) R.string.condition_pause else R.string.condition_enable)) }
            if (canRaise) TextButton({ shift(-1) }) { Text(stringResource(R.string.condition_raise)) }
            if (canLower) TextButton({ shift(1) }) { Text(stringResource(R.string.condition_lower)) }
        }
    }
}

@Composable
internal fun ConditionEditor(
    existing: WakeCondition?,
    draft: LessonConditionDraft?,
    day: LocalDate,
    today: LocalDate,
    dismiss: () -> Unit,
    save: (WakeCondition) -> Unit,
    remove: () -> Unit,
    asException: Boolean = false,
    availableSubjects: List<String> = emptyList(),
) {
    val initialScope = when {
        draft != null -> ConditionScope.DATE
        existing?.from == null -> ConditionScope.CALENDAR
        existing.from == existing.through -> ConditionScope.DATE
        else -> ConditionScope.WEEK
    }
    var scope by rememberSaveable { mutableStateOf(initialScope) }
    var date by rememberSaveable { mutableStateOf((existing?.from ?: draft?.date ?: day).toString()) }
    var action by rememberSaveable { mutableStateOf(existing?.action ?: if (draft != null) WakeAction.SKIP_LESSON else WakeAction.MINUTES_BEFORE) }
    var weekdaysMask by rememberSaveable { mutableIntStateOf(existing?.weekdays?.sumOf { 1 shl it.ordinal } ?: 0) }
    var subjects by rememberSaveable { mutableStateOf<List<String>>(existing?.subjects?.toList() ?: listOfNotNull(draft?.subject)) }
    var search by rememberSaveable { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var number by rememberSaveable { mutableIntStateOf(existing?.lessonNumber ?: 0) }
    var firstOnly by rememberSaveable { mutableStateOf(existing?.onlyFirst ?: false) }
    var minutes by rememberSaveable { mutableStateOf(existing?.minutes?.toString() ?: "120") }
    var time by rememberSaveable { mutableStateOf(existing?.time?.toString() ?: "06:30") }
    val selectedDate = runCatching { LocalDate.parse(date.trim()) }.getOrNull()?.takeIf { it.year in 1900..2200 }
    val from = when (scope) {
        ConditionScope.CALENDAR -> null
        ConditionScope.DATE -> selectedDate
        ConditionScope.WEEK -> selectedDate?.weekStart()
    }
    val through = if (scope == ConditionScope.WEEK) from?.plusDays(6) else from
    val delay = minutes.trim().toLongOrNull()?.takeIf { it in 1..1440 }
    val localTime = runCatching { LocalTime.parse(time.trim()) }.getOrNull()
    val valid = (scope == ConditionScope.CALENDAR || from != null) && (search.isBlank() || subjects.isNotEmpty()) &&
        (action != WakeAction.MINUTES_BEFORE || delay != null) && (action != WakeAction.AT_TIME || localTime != null)
    val subjectKeys = subjects.map(::searchKey).toSet()
    val matchingSubjects = remember(availableSubjects, subjects, search) {
        val query = searchKey(search)
        (availableSubjects + subjects).distinctBy(::searchKey).filter { query in searchKey(it) }
            .sortedWith(compareBy<String> { !searchKey(it).startsWith(query) }.thenBy(::searchKey)).take(12)
    }
    fun toggleSubject(name: String) {
        val normalized = searchKey(name)
        subjects = if (normalized in subjectKeys) subjects.filterNot { searchKey(it) == normalized } else subjects + name
    }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(when {
            asException -> R.string.condition_exception
            existing == null -> R.string.condition_add
            else -> R.string.condition_edit
        })) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WakeAction.entries.filterNot { it == WakeAction.USE_BASE }.forEach { option ->
                        FilterChip(action == option, { action = option }, label = { Text(stringResource(option.label())) })
                    }
                }
                if (action == WakeAction.USE_BASE) Text(stringResource(R.string.condition_restore_help))
                if (action == WakeAction.MINUTES_BEFORE) ConditionField(minutes, { minutes = it }, R.string.wake_minutes_before, true)
                if (action == WakeAction.AT_TIME) ConditionField(time, { time = it }, R.string.wake_manual_time)
                if (subjects.isNotEmpty()) {
                    Text(stringResource(R.string.condition_selected_subjects), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        subjects.forEach { name ->
                            FilterChip(true, { toggleSubject(name) }, label = { Text(name) },
                                modifier = Modifier.testTag("selected-subject-$name"))
                        }
                    }
                }
                OutlinedTextField(search, { search = it }, singleLine = true,
                    label = { Text(stringResource(R.string.condition_subject_search)) },
                    modifier = Modifier.fillMaxWidth().onFocusChanged { searchFocused = it.isFocused },
                )
                if (searchFocused || search.isNotBlank()) {
                    if (matchingSubjects.isEmpty()) Text(stringResource(R.string.condition_subject_empty), style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        matchingSubjects.forEach { name ->
                            FilterChip(searchKey(name) in subjectKeys, { toggleSubject(name) }, label = { Text(name) },
                                modifier = Modifier.testTag("subject-result-$name"))
                        }
                    }
                }
                Text(stringResource(R.string.condition_pair_label), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ((1..7).toList() + listOfNotNull(number.takeIf { it > 7 })).forEach { slot ->
                        FilterChip(number == slot, { number = if (number == slot) 0 else slot },
                            label = { Text(slot.toString()) }, modifier = Modifier.testTag("pair-slot-$slot"))
                    }
                }
                Text(stringResource(R.string.condition_period), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConditionScope.entries.forEach { option ->
                        FilterChip(scope == option, { scope = option }, label = { Text(stringResource(option.label)) })
                    }
                }
                if (scope != ConditionScope.CALENDAR) {
                    ConditionField(date, { date = it }, R.string.condition_date_format)
                    FlowRow {
                        TextButton({ date = today.toString() }) { Text(stringResource(R.string.schedule_today)) }
                        TextButton({ date = today.plusDays(1).toString() }) { Text(stringResource(R.string.schedule_tomorrow)) }
                    }
                    if (scope == ConditionScope.WEEK && from != null && through != null) {
                        Text(stringResource(R.string.conditions_range, from.toString(), through.toString()))
                    }
                }
                Text(stringResource(R.string.condition_filters), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(weekdaysMask == 31, { weekdaysMask = if (weekdaysMask == 31) 0 else 31 },
                        label = { Text(stringResource(R.string.condition_weekdays)) })
                    DayOfWeek.values().forEach { weekday ->
                        val flag = 1 shl weekday.ordinal
                        FilterChip(weekdaysMask and flag != 0, { weekdaysMask = weekdaysMask xor flag },
                            label = { Text(weekday.getDisplayName(TextStyle.SHORT, russian)) })
                    }
                }
                FilterChip(firstOnly, { firstOnly = !firstOnly }, label = { Text(stringResource(R.string.condition_first)) })
                if (existing != null && !asException) TextButton(remove) {
                    Text(stringResource(R.string.condition_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(enabled = valid, onClick = {
                save(WakeCondition(
                    existing?.id?.takeUnless { asException } ?: UUID.randomUUID().toString(), action, from, through,
                    DayOfWeek.values().filter { weekdaysMask and (1 shl it.ordinal) != 0 }.toSet(),
                    subjects.toSet(), number.takeIf { it > 0 }, firstOnly,
                    delay.takeIf { action == WakeAction.MINUTES_BEFORE }, localTime.takeIf { action == WakeAction.AT_TIME },
                    existing?.enabled ?: true,
                ))
            }) { Text(stringResource(R.string.action_confirm)) }
        },
        dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun ConditionField(value: String, change: (String) -> Unit, label: Int, numeric: Boolean = false) {
    OutlinedTextField(
        value, change, singleLine = true, modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text),
    )
}
