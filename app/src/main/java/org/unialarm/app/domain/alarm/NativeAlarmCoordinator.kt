package org.unialarm.app.domain.alarm

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID

internal data class AlarmSound(
    val ringtoneUri: String? = null,
    val volume: Float = 1f,
    val vibrate: Boolean = true,
)

internal enum class AlarmPhase { STAGED, ARMED, RINGING }

internal data class NativeAlarm(
    val key: String,
    val revision: String,
    val at: Instant,
    val sound: AlarmSound,
    val phase: AlarmPhase,
    val automatic: Boolean = false,
)

internal enum class AlarmOperation { APPLIED, EXACT_PERMISSION_REQUIRED, TOO_LATE, FAILED, OBSOLETE }

internal interface AlarmScheduler {
    fun canSchedule(): Boolean
    fun schedule(alarm: NativeAlarm): AlarmOperation
    fun cancel(alarm: NativeAlarm)
}

internal interface NativeAlarmStore {
    fun observe(): Flow<List<NativeAlarm>>
    suspend fun all(): List<NativeAlarm>
    suspend fun find(key: String, revision: String): NativeAlarm?
    suspend fun stage(alarm: NativeAlarm)
    suspend fun activate(alarm: NativeAlarm)
    suspend fun markRinging(alarm: NativeAlarm)
    suspend fun delete(alarm: NativeAlarm)
}

internal class NativeAlarmCoordinator(
    private val store: NativeAlarmStore,
    private val scheduler: AlarmScheduler,
    private val clock: Clock,
) {
    private val mutex = Mutex()
    val alarms = store.observe()

    suspend fun set(key: String, at: Instant, sound: AlarmSound, automatic: Boolean = false): AlarmOperation = mutex.withLock {
        replace(key, at, sound, automatic)
    }

    suspend fun cancel(key: String, revision: String): AlarmOperation = mutex.withLock {
        val alarm = store.find(key, revision) ?: return@withLock AlarmOperation.OBSOLETE
        forget(alarm)
        AlarmOperation.APPLIED
    }

    suspend fun cancelKey(key: String) = mutex.withLock {
        store.all().filter { it.key == key }.forEach { forget(it) }
    }

    suspend fun cancelAutomatic(key: String? = null) = mutex.withLock {
        store.all().filter { it.automatic && it.phase == AlarmPhase.ARMED && (key == null || it.key == key) }
            .forEach { forget(it) }
    }

    suspend fun cancelStudyPlans() = mutex.withLock {
        store.all().filter { it.phase == AlarmPhase.ARMED && it.key.startsWith("study/") }.forEach { forget(it) }
    }

    suspend fun snooze(key: String, revision: String): AlarmOperation = mutex.withLock {
        val alarm = store.find(key, revision)?.takeIf { it.phase == AlarmPhase.RINGING }
            ?: return@withLock AlarmOperation.OBSOLETE
        replace(key, clock.instant().plus(Duration.ofMinutes(5)), alarm.sound, automatic = false)
    }

    suspend fun deliver(key: String, revision: String): NativeAlarm? = mutex.withLock {
        val alarm = store.find(key, revision)?.takeIf { it.phase == AlarmPhase.ARMED }
            ?: return@withLock null
        val now = clock.instant()
        if (alarm.at > now.plusSeconds(2)) return@withLock null
        if (alarm.at < now.minus(maxDeliveryDelay)) {
            forget(alarm)
            return@withLock null
        }
        store.markRinging(alarm)
        alarm.copy(phase = AlarmPhase.RINGING)
    }

    suspend fun restore(resetRinging: Boolean = false): AlarmOperation = mutex.withLock {
        var result = AlarmOperation.APPLIED
        val now = clock.instant()
        store.all().forEach { alarm ->
            when (alarm.phase) {
                AlarmPhase.STAGED -> forget(alarm)
                AlarmPhase.RINGING -> if (resetRinging || alarm.at < now.minus(abandonedRing)) forget(alarm)
                AlarmPhase.ARMED -> {
                    if (alarm.at <= now) {
                        // Keep a short delivery window for a callback that is already queued.
                        if (resetRinging || alarm.at < now.minus(maxDeliveryDelay)) forget(alarm)
                    } else {
                        val scheduled = scheduler.schedule(alarm)
                        if (scheduled != AlarmOperation.APPLIED) result = scheduled
                    }
                }
            }
        }
        result
    }

    private suspend fun replace(key: String, at: Instant, sound: AlarmSound, automatic: Boolean): AlarmOperation {
        if (at <= clock.instant().plusSeconds(2)) return AlarmOperation.TOO_LATE
        if (!scheduler.canSchedule()) return AlarmOperation.EXACT_PERMISSION_REQUIRED
        val previous = store.all().filter { it.key == key }
        if (automatic && previous.any { !it.automatic || it.phase == AlarmPhase.RINGING }) {
            return AlarmOperation.OBSOLETE
        }
        if (previous.any { it.phase == AlarmPhase.ARMED && it.at == at && it.sound == sound && it.automatic == automatic }) {
            return AlarmOperation.APPLIED
        }
        val next = NativeAlarm(key, UUID.randomUUID().toString(), at, sound, AlarmPhase.STAGED, automatic)
        return withContext(NonCancellable) {
            store.stage(next)
            val scheduled = scheduler.schedule(next)
            if (scheduled != AlarmOperation.APPLIED) {
                forget(next)
                return@withContext scheduled
            }
            // Until this transaction commits, only the previous revision is eligible to ring.
            try {
                store.activate(next)
            } catch (e: Exception) {
                scheduler.cancel(next)
                throw e
            }
            previous.forEach(scheduler::cancel)
            AlarmOperation.APPLIED
        }
    }

    private suspend fun forget(alarm: NativeAlarm) = withContext(NonCancellable) {
        // A callback queued before cancellation can no longer claim the event.
        store.delete(alarm)
        scheduler.cancel(alarm)
    }

    private companion object {
        val maxDeliveryDelay: Duration = Duration.ofMinutes(5)
        val abandonedRing: Duration = Duration.ofMinutes(15)
    }
}
