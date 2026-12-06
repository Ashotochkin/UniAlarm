package org.unialarm.app.core.database

import androidx.room.Dao
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "groups", indices = [Index("year", "nameKey")])
internal data class GroupRow(
    @PrimaryKey val groupKey: String,
    val source: String,
    val year: String,
    val sourceId: Long,
    val name: String,
    val nameKey: String,
    val faculty: String?,
    val course: Int?,
    val listed: Boolean,
)

@Entity(tableName = "group_catalogs", primaryKeys = ["source", "year"])
internal data class GroupCatalogRow(val source: String, val year: String, val receivedAt: Long)

@Entity(tableName = "group_favorites")
internal data class GroupFavorite(@PrimaryKey val groupKey: String)

@Entity(tableName = "group_history")
internal data class GroupVisit(@PrimaryKey val groupKey: String, val visitedAt: Long)

internal data class GroupMatchRow(@Embedded val group: GroupRow, val favorite: Boolean)

@Dao
internal interface GroupDao {
    @Query(
        """
        SELECT g.*, f.groupKey IS NOT NULL AS favorite
        FROM groups AS g
        LEFT JOIN group_favorites AS f USING(groupKey)
        LEFT JOIN group_history AS h USING(groupKey)
        WHERE ((:favoritesOnly AND f.groupKey IS NOT NULL)
            OR (NOT :favoritesOnly AND g.year = :year AND
                (g.listed OR f.groupKey IS NOT NULL OR h.groupKey IS NOT NULL)))
            AND (:term = '' OR instr(g.nameKey, :term) > 0)
        ORDER BY CASE WHEN g.nameKey = :term THEN 0
                      WHEN instr(g.nameKey, :term) = 1 THEN 1 ELSE 2 END,
            CASE WHEN :term = '' THEN h.visitedAt END DESC, favorite DESC, g.nameKey, g.sourceId
        LIMIT 100
        """,
    )
    fun search(year: String, term: String, favoritesOnly: Boolean): Flow<List<GroupMatchRow>>

    @Query("SELECT * FROM groups WHERE groupKey = :key")
    fun observeGroup(key: String): Flow<GroupRow?>

    @Query("SELECT year FROM group_catalogs ORDER BY year DESC")
    fun cachedYears(): Flow<List<String>>

    @Query("SELECT receivedAt FROM group_catalogs WHERE source = :source AND year = :year")
    suspend fun catalogTimestamp(source: String, year: String): Long?

    @Query("UPDATE groups SET listed = 0 WHERE source = :source AND year = :year")
    suspend fun delistCatalog(source: String, year: String)

    @Upsert
    suspend fun updateGroups(groups: List<GroupRow>)

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun rememberGroup(group: GroupRow)

    @Upsert
    suspend fun updateCatalog(catalog: GroupCatalogRow)

    @Upsert
    suspend fun visit(visit: GroupVisit)

    @Query("DELETE FROM group_history WHERE groupKey NOT IN (SELECT groupKey FROM group_history ORDER BY visitedAt DESC LIMIT 50)")
    suspend fun trimHistory()

    @Query("DELETE FROM group_favorites WHERE groupKey = :key")
    suspend fun removeFavorite(key: String): Int

    @Insert(onConflict = androidx.room.OnConflictStrategy.IGNORE)
    suspend fun addFavorite(favorite: GroupFavorite)
}

@Entity(tableName = "schedule_weeks")
internal data class WeekRow(
    @PrimaryKey val cacheKey: String,
    val source: String,
    val groupId: Long,
    val academicYear: String,
    val groupName: String,
    val monday: String,
    val receivedAt: Long,
    val publishedAt: String?,
    val sourceCache: Boolean,
    val verifiedEmptyDays: String,
)

@Entity(tableName = "schedule_lessons", primaryKeys = ["cacheKey", "position"])
internal data class LessonRow(
    val cacheKey: String,
    val position: Int,
    val sourceId: Long,
    val start: String,
    val end: String,
    val number: Int?,
    val subgroup: Int?,
    val subject: String,
    val teacher: String?,
    val room: String?,
    val replacement: Boolean,
    val graphEntry: Boolean,
    val cycleEntry: Boolean,
    val weekType: Int?,
)

internal data class CachedWeek(
    @Embedded val week: WeekRow,
    @Relation(parentColumn = "cacheKey", entityColumn = "cacheKey")
    val lessons: List<LessonRow>,
)

@Dao
internal interface ScheduleDao {
    @Query("""
        SELECT DISTINCT lesson.subject FROM schedule_lessons AS lesson
        JOIN schedule_weeks AS week ON lesson.cacheKey = week.cacheKey
        WHERE week.source = :source AND week.academicYear = :year AND week.groupId = :groupId
          AND NOT lesson.graphEntry AND NOT lesson.cycleEntry
    """)
    fun subjects(source: String, year: String, groupId: Long): Flow<List<String>>

    @Transaction
    @Query("SELECT * FROM schedule_weeks WHERE cacheKey = :key")
    fun observe(key: String): Flow<CachedWeek?>

    @Query("SELECT * FROM schedule_weeks WHERE cacheKey = :key")
    suspend fun metadata(key: String): WeekRow?

    @Upsert
    suspend fun save(week: WeekRow)

    @Insert
    suspend fun insertLessons(lessons: List<LessonRow>)

    @Query("DELETE FROM schedule_lessons WHERE cacheKey = :key")
    suspend fun removeLessons(key: String)
}

@Database(
    entities = [
        GroupRow::class, GroupCatalogRow::class, GroupFavorite::class, GroupVisit::class,
        WeekRow::class, LessonRow::class, NativeAlarmRow::class, AlarmHistoryRow::class,
        TargetRow::class, TargetCatalogRow::class, TargetSavedRow::class, BrowseWeekRow::class, BrowseLessonRow::class,
    ],
    version = 5,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3),
        AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5),
    ],
    exportSchema = true,
)
internal abstract class UniAlarmDatabase : RoomDatabase() {
    abstract fun groups(): GroupDao
    abstract fun schedule(): ScheduleDao
    abstract fun browse(): BrowseDao
    abstract fun alarms(): NativeAlarmDao
}
