package org.unialarm.app.domain.alarm

import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.Lesson
import org.unialarm.app.domain.schedule.ScheduleWeek
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.domain.schedule.weekStart
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

internal sealed interface WakeRule {
    data class Fixed(val times: Map<Int, LocalTime>, val fallbackMinutes: Long?) : WakeRule
    data class Relative(val minutes: Long) : WakeRule
    data class Preparation(val gettingReady: Long, val travel: Long, val buffer: Long) : WakeRule
}

internal sealed interface WakeOverride {
    data object Disabled : WakeOverride
    data class At(val time: LocalDateTime, val offset: ZoneOffset? = null) : WakeOverride
}

internal enum class WakeProblem {
    DISABLED, NO_SCHEDULE, UNVERIFIED_DAY, NO_LESSONS, MISSING_FIXED_RULE,
    INVALID_INTERVAL, IN_PAST, AT_OR_AFTER_LESSON, NONEXISTENT_TIME, AMBIGUOUS_TIME,
}

internal sealed interface WakeResult {
    data class Ready(
        val instant: Instant,
        val firstLessons: List<Lesson>,
        val provisional: Boolean,
        val explicitTime: Boolean = false,
    ) : WakeResult

    data class Unavailable(val problem: WakeProblem) : WakeResult
}

internal class WakePlanner(private val clock: Clock) {
    fun calculateWithFallback(
        day: LocalDate,
        group: GroupKey?,
        subgroup: Int?,
        week: ScheduleWeek?,
        rule: WakeRule,
        override: WakeOverride?,
        fallback: LocalTime?,
        conditions: List<WakeCondition> = emptyList(),
    ): WakeResult {
        val result = calculate(day, group, subgroup, week, rule, override, conditions = conditions)
        if (fallback == null || group == null || result !is WakeResult.Unavailable ||
            result.problem !in listOf(WakeProblem.NO_SCHEDULE, WakeProblem.UNVERIFIED_DAY)
        ) return result
        val fallbackResult = calculate(day, group, subgroup, week, rule, WakeOverride.At(day.atTime(fallback)))
        return (fallbackResult as? WakeResult.Ready)?.copy(provisional = true, explicitTime = false) ?: result
    }

    fun calculate(
        day: LocalDate,
        group: GroupKey?,
        subgroup: Int?,
        week: ScheduleWeek?,
        rule: WakeRule,
        override: WakeOverride? = null,
        inputZone: ZoneId = universityZone,
        subgroupSemanticsConfirmed: Boolean = false,
        conditions: List<WakeCondition> = emptyList(),
    ): WakeResult {
        if (override == WakeOverride.Disabled) return unavailable(WakeProblem.DISABLED)
        val applicableWeek = week?.takeIf { it.group.key == group && it.monday == day.weekStart() }
        val scheduled = applicableWeek?.lessonsOn(day).orEmpty().filter {
            it.group == group && !it.cancelled && !it.graphEntry && !it.cycleEntry &&
                (!subgroupSemanticsConfirmed || subgroup == null || it.subgroup in listOf(null, 0, subgroup))
        }
        val scheduledFirst = scheduled.minOfOrNull(Lesson::start)
        val eligible = scheduled.filter { lesson ->
            conditions.firstOrNull { it.affectsAttendance && it.matches(day, lesson, lesson.start == scheduledFirst) }
                ?.action != WakeAction.SKIP_LESSON
        }
        val firstTime = eligible.minOfOrNull(Lesson::start)
        val first = eligible.filter { it.start == firstTime }.distinct()
        val firstInstant = firstTime?.atZone(universityZone)?.toInstant()
        val provisional = applicableWeek?.let {
            it.sourceCache || Duration.between(it.receivedAt, clock.instant()) >= Duration.ofHours(6)
        } == true ||
            first.any { it.subgroup == null || (it.subgroup > 0 && (!subgroupSemanticsConfirmed || subgroup == null)) }
        val condition = if (override == null) conditions.firstOrNull { entry ->
            !entry.affectsAttendance && if (first.isEmpty()) entry.matches(day, null, false)
            else first.any { entry.matches(day, it, true) }
        } else null
        if (condition?.action == WakeAction.DISABLE) return unavailable(WakeProblem.DISABLED)
        val candidate = if (override is WakeOverride.At) {
            resolve(override.time, inputZone, override.offset)
        } else if (condition?.action == WakeAction.AT_TIME && condition.time != null) {
            resolve(day.atTime(condition.time), inputZone, null)
        } else {
            if (applicableWeek == null) return unavailable(WakeProblem.NO_SCHEDULE)
            if (firstInstant == null) {
                val confirmed = !applicableWeek.sourceCache &&
                    (scheduled.isNotEmpty() || day in applicableWeek.verifiedEmptyDays ||
                        (subgroupSemanticsConfirmed && applicableWeek.lessonsOn(day).isNotEmpty() &&
                            applicableWeek.lessonsOn(day).none { it.graphEntry || it.cycleEntry }))
                return unavailable(if (confirmed) WakeProblem.NO_LESSONS else WakeProblem.UNVERIFIED_DAY)
            }
            val configuredRule = if (condition?.action == WakeAction.MINUTES_BEFORE && condition.minutes != null) {
                WakeRule.Relative(condition.minutes)
            } else rule
            automatic(configuredRule, day, first, firstInstant, inputZone)
        }
        val instant = when (candidate) {
            is Candidate.Invalid -> return unavailable(candidate.problem)
            is Candidate.Valid -> candidate.instant
        }
        if (instant <= clock.instant()) return unavailable(WakeProblem.IN_PAST)
        if (firstInstant != null && instant >= firstInstant) return unavailable(WakeProblem.AT_OR_AFTER_LESSON)
        return WakeResult.Ready(instant, first, provisional, override is WakeOverride.At || condition?.action == WakeAction.AT_TIME)
    }

    private fun automatic(
        rule: WakeRule,
        day: LocalDate,
        first: List<Lesson>,
        startsAt: Instant,
        inputZone: ZoneId,
    ): Candidate = when (rule) {
        is WakeRule.Relative -> subtract(startsAt, rule.minutes)
        is WakeRule.Preparation -> subtract(startsAt, rule.gettingReady, rule.travel, rule.buffer)
        is WakeRule.Fixed -> {
            val times = first.map { it.number?.let(rule.times::get) }.distinct()
            val fixedTime = times.singleOrNull()
            if (fixedTime != null) {
                resolve(day.atTime(fixedTime), inputZone, null)
            } else {
                rule.fallbackMinutes?.let { subtract(startsAt, it) }
                    ?: Candidate.Invalid(WakeProblem.MISSING_FIXED_RULE)
            }
        }
    }

    private fun subtract(startsAt: Instant, vararg minutes: Long): Candidate {
        if (minutes.any { it < 0 }) return Candidate.Invalid(WakeProblem.INVALID_INTERVAL)
        return try {
            val total = minutes.fold(0L, Math::addExact)
            Candidate.Valid(startsAt.minusSeconds(Math.multiplyExact(total, 60)))
        } catch (_: ArithmeticException) {
            Candidate.Invalid(WakeProblem.INVALID_INTERVAL)
        } catch (_: java.time.DateTimeException) {
            Candidate.Invalid(WakeProblem.INVALID_INTERVAL)
        }
    }

    private fun resolve(local: LocalDateTime, zone: ZoneId, selected: ZoneOffset?): Candidate {
        val offsets = zone.rules.getValidOffsets(local)
        if (offsets.isEmpty()) return Candidate.Invalid(WakeProblem.NONEXISTENT_TIME)
        val offset = offsets.singleOrNull() ?: selected?.takeIf(offsets::contains)
            ?: return Candidate.Invalid(WakeProblem.AMBIGUOUS_TIME)
        return Candidate.Valid(local.toInstant(offset))
    }

    private fun unavailable(problem: WakeProblem) = WakeResult.Unavailable(problem)

    private sealed interface Candidate {
        data class Valid(val instant: Instant) : Candidate
        data class Invalid(val problem: WakeProblem) : Candidate
    }
}
