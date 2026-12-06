package org.unialarm.app.domain.alarm

import java.time.Duration
import java.time.Instant
import java.time.LocalTime

internal enum class AlarmBackend { NATIVE, SYSTEM_CLOCK }

internal val defaultScheduleChecks = listOf(LocalTime.of(18, 0), LocalTime.of(20, 0))
internal val scheduleErrorAlarm = LocalTime.of(6, 30)

internal data class AutomationOptions(
    val enabled: Boolean = false,
    val primaryBackend: AlarmBackend = AlarmBackend.NATIVE,
    val reserveMinutes: Long? = null,
    val fallbackTime: LocalTime? = null,
    val checkTimes: List<LocalTime> = defaultScheduleChecks,
) {
    val usesNative: Boolean get() = primaryBackend == AlarmBackend.NATIVE || reserveMinutes != null
    val usesSystemClock: Boolean get() = primaryBackend == AlarmBackend.SYSTEM_CLOCK || reserveMinutes != null

    fun nativeTime(at: Instant) = if (primaryBackend == AlarmBackend.NATIVE) at else at.plusSeconds((reserveMinutes ?: 0) * 60)
    fun clockTime(at: Instant) = if (primaryBackend == AlarmBackend.SYSTEM_CLOCK) at else at.plusSeconds((reserveMinutes ?: 0) * 60)
}

internal sealed interface StudyAlarmChange {
    data object Keep : StudyAlarmChange
    data object Cancel : StudyAlarmChange
    data class Set(val at: Instant) : StudyAlarmChange
}

internal fun studyAlarmChange(
    current: NativeAlarm?,
    result: WakeResult,
    options: AutomationOptions,
    now: Instant,
    refreshed: Boolean,
    replaceNearAlarm: Boolean = false,
): StudyAlarmChange {
    if (current != null && (!current.automatic || current.phase == AlarmPhase.RINGING)) return StudyAlarmChange.Keep
    val nearAlarm = current != null && current.at <= now.plus(Duration.ofHours(2))
    return when (result) {
        is WakeResult.Ready -> {
            val at = options.nativeTime(result.instant)
            when {
                at <= now || at == current?.at -> StudyAlarmChange.Keep
                current != null && at > current.at && ((nearAlarm && !replaceNearAlarm) || !refreshed || result.provisional) ->
                    StudyAlarmChange.Keep
                else -> StudyAlarmChange.Set(at)
            }
        }
        is WakeResult.Unavailable -> when (result.problem) {
            WakeProblem.DISABLED -> StudyAlarmChange.Cancel
            WakeProblem.NO_LESSONS -> if (refreshed && (!nearAlarm || replaceNearAlarm)) StudyAlarmChange.Cancel else StudyAlarmChange.Keep
            else -> StudyAlarmChange.Keep
        }
    }
}
