package org.unialarm.app.domain.alarm

import org.unialarm.app.domain.schedule.Lesson
import org.unialarm.app.domain.schedule.searchKey
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.serialization.Serializable

@Serializable
internal enum class WakeAction { SKIP_LESSON, INCLUDE_LESSON, MINUTES_BEFORE, AT_TIME, DISABLE, USE_BASE }

internal data class WakeCondition(
    val id: String,
    val action: WakeAction,
    val from: LocalDate? = null,
    val through: LocalDate? = null,
    val weekdays: Set<DayOfWeek> = emptySet(),
    val subjects: Set<String> = emptySet(),
    val lessonNumber: Int? = null,
    val onlyFirst: Boolean = false,
    val minutes: Long? = null,
    val time: LocalTime? = null,
    val enabled: Boolean = true,
) {
    val affectsAttendance get() = action == WakeAction.SKIP_LESSON || action == WakeAction.INCLUDE_LESSON

    fun matches(day: LocalDate, lesson: Lesson?, isFirst: Boolean): Boolean =
        enabled && (from == null || day >= from) && (through == null || day <= through) &&
            (weekdays.isEmpty() || day.dayOfWeek in weekdays) &&
            (subjects.isEmpty() || (lesson != null && subjects.any { searchKey(lesson.subject) == searchKey(it) })) &&
            (lessonNumber == null || lesson?.number == lessonNumber) && (!onlyFirst || isFirst)

    fun exceptionFor(day: LocalDate) = copy(
        action = when (action) {
            WakeAction.SKIP_LESSON -> WakeAction.INCLUDE_LESSON
            WakeAction.INCLUDE_LESSON -> WakeAction.SKIP_LESSON
            else -> WakeAction.USE_BASE
        },
        from = day, through = day, enabled = true, minutes = null, time = null,
    )
}
