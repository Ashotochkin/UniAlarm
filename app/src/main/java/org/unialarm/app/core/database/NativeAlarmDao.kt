package org.unialarm.app.core.database

import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.unialarm.app.domain.alarm.AlarmPhase
import org.unialarm.app.domain.alarm.AlarmSound
import org.unialarm.app.domain.alarm.NativeAlarm
import org.unialarm.app.domain.alarm.NativeAlarmStore
import java.time.Instant
import java.time.Clock

@Entity(tableName = "native_alarms", primaryKeys = ["alarmKey", "revision"])
internal data class NativeAlarmRow(
    val alarmKey: String,
    val revision: String,
    val atMillis: Long,
    val ringtoneUri: String?,
    val volume: Float,
    val vibrate: Boolean,
    val phase: String,
    @ColumnInfo(defaultValue = "0") val automatic: Boolean = false,
)

@Entity(tableName = "alarm_history")
internal data class AlarmHistoryRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val alarmKey: String,
    val operation: String,
    val recordedAt: Long,
    val triggerAt: Long,
)

@Dao
internal interface NativeAlarmDao {
    @Query("SELECT * FROM native_alarms WHERE phase != 'STAGED' ORDER BY atMillis")
    fun observe(): Flow<List<NativeAlarmRow>>

    @Query("SELECT * FROM native_alarms ORDER BY atMillis")
    suspend fun all(): List<NativeAlarmRow>

    @Query("SELECT * FROM native_alarms WHERE alarmKey = :key AND revision = :revision")
    suspend fun find(key: String, revision: String): NativeAlarmRow?

    @Insert
    suspend fun insert(row: NativeAlarmRow)

    @Query("DELETE FROM native_alarms WHERE alarmKey = :key AND revision != :revision")
    suspend fun deleteOtherRevisions(key: String, revision: String)

    @Query("UPDATE native_alarms SET phase = :phase WHERE alarmKey = :key AND revision = :revision")
    suspend fun setPhase(key: String, revision: String, phase: String)

    @Query("DELETE FROM native_alarms WHERE alarmKey = :key AND revision = :revision")
    suspend fun delete(key: String, revision: String)

    @Insert
    suspend fun addHistory(row: AlarmHistoryRow)

    @Query("SELECT * FROM alarm_history ORDER BY id DESC LIMIT 20")
    fun history(): Flow<List<AlarmHistoryRow>>

    @Query("DELETE FROM alarm_history WHERE id NOT IN (SELECT id FROM alarm_history ORDER BY id DESC LIMIT 200)")
    suspend fun trimHistory()
}

internal class RoomNativeAlarmStore(private val db: UniAlarmDatabase, private val clock: Clock = Clock.systemUTC()) : NativeAlarmStore {
    private val dao = db.alarms()

    override fun observe(): Flow<List<NativeAlarm>> = dao.observe().map { rows -> rows.map(NativeAlarmRow::domain) }
    override suspend fun all() = dao.all().map(NativeAlarmRow::domain)
    override suspend fun find(key: String, revision: String) = dao.find(key, revision)?.domain()
    override suspend fun stage(alarm: NativeAlarm) = dao.insert(alarm.row())

    override suspend fun activate(alarm: NativeAlarm) = db.withTransaction {
        dao.setPhase(alarm.key, alarm.revision, AlarmPhase.ARMED.name)
        dao.deleteOtherRevisions(alarm.key, alarm.revision)
        record(alarm, "armed")
    }

    override suspend fun markRinging(alarm: NativeAlarm) = db.withTransaction {
        dao.setPhase(alarm.key, alarm.revision, AlarmPhase.RINGING.name)
        record(alarm, "ringing")
    }

    override suspend fun delete(alarm: NativeAlarm) = db.withTransaction {
        dao.delete(alarm.key, alarm.revision)
        if (alarm.phase == AlarmPhase.RINGING) record(alarm, "stopped")
        if (alarm.phase == AlarmPhase.ARMED) record(alarm, "cancelled")
    }

    private suspend fun record(alarm: NativeAlarm, action: String) {
        if (!alarm.key.startsWith("study/") && alarm.key != "test") return
        dao.addHistory(AlarmHistoryRow(
            alarmKey = alarm.key, operation = action, recordedAt = clock.millis(), triggerAt = alarm.at.toEpochMilli(),
        ))
        dao.trimHistory()
    }
}

private fun NativeAlarm.row() = NativeAlarmRow(
    key, revision, at.toEpochMilli(), sound.ringtoneUri, sound.volume, sound.vibrate, phase.name, automatic,
)

private fun NativeAlarmRow.domain() = NativeAlarm(
    alarmKey, revision, Instant.ofEpochMilli(atMillis), AlarmSound(ringtoneUri, volume, vibrate), AlarmPhase.valueOf(phase), automatic,
)
