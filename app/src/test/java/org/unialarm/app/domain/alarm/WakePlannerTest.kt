package org.unialarm.app.domain.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.Lesson
import org.unialarm.app.domain.schedule.ScheduleWeek
import org.unialarm.app.domain.schedule.StudyGroup
import org.unialarm.app.domain.schedule.weekStart
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

class WakePlannerTest {
    private val now = Instant.parse("2026-11-29T10:00:00Z")
    private val day = LocalDate.parse("2026-11-30")
    private val key = GroupKey("2026-2027", 73349)
    private val planner = WakePlanner(Clock.fixed(now, ZoneOffset.UTC))

    @Test
    fun choosesEarliestActualStartAndKeepsParallelLessons() {
        val early = lesson(2, 8, 7)
        val late = lesson(1, 10, 1)
        val parallel = early.copy(sourceId = 3, subject = "Семинар")
        val schedule = week(late, early, parallel, early)
        val result = calculate(WakeRule.Relative(90), schedule) as WakeResult.Ready
        assertEquals(Instant.parse("2026-11-30T03:30:00Z"), result.instant)
        assertEquals(listOf(early, parallel), result.firstLessons)
    }

    @Test
    fun fixedAndPreparationModesUseRuleInputs() {
        val schedule = week(lesson(1, 9, 3))
        val fixed = WakeRule.Fixed(mapOf(3 to LocalTime.of(6, 40)), null)
        assertEquals(Instant.parse("2026-11-30T03:40:00Z"), ready(fixed, schedule))
        assertEquals(Instant.parse("2026-11-30T04:30:00Z"), ready(WakeRule.Preparation(25, 50, 15), schedule))
        assertEquals(
            WakeResult.Unavailable(WakeProblem.MISSING_FIXED_RULE),
            calculate(WakeRule.Fixed(emptyMap(), null), schedule),
        )
        assertEquals(Instant.parse("2026-11-30T05:30:00Z"), ready(WakeRule.Fixed(emptyMap(), 30), schedule))
    }

    @Test
    fun dateGroupCancelledAndGraphAreFilteredAndSubgroupIsConservative() {
        val other = lesson(1, 7, 1).copy(subgroup = 2)
        val mine = lesson(2, 9, 2).copy(subgroup = 1)
        val schedule = week(
            lesson(3, 5, 1).copy(cancelled = true),
            lesson(4, 5, 1).copy(group = key.copy(id = 9)),
            lesson(5, 5, 1).copy(graphEntry = true),
            lesson(6, 5, 1).copy(start = day.plusDays(1).atTime(5, 0)),
            other, mine,
        )
        val rule = WakeRule.Relative(30)
        val safe = planner.calculate(day, key, 1, schedule, rule) as WakeResult.Ready
        assertEquals(listOf(other), safe.firstLessons)
        assertTrue(safe.provisional)
        val verified = planner.calculate(day, key, 1, schedule, rule, subgroupSemanticsConfirmed = true) as WakeResult.Ready
        assertEquals(listOf(mine), verified.firstLessons)
    }

    @Test
    fun overrideWorksOfflineAndRetainsDayAcrossMidnight() {
        val whenToRing = day.minusDays(1).atTime(23, 40)
        val manual = planner.calculate(day, key, null, null, WakeRule.Relative(90), WakeOverride.At(whenToRing))
        assertEquals(Instant.parse("2026-11-29T20:40:00Z"), (manual as WakeResult.Ready).instant)
        assertEquals(
            WakeResult.Unavailable(WakeProblem.DISABLED),
            planner.calculate(day, key, null, week(), WakeRule.Relative(90), WakeOverride.Disabled),
        )
        assertEquals(
            Instant.parse("2026-11-29T19:00:00Z"),
            ready(WakeRule.Relative(180), week(lesson(1, 1, 1))),
        )
    }

    @Test
    fun validatesTimeIntervalsAndKnownVersusUnknownAbsence() {
        assertEquals(WakeResult.Unavailable(WakeProblem.NO_SCHEDULE), calculate(WakeRule.Relative(20), null))
        assertEquals(WakeResult.Unavailable(WakeProblem.UNVERIFIED_DAY), calculate(WakeRule.Relative(20), week()))
        assertEquals(WakeResult.Unavailable(WakeProblem.NO_LESSONS), calculate(WakeRule.Relative(20), week().copy(verifiedEmptyDays = setOf(day))))
        assertEquals(WakeResult.Unavailable(WakeProblem.INVALID_INTERVAL), calculate(WakeRule.Relative(-1), week(lesson(1, 8, 1))))
        assertEquals(WakeResult.Unavailable(WakeProblem.IN_PAST), calculate(WakeRule.Relative(2_000), week(lesson(1, 8, 1))))
        assertEquals(WakeResult.Unavailable(WakeProblem.AT_OR_AFTER_LESSON), calculate(WakeRule.Relative(0), week(lesson(1, 8, 1))))
    }

    @Test
    fun dstGapAndOverlapInUserZoneAreValidated() {
        val berlin = ZoneId.of("Europe/Berlin")
        val spring = LocalDate.parse("2027-03-28")
        val fall = LocalDate.parse("2027-10-31")
        val rule = WakeRule.Relative(30)
        fun result(date: LocalDate, offset: ZoneOffset? = null) =
            planner.calculate(date, key, null, null, rule, WakeOverride.At(date.atTime(2, 30), offset), berlin)
        assertEquals(WakeResult.Unavailable(WakeProblem.NONEXISTENT_TIME), result(spring))
        assertEquals(WakeResult.Unavailable(WakeProblem.AMBIGUOUS_TIME), result(fall))
        assertEquals(Instant.parse("2027-10-31T01:30:00Z"), (result(fall, ZoneOffset.ofHours(1)) as WakeResult.Ready).instant)
    }

    private fun lesson(id: Long, hour: Int, number: Int) = Lesson(
        key, id, day.atTime(hour, 0), day.atTime(hour, 45), number, 0, "Предмет", null, null,
    )

    private fun week(vararg lessons: Lesson) =
        ScheduleWeek(StudyGroup(key, "ВПР11"), day.weekStart(), lessons.toList(), now, null, false)

    private fun calculate(rule: WakeRule, week: ScheduleWeek?) = planner.calculate(day, key, null, week, rule)

    private fun ready(rule: WakeRule, week: ScheduleWeek) = (calculate(rule, week) as WakeResult.Ready).instant
}
