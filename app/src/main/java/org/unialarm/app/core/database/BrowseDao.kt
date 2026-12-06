package org.unialarm.app.core.database

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "browse_targets", indices = [Index("kind", "year", "nameKey")])
internal data class TargetRow(
    @PrimaryKey val targetKey: String,
    val kind: String,
    val year: String,
    val sourceId: Long,
    val name: String,
    val nameKey: String,
    val department: String?,
    val listed: Boolean,
)

@Entity(tableName = "browse_catalogs", primaryKeys = ["kind", "year"])
internal data class TargetCatalogRow(val kind: String, val year: String, val receivedAt: Long)

@Entity(tableName = "browse_saved")
internal data class TargetSavedRow(@PrimaryKey val targetKey: String, val favorite: Boolean, val visitedAt: Long?)

internal data class TargetMatchRow(@Embedded val target: TargetRow, val favorite: Boolean)

@Entity(tableName = "browse_weeks")
internal data class BrowseWeekRow(
    @PrimaryKey val cacheKey: String,
    val receivedAt: Long,
    val publishedAt: String?,
    val sourceCache: Boolean,
    val verifiedEmptyDays: String,
)

@Entity(tableName = "browse_lessons", primaryKeys = ["cacheKey", "position"])
internal data class BrowseLessonRow(
    val cacheKey: String,
    val position: Int,
    val start: String,
    val end: String,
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

internal data class CachedBrowseWeek(
    @Embedded val week: BrowseWeekRow,
    @Relation(parentColumn = "cacheKey", entityColumn = "cacheKey")
    val lessons: List<BrowseLessonRow>,
)

@Dao
internal interface BrowseDao {
    @Query("""
        SELECT t.*, COALESCE(s.favorite, 0) AS favorite
        FROM browse_targets AS t LEFT JOIN browse_saved AS s USING(targetKey)
        WHERE t.kind = :kind AND ((:favoritesOnly AND s.favorite) OR
            (NOT :favoritesOnly AND t.year = :year AND (t.listed OR s.favorite OR s.visitedAt IS NOT NULL)))
            AND (:term = '' OR instr(t.nameKey, :term) > 0)
        ORDER BY CASE WHEN t.nameKey = :term THEN 0
                      WHEN instr(t.nameKey, :term) = 1 THEN 1 ELSE 2 END,
            CASE WHEN :term = '' THEN s.visitedAt END DESC, favorite DESC, t.nameKey, t.sourceId
        LIMIT 100
    """)
    fun search(kind: String, year: String, term: String, favoritesOnly: Boolean): Flow<List<TargetMatchRow>>

    @Query("SELECT * FROM browse_targets WHERE targetKey = :key")
    suspend fun target(key: String): TargetRow?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun remember(target: TargetRow)

    @Query("SELECT receivedAt FROM browse_catalogs WHERE kind = :kind AND year = :year")
    suspend fun catalogTimestamp(kind: String, year: String): Long?

    @Query("SELECT DISTINCT year FROM browse_catalogs ORDER BY year DESC")
    fun cachedYears(): Flow<List<String>>

    @Query("UPDATE browse_targets SET listed = 0 WHERE kind = :kind AND year = :year")
    suspend fun delistCatalog(kind: String, year: String)

    @Upsert
    suspend fun updateTargets(targets: List<TargetRow>)

    @Upsert
    suspend fun updateCatalog(catalog: TargetCatalogRow)

    @Query("SELECT * FROM browse_saved WHERE targetKey = :key")
    suspend fun saved(key: String): TargetSavedRow?

    @Upsert
    suspend fun savePreference(preference: TargetSavedRow)

    @Query("""
        DELETE FROM browse_saved WHERE NOT favorite AND targetKey NOT IN (
            SELECT targetKey FROM browse_saved WHERE visitedAt IS NOT NULL ORDER BY visitedAt DESC LIMIT 50
        )
    """)
    suspend fun trimHistory()

    @Transaction
    @Query("SELECT * FROM browse_weeks WHERE cacheKey = :key")
    fun observeWeek(key: String): Flow<CachedBrowseWeek?>

    @Query("SELECT * FROM browse_weeks WHERE cacheKey = :key")
    suspend fun metadata(key: String): BrowseWeekRow?

    @Upsert
    suspend fun saveWeek(week: BrowseWeekRow)

    @Query("DELETE FROM browse_lessons WHERE cacheKey = :key")
    suspend fun removeLessons(key: String)

    @Insert
    suspend fun insertLessons(lessons: List<BrowseLessonRow>)
}
