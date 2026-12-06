package org.unialarm.app.feature.schedule

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.unialarm.app.R
import org.unialarm.app.core.designsystem.ContentCard
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.Lesson
import org.unialarm.app.domain.schedule.ScheduleWeek
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.domain.schedule.weekStart
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFormat = DateTimeFormatter.ofPattern("EEEE, dd.MM.yyyy", Locale.forLanguageTag("ru-RU"))
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val updatedFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleScreen(model: ScheduleViewModel, editLesson: (Lesson) -> Unit = {}) {
    val group by model.group.collectAsStateWithLifecycle()
    val details by model.groupDetails.collectAsStateWithLifecycle()
    val primary by model.primary.collectAsStateWithLifecycle()
    val date by model.date.collectAsStateWithLifecycle()
    val weekMode by model.weekMode.collectAsStateWithLifecycle()
    val status by model.weekStatus.collectAsStateWithLifecycle()
    val cached by model.week.collectAsStateWithLifecycle()
    val week = cached?.takeIf { it.group.key == group && it.monday == date.weekStart() }
    val visibleDetails = details?.takeIf { it.key == group }
    var searching by rememberSaveable { mutableStateOf(false) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var confirming by rememberSaveable { mutableStateOf(false) }

    val pickerRequested by model.pickerRequested.collectAsStateWithLifecycle()
    LaunchedEffect(pickerRequested) {
        if (pickerRequested) {
            searching = true
            model.pickerRequested.value = false
        }
    }
    BackHandler(searching) { searching = false }
    if (searching) {
        GroupSearch(model) { searching = false }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                stringResource(R.string.nav_schedule),
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.semantics { heading() },
            )
        }
        item {
            Button(onClick = {
                model.openGroupSearch()
                searching = true
            }) { Text(stringResource(R.string.schedule_find_group)) }
        }
        val selected = group
        if (selected == null) {
            item { Text(stringResource(R.string.schedule_status)) }
            return@LazyColumn
        }
        item {
            val name = visibleDetails?.name ?: week?.group?.name ?: selected.id.toString()
            ContentCard(emphasized = true) {
                Text("$name · ${selected.year}", style = MaterialTheme.typography.titleLarge)
                if (selected == primary?.key) {
                    Text(stringResource(R.string.schedule_current_primary))
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { confirming = true }) {
                            Text(stringResource(R.string.schedule_set_primary))
                        }
                        if (primary != null) {
                            TextButton(onClick = model::showPrimary) {
                                Text(stringResource(R.string.schedule_open_primary))
                            }
                        }
                    }
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!weekMode, { model.weekMode.value = false }, label = { Text(stringResource(R.string.schedule_day)) })
                FilterChip(weekMode, { model.weekMode.value = true }, label = { Text(stringResource(R.string.schedule_week)) })
                TextButton(onClick = { model.date.value = model.today() }) { Text(stringResource(R.string.schedule_today)) }
                TextButton(onClick = { model.date.value = model.today().plusDays(1) }) { Text(stringResource(R.string.schedule_tomorrow)) }
                TextButton(onClick = model::refreshWeek) { Text(stringResource(R.string.schedule_refresh)) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val step = if (weekMode) 7L else 1L
                TextButton(onClick = { model.date.updateDate(-step) }) {
                    Text(stringResource(R.string.schedule_previous))
                }
                TextButton(onClick = { pickingDate = true }) { Text(date.format(dateFormat)) }
                TextButton(onClick = { model.date.updateDate(step) }) {
                    Text(stringResource(R.string.schedule_next))
                }
            }
            Text(stringResource(R.string.schedule_zone), style = MaterialTheme.typography.labelMedium)
        }
        item {
            if (status.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            status.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            if (week != null) {
                Text(stringResource(R.string.schedule_cached, week.receivedAt.atZone(universityZone).format(updatedFormat)))
                if (week.sourceCache) Text(stringResource(R.string.schedule_source_cache))
            }
        }
        if (week != null) {
            if (selected == primary?.key) {
                item {
                    val subgroup = primary?.subgroup
                    SubgroupPicker(week, subgroup) { model.setSubgroup(selected, it) }
                }
            }
            val edit: ((Lesson) -> Unit)? = editLesson.takeIf { selected == primary?.key }
            if (weekMode) {
                items((0L..6L).map(week.monday::plusDays), key = { "${selected.storageKey}/$it" }) { day ->
                    DayBlock(week, day, edit)
                }
            } else {
                val lessons = week.lessonsOn(date).sortedBy { it.start }
                if (lessons.isEmpty()) item {
                    ContentCard {
                        Text(stringResource(if (date in week.verifiedEmptyDays) R.string.schedule_empty_day else R.string.schedule_no_confirmed_day))
                    }
                }
                items(lessons) { lesson -> ContentCard { LessonItem(lesson, edit) } }
            }
        }
    }

    if (confirming && group != null) {
        val selected = checkNotNull(group)
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.schedule_set_primary)) },
            text = { Text(stringResource(R.string.schedule_confirm_group, visibleDetails?.name ?: selected.id.toString(), selected.year)) },
            dismissButton = { TextButton({ confirming = false }) { Text(stringResource(R.string.action_cancel)) } },
            confirmButton = {
                Button(onClick = {
                    model.setPrimary(selected)
                    confirming = false
                }) { Text(stringResource(R.string.action_confirm)) }
            },
        )
    }
    if (pickingDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        model.date.value = Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate()
                    }
                    pickingDate = false
                }) { Text(stringResource(R.string.action_confirm)) }
            },
            dismissButton = { TextButton({ pickingDate = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) { DatePicker(state) }
    }
}

private fun kotlinx.coroutines.flow.MutableStateFlow<LocalDate>.updateDate(step: Long) {
    value = value.plusDays(step)
}

@Composable
private fun SubgroupPicker(week: ScheduleWeek, current: Int?, select: (Int?) -> Unit) {
    val choices = (week.lessons.mapNotNull { it.subgroup }.filter { it > 0 } + listOfNotNull(current))
        .distinct().sorted()
    if (choices.isEmpty()) return
    Column {
        Text(stringResource(R.string.schedule_subgroup_uncertain))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(current == null, { select(null) }, label = { Text(stringResource(R.string.schedule_all_subgroups)) })
            choices.forEach { number ->
                FilterChip(current == number, { select(number) }, label = { Text(stringResource(R.string.schedule_subgroup, number)) })
            }
        }
    }
}

@Composable
internal fun DayBlock(week: ScheduleWeek, day: LocalDate, edit: ((Lesson) -> Unit)? = null) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val lessons = week.lessonsOn(day).sortedBy { it.start }
    val actual = lessons.filterNot { it.cancelled || it.graphEntry || it.cycleEntry }
    val start = actual.firstOrNull()?.start
    val end = actual.maxOfOrNull { it.end }
    val numbers = actual.mapNotNull { it.number }.distinct().sorted()
    val state = stringResource(if (expanded) R.string.schedule_expanded else R.string.schedule_collapsed)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Card(
            onClick = { expanded = !expanded },
            modifier = Modifier.fillMaxWidth().semantics { stateDescription = state },
            colors = CardDefaults.cardColors(containerColor = if (expanded) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(day.format(dateFormat).replaceFirstChar { it.titlecase() }, style = MaterialTheme.typography.titleMedium)
                    if (start != null && end != null) {
                        Text("${start.format(timeFormat)}–${end.format(timeFormat)}", style = MaterialTheme.typography.titleLarge)
                        if (numbers.isNotEmpty()) Text(stringResource(R.string.schedule_slots, numbers.joinToString(", ")))
                    } else {
                        Text(stringResource(if (day in week.verifiedEmptyDays) R.string.schedule_empty_day else R.string.schedule_no_confirmed_day))
                    }
                }
                Text(if (expanded) "⌃" else "⌄", style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { hideFromAccessibility() })
            }
        }
        if (expanded) lessons.forEach { lesson -> ContentCard { LessonItem(lesson, edit) } }
    }
}

@Composable
private fun LessonItem(lesson: Lesson, edit: ((Lesson) -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val time = "${lesson.start.format(timeFormat)}–${lesson.end.format(timeFormat)}"
        Text(if (lesson.number == null) time else stringResource(R.string.schedule_lesson_slot, lesson.number, time),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Text(lesson.subject, style = MaterialTheme.typography.titleMedium)
        lesson.room?.let { Text(stringResource(R.string.schedule_room, it)) }
        lesson.teacher?.let { Text(it) }
        lesson.subgroup?.takeIf { it > 0 }?.let { Text(stringResource(R.string.schedule_subgroup, it)) }
        if (lesson.replacement) Text(stringResource(R.string.schedule_replacement))
        if (lesson.graphEntry || lesson.cycleEntry) Text(stringResource(R.string.schedule_special_entry))
        if (edit != null && !lesson.graphEntry && !lesson.cycleEntry && !lesson.cancelled) {
            TextButton(onClick = { edit(lesson) }) { Text(stringResource(R.string.condition_from_lesson)) }
        }
    }
}

@Composable
private fun GroupSearch(model: ScheduleViewModel, close: () -> Unit) {
    val query by model.query.collectAsStateWithLifecycle()
    val year by model.year.collectAsStateWithLifecycle()
    val years by model.years.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    val matches by model.matches.collectAsStateWithLifecycle()
    val status by model.catalogStatus.collectAsStateWithLifecycle()
    val manual by model.manualStatus.collectAsStateWithLifecycle()
    var choosingYear by rememberSaveable { mutableStateOf(false) }
    var groupId by rememberSaveable { mutableStateOf("") }
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            TextButton(onClick = close) { Text(stringResource(R.string.schedule_to_week)) }
            Text(stringResource(R.string.schedule_find_group), style = MaterialTheme.typography.headlineSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column {
                    TextButton(onClick = { choosingYear = true }) { Text(year) }
                    DropdownMenu(expanded = choosingYear, onDismissRequest = { choosingYear = false }) {
                        years.forEach { option ->
                            DropdownMenuItem(text = { Text(option) }, onClick = {
                                model.year.value = option
                                choosingYear = false
                            })
                        }
                    }
                }
                FilterChip(favorites, { model.favorites.value = !favorites }, label = { Text(stringResource(R.string.schedule_favorites)) })
                TextButton(onClick = model::refreshCatalog) { Text(stringResource(R.string.schedule_refresh)) }
            }
            OutlinedTextField(
                query, { model.query.value = it },
                label = { Text(stringResource(R.string.schedule_search_hint)) },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
        }
        item {
            OutlinedTextField(
                groupId, { groupId = it.filter { char -> char in '0'..'9' }.take(19) },
                label = { Text(stringResource(R.string.schedule_manual_id)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            val id = groupId.toLongOrNull()?.takeIf { it > 0 }
            TextButton(onClick = { id?.let { model.openManual(it, close) } }, enabled = id != null && !manual.loading) {
                Text(stringResource(R.string.schedule_open_id))
            }
            if (status.loading || manual.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            status.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            manual.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            if (matches.isEmpty() && !status.loading && status.error == null) Text(stringResource(R.string.schedule_no_groups))
            if (matches.size == 100) Text(stringResource(R.string.schedule_refine_search))
        }
        items(matches, key = { it.group.key.storageKey }) { match ->
            val group = match.group
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = {
                    model.showGroup(group)
                    close()
                }, modifier = Modifier.weight(1f)) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(group.name, style = MaterialTheme.typography.titleMedium)
                        Text(listOfNotNull(group.faculty, group.key.year, group.key.id.toString()).joinToString(" · "))
                    }
                }
                TextButton(onClick = { model.toggleFavorite(group) }) {
                    Text(stringResource(if (match.favorite) R.string.schedule_unfavorite else R.string.schedule_favorite))
                }
            }
            HorizontalDivider()
        }
    }
}
