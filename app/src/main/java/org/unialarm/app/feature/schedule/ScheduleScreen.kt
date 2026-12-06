package org.unialarm.app.feature.schedule

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.unialarm.app.R
import org.unialarm.app.core.designsystem.ContentCard
import org.unialarm.app.core.designsystem.CalendarDateDialog
import org.unialarm.app.domain.schedule.BrowseLesson
import org.unialarm.app.domain.schedule.Lesson
import org.unialarm.app.domain.schedule.ScheduleWeek
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.domain.schedule.weekStart
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateFormat = DateTimeFormatter.ofPattern("EEEE, dd.MM.yyyy", Locale.forLanguageTag("ru-RU"))
private val timeFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
private val updatedFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ScheduleScreen(model: ScheduleViewModel, editLesson: (Lesson) -> Unit = {}) {
    val group by model.group.collectAsStateWithLifecycle()
    val target by model.viewedTarget.collectAsStateWithLifecycle()
    val details by model.groupDetails.collectAsStateWithLifecycle()
    val primary by model.primary.collectAsStateWithLifecycle()
    val date by model.date.collectAsStateWithLifecycle()
    val weekMode by model.weekMode.collectAsStateWithLifecycle()
    val groupStatus by model.weekStatus.collectAsStateWithLifecycle()
    val targetStatus by model.targetStatus.collectAsStateWithLifecycle()
    val cached by model.week.collectAsStateWithLifecycle()
    val week = cached?.takeIf { it.group.key == group && it.monday == date.weekStart() }
    val targetCached by model.targetWeek.collectAsStateWithLifecycle()
    val targetWeek = targetCached?.takeIf { it.target.key == target?.key && it.monday == date.weekStart() }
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
    val closeSearch = {
        model.closeSearch()
        searching = false
    }
    BackHandler(searching, closeSearch)
    if (searching) {
        ScheduleSearch(model, closeSearch)
        return
    }

    val visibleTarget = target
    val selectedGroup = group.takeIf { visibleTarget == null }
    val status = if (visibleTarget == null) groupStatus else targetStatus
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
            SearchActions { mode ->
                model.openSearch(mode)
                searching = true
            }
        }
        if (selectedGroup == null && visibleTarget == null) {
            item { Text(stringResource(R.string.schedule_status)) }
            return@LazyColumn
        }
        item {
            ContentCard(emphasized = true) {
                if (visibleTarget != null) {
                    val kind = ScheduleSearchMode.forTarget(visibleTarget.key.kind)
                    Text(stringResource(kind.kindLabel), style = MaterialTheme.typography.labelLarge)
                    Text("${visibleTarget.name} · ${visibleTarget.key.year}", style = MaterialTheme.typography.titleLarge)
                    visibleTarget.department?.let { Text(it) }
                    if (primary != null) {
                        TextButton(onClick = model::showPrimary) {
                            Text(stringResource(R.string.schedule_open_primary))
                        }
                    }
                } else if (selectedGroup != null) {
                    val name = visibleDetails?.name ?: week?.group?.name ?: selectedGroup.id.toString()
                    Text("$name · ${selectedGroup.year}", style = MaterialTheme.typography.titleLarge)
                    if (selectedGroup == primary?.key) {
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
            val receivedAt = if (visibleTarget == null) week?.receivedAt else targetWeek?.receivedAt
            val sourceCache = if (visibleTarget == null) week?.sourceCache else targetWeek?.sourceCache
            if (receivedAt != null) {
                Text(stringResource(R.string.schedule_cached, receivedAt.atZone(universityZone).format(updatedFormat)))
                if (sourceCache == true) Text(stringResource(R.string.schedule_source_cache))
            }
        }
        val ownGroup = selectedGroup?.takeIf { it == primary?.key }
        if (ownGroup != null && week != null) {
            item {
                SubgroupPicker(week, primary?.subgroup) { model.setSubgroup(ownGroup, it) }
            }
        }
        val edit = editLesson.takeIf { ownGroup != null }
        val monday = if (visibleTarget == null) week?.monday else targetWeek?.monday
        if (monday != null) {
            val allLessons = if (visibleTarget == null) week?.lessons.orEmpty().map(Lesson::display)
                else targetWeek?.lessons.orEmpty().map(BrowseLesson::display)
            val byDate = allLessons.sortedBy { it.start }.groupBy { it.start.toLocalDate() }
            val verifiedEmpty = if (visibleTarget == null) week?.verifiedEmptyDays.orEmpty() else targetWeek?.verifiedEmptyDays.orEmpty()
            val key = visibleTarget?.key?.storageKey ?: selectedGroup?.storageKey
            if (weekMode) {
                items((0L..6L).map(monday::plusDays), key = { "$key/$it" }) { day ->
                    DayBlock(day, byDate[day].orEmpty(), day in verifiedEmpty, edit)
                }
            } else {
                val lessons = byDate[date].orEmpty()
                if (lessons.isEmpty()) item {
                    ContentCard {
                        Text(stringResource(emptyDayLabel(date in verifiedEmpty)))
                    }
                }
                items(lessons) { lesson -> ContentCard { LessonItem(lesson, edit) } }
            }
        }
    }

    if (confirming && selectedGroup != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(R.string.schedule_set_primary)) },
            text = { Text(stringResource(R.string.schedule_confirm_group, visibleDetails?.name ?: selectedGroup.id.toString(), selectedGroup.year)) },
            dismissButton = { TextButton({ confirming = false }) { Text(stringResource(R.string.action_cancel)) } },
            confirmButton = {
                Button(onClick = {
                    model.setPrimary(selectedGroup)
                    confirming = false
                }) { Text(stringResource(R.string.action_confirm)) }
            },
        )
    }
    if (pickingDate) CalendarDateDialog(date, { pickingDate = false }) { model.date.value = it }
}

@Composable
private fun SearchActions(open: (ScheduleSearchMode) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ScheduleSearchMode.individual.forEach { mode ->
                OutlinedButton(
                    onClick = { open(mode) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                ) {
                    Text(stringResource(mode.title), textAlign = TextAlign.Center)
                }
            }
        }
        Button(onClick = { open(ScheduleSearchMode.ALL) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.schedule_find_all))
        }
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
    DayBlock(day, week.lessonsOn(day).sortedBy { it.start }.map(Lesson::display), day in week.verifiedEmptyDays, edit)
}

@Composable
private fun DayBlock(day: LocalDate, lessons: List<DisplayLesson>, emptyVerified: Boolean, edit: ((Lesson) -> Unit)?) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val actual = lessons.filterNot { it.original?.cancelled == true || it.graphEntry || it.cycleEntry }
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
                        Text(stringResource(emptyDayLabel(emptyVerified)))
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
private fun LessonItem(lesson: DisplayLesson, edit: ((Lesson) -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val time = "${lesson.start.format(timeFormat)}–${lesson.end.format(timeFormat)}"
        Text(if (lesson.number == null) time else stringResource(R.string.schedule_lesson_slot, lesson.number, time),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Text(lesson.subject, style = MaterialTheme.typography.titleMedium)
        lesson.room?.let { Text(stringResource(R.string.schedule_room, it)) }
        lesson.teacher?.let { Text(it) }
        lesson.groupName?.let { Text(stringResource(R.string.schedule_lesson_group, it)) }
        lesson.subgroup?.takeIf { it > 0 }?.let { Text(stringResource(R.string.schedule_subgroup, it)) }
        if (lesson.replacement) Text(stringResource(R.string.schedule_replacement))
        if (lesson.graphEntry || lesson.cycleEntry) Text(stringResource(R.string.schedule_special_entry))
        val original = lesson.original
        if (edit != null && original != null && !lesson.graphEntry && !lesson.cycleEntry && !original.cancelled) {
            TextButton(onClick = { edit(original) }) { Text(stringResource(R.string.condition_from_lesson)) }
        }
    }
}

private fun emptyDayLabel(verified: Boolean) = if (verified) R.string.schedule_empty_day else R.string.schedule_no_confirmed_day

private data class DisplayLesson(
    val start: LocalDateTime,
    val end: LocalDateTime,
    val number: Int?,
    val subgroup: Int?,
    val subject: String,
    val teacher: String?,
    val room: String?,
    val groupName: String?,
    val replacement: Boolean,
    val graphEntry: Boolean,
    val cycleEntry: Boolean,
    val original: Lesson? = null,
)

private fun Lesson.display() = DisplayLesson(start, end, number, subgroup, subject, teacher, room, null, replacement, graphEntry, cycleEntry, this)

private fun BrowseLesson.display() = DisplayLesson(start, end, number, subgroup, subject, teacher, room, groupName, replacement, graphEntry, cycleEntry)

@Composable
private fun ScheduleSearch(model: ScheduleViewModel, close: () -> Unit) {
    val mode by model.searchMode.collectAsStateWithLifecycle()
    val query by model.query.collectAsStateWithLifecycle()
    val year by model.year.collectAsStateWithLifecycle()
    val years by model.years.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    val matches by model.matches.collectAsStateWithLifecycle()
    val status by model.catalogStatus.collectAsStateWithLifecycle()
    val manual by model.manualStatus.collectAsStateWithLifecycle()
    var choosingYear by rememberSaveable { mutableStateOf(false) }
    var typedId by rememberSaveable(mode) { mutableStateOf("") }
    var idMode by rememberSaveable { mutableStateOf(ScheduleSearchMode.GROUP) }
    var choosingIdType by rememberSaveable { mutableStateOf(false) }
    val loading = mode.sources.any { status[it]?.loading == true }
    val visibleMatches = matches.filter { it.mode in mode.sources }
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            TextButton(onClick = close) { Text(stringResource(R.string.schedule_to_week)) }
            Text(stringResource(mode.title), style = MaterialTheme.typography.headlineSmall)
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
                label = { Text(stringResource(mode.hint)) },
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
        }
        item {
            OutlinedTextField(
                typedId, { typedId = it.filter { char -> char in '0'..'9' }.take(19) },
                label = { Text(stringResource(if (mode == ScheduleSearchMode.GROUP) R.string.schedule_manual_id else R.string.schedule_manual_target_id)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(), singleLine = true,
            )
            val id = typedId.toLongOrNull()?.takeIf { it > 0 }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode == ScheduleSearchMode.ALL) {
                    Column {
                        TextButton(onClick = { choosingIdType = true }) { Text(stringResource(idMode.kindLabel)) }
                        DropdownMenu(expanded = choosingIdType, onDismissRequest = { choosingIdType = false }) {
                            ScheduleSearchMode.individual.forEach { option ->
                                DropdownMenuItem(text = { Text(stringResource(option.kindLabel)) }, onClick = {
                                    idMode = option
                                    choosingIdType = false
                                })
                            }
                        }
                    }
                }
                TextButton(
                    onClick = { id?.let { model.openManual(if (mode == ScheduleSearchMode.ALL) idMode else mode, it, close) } },
                    enabled = id != null && !manual.loading,
                ) { Text(stringResource(R.string.schedule_open_id)) }
            }
            if (loading || manual.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            mode.sources.forEach { source ->
                status[source]?.error?.let { error ->
                    val message = if (mode == ScheduleSearchMode.ALL) {
                        stringResource(R.string.schedule_catalog_error, stringResource(source.kindLabel), stringResource(error))
                    } else stringResource(error)
                    Text(message, color = MaterialTheme.colorScheme.error)
                }
            }
            manual.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            if (visibleMatches.isEmpty() && !loading && mode.sources.none { status[it]?.error != null }) {
                Text(stringResource(if (mode == ScheduleSearchMode.GROUP) R.string.schedule_no_groups else R.string.schedule_no_matches))
            }
            if (visibleMatches.groupingBy { it.mode }.eachCount().values.any { it == 100 }) {
                Text(stringResource(if (mode == ScheduleSearchMode.GROUP) R.string.schedule_refine_search else R.string.schedule_refine_catalogs))
            }
        }
        items(visibleMatches, key = { it.key }) { match ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = {
                    model.showMatch(match)
                    close()
                }, modifier = Modifier.weight(1f)) {
                    Column(Modifier.fillMaxWidth()) {
                        if (mode == ScheduleSearchMode.ALL) Text(stringResource(match.mode.kindLabel), style = MaterialTheme.typography.labelMedium)
                        Text(match.name, style = MaterialTheme.typography.titleMedium)
                        Text(match.details)
                    }
                }
                TextButton(onClick = { model.toggleFavorite(match) }) {
                    Text(stringResource(if (match.favorite) R.string.schedule_unfavorite else R.string.schedule_favorite))
                }
            }
            HorizontalDivider()
        }
    }
}
