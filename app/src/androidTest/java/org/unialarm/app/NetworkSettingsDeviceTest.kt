package org.unialarm.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NetworkSettingsDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun openingAndCancellingConsentDoesNotEnableDirectRequests() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as UniAlarmApplication
        val before = runBlocking { app.routing.options.first() }
        assumeFalse(before.allowDirectWithVpn)
        compose.onNode(hasText(app.getString(R.string.nav_settings)) and isSelectable()).performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(app.getString(R.string.network_consent)))
        compose.onNodeWithText(app.getString(R.string.network_consent)).performClick()
        compose.onNodeWithText(app.getString(R.string.network_consent_detail)).assertIsDisplayed()
        assertEquals(before, runBlocking { app.routing.options.first() })
        compose.onNodeWithText(app.getString(R.string.action_cancel)).performClick()
        assertEquals(before, runBlocking { app.routing.options.first() })
    }
}
