package org.unialarm.app

import androidx.annotation.StringRes
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun freshLaunchOpensHome() {
        tab(R.string.nav_home).assertIsSelected()
        heading(R.string.nav_home).assertIsDisplayed()
    }

    @Test
    fun allTabsOpenAndBackReturnsHome() {
        tab(R.string.nav_schedule).performClick().assertIsSelected()
        compose.onNodeWithText(text(R.string.schedule_find_group)).assertIsDisplayed()

        tab(R.string.nav_alarms).performClick().assertIsSelected()
        heading(R.string.nav_alarms).assertIsDisplayed()

        tab(R.string.nav_settings).performClick().assertIsSelected()
        compose.onNodeWithText(text(R.string.settings_status)).assertIsDisplayed()

        // A second tap must not create another copy of the active destination.
        tab(R.string.nav_settings).performClick()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        tab(R.string.nav_home).assertIsSelected()
    }

    @Test
    fun recreationKeepsTheSelectedTab() {
        tab(R.string.nav_schedule).performClick()

        compose.activityRule.scenario.recreate()

        tab(R.string.nav_schedule).assertIsSelected()
        heading(R.string.nav_schedule).assertIsDisplayed()
    }

    private fun tab(@StringRes label: Int) = compose.onNode(hasText(text(label)) and isSelectable())
    private fun heading(@StringRes label: Int) = compose.onNode(hasText(text(label)) and !isSelectable())

    private fun text(@StringRes id: Int): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
}
