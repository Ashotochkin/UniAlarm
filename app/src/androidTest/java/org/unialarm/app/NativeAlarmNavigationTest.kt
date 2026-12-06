package org.unialarm.app

import android.os.Bundle
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeAlarmNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun openingAlarmTabPreservesEventsAndShowsExactAlarmAccess() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val application = instrumentation.targetContext.applicationContext as UniAlarmApplication
        val initial = runBlocking {
            application.nativeAlarms.alarms.first()
        }
        val exactAccess = application.alarmScheduler.canSchedule()

        compose.onNode(hasText(application.getString(R.string.nav_alarms)) and isSelectable()).performClick()
        val permissionNotice = compose.onNodeWithText(application.getString(R.string.native_exact_required))
        if (exactAccess) {
            permissionNotice.assertDoesNotExist()
        } else {
            permissionNotice.performScrollTo().assertIsDisplayed()
        }

        assertEquals(initial, runBlocking { application.nativeAlarms.alarms.first() })
        instrumentation.sendStatus(0, Bundle().apply {
            putBoolean("unialarmCanScheduleExactAlarms", exactAccess)
            putInt("unialarmStoredAlarmCount", initial.size)
        })
    }
}
