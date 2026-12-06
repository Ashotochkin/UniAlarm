package org.unialarm.app.domain.alarm

import kotlinx.serialization.Serializable
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.universityZone
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

internal const val scheduledCheckRetries = 3

internal fun shouldRetryScheduleCheck(attemptIndex: Int, validSnapshot: Boolean) =
    !validSnapshot && attemptIndex < scheduledCheckRetries

internal fun outageAlarmAt(day: LocalDate, now: Instant): Instant? =
    day.atTime(scheduleErrorAlarm).atZone(universityZone).toInstant().takeIf { it > now }

internal data class CheckBatch(val day: LocalDate, val group: GroupKey, val subgroup: Int?, val options: AutomationOptions) {
    val times: List<LocalTime> get() = options.checkTimes
    val key: String get() = "$day/${group.storageKey}/$subgroup/${options.primaryBackend}/${options.reserveMinutes}/${times.joinToString(",")}"
}

@Serializable
internal data class CheckProgress(
    val outcomes: Map<String, Boolean> = emptyMap(),
    val failedRequests: Map<String, Int> = emptyMap(),
    val finalized: Boolean = false,
    val offeredAtMillis: Long? = null,
) {
    val offeredAt: Instant? get() = offeredAtMillis?.let(Instant::ofEpochMilli)
    val allFailed: Boolean get() = outcomes.isNotEmpty() && outcomes.values.none { it }

    fun finishedFor(times: List<LocalTime>) = times.all { it.toString() in outcomes }
    fun requiresFallback(times: List<LocalTime>) = finishedFor(times) && allFailed
    fun previousFailures(time: LocalTime): Int = failedRequests[time.toString()] ?: 0
    fun fail(time: LocalTime) = copy(failedRequests = failedRequests + (time.toString() to previousFailures(time) + 1))
    fun record(time: LocalTime, success: Boolean) = copy(outcomes = outcomes + (time.toString() to success))
}
