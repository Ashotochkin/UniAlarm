package org.unialarm.app

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.unialarm.app.data.settings.Appearance
import org.unialarm.app.data.settings.AppearanceMode
import org.unialarm.app.data.settings.AppearancePalette
import org.unialarm.app.domain.alarm.WakeCondition
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.feature.alarms.ConditionEditor
import org.unialarm.app.feature.settings.ThemePickerScreen
import org.unialarm.app.theme.UniAlarmTheme
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class PatchNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun alarmDateOpensCalendarAndChangesTheDisplayedDay() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as UniAlarmApplication
        val before = LocalDate.now(app.clock.withZone(universityZone)).plusDays(1)
        val target = before.withDayOfMonth(if (before.dayOfMonth == 14) 15 else 14)
        tab(R.string.nav_alarms).performClick()
        compose.onNodeWithTag("alarm-date").performClick()
        compose.onNode(hasText(target.dayOfMonth.toString(), substring = true) and isSelectable() and hasAnyAncestor(isDialog()))
            .performClick()
        compose.onNodeWithText(text(R.string.action_confirm)).performClick()
        compose.onNodeWithText(target.toString()).assertIsDisplayed()
    }

    @Test
    fun miscBellScheduleStartsCollapsedAndShowsTheBreakAndLastPair() {
        tab(R.string.nav_misc).performClick()
        compose.onNodeWithText("13:35–14:15").assertDoesNotExist()
        compose.onNodeWithText(text(R.string.bell_schedule)).performClick()
        compose.onNodeWithText(text(R.string.bell_break)).assertIsDisplayed()
        compose.onNodeWithText("19:30–21:05").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(text(R.string.bell_schedule)).performScrollTo().performClick()
        compose.onNodeWithText("19:30–21:05").assertDoesNotExist()
    }

    @Test
    fun conditionEditorShowsLiveSelectedSubjectsAndPairButtons() {
        val date = LocalDate.of(2026, 12, 8)
        val subjects = listOf("Математика", "Дискретная математика", "Физика")
        val saved = AtomicReference<WakeCondition>()
        compose.runOnIdle {
            compose.activity.setContent {
                UniAlarmTheme {
                    ConditionEditor(null, null, date, date, {}, { saved.set(it) }, {}, availableSubjects = subjects)
                }
            }
        }
        compose.onNodeWithText(text(R.string.condition_use_base)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.condition_subject_search)).performScrollTo().performTextInput("мат")
        compose.onNodeWithTag("subject-result-Математика").performScrollTo().performClick()
        compose.onNodeWithTag("selected-subject-Математика").assertIsSelected()
        compose.onNodeWithTag("subject-result-Математика").assertIsSelected()
        compose.onNodeWithTag("subject-result-Дискретная математика").performScrollTo().performClick()
        compose.onNodeWithTag("subject-result-Физика").assertDoesNotExist()
        compose.onNodeWithTag("pair-slot-7").performScrollTo().performClick()
        compose.onNodeWithTag("pair-slot-7").assertIsSelected()
        compose.onNodeWithText(text(R.string.action_confirm)).performClick()
        assertEquals(7, saved.get()?.lessonNumber)
        assertEquals(subjects.take(2).toSet(), saved.get()?.subjects)
    }

    @Test
    fun themePreviewAndFavoriteStayInDraftUntilConfirm() {
        val saved = AtomicReference<Appearance>()
        val name = text(R.string.palette_graphite)
        compose.runOnIdle {
            compose.activity.setContent { UniAlarmTheme { ThemePickerScreen(Appearance(), {}, { saved.set(it) }) } }
        }
        compose.onNodeWithTag("theme-preview").assertIsDisplayed()
        compose.onNodeWithText(text(R.string.appearance_dark)).performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(name))
        compose.onNodeWithText(name).performClick()
        compose.onNodeWithContentDescription(compose.activity.getString(R.string.appearance_pin, name)).performClick()
        assertNull(saved.get())
        compose.onNodeWithText(text(R.string.action_confirm)).performClick()
        assertEquals(AppearancePalette.GRAPHITE, saved.get()?.palette)
        assertEquals(AppearanceMode.DARK, saved.get()?.mode)
        assertTrue(AppearancePalette.GRAPHITE in saved.get().favorites)
    }

    private fun tab(id: Int) = compose.onNode(hasText(text(id)) and isSelectable())
    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)
}
