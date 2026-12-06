package org.unialarm.app

import androidx.activity.compose.setContent
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.unialarm.app.data.settings.Appearance
import org.unialarm.app.data.settings.AppearanceMode
import org.unialarm.app.data.settings.AppearancePalette
import org.unialarm.app.domain.alarm.WakeAction
import org.unialarm.app.domain.alarm.WakeCondition
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.Lesson
import org.unialarm.app.domain.schedule.ScheduleWeek
import org.unialarm.app.domain.schedule.StudyGroup
import org.unialarm.app.feature.schedule.DayBlock
import org.unialarm.app.feature.alarms.ConditionEditor
import org.unialarm.app.theme.UniAlarmTheme
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class WeekBlockTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun dayStartsCollapsedAndShowsTimeRangeAndPairNumbers() {
        val monday = LocalDate.of(2026, 12, 7)
        val key = GroupKey("2026-2027", 123)
        val lessons = listOf(
            Lesson(key, 2, monday.atTime(10, 15), monday.atTime(11, 45), 2, 0, "Математика", null, null),
            Lesson(key, 1, monday.atTime(8, 30), monday.atTime(10, 0), 1, 0, "Физика", null, null),
        )
        val week = ScheduleWeek(StudyGroup(key, "ТЕСТ"), monday, lessons, Instant.EPOCH, null, false)
        compose.runOnIdle {
            compose.activity.setContent {
                UniAlarmTheme(Appearance(AppearanceMode.DARK, palette = AppearancePalette.WINTER)) {
                    Surface { DayBlock(week, monday) }
                }
            }
        }
        compose.onNodeWithText("08:30–11:45", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Пары № 1, 2", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Физика").assertDoesNotExist()
        compose.onNodeWithText("07.12.2026", substring = true).performClick()
        compose.onNodeWithText("Физика").assertIsDisplayed()
        compose.onNodeWithText("Математика").assertIsDisplayed()
        compose.onNodeWithText("07.12.2026", substring = true).performClick()
        compose.onNodeWithText("Физика").assertDoesNotExist()
    }

    @Test
    fun temporaryExceptionReincludesTheSameSubjectForTheSelectedWeek() {
        val wednesday = LocalDate.of(2026, 12, 9)
        val subject = "Учебная дисциплина"
        val existing = WakeCondition("original", WakeAction.SKIP_LESSON, subjects = setOf(subject))
        val saved = AtomicReference<WakeCondition>()
        fun text(id: Int) = compose.activity.getString(id)
        compose.runOnIdle {
            compose.activity.setContent {
                UniAlarmTheme(Appearance(AppearanceMode.LIGHT, palette = AppearancePalette.NEW_YEAR)) {
                    ConditionEditor(existing.exceptionFor(wednesday), null, wednesday, wednesday,
                        dismiss = {}, save = { saved.set(it) }, remove = {}, asException = true)
                }
            }
        }
        compose.onNodeWithText(text(R.string.condition_include)).assertIsSelected()
        compose.onNodeWithText(text(R.string.schedule_week)).performScrollTo().performClick()
        compose.onNodeWithText(text(R.string.action_confirm)).performClick()
        val exception = checkNotNull(saved.get())
        assertNotEquals(existing.id, exception.id)
        assertEquals(WakeAction.INCLUDE_LESSON, exception.action)
        assertEquals(setOf(subject), exception.subjects)
        assertEquals(wednesday.minusDays(2), exception.from)
        assertEquals(wednesday.plusDays(4), exception.through)
    }
}
