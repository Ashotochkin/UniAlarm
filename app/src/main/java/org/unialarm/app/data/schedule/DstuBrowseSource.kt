package org.unialarm.app.data.schedule

import org.unialarm.app.domain.schedule.BrowseLesson
import org.unialarm.app.domain.schedule.BrowseWeek
import org.unialarm.app.domain.schedule.ScheduleTarget
import org.unialarm.app.domain.schedule.TargetKey
import org.unialarm.app.domain.schedule.TargetKind
import org.unialarm.app.domain.schedule.TargetScheduleException
import org.unialarm.app.domain.schedule.searchKey
import org.unialarm.app.domain.schedule.weekStart
import java.time.Clock
import java.time.LocalDate

internal class DstuBrowseSource(private val requests: DstuRequests, private val clock: Clock) {
    suspend fun catalog(kind: TargetKind, year: String): List<ScheduleTarget> = requests.execute { api ->
        val records = when (kind) {
            TargetKind.TEACHER -> api.teachers(year)
            TargetKind.ROOM -> api.rooms(year)
        }.requiredData()
        val targets = records.filter { it.name.isNotBlank() && !it.idFromRasp }.map {
            if (it.id <= 0) invalid()
            ScheduleTarget(TargetKey(kind, year, it.id), it.name.trim(), it.kaf?.trim()?.takeIf(String::isNotEmpty))
        }.distinct()
        if (targets.isEmpty() || targets.distinctBy { it.key }.size != targets.size) invalid()
        targets
    }

    suspend fun week(key: TargetKey, known: ScheduleTarget?, monday: LocalDate): BrowseWeek = requests.execute { api ->
        require(monday == monday.weekStart())
        val teacherId = key.id.takeIf { key.kind == TargetKind.TEACHER }
        val roomId = key.id.takeIf { key.kind == TargetKind.ROOM }
        val response = api.targetSchedule(teacherId, roomId, monday.toString(), key.year).requiredData()
        val info = response.info
        val name = (if (teacherId != null) info.prepod else info.aud)?.name?.trim()
        if (name.isNullOrEmpty()) throw TargetScheduleException()
        if (info.year != key.year || dateTime(info.date) != monday.atStartOfDay() ||
            dateTime(info.lastDate) != monday.plusDays(7).atStartOfDay() ||
            (roomId != null && known != null && searchKey(known.name) != searchKey(name))
        ) invalid()
        val target = known ?: ScheduleTarget(key, name)
        if (response.rasp.isEmpty()) throw TargetScheduleException(target)
        val lessons = response.rasp.map { row ->
            if ((teacherId != null && row.teacherId != teacherId) ||
                (roomId != null && row.room?.let(::searchKey) != searchKey(name)) ||
                (row.year != null && row.year != key.year)
            ) invalid()
            val (start, end) = lessonTimes(row, monday)
            BrowseLesson(
                start, end, row.number?.takeIf { it > 0 }, row.subgroup?.takeIf { it >= 0 },
                row.subject?.takeIf { it.isNotBlank() } ?: invalid(), row.teacher?.takeIf(String::isNotBlank),
                row.room?.takeIf(String::isNotBlank), row.groupName?.takeIf(String::isNotBlank),
                row.replacement == true, row.graphEntry == true, response.isCyclicalSchedule || row.cycleEntry == true,
            )
        }.distinct().sortedBy { it.start }
        val occupied = lessons.map { it.start.toLocalDate() }.toSet()
        val candidates = (0L..6L).map(monday::plusDays).filterNot(occupied::contains)
        val verified = if (candidates.isEmpty() || info.fixedInCache || response.isCyclicalSchedule) {
            emptySet()
        } else {
            verifyEmptyDays(monday, occupied, candidates) { api.targetDates(teacherId, roomId, key.year) }
        }
        BrowseWeek(target, monday, lessons, clock.instant(), dateTime(info.dateUploadingRasp), info.fixedInCache, verified)
    }
}
