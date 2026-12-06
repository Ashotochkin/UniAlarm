package org.unialarm.app.feature.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.SerializationException
import org.unialarm.app.R
import org.unialarm.app.data.schedule.BrowseRepository
import org.unialarm.app.data.schedule.ScheduleRepository
import org.unialarm.app.data.settings.GroupPreferences
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.ScheduleTarget
import org.unialarm.app.domain.schedule.TargetKey
import org.unialarm.app.domain.schedule.TargetScheduleException
import org.unialarm.app.domain.schedule.ScheduleWeek
import org.unialarm.app.domain.schedule.ScheduleException
import org.unialarm.app.domain.schedule.StudyGroup
import org.unialarm.app.domain.schedule.academicYear
import org.unialarm.app.domain.schedule.searchKey
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.domain.schedule.weekStart
import retrofit2.HttpException
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException

internal data class LoadingState(val loading: Boolean = false, val error: Int? = null)
internal data class WeekRequest(val group: GroupKey?, val monday: LocalDate)
private data class SearchRequest(val mode: ScheduleSearchMode, val year: String, val query: String, val favorites: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
internal class ScheduleViewModel(
    private val repository: ScheduleRepository,
    private val browse: BrowseRepository,
    private val preferences: GroupPreferences,
    private val clock: Clock,
    private val requestSync: () -> Unit,
) : ViewModel() {
    fun today(): LocalDate = LocalDate.now(clock.withZone(universityZone))

    val date = MutableStateFlow(today())
    val pickerRequested = MutableStateFlow(false)
    val weekMode = MutableStateFlow(false)
    val query = MutableStateFlow("")
    val year = MutableStateFlow(today().academicYear())
    val favorites = MutableStateFlow(false)
    val searchMode = MutableStateFlow(ScheduleSearchMode.GROUP)
    val weekStatus = MutableStateFlow(LoadingState())
    val targetStatus = MutableStateFlow(LoadingState())
    val catalogStatus = MutableStateFlow<Map<ScheduleSearchMode, LoadingState>>(emptyMap())
    val manualStatus = MutableStateFlow(LoadingState())
    val primary = preferences.primary.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val viewed = MutableStateFlow<GroupKey?>(null)
    val viewedTarget = MutableStateFlow<ScheduleTarget?>(null)
    private val weekRefresh = MutableStateFlow(0)
    private val catalogRefresh = MutableStateFlow(0)
    private val onlineYears = MutableStateFlow<List<String>>(emptyList())
    private var manualJob: kotlinx.coroutines.Job? = null
    private var yearJob: kotlinx.coroutines.Job? = null
    private var homeJob: kotlinx.coroutines.Job? = null
    private val homeDay = MutableStateFlow(today())

    val years = combine(onlineYears, repository.cachedYears, browse.cachedYears, year) { remote, groups, targets, selected ->
        (remote + groups + targets + selected).distinct().sortedDescending()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val matches = combine(searchMode, year, query, favorites, ::SearchRequest)
        .flatMapLatest { search ->
            val sources = search.mode.sources.map { mode ->
                val kind = mode.targetKind
                if (kind == null) {
                    repository.search(search.year, search.query, search.favorites).map { rows -> rows.map { SearchMatch.Group(it) } }
                } else {
                    browse.search(kind, search.year, search.query, search.favorites).map { rows -> rows.map { SearchMatch.Target(it) } }
                }
            }
            combine(sources) { results ->
                if (search.mode != ScheduleSearchMode.ALL) return@combine results.single()
                val term = searchKey(search.query)
                if (term.isEmpty()) {
                    // Keep all three categories visible at the start of the combined list.
                    (0 until results.maxOf { it.size }).flatMap { index -> results.mapNotNull { it.getOrNull(index) } }
                } else {
                    results.flatMap { it }.sortedWith(compareBy<SearchMatch> {
                        val name = searchKey(it.name)
                        when {
                            name == term -> 0
                            name.startsWith(term) -> 1
                            else -> 2
                        }
                    }.thenByDescending { it.favorite }.thenBy { searchKey(it.name) })
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val group = combine(primary, viewed) { own, browsing -> browsing ?: own?.key }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val groupDetails = group.flatMapLatest { key -> key?.let(repository::group) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val primaryDetails = primary.map { it?.key }.distinctUntilChanged()
        .flatMapLatest { key -> key?.let(repository::group) ?: flowOf(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val homeWeeks = combine(primary, homeDay, ::Pair).flatMapLatest { (selected, today) ->
        val key = selected?.key ?: return@flatMapLatest flowOf(emptyList())
        val tomorrow = today.plusDays(1)
        if (today.weekStart() == tomorrow.weekStart()) {
            repository.observeWeek(key, today).map { listOfNotNull(it) }
        } else {
            combine(repository.observeWeek(key, today), repository.observeWeek(key, tomorrow)) { a, b -> listOfNotNull(a, b) }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList<ScheduleWeek>())
    private val monday = date.map(LocalDate::weekStart).distinctUntilChanged()
    private val request = combine(group, viewedTarget, monday) { key, target, day ->
        WeekRequest(key.takeIf { target == null }, day)
    }.distinctUntilChanged()
    private val targetRequest = combine(viewedTarget, monday, ::Pair).distinctUntilChanged()
    val targetWeek = targetRequest.flatMapLatest { (target, day) ->
        target?.let { browse.observeWeek(it, day) } ?: flowOf(null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val week = request.flatMapLatest { (key, monday) ->
        key?.let { repository.observeWeek(it, monday) } ?: flowOf(null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch {
            var handledRefresh = 0
            combine(request, weekRefresh, ::Pair).collectLatest { (selected, retry) ->
                val force = retry != handledRefresh && viewedTarget.value == null
                handledRefresh = retry
                val key = selected.group
                weekStatus.value = if (key == null) LoadingState() else LoadingState(loading = true)
                if (key != null) {
                    weekStatus.value = attempt { repository.refreshWeek(key, selected.monday, force) }
                }
            }
        }
        viewModelScope.launch {
            var handledRefresh = 0
            combine(targetRequest, weekRefresh, ::Pair).collectLatest { (request, retry) ->
                val force = retry != handledRefresh
                handledRefresh = retry
                val (target, day) = request
                targetStatus.value = if (target == null) LoadingState() else LoadingState(loading = true)
                if (target != null) {
                    targetStatus.value = attempt { browse.refreshWeek(target.key, day, force) }
                }
            }
        }
        viewModelScope.launch {
            var handledRefresh = 0
            combine(searchMode, year, catalogRefresh, ::Triple).collectLatest { (mode, selected, retry) ->
                if (retry == 0) return@collectLatest
                val force = retry > handledRefresh && retry > 1
                handledRefresh = retry
                catalogStatus.value = mode.sources.associateWith { LoadingState(loading = true) }
                coroutineScope {
                    mode.sources.forEach { source ->
                        launch {
                            val result = attempt {
                                val kind = source.targetKind
                                if (kind == null) repository.refreshCatalog(selected, force)
                                else browse.refreshCatalog(kind, selected, force)
                            }
                            catalogStatus.update { it + (source to result) }
                        }
                    }
                }
            }
        }
    }

    fun openSearch(mode: ScheduleSearchMode) {
        if (mode != searchMode.value) {
            catalogStatus.value = emptyMap()
            query.value = ""
            favorites.value = false
            searchMode.value = mode
        }
        manualStatus.value = LoadingState()
        catalogRefresh.compareAndSet(0, 1)
        if (onlineYears.value.isEmpty() && yearJob?.isActive != true) {
            yearJob = viewModelScope.launch { attempt { onlineYears.value = repository.years() } }
        }
    }

    fun requestPicker() {
        openSearch(ScheduleSearchMode.GROUP)
        pickerRequested.value = true
    }

    fun closeSearch() {
        manualJob?.cancel()
        manualStatus.value = LoadingState()
    }

    fun now(): Instant = clock.instant()

    fun refreshOnEntry(alarmDay: LocalDate) = viewModelScope.launch {
        val main = preferences.primary.first()?.key
        val today = today()
        homeDay.value = today
        val selectedTarget = viewedTarget.value
        if (selectedTarget != null) weekRefresh.update { it + 1 }
        val selection = WeekRequest((viewed.value ?: main).takeIf { selectedTarget == null }, date.value.weekStart())
        val targets = buildSet {
            if (selection.group != null) add(selection)
            if (main != null) {
                add(WeekRequest(main, today.weekStart()))
                add(WeekRequest(main, today.plusDays(1).weekStart()))
                add(WeekRequest(main, alarmDay.weekStart()))
            }
        }
        var updatedPrimary = false
        for (target in targets) {
            val key = checkNotNull(target.group)
            if (target == selection) weekStatus.value = LoadingState(loading = true)
            val result = attempt { repository.refreshWeek(key, target.monday, force = true) }
            if (target == selection && viewedTarget.value == null && (viewed.value ?: preferences.primary.first()?.key) == key &&
                date.value.weekStart() == target.monday
            ) weekStatus.value = result
            if (key == main && result.error == null) updatedPrimary = true
        }
        if (updatedPrimary && preferences.primary.first()?.key == main) requestSync()
    }

    fun refreshHome(force: Boolean = false) {
        val key = primary.value?.key ?: return
        val today = today()
        homeDay.value = today
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            listOf(today.weekStart(), today.plusDays(1).weekStart()).distinct().forEach { monday ->
                attempt { repository.refreshWeek(key, monday, force) }
            }
        }
    }

    fun refreshCatalog() { catalogRefresh.update { it + 1 } }
    fun refreshWeek() { weekRefresh.update { it + 1 } }

    private fun openGroup(value: StudyGroup) {
        viewed.value = value.key
        viewedTarget.value = null
        viewModelScope.launch { repository.recordVisit(value) }
    }

    fun openManual(mode: ScheduleSearchMode, id: Long, onSuccess: () -> Unit) {
        if (id <= 0 || manualJob?.isActive == true) return
        val selectedYear = year.value
        val day = date.value.forAcademicYear(selectedYear)
        manualJob = viewModelScope.launch {
            manualStatus.value = LoadingState(loading = true)
            manualStatus.value = attempt {
                val kind = mode.targetKind
                if (kind == null) {
                    val found = repository.findById(GroupKey(selectedYear, id), day)
                    date.value = day
                    openGroup(found)
                } else {
                    val found = browse.findById(TargetKey(kind, selectedYear, id), day)
                    openTarget(found)
                }
                onSuccess()
            }
        }
    }

    private fun showGroup(value: StudyGroup) {
        date.value = date.value.forAcademicYear(value.key.year)
        openGroup(value)
    }

    fun showPrimary() {
        date.value = today().forAcademicYear(primary.value?.key?.year ?: today().academicYear())
        viewed.value = null
        viewedTarget.value = null
    }

    fun showMatch(match: SearchMatch) = when (match) {
        is SearchMatch.Group -> showGroup(match.group)
        is SearchMatch.Target -> openTarget(match.target)
    }

    private fun openTarget(target: ScheduleTarget) {
        date.value = date.value.forAcademicYear(target.key.year)
        viewedTarget.value = target
        viewModelScope.launch { browse.recordVisit(target) }
    }

    fun setPrimary(key: GroupKey) {
        viewModelScope.launch {
            preferences.setPrimary(key)
            requestSync()
        }
    }

    fun setSubgroup(key: GroupKey, value: Int?) {
        viewModelScope.launch {
            preferences.selectSubgroup(key, value)
            requestSync()
        }
    }

    fun toggleFavorite(match: SearchMatch) {
        viewModelScope.launch {
            when (match) {
                is SearchMatch.Group -> repository.toggleFavorite(match.group)
                is SearchMatch.Target -> browse.toggleFavorite(match.target)
            }
        }
    }

    private fun LocalDate.forAcademicYear(selectedYear: String): LocalDate =
        if (academicYear() == selectedYear) this else {
            val september = LocalDate.of(selectedYear.substringBefore('-').toInt(), 9, 15)
            // Same month when opening a past group so a published teaching week is usually available.
            if (selectedYear < today().academicYear()) {
                withYear(if (monthValue >= 9) september.year else september.year + 1)
            } else {
                september
            }
        }

    private suspend fun attempt(block: suspend () -> Unit): LoadingState = try {
        block()
        LoadingState()
    } catch (e: CancellationException) {
        throw e
    } catch (e: TargetScheduleException) {
        LoadingState(error = if (e.target == null) R.string.schedule_unknown_target else R.string.schedule_unpublished)
    } catch (e: ScheduleException) {
        LoadingState(error = when (e.reason) {
            ScheduleException.Reason.UNKNOWN_GROUP -> R.string.schedule_unknown_group
            ScheduleException.Reason.UNPUBLISHED_WEEK -> R.string.schedule_unpublished
            ScheduleException.Reason.INVALID_RESPONSE -> R.string.schedule_invalid_response
            ScheduleException.Reason.API_REJECTED -> R.string.network_error_api_rejected
        })
    } catch (_: SerializationException) {
        LoadingState(error = R.string.schedule_invalid_response)
    } catch (_: DateTimeParseException) {
        LoadingState(error = R.string.schedule_invalid_response)
    } catch (_: HttpException) {
        LoadingState(error = R.string.schedule_server_error)
    } catch (_: IOException) {
        LoadingState(error = R.string.schedule_network_error)
    }
}
