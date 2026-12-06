package org.unialarm.app.feature.alarms

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.unialarm.app.data.schedule.ScheduleRepository
import org.unialarm.app.data.settings.GroupPreferences
import org.unialarm.app.data.settings.WakePreferences
import org.unialarm.app.data.settings.AutomationPreferences
import org.unialarm.app.domain.alarm.WakeOverride
import org.unialarm.app.domain.alarm.WakeCondition
import org.unialarm.app.domain.alarm.WakePlanner
import org.unialarm.app.domain.alarm.WakeRule
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.domain.schedule.weekStart
import java.time.Clock
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
internal class WakeViewModel(
    private val repository: ScheduleRepository,
    groups: GroupPreferences,
    private val preferences: WakePreferences,
    automation: AutomationPreferences,
    private val clock: Clock,
    private val disablePlannedAlarm: suspend (LocalDate) -> Unit,
    private val requestSync: () -> Unit,
) : ViewModel() {
    private val planner = WakePlanner(clock)
    val day = MutableStateFlow(LocalDate.now(clock.withZone(universityZone)).plusDays(1))
    val rule = preferences.rule.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val conditions = preferences.conditions.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val subjects = groups.primary.map { it?.key }.flatMapLatest { key ->
        key?.let(repository::observeSubjects) ?: flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val selection = combine(day, groups.primary, ::Pair)
    val exception = day.flatMapLatest { chosen -> preferences.override(chosen).map { chosen to it } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, day.value to null)
    private val schedule = selection.flatMapLatest { (chosen, group) ->
        group?.key?.let { repository.observeWeek(it, chosen) } ?: flowOf(null)
    }
    val preview = combine(selection, schedule, combine(rule, conditions, ::Pair), exception, automation.options) { (chosen, group), week, (policy, extra), manual, options ->
        chosen to if (policy == null && extra.isEmpty() && (manual.first != chosen || manual.second == null)) null else {
            planner.calculateWithFallback(
                chosen, group?.key, group?.subgroup,
                week?.takeIf { it.group.key == group?.key && it.monday == chosen.weekStart() },
                policy ?: WakeRule.Relative(0),
                override = manual.second.takeIf { manual.first == chosen },
                fallback = options.fallbackTime,
                conditions = extra,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), day.value to null)

    private var refreshing = false

    fun open() {
        if (refreshing) return
        refreshing = true
        viewModelScope.launch {
            selection.collectLatest { (chosen, group) ->
                if (group != null) {
                    try {
                        repository.refreshWeek(group.key, chosen)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // The preview continues to use the last valid local snapshot.
                    }
                }
            }
        }
    }

    fun today(): LocalDate = LocalDate.now(clock.withZone(universityZone))

    fun editConditions(transform: (List<WakeCondition>) -> List<WakeCondition>) {
        viewModelScope.launch {
            preferences.editConditions(transform)
            requestSync()
        }
    }

    fun save(rule: WakeRule) { viewModelScope.launch {
        preferences.save(rule)
        requestSync()
    } }
    fun save(override: WakeOverride?) {
        val chosen = day.value
        viewModelScope.launch {
            preferences.save(chosen, override)
            if (override == WakeOverride.Disabled) disablePlannedAlarm(chosen)
            requestSync()
        }
    }
}
