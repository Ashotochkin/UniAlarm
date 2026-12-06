package org.unialarm.app

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.unialarm.app.domain.alarm.AlarmOperation
import org.unialarm.app.domain.alarm.AlarmPhase
import org.unialarm.app.domain.alarm.AlarmSound
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class NativeAlarmSchedulingTest {
    @Test
    fun setsReplacesAndCancelsAFutureSilentAlarm() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("unialarmVerifyScheduling") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val application = instrumentation.targetContext.applicationContext as UniAlarmApplication
        assertTrue("Exact alarm access is required", application.alarmScheduler.canSchedule())

        val coordinator = application.nativeAlarms
        val key = "device-check/${UUID.randomUUID()}"
        val silent = AlarmSound(volume = 0f, vibrate = false)
        val initialTime = application.clock.instant().plus(Duration.ofDays(7)).truncatedTo(ChronoUnit.MILLIS)
        val updatedTime = initialTime.plus(Duration.ofHours(1))

        try {
            assertEquals(AlarmOperation.APPLIED, coordinator.set(key, initialTime, silent))
            val initial = coordinator.alarms.first().single { it.key == key }
            assertEquals(AlarmPhase.ARMED, initial.phase)
            assertEquals(initialTime, initial.at)
            assertPending(initialTime, expected = 1)

            assertEquals(AlarmOperation.APPLIED, coordinator.set(key, initialTime, silent))
            assertEquals(initial.revision, coordinator.alarms.first().single { it.key == key }.revision)
            assertPending(initialTime, expected = 1)

            assertEquals(AlarmOperation.APPLIED, coordinator.set(key, updatedTime, silent))
            val updated = coordinator.alarms.first().single { it.key == key }
            assertNotEquals(initial.revision, updated.revision)
            assertEquals(updatedTime, updated.at)
            assertPending(initialTime, expected = 0)
            assertPending(updatedTime, expected = 1)

            assertEquals(AlarmOperation.APPLIED, coordinator.cancel(key, updated.revision))
            assertTrue(coordinator.alarms.first().none { it.key == key })
            assertPending(updatedTime, expected = 0)
        } finally {
            withContext(NonCancellable) {
                coordinator.cancelKey(key)
            }
        }
    }

    private suspend fun assertPending(at: Instant, expected: Int) {
        var matches: Int
        repeat(5) {
            matches = pendingCount(at)
            if (matches == expected) return
            delay(100)
        }
        assertEquals("Pending UniAlarm entries at $at", expected, pendingCount(at))
    }

    private fun pendingCount(at: Instant): Int {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        // This assertion reads the Galaxy AlarmManager dump, restricted to live UniAlarm rows.
        // It is only for the opt-in device test and is not part of the production scheduler.
        val command = """
            dumpsys alarm | awk '
                /^  [0-9]+ pending alarms:/ { active=1; next }
                active && /^  [^ ]/ { exit }
                active && /org[.]unialarm[.]app[.]debug[}]/ { print }
            '
        """.trimIndent()
        return ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
            .bufferedReader().useLines { rows ->
                rows.count { "origWhen ${at.toEpochMilli()} " in it }
            }
    }
}
