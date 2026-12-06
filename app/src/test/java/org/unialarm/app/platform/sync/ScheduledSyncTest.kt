package org.unialarm.app.platform.sync

import android.app.AlarmManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.data.schedule.DstuScheduleSource
import org.unialarm.app.data.schedule.ScheduleRepository
import org.unialarm.app.data.schedule.dstuApi
import org.unialarm.app.data.settings.userPreferences
import org.unialarm.app.domain.alarm.AlarmBackend
import org.unialarm.app.domain.alarm.AlarmOperation
import org.unialarm.app.domain.alarm.AlarmSound
import org.unialarm.app.domain.alarm.AutomationOptions
import org.unialarm.app.domain.alarm.CheckBatch
import org.unialarm.app.domain.alarm.WakeRule
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.domain.schedule.weekStart
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], application = UniAlarmApplication::class)
class ScheduledSyncTest {
    private val app = RuntimeEnvironment.getApplication() as UniAlarmApplication
    private val server = MockWebServer().apply { start() }
    private val source = DstuScheduleSource(dstuApi(server.url("/").toString()), app.clock)
    private val sync = StudySyncCoordinator(app, ScheduleRepository(source, app.database, app.clock))
    private val day = LocalDate.now(app.clock.withZone(universityZone)).plusDays(2)
    private val group = GroupKey("2026-2027", 123)
    private val options = AutomationOptions(enabled = true, primaryBackend = AlarmBackend.SYSTEM_CLOCK)
    private val batch = CheckBatch(day, group, null, options)
    private val savedPreferences = runBlocking { app.userPreferences.data.first() }

    @After fun close() {
        runBlocking {
            app.nativeAlarms.cancelKey("study/$day")
            app.userPreferences.updateData { savedPreferences }
        }
        server.close()
        app.database.close()
    }

    @Test
    fun allEightFailedRequestsArmOneNativeFallbackEvenWithClockBackend() = runBlocking {
        initialize()
        repeat(8) { server.enqueue(MockResponse(code = 503)) }
        val (early, late) = batch.times
        for (slot in batch.times) {
            repeat(3) {
                assertEquals(SyncOutcome.RETRYABLE, sync.runScheduled(day, slot, batch.key))
                assertTrue(app.nativeAlarms.alarms.first().isEmpty())
            }
            if (slot == early) assertEquals(SyncOutcome.WAITING_CHECKS, sync.runScheduled(day, slot, batch.key))
        }
        assertEquals(SyncOutcome.FALLBACK_ARMED, sync.runScheduled(day, late, batch.key))
        val expected = day.atTime(6, 30).atZone(universityZone).toInstant()
        val event = app.nativeAlarms.alarms.first().single()
        assertEquals(expected, event.at)
        assertEquals(expected.toEpochMilli(), app.getSystemService(AlarmManager::class.java).nextAlarmClock.triggerTime)
        assertTrue(app.automation.progress(batch.key).first().finalized)
        assertNull(app.automation.progress(batch.key).first().offeredAt)
        sync.runScheduled(day, late, batch.key)
        assertEquals(event, app.nativeAlarms.alarms.first().single())
        assertEquals(8, server.requestCount)
    }

    @Test
    fun clockOfferWaitsForFinalCheckAndUsesNewerPublication() = runBlocking {
        initialize()
        val (early, late) = batch.times
        enqueueWeek("08:30:00", "18:00:00")
        assertEquals(SyncOutcome.WAITING_CHECKS, sync.runScheduled(day, early, batch.key))
        assertNull(app.automation.progress(batch.key).first().offeredAt)
        assertFalse(app.automation.progress(batch.key).first().finalized)

        enqueueWeek("10:15:00", "20:00:00")
        assertEquals(SyncOutcome.COMPLETE, sync.runScheduled(day, late, batch.key))
        val offer = app.automation.progress(batch.key).first()
        assertTrue(offer.finalized)
        assertEquals(day.atTime(8, 35).atZone(universityZone).toInstant(), offer.offeredAt)
        assertTrue(app.nativeAlarms.alarms.first().isEmpty())
        assertNull(app.externalAlarmPreferences.receipt(day).first())
    }

    @Test
    fun serverDenialsDoNotRetryOrRemoveAnAlreadyArmedAlarm() = runBlocking {
        initialize()
        val at = day.atTime(7, 45).atZone(universityZone).toInstant()
        assertEquals(AlarmOperation.APPLIED, app.nativeAlarms.set("study/$day", at, AlarmSound(), automatic = true))
        val original = app.nativeAlarms.alarms.first().single()
        val (early, late) = batch.times
        repeat(2) { server.enqueue(MockResponse(code = 403)) }
        assertEquals(SyncOutcome.WAITING_CHECKS, sync.runScheduled(day, early, batch.key))
        assertEquals(SyncOutcome.FALLBACK_PRESERVED, sync.runScheduled(day, late, batch.key))
        assertEquals(original, app.nativeAlarms.alarms.first().single())
        assertEquals(2, server.requestCount)
    }

    private suspend fun initialize() {
        app.groups.setPrimary(group)
        app.automation.save(options)
        app.wakeRules.save(WakeRule.Relative(100))
    }

    private fun enqueueWeek(first: String, published: String) {
        val monday = day.weekStart()
        server.enqueue(MockResponse(body = """
            {"state":1,"data":{
              "info":{"group":{"groupID":123,"name":"ТЕСТ","year":"2026-2027"},
                       "date":"${monday}T00:00:00","lastDate":"${monday.plusDays(7)}T00:00:00",
                       "dateUploadingRasp":"${day.minusDays(1)}T$published"},
              "rasp":[{"код":1,"кодГруппы":123,"дата":"${day}T00:00:00",
                        "датаНачала":"${day}T$first","датаОкончания":"${day}T11:45:00","дисциплина":"Математика","номерПодгруппы":0}]}}
        """.trimIndent()))
        server.enqueue(MockResponse(code = 503))
    }
}
