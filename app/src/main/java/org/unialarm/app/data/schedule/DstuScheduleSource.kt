package org.unialarm.app.data.schedule

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.Lesson
import org.unialarm.app.domain.schedule.ScheduleException
import org.unialarm.app.domain.schedule.ScheduleException.Reason
import org.unialarm.app.domain.schedule.ScheduleWeek
import org.unialarm.app.domain.schedule.StudyGroup
import retrofit2.HttpException
import java.io.IOException
import java.time.Clock
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeParseException

internal class DstuScheduleSource(private val api: DstuApi, private val clock: Clock) {
    suspend fun years(): List<String> = api.years().requiredData().years
        .takeIf { it.isNotEmpty() && it.all(::validAcademicYear) }
        ?.distinct()?.sortedDescending() ?: invalid()

    suspend fun groups(year: String): List<StudyGroup> {
        val groups = api.groups(year).requiredData().map { row ->
            if (row.id <= 0 || row.name.isBlank() || row.yearName != year) invalid()
            StudyGroup(GroupKey(year, row.id), row.name.trim(), row.facul, row.kurs)
        }.distinct()
        if (groups.isEmpty() || groups.distinctBy { it.key }.size != groups.size) invalid()
        return groups
    }

    suspend fun week(key: GroupKey, monday: LocalDate): ScheduleWeek {
        require(monday.dayOfWeek == DayOfWeek.MONDAY)
        val week = api.schedule(key.id, monday.toString(), key.year).requiredData()
        val info = week.info
        val name = info.group.name?.trim().takeUnless { it.isNullOrEmpty() }
            ?: throw ScheduleException(Reason.UNKNOWN_GROUP)
        if (info.group.groupID != key.id || info.group.year != key.year ||
            dateTime(info.date) != monday.atStartOfDay() ||
            dateTime(info.lastDate) != monday.plusDays(7).atStartOfDay()
        ) invalid()
        val group = StudyGroup(key, name)
        if (week.rasp.isEmpty()) throw ScheduleException(Reason.UNPUBLISHED_WEEK, group)
        val lessons = week.rasp.map { row -> lesson(row, group, monday, week.isCyclicalSchedule) }
            .distinct().sortedWith(compareBy(Lesson::start, Lesson::sourceId))
        val occupiedDays = lessons.map { it.start.toLocalDate() }.toSet()
        val possibleEmpty = (0L..5L).map(monday::plusDays).filterNot(occupiedDays::contains)
        val verifiedEmpty = if (possibleEmpty.isEmpty() || info.fixedInCache || week.isCyclicalSchedule) {
            emptySet()
        } else {
            verifyEmptyDays(key, monday, occupiedDays, possibleEmpty)
        }
        return ScheduleWeek(
            group, monday, lessons, clock.instant(), dateTime(info.dateUploadingRasp),
            info.fixedInCache, verifiedEmpty,
        )
    }

    private suspend fun verifyEmptyDays(
        key: GroupKey,
        monday: LocalDate,
        occupied: Set<LocalDate>,
        candidates: List<LocalDate>,
    ): Set<LocalDate> = try {
        val result = api.dates(key.id, key.year).requiredData()
        val published = result.dates.map(LocalDate::parse).toSet()
        val lower = LocalDate.parse(result.minDate)
        val upper = LocalDate.parse(result.maxDate)
        val lastPublished = published.maxOrNull()
        if (occupied != published.filter { it >= monday && it < monday.plusDays(7) }.toSet() ||
            lastPublished == null || published.any { it !in lower..upper }
        ) {
            emptySet()
        } else {
            candidates.filter { it in lower..lastPublished }.toSet()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        emptySet()
    } catch (_: HttpException) {
        emptySet()
    } catch (_: SerializationException) {
        emptySet()
    } catch (_: DateTimeParseException) {
        emptySet()
    } catch (_: ScheduleException) {
        emptySet()
    }

    private fun lesson(row: LessonDto, group: StudyGroup, monday: LocalDate, cyclic: Boolean): Lesson {
        val start = dateTime(row.start) ?: invalid()
        val end = dateTime(row.end) ?: invalid()
        val day = dateTime(row.day)?.toLocalDate() ?: invalid()
        val matchesGroup = row.groupId == group.key.id ||
            ((row.groupId == null || row.groupId == 0L) && row.groupName?.trim() == group.name)
        if (!matchesGroup || (row.year != null && row.year != group.key.year) || day != start.toLocalDate() ||
            day < monday || day >= monday.plusDays(7) || end <= start ||
            (row.startTime != null && LocalTime.parse(row.startTime) != start.toLocalTime()) ||
            (row.endTime != null && LocalTime.parse(row.endTime) != end.toLocalTime())
        ) invalid()
        return Lesson(
            group = group.key,
            sourceId = row.id,
            start = start,
            end = end,
            number = row.number?.takeIf { it > 0 },
            subgroup = row.subgroup?.takeIf { it >= 0 },
            subject = row.subject?.takeIf { it.isNotBlank() } ?: invalid(),
            teacher = row.teacher?.takeIf { it.isNotBlank() },
            room = row.room?.takeIf { it.isNotBlank() },
            replacement = row.replacement == true,
            graphEntry = row.graphEntry == true,
            cycleEntry = cyclic || row.cycleEntry == true,
            weekType = row.weekType,
        )
    }
}

private val yearPattern = Regex("[0-9]{4}-[0-9]{4}")

private fun validAcademicYear(value: String): Boolean =
    yearPattern.matches(value) && value.take(4).toInt() + 1 == value.takeLast(4).toInt()

private fun dateTime(value: String?): LocalDateTime? = value?.let(LocalDateTime::parse)

private fun <T> Envelope<T>.requiredData(): T = data?.takeIf { state == 1 } ?: invalid()

private fun invalid(): Nothing = throw ScheduleException(Reason.INVALID_RESPONSE)
