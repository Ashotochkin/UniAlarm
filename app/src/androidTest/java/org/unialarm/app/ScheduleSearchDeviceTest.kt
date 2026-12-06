package org.unialarm.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.unialarm.app.domain.schedule.TargetKey
import org.unialarm.app.domain.schedule.TargetKind

@RunWith(AndroidJUnit4::class)
class ScheduleSearchDeviceTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as UniAlarmApplication

    @Test
    fun individualButtonsShareOneRowAndGlobalSearchSpansIt() {
        openSchedule()
        val group = compose.onNodeWithText(text(R.string.schedule_find_group)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val teacher = compose.onNodeWithText(text(R.string.schedule_find_teacher)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val room = compose.onNodeWithText(text(R.string.schedule_find_room)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val all = compose.onNodeWithText(text(R.string.schedule_find_all)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot

        assertEquals(group.top, teacher.top, 1f)
        assertEquals(group.top, room.top, 1f)
        assertEquals(group.height, teacher.height, 1f)
        assertEquals(group.height, room.height, 1f)
        assertTrue(group.right < teacher.left && teacher.right < room.left)
        assertEquals(group.left, all.left, 1f)
        assertEquals(room.right, all.right, 1f)
        assertTrue(all.top >= room.bottom)
    }

    @Test
    fun individualAndGlobalSearchOpenLiveSchedulesWithoutChangingPrimaryGroup() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("unialarmVerifyLiveBrowse") == "true")
        val before = runBlocking { app.groups.primary.first() }
        openSchedule()
        val teacher = TargetKey(TargetKind.TEACHER, "2026-2027", 25195)
        val knownTeacher = runBlocking {
            app.browse.refreshCatalog(teacher.kind, teacher.year)
            checkNotNull(app.database.browse().target(teacher.storageKey))
        }
        compose.onNodeWithText(text(R.string.schedule_find_teacher)).performClick()
        compose.onNodeWithText(text(R.string.schedule_search_teacher)).performTextInput(knownTeacher.name)
        selectResult(knownTeacher.name, teacher.id)
        compose.onNodeWithText("${knownTeacher.name} · ${teacher.year}").assertIsDisplayed()
        openWeek()

        compose.onNodeWithText(text(R.string.schedule_find_room)).performClick()
        compose.onNodeWithText(text(R.string.schedule_search_room)).performTextInput("1-017")
        selectResult("1-017", 341672735)
        compose.onNodeWithText("1-017 · 2026-2027").assertIsDisplayed()
        openWeek()

        selectGlobalResult(knownTeacher.name, teacher.id, R.string.schedule_kind_teacher)
        compose.onNodeWithText("${knownTeacher.name} · ${teacher.year}").assertIsDisplayed()
        selectGlobalResult("1-017", 341672735, R.string.schedule_kind_room)
        compose.onNodeWithText("1-017 · 2026-2027").assertIsDisplayed()
        selectGlobalResult("ВПР11", 73349, R.string.schedule_kind_group)
        compose.onNodeWithText("ВПР11 · 2026-2027").assertIsDisplayed()
        assertEquals(before, runBlocking { app.groups.primary.first() })
    }

    private fun text(id: Int) = app.getString(id)

    private fun openSchedule() {
        compose.onNode(hasText(text(R.string.nav_schedule)) and isSelectable()).performClick()
    }

    private fun selectResult(name: String, id: Long, kind: Int? = null) {
        val match = hasText(name) and hasText(id.toString(), substring = true)
        val result = if (kind == null) match else match and hasText(text(kind))
        compose.waitUntil(25_000) {
            compose.onAllNodes(result).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(result).performClick()
    }

    private fun selectGlobalResult(name: String, id: Long, kind: Int) {
        compose.onNodeWithText(text(R.string.schedule_find_all)).performClick()
        compose.onNodeWithText(text(R.string.schedule_search_all)).performTextReplacement(name)
        selectResult(name, id, kind)
    }

    private fun openWeek() {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.schedule_week)))
        compose.onNodeWithText(text(R.string.schedule_week)).performClick()
        compose.waitUntil(25_000) {
            compose.onAllNodesWithText(text(R.string.schedule_cached).substringBefore('%').trim(), substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text(R.string.schedule_find_teacher)))
    }
}
