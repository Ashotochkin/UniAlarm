package org.unialarm.app.domain.alarm

import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class NativeAlarmCoordinatorTest {
    private val clock = MutableClock()
    private val store = FakeStore()
    private val scheduler = FakeScheduler()
    private val coordinator = NativeAlarmCoordinator(store, scheduler, clock)
    private val sound = AlarmSound()
    private val first = clock.now.plusSeconds(60)

    @Test
    fun duplicateRequestsUseOneRevisionAndSupersededCallbackCannotRing() = runBlocking {
        val one = async { coordinator.set("test", first, sound) }
        val two = async { coordinator.set("test", first, sound) }
        assertEquals(AlarmOperation.APPLIED, one.await())
        assertEquals(AlarmOperation.APPLIED, two.await())
        val old = store.all().single()
        assertEquals(1, scheduler.pending.size)
        coordinator.set("test", first.plusSeconds(60), sound)
        val current = store.all().single()
        assertNotEquals(old.revision, current.revision)
        assertEquals(setOf(current.revision), scheduler.pending.keys)
        clock.now = first
        assertNull(coordinator.deliver(old.key, old.revision))
        assertNull(coordinator.deliver(current.key, current.revision))
        clock.now = current.at
        assertEquals(AlarmPhase.RINGING, coordinator.deliver(current.key, current.revision)?.phase)
        assertNull(coordinator.deliver(current.key, current.revision))
    }

    @Test
    fun failedReplacementAndPermissionDenialPreserveTheActiveAlarm() = runBlocking {
        coordinator.set("test", first, sound)
        val original = store.all().single()
        scheduler.failure = AlarmOperation.FAILED
        assertEquals(AlarmOperation.FAILED, coordinator.set("test", first.plusSeconds(60), sound))
        assertEquals(original, store.all().single())
        assertEquals(setOf(original.revision), scheduler.pending.keys)
        scheduler.allowed = false
        assertEquals(AlarmOperation.EXACT_PERMISSION_REQUIRED, coordinator.set("test", first.plusSeconds(60), sound))
        assertEquals(original, store.all().single())
    }

    @Test
    fun snoozeCreatesANewRevisionAndCancelInvalidatesQueuedDelivery() = runBlocking {
        coordinator.set("test", first, sound)
        val old = store.all().single()
        clock.now = first
        coordinator.deliver(old.key, old.revision)
        coordinator.snooze(old.key, old.revision)
        val next = store.all().single()
        assertEquals(first.plusSeconds(300), next.at)
        assertEquals(AlarmOperation.OBSOLETE, coordinator.cancel(old.key, old.revision))
        assertEquals(AlarmOperation.APPLIED, coordinator.cancel(next.key, next.revision))
        clock.now = next.at
        assertNull(coordinator.deliver(next.key, next.revision))
        assertTrue(scheduler.pending.isEmpty())
    }

    @Test
    fun rebootRestoresOnlyFutureArmedEventsAndDropsInterruptedCandidate() = runBlocking {
        coordinator.set("early", first, sound)
        coordinator.set("later", first.plusSeconds(180), sound)
        store.stage(NativeAlarm("later", "interrupted", first.plusSeconds(240), sound, AlarmPhase.STAGED))
        clock.now = first.plusSeconds(15)
        scheduler.pending.clear()
        coordinator.restore(resetRinging = true)
        assertEquals("later", store.all().single().key)
        assertEquals(setOf(store.all().single().revision), scheduler.pending.keys)
    }

    private class FakeScheduler : AlarmScheduler {
        val pending = mutableMapOf<String, NativeAlarm>()
        var allowed = true
        var failure: AlarmOperation? = null
        override fun canSchedule() = allowed
        override fun schedule(alarm: NativeAlarm): AlarmOperation = failure ?: run {
            pending[alarm.revision] = alarm
            AlarmOperation.APPLIED
        }
        override fun cancel(alarm: NativeAlarm) { pending.remove(alarm.revision) }
    }

    private class FakeStore : NativeAlarmStore {
        private val rows = MutableStateFlow<List<NativeAlarm>>(emptyList())
        override fun observe() = rows.map { list -> list.filter { it.phase != AlarmPhase.STAGED } }
        override suspend fun all() = rows.value
        override suspend fun find(key: String, revision: String) = rows.value.firstOrNull {
            it.key == key && it.revision == revision
        }
        override suspend fun stage(alarm: NativeAlarm) { rows.value = rows.value + alarm }
        override suspend fun activate(alarm: NativeAlarm) {
            rows.value = rows.value.filter { it.key != alarm.key } + alarm.copy(phase = AlarmPhase.ARMED)
        }
        override suspend fun markRinging(alarm: NativeAlarm) {
            rows.value = rows.value.map { if (it.revision == alarm.revision) it.copy(phase = AlarmPhase.RINGING) else it }
        }
        override suspend fun delete(alarm: NativeAlarm) {
            rows.value = rows.value.filterNot { it.key == alarm.key && it.revision == alarm.revision }
        }
    }

    private class MutableClock(var now: Instant = Instant.parse("2026-12-06T09:00:00Z")) : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = fixed(now, zone)
        override fun instant(): Instant = now
    }
}
