package org.unialarm.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.unialarm.app.data.settings.userPreferences
import org.unialarm.app.domain.alarm.AlarmPhase
import org.unialarm.app.domain.alarm.AutomationOptions
import org.unialarm.app.domain.alarm.WakeOverride
import org.unialarm.app.domain.alarm.WakeRule
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.platform.sync.SyncWork
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class AutomationDeviceTest {
    @Test
    fun workManagerRunsWithAutomationOffAndDoesNotArmAnything() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as UniAlarmApplication
        assumeFalse(app.automation.options.first().enabled)
        val existing = app.nativeAlarms.alarms.first()
        assumeFalse(existing.any { it.automatic })
        val lastReport = app.automation.lastReport.first()
        SyncWork.request(app)
        withTimeout(15_000) {
            app.automation.lastReport.first { it != lastReport && it?.endsWith("|DISABLED") == true }
            SyncWork.immediateStatus(app).first { it.any { info -> info.state == WorkInfo.State.SUCCEEDED } }
        }
        assertEquals(existing, app.nativeAlarms.alarms.first())
    }

    @Test
    fun enabledWorkArmsOneFutureAlarmAndReusesItsRevision() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("unialarmVerifyAutomation") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as UniAlarmApplication
        assumeFalse(app.automation.options.first().enabled)
        assumeTrue(app.groups.primary.first() == null)
        assumeTrue(app.nativeAlarms.alarms.first().isEmpty())
        assertTrue(app.alarmScheduler.canSchedule())
        val originalPreferences = app.userPreferences.data.first()
        val startedAt = app.clock.millis()
        val today = LocalDate.now(app.clock.withZone(universityZone))
        val date = today.plusDays(7)
        val at = date.atTime(3, 0)
        val key = "study/$date"

        try {
            app.groups.setPrimary(GroupKey("2026-2027", 73349))
            app.wakeRules.save(WakeRule.Relative(60))
            for (offset in 0L..6L) app.wakeRules.save(today.plusDays(offset), WakeOverride.Disabled)
            app.wakeRules.save(date, WakeOverride.At(at))
            app.alarmSound.volume(0.1f)
            app.alarmSound.vibration(false)
            app.automation.save(AutomationOptions(enabled = true))

            requestAndAwait(app)
            val armed = app.nativeAlarms.alarms.first().single()
            assertEquals(key, armed.key)
            assertEquals(at.atZone(universityZone).toInstant(), armed.at)
            assertEquals(AlarmPhase.ARMED, armed.phase)
            assertTrue(armed.automatic)
            assertEquals(0.1f, armed.sound.volume, 0f)
            assertFalse(armed.sound.vibrate)

            requestAndAwait(app)
            assertEquals(listOf(armed), app.nativeAlarms.alarms.first())
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                app.userPreferences.updateData { originalPreferences }
                app.nativeAlarms.cancelKey(key)
                app.database.openHelper.writableDatabase.execSQL(
                    "DELETE FROM alarm_history WHERE alarmKey = ? AND recordedAt >= ?",
                    arrayOf<Any?>(key, startedAt),
                )
            }
        }
        assertEquals(originalPreferences, app.userPreferences.data.first())
        assertTrue(app.nativeAlarms.alarms.first().isEmpty())
    }

    private suspend fun requestAndAwait(app: UniAlarmApplication) = withTimeout(60_000) {
        val previous = SyncWork.immediateStatus(app).first().map { it.id }.toSet()
        SyncWork.request(app)
        val completed = SyncWork.immediateStatus(app).first { results ->
            results.any { it.id !in previous && it.state.isFinished }
        }.single { it.id !in previous && it.state.isFinished }
        assertEquals(WorkInfo.State.SUCCEEDED, completed.state)
    }
}
