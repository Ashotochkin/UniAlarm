package org.unialarm.app.domain.schedule

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.text.Normalizer
import java.util.Locale

internal val universityZone: ZoneId = ZoneId.of("Europe/Moscow")

internal fun LocalDate.weekStart(): LocalDate =
    with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

internal fun LocalDate.academicYear(): String =
    (if (monthValue >= 9) year else year - 1).let { "$it-${it + 1}" }

internal fun searchKey(name: String): String =
    Normalizer.normalize(name, Normalizer.Form.NFC)
        .lowercase(Locale.ROOT)
        .replace(Regex("[\\s\\p{Z}]+"), " ")
        .trim()

internal data class GroupKey(val year: String, val id: Long, val source: String = "dstu") {
    val storageKey: String get() = "$source/$year/$id"
}

internal data class StudyGroup(
    val key: GroupKey,
    val name: String,
    val faculty: String? = null,
    val course: Int? = null,
)

internal data class Lesson(
    val group: GroupKey,
    val sourceId: Long,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val number: Int?,
    val subgroup: Int?,
    val subject: String,
    val teacher: String?,
    val room: String?,
    val replacement: Boolean = false,
    val graphEntry: Boolean = false,
    val cycleEntry: Boolean = false,
    val cancelled: Boolean = false,
    val weekType: Int? = null,
)

internal data class ScheduleWeek(
    val group: StudyGroup,
    val monday: LocalDate,
    val lessons: List<Lesson>,
    val receivedAt: Instant,
    val publishedAt: LocalDateTime?,
    val sourceCache: Boolean,
    val verifiedEmptyDays: Set<LocalDate> = emptySet(),
) {
    fun lessonsOn(date: LocalDate): List<Lesson> = lessons.filter { it.start.toLocalDate() == date }
}

internal class ScheduleException(val reason: Reason, val group: StudyGroup? = null) : Exception(reason.name) {
    enum class Reason { INVALID_RESPONSE, UNKNOWN_GROUP, UNPUBLISHED_WEEK, API_REJECTED }
}
