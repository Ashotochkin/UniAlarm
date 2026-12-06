package org.unialarm.app.domain.schedule

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

internal enum class TargetKind { TEACHER, ROOM }

internal data class TargetKey(val kind: TargetKind, val year: String, val id: Long) {
    val storageKey: String get() = "dstu/${kind.name}/$year/$id"
}

internal data class ScheduleTarget(val key: TargetKey, val name: String, val department: String? = null)

internal data class BrowseLesson(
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
)

internal data class BrowseWeek(
    val target: ScheduleTarget,
    val monday: LocalDate,
    val lessons: List<BrowseLesson>,
    val receivedAt: Instant,
    val publishedAt: LocalDateTime?,
    val sourceCache: Boolean,
    val verifiedEmptyDays: Set<LocalDate>,
)

internal class TargetScheduleException(val target: ScheduleTarget? = null) : Exception()
