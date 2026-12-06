package org.unialarm.app

import android.provider.AlarmClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.unialarm.app.platform.alarm.SystemClockGateway

@RunWith(AndroidJUnit4::class)
class SystemClockHandoffTest {
    @Test
    fun samsungAcceptsShowAndOpenEditorWithoutWritingAlarms() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("unialarmVerifyClockUi") == "true")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val gateway = (activity.application as UniAlarmApplication).systemClock
                assertTrue(gateway.capabilities().canShow)
                assertTrue(gateway.open(activity))
            }
            assertSamsungVisible()
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val gateway = (activity.application as UniAlarmApplication).systemClock
                val editor = gateway.handler(AlarmClock.ACTION_SET_ALARM)
                assertNotNull(editor)
                assertEquals(SystemClockGateway.SAMSUNG_CLOCK, editor?.`package`)
                // With no time the public contract opens an editor. The test never saves a record.
                activity.startActivity(editor!!)
            }
            assertSamsungVisible()
        }
    }

    private suspend fun assertSamsungVisible() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        repeat(30) {
            if (automation.rootInActiveWindow?.packageName?.toString() == SystemClockGateway.SAMSUNG_CLOCK) return
            delay(100)
        }
        assertEquals(SystemClockGateway.SAMSUNG_CLOCK, automation.rootInActiveWindow?.packageName?.toString())
    }
}
