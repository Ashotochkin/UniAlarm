package org.unialarm.app

import android.app.KeyguardManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.unialarm.app.domain.alarm.AlarmOperation
import org.unialarm.app.domain.alarm.AlarmPhase
import org.unialarm.app.domain.alarm.AlarmSound
import org.unialarm.app.platform.alarm.AlarmIntents
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class NativeAlarmPlaybackTest {
    @Test
    fun exactDeliveryStartsPlaybackAndSnoozeStopsIt() = runBlocking<Unit> {
        val arguments = InstrumentationRegistry.getArguments()
        assumeTrue(arguments.getString("unialarmVerifyAudible") == "true")
        val application = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as UniAlarmApplication
        val requireLocked = arguments.getString("unialarmVerifyLocked") == "true"
        val keyguard = application.getSystemService(KeyguardManager::class.java)
        if (requireLocked) assertTrue("Lock the test device before starting", keyguard.isKeyguardLocked)
        assertTrue(application.alarmScheduler.canSchedule())
        val coordinator = application.nativeAlarms
        assertTrue("No other UniAlarm events during the audible test", coordinator.alarms.first().isEmpty())
        val key = "device-playback/${UUID.randomUUID()}"

        try {
            val at = application.clock.instant().plusSeconds(12)
            assertEquals(AlarmOperation.APPLIED, coordinator.set(key, at, AlarmSound(volume = 0.2f, vibrate = false)))
            val scheduled = coordinator.alarms.first().single { it.key == key }
            if (requireLocked) assertTrue("The device must stay locked until delivery", keyguard.isKeyguardLocked)
            val ringing = withTimeout(30_000) {
                coordinator.alarms.first { events ->
                    events.any { it.revision == scheduled.revision && it.phase == AlarmPhase.RINGING }
                }.single { it.key == key }
            }
            withTimeout(5_000) { application.alarmPlaying.first { it } }
            if (requireLocked) assertTrue("The device must stay locked while ringing", keyguard.isKeyguardLocked)
            delay(700)
            application.sendBroadcast(AlarmIntents.receiver(application, AlarmIntents.SNOOZE, ringing))
            val snoozed = withTimeout(5_000) {
                coordinator.alarms.first { events ->
                    events.any { it.key == key && it.revision != ringing.revision && it.phase == AlarmPhase.ARMED }
                }.single { it.key == key }
            }
            withTimeout(5_000) { application.alarmPlaying.first { !it } }
            assertTrue(snoozed.at > application.clock.instant().plusSeconds(285))
            application.sendBroadcast(AlarmIntents.receiver(application, AlarmIntents.STOP, snoozed))
            withTimeout(5_000) { coordinator.alarms.first { events -> events.none { it.key == key } } }
        } finally {
            withContext(NonCancellable) {
                coordinator.cancelKey(key)
            }
        }
    }
}
