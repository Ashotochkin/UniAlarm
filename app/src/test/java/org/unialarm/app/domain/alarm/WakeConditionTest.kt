package org.unialarm.app.domain.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.Lesson
import org.unialarm.app.domain.schedule.ScheduleWeek
import org.unialarm.app.domain.schedule.StudyGroup
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.domain.schedule.weekStart
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class WakeConditionTest {
    private val now = Instant.parse("2026-12-06T09:00:00Z")
    private val planner = WakePlanner(Clock.fixed(now, ZoneOffset.UTC))
    private val monday = LocalDate.parse("2026-12-07")
    private val group = GroupKey("2026-2027", 123)
    private val russian = "Иностранный язык как русский"
    private val base = WakeRule.Relative(100)
    private val weekdayFirst = WakeCondition(
        "weekday", WakeAction.MINUTES_BEFORE, weekdays = DayOfWeek.values().take(5).toSet(), onlyFirst = true, minutes = 120,
    )
    private val skipRussian = WakeCondition("skip", WakeAction.SKIP_LESSON, subjects = setOf("  иностранный ЯЗЫК   как русский "))

    @Test
    fun weekdayFirstPairUses120MinutesAndWeekendUses100() {
        val saturday = monday.plusDays(5)
        assertEquals(LocalTime.of(6, 30), wakeTime(monday, listOf(lesson(monday, 1, russian)), listOf(weekdayFirst)))
        assertEquals(LocalTime.of(6, 50), wakeTime(saturday, listOf(lesson(saturday, 1, russian)), listOf(weekdayFirst)))
    }

    @Test
    fun skippedSubjectUsesNextAttendedPairAndSpecificDateCanIncludeItAgain() {
        val lessons = listOf(lesson(monday, 2, "Математика"), lesson(monday, 1, russian))
        val include = skipRussian.copy(id = "include", action = WakeAction.INCLUDE_LESSON, from = monday, through = monday)
        assertEquals(LocalTime.of(8, 30), wakeTime(monday, lessons, listOf(skipRussian, weekdayFirst)))
        assertEquals(LocalTime.of(6, 30), wakeTime(monday, lessons, listOf(include, skipRussian, weekdayFirst)))
        assertEquals(LocalTime.of(8, 30), wakeTime(monday, lessons, listOf(include.copy(enabled = false), skipRussian, weekdayFirst)))
    }

    @Test
    fun weeklyDisableLosesToHigherPriorityAndManualDateOverride() {
        val first = lesson(monday, 1, russian)
        val weekOff = WakeCondition("weekly", WakeAction.DISABLE, from = monday, through = monday.plusDays(6))
        val high = WakeCondition("slot", WakeAction.AT_TIME, lessonNumber = 1, time = LocalTime.of(5, 15))
        assertEquals(WakeResult.Unavailable(WakeProblem.DISABLED), plan(monday, listOf(first), listOf(weekOff, high)))
        assertEquals(LocalTime.of(5, 15), wakeTime(monday, listOf(first), listOf(high, weekOff)))
        val manual = WakeOverride.At(monday.atTime(7, 0))
        val marked = plan(monday, listOf(first), listOf(weekOff, high), manual) as WakeResult.Ready
        assertEquals(manual.time.toLocalTime(), marked.instant.atZone(universityZone).toLocalTime())
        assertEquals(LocalTime.of(6, 50), wakeTime(monday.plusDays(7), listOf(lesson(monday.plusDays(7), 1, russian)), listOf(weekOff)))
    }

    @Test
    fun skippingEveryPublishedLessonDoesNotCreateAnAlarm() {
        assertEquals(WakeResult.Unavailable(WakeProblem.NO_LESSONS), plan(monday, listOf(lesson(monday, 1, russian)), listOf(skipRussian)))
        assertFalse(skipRussian.matches(monday, lesson(monday, 1, "$russian 2"), true))
    }

    @Test
    fun anySelectedSubjectCanMatchAndOtherSubjectsRemainEligible() {
        val filter = skipRussian.copy(subjects = setOf(russian, "Физика"))
        val lessons = listOf(lesson(monday, 1, russian), lesson(monday, 1, " физика "), lesson(monday, 2, "Математика"))
        val next = plan(monday, lessons, listOf(filter)) as WakeResult.Ready
        assertEquals(listOf("Математика"), next.firstLessons.map { it.subject })
    }

    @Test
    fun scopedExceptionCanRestoreBaseTimeWithoutChangingTheOriginalRule() {
        val lessons = listOf(lesson(monday, 1, russian))
        val restore = weekdayFirst.exceptionFor(monday).copy(id = "exception")
        assertEquals(LocalTime.of(6, 50), wakeTime(monday, lessons, listOf(restore, weekdayFirst)))
        val tuesday = monday.plusDays(1)
        assertEquals(LocalTime.of(6, 30), wakeTime(tuesday, listOf(lesson(tuesday, 1, russian)), listOf(restore, weekdayFirst)))
    }

    private fun wakeTime(day: LocalDate, lessons: List<Lesson>, conditions: List<WakeCondition>): LocalTime =
        (plan(day, lessons, conditions) as WakeResult.Ready).instant.atZone(universityZone).toLocalTime()

    private fun plan(day: LocalDate, lessons: List<Lesson>, conditions: List<WakeCondition>, override: WakeOverride? = null) =
        planner.calculate(day, group, null, ScheduleWeek(StudyGroup(group, "ТЕСТ"), day.weekStart(),
            lessons, now, null, false), base, override, conditions = conditions)

    private fun lesson(day: LocalDate, number: Int, subject: String): Lesson {
        val start = day.atTime(if (number == 1) 8 else 10, 30)
        return Lesson(group, number.toLong(), start, start.plusMinutes(90), number, 0, subject, null, null)
    }
}
