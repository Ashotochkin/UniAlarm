package org.unialarm.app

import android.graphics.drawable.AdaptiveIconDrawable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], application = UniAlarmApplication::class)
class Api26StartupTest {
    @Test
    fun applicationStartsWithAutomationOffAndLegacyExactAlarmAvailable() {
        Robolectric.buildActivity(MainActivity::class.java).setup().use { controller ->
            val application = controller.get().application as UniAlarmApplication
            assertTrue(application.alarmScheduler.canSchedule())
            assertTrue(application.getDrawable(R.mipmap.ic_unialarm) is AdaptiveIconDrawable)
            assertFalse(runBlocking { application.automation.options.first().enabled })
        }
    }
}
