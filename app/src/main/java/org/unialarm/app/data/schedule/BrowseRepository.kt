package org.unialarm.app.data.schedule

import androidx.room.withTransaction
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.unialarm.app.core.database.BrowseLessonRow
import org.unialarm.app.core.database.BrowseWeekRow
import org.unialarm.app.core.database.CachedBrowseWeek
import org.unialarm.app.core.database.TargetCatalogRow
import org.unialarm.app.core.database.TargetRow
import org.unialarm.app.core.database.TargetSavedRow
import org.unialarm.app.core.database.UniAlarmDatabase
import org.unialarm.app.domain.schedule.BrowseLesson
import org.unialarm.app.domain.schedule.BrowseWeek
import org.unialarm.app.domain.schedule.ScheduleTarget
import org.unialarm.app.domain.schedule.TargetKey
import org.unialarm.app.domain.schedule.TargetKind
import org.unialarm.app.domain.schedule.TargetScheduleException
import org.unialarm.app.domain.schedule.searchKey
import org.unialarm.app.domain.schedule.weekStart
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

internal data class TargetMatch(val target: ScheduleTarget, val favorite: Boolean)

internal class BrowseRepository(
    private val source: DstuBrowseSource,
    private val database: UniAlarmDatabase,
    private val clock: Clock,
) {
    private val dao = database.browse()
    private val catalogLocks = TargetKind.entries.associateWith { Mutex() }
    private val catalogRefreshes = TargetKind.entries.associateWith { RecentRefreshes() }
    private val weekMutex = Mutex()
    private val weekRefreshes = RecentRefreshes()

    val cachedYears = dao.cachedYears()

    fun search(kind: TargetKind, year: String, query: String, favorites: Boolean) =
        dao.search(kind.name, year, searchKey(query), favorites).map { rows ->
            rows.map { TargetMatch(it.target.domain(), it.favorite) }
        }

    fun observeWeek(target: ScheduleTarget, day: LocalDate) = dao.observeWeek(cacheKey(target.key, day)).map {
        it?.domain(target, day.weekStart())
    }

    suspend fun refreshCatalog(kind: TargetKind, year: String, force: Boolean = false) {
        val refreshes = catalogRefreshes.getValue(kind)
        val before = refreshes.generation()
        catalogLocks.getValue(kind).withLock {
            val stamp = dao.catalogTimestamp(kind.name, year)
            if (refreshes.completedAfter(year, before) || !force && isFresh(stamp, Duration.ofDays(1), clock)) return
            val rows = source.catalog(kind, year).map { it.row(listed = true) }
            database.withTransaction {
                dao.delistCatalog(kind.name, year)
                dao.updateTargets(rows)
                dao.updateCatalog(TargetCatalogRow(kind.name, year, clock.millis()))
            }
            refreshes.recordSuccess(year)
        }
    }

    suspend fun findById(key: TargetKey, day: LocalDate): ScheduleTarget {
        dao.target(key.storageKey)?.let { return it.domain() }
        return try {
            refreshWeek(key, day)
        } catch (e: TargetScheduleException) {
            e.target ?: throw e
        }
    }

    suspend fun refreshWeek(key: TargetKey, day: LocalDate, force: Boolean = false): ScheduleTarget {
        val before = weekRefreshes.generation()
        return weekMutex.withLock {
            val cacheKey = cacheKey(key, day)
            val known = dao.target(key.storageKey)?.domain()
            val old = dao.metadata(cacheKey)
            if (known != null && old != null && !old.sourceCache &&
                (weekRefreshes.completedAfter(cacheKey, before) || !force && isFresh(old.receivedAt, Duration.ofHours(6), clock))
            ) return@withLock known
            val week = source.week(key, known, day.weekStart())
            val oldPublished = dateTime(old?.publishedAt)
            val newPublished = week.publishedAt
            if (old != null && ((!old.sourceCache && week.sourceCache) ||
                    (oldPublished != null && newPublished != null && newPublished < oldPublished))
            ) invalid()
            database.withTransaction {
                dao.remember(week.target.row(listed = false))
                dao.saveWeek(BrowseWeekRow(
                    cacheKey, week.receivedAt.toEpochMilli(), newPublished?.toString(),
                    week.sourceCache, week.verifiedEmptyDays.joinToString(","),
                ))
                dao.removeLessons(cacheKey)
                dao.insertLessons(week.lessons.mapIndexed { index, lesson -> lesson.row(cacheKey, index) })
            }
            if (!week.sourceCache) weekRefreshes.recordSuccess(cacheKey)
            week.target
        }
    }

    suspend fun recordVisit(target: ScheduleTarget) = database.withTransaction {
        val key = target.key.storageKey
        dao.remember(target.row(listed = false))
        dao.savePreference(TargetSavedRow(key, dao.saved(key)?.favorite == true, clock.millis()))
        dao.trimHistory()
    }

    suspend fun toggleFavorite(target: ScheduleTarget) = database.withTransaction {
        val key = target.key.storageKey
        dao.remember(target.row(listed = false))
        val old = dao.saved(key)
        dao.savePreference(TargetSavedRow(key, old?.favorite != true, old?.visitedAt))
        dao.trimHistory()
    }
}

private fun cacheKey(key: TargetKey, day: LocalDate) = "${key.storageKey}/${day.weekStart()}"

private fun ScheduleTarget.row(listed: Boolean) =
    TargetRow(key.storageKey, key.kind.name, key.year, key.id, name, searchKey(name), department, listed)

private fun TargetRow.domain() = ScheduleTarget(TargetKey(TargetKind.valueOf(kind), year, sourceId), name, department)

private fun BrowseLesson.row(key: String, index: Int) = BrowseLessonRow(
    key, index, start.toString(), end.toString(), number, subgroup, subject, teacher, room, groupName,
    replacement, graphEntry, cycleEntry,
)

private fun CachedBrowseWeek.domain(target: ScheduleTarget, monday: LocalDate) = BrowseWeek(
    target, monday, lessons.sortedBy { it.position }.map {
        BrowseLesson(
            LocalDateTime.parse(it.start), LocalDateTime.parse(it.end), it.number, it.subgroup, it.subject,
            it.teacher, it.room, it.groupName, it.replacement, it.graphEntry, it.cycleEntry,
        )
    },
    Instant.ofEpochMilli(week.receivedAt), dateTime(week.publishedAt), week.sourceCache,
    week.verifiedEmptyDays.split(",").filter(String::isNotEmpty).map(LocalDate::parse).toSet(),
)
