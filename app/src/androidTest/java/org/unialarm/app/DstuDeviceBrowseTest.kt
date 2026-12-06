package org.unialarm.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DstuDeviceBrowseTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun opensRealScheduleWithoutChangingThePrimaryGroup() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("unialarmVerifyLiveBrowse") == "true")
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as UniAlarmApplication
        val before = runBlocking { app.groups.primary.first() }
        fun text(id: Int) = app.getString(id)

        compose.onNode(hasText(text(R.string.nav_schedule)) and isSelectable()).performClick()
        compose.onNodeWithText(text(R.string.schedule_find_group)).performClick()
        compose.onNodeWithText(text(R.string.schedule_search_hint)).performTextInput("ВПР11")
        compose.waitUntil(25_000) {
            compose.onAllNodes(hasText("73349", substring = true) and hasText("ВПР11")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasText("73349", substring = true) and hasText("ВПР11")).performClick()
        compose.onNodeWithText("ВПР11 · 2026-2027").assertIsDisplayed()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.schedule_week)))
        compose.onNodeWithText(text(R.string.schedule_week)).performClick()
        compose.waitUntil(25_000) {
            compose.onAllNodesWithText(text(R.string.schedule_cached).substringBefore('%').trim(), substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(before, runBlocking { app.groups.primary.first() })
    }
}
