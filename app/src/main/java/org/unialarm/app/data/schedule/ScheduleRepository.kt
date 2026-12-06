package org.unialarm.app.data.schedule

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.unialarm.app.core.database.CachedWeek
import org.unialarm.app.core.database.GroupCatalogRow
import org.unialarm.app.core.database.GroupFavorite
import org.unialarm.app.core.database.GroupRow
import org.unialarm.app.core.database.GroupVisit
import org.unialarm.app.core.database.LessonRow
import org.unialarm.app.core.database.UniAlarmDatabase
import org.unialarm.app.core.database.WeekRow
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.Lesson
import org.unialarm.app.domain.schedule.ScheduleException
import org.unialarm.app.domain.schedule.ScheduleWeek
import org.unialarm.app.domain.schedule.StudyGroup
import org.unialarm.app.domain.schedule.searchKey
import org.unialarm.app.domain.schedule.weekStart
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicLong

internal data class GroupMatch(val group: StudyGroup, val favorite: Boolean)

internal class ScheduleRepository(
    private val source: DstuScheduleSource,
    private val database: UniAlarmDatabase,
    private val clock: Clock,
) {
    private val groups = database.groups()
    private val schedules = database.schedule()
    private val catalogMutex = Mutex()
    private val weekMutex = Mutex()
    private val catalogRefreshes = RecentRefreshes()
    private val weekRefreshes = RecentRefreshes()

    val cachedYears: Flow<List<String>> = groups.cachedYears()

    suspend fun years(): List<String> = source.years()

    suspend fun findById(key: GroupKey, day: LocalDate): StudyGroup = try {
        refreshWeek(key, day)
    } catch (e: ScheduleException) {
        // The envelope can identify a group even when publication for this week is incomplete.
        e.group ?: throw e
    }

    fun search(year: String, query: String, favorites: Boolean): Flow<List<GroupMatch>> =
        groups.search(year, searchKey(query), favorites).map { matches ->
            matches.map { GroupMatch(it.group.domain(), it.favorite) }
        }

    fun group(key: GroupKey): Flow<StudyGroup?> =
        groups.observeGroup(key.storageKey).map { it?.domain() }

    fun observeWeek(key: GroupKey, day: LocalDate): Flow<ScheduleWeek?> =
        schedules.observe(cacheKey(key, day)).map { it?.domain() }

    fun observeSubjects(key: GroupKey): Flow<List<String>> = schedules.subjects(key.source, key.year, key.id)
        .map { names -> names.map(String::trim).filter(String::isNotEmpty).distinctBy(::searchKey).sortedBy(::searchKey) }

    suspend fun refreshCatalog(year: String, force: Boolean = false) {
        val before = catalogRefreshes.generation()
        catalogMutex.withLock {
            val stamp = groups.catalogTimestamp("dstu", year)
            if (catalogRefreshes.completedAfter(year, before) || !force && isFresh(stamp, Duration.ofDays(1))) return@withLock
            val rows = source.groups(year).map { it.row(listed = true) }
            database.withTransaction {
                groups.delistCatalog("dstu", year)
                groups.updateGroups(rows)
                groups.updateCatalog(GroupCatalogRow("dstu", year, clock.millis()))
            }
            catalogRefreshes.recordSuccess(year)
        }
    }

    suspend fun refreshWeek(key: GroupKey, day: LocalDate, force: Boolean = false): StudyGroup {
        val before = weekRefreshes.generation()
        return weekMutex.withLock {
            val id = cacheKey(key, day)
            val previous = schedules.metadata(id)
            if (previous != null && !previous.sourceCache &&
                (weekRefreshes.completedAfter(id, before) || !force && isFresh(previous.receivedAt, Duration.ofHours(6)))
            ) {
                return@withLock StudyGroup(key, previous.groupName)
            }
            val snapshot = source.week(key, day.weekStart())
            val oldPublished = previous?.publishedAt?.let(LocalDateTime::parse)
            val newPublished = snapshot.publishedAt
            // A stale upstream cache or an older publication cannot downgrade a validated week.
            if (previous != null && ((!previous.sourceCache && snapshot.sourceCache) ||
                    (oldPublished != null && newPublished != null && newPublished < oldPublished))
            ) {
                throw ScheduleException(ScheduleException.Reason.INVALID_RESPONSE)
            }
            database.withTransaction {
                groups.rememberGroup(snapshot.group.row(listed = false))
                schedules.save(snapshot.row(id))
                schedules.removeLessons(id)
                schedules.insertLessons(snapshot.lessons.mapIndexed { index, lesson -> lesson.row(id, index) })
            }
            if (!snapshot.sourceCache) weekRefreshes.recordSuccess(id)
            snapshot.group
        }
    }

    suspend fun recordVisit(group: StudyGroup) = database.withTransaction {
        groups.rememberGroup(group.row(listed = false))
        groups.visit(GroupVisit(group.key.storageKey, clock.millis()))
        groups.trimHistory()
    }

    suspend fun toggleFavorite(group: StudyGroup) = database.withTransaction {
        val key = group.key.storageKey
        groups.rememberGroup(group.row(listed = false))
        if (groups.removeFavorite(key) == 0) groups.addFavorite(GroupFavorite(key))
    }

    private fun isFresh(stamp: Long?, duration: Duration) = isFresh(stamp, duration, clock)
}

internal fun isFresh(stamp: Long?, duration: Duration, clock: Clock): Boolean {
    val age = stamp?.let { Duration.between(Instant.ofEpochMilli(it), clock.instant()) } ?: return false
    return !age.isNegative && age < duration
}

internal class RecentRefreshes {
    private val version = AtomicLong()
    private val completed = LinkedHashMap<String, Long>()

    fun generation(): Long = version.get()
    fun completedAfter(key: String, generation: Long): Boolean = (completed[key] ?: 0L) > generation

    fun recordSuccess(key: String) {
        completed.remove(key)
        completed[key] = version.incrementAndGet()
        if (completed.size > 24) completed.remove(completed.keys.first())
    }
}

private fun cacheKey(key: GroupKey, day: LocalDate) = "${key.storageKey}/${day.weekStart()}"

private fun StudyGroup.row(listed: Boolean) = GroupRow(
    key.storageKey, key.source, key.year, key.id, name, searchKey(name), faculty, course, listed,
)

private fun GroupRow.domain() = StudyGroup(GroupKey(year, sourceId, source), name, faculty, course)

private fun ScheduleWeek.row(id: String) = WeekRow(
    id, group.key.source, group.key.id, group.key.year, group.name, monday.toString(),
    receivedAt.toEpochMilli(), publishedAt?.toString(), sourceCache, verifiedEmptyDays.joinToString(","),
)

private fun Lesson.row(id: String, index: Int) = LessonRow(
    id, index, sourceId, start.toString(), end.toString(), number, subgroup, subject, teacher, room,
    replacement, graphEntry, cycleEntry, weekType,
)

private fun CachedWeek.domain(): ScheduleWeek {
    val key = GroupKey(week.academicYear, week.groupId, week.source)
    return ScheduleWeek(
        StudyGroup(key, week.groupName),
        LocalDate.parse(week.monday),
        lessons.sortedBy { it.position }.map {
            Lesson(
                key, it.sourceId, LocalDateTime.parse(it.start), LocalDateTime.parse(it.end),
                it.number, it.subgroup, it.subject, it.teacher, it.room, it.replacement,
                it.graphEntry, it.cycleEntry, weekType = it.weekType,
            )
        },
        Instant.ofEpochMilli(week.receivedAt),
        week.publishedAt?.let(LocalDateTime::parse),
        week.sourceCache,
        week.verifiedEmptyDays.split(",").filter(String::isNotEmpty).map(LocalDate::parse).toSet(),
    )
}
