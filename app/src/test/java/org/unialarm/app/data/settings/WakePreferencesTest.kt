package org.unialarm.app.data.settings

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], application = Application::class)
class WakePreferencesTest {
    @Test
    fun existingSubjectConditionUpgradesAndCanBeSavedWithMultipleSubjects() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val previous = context.userPreferences.data.first()
        try {
            context.userPreferences.edit { preferences ->
                preferences[stringPreferencesKey("wake_conditions_v1")] = """
                    [{"id":"first","action":"SKIP_LESSON","from":null,"through":null,"weekdays":[],
                      "subject":"Физика","lessonNumber":1,"onlyFirst":false,"minutes":null,"time":null,"enabled":true}]
                """.trimIndent()
            }
            val settings = WakePreferences(context)
            val saved = settings.conditions.first().single()
            assertEquals(setOf("Физика"), saved.subjects)
            assertEquals(1, saved.lessonNumber)
            settings.editConditions { listOf(saved.copy(subjects = saved.subjects + "История")) }
            assertEquals(setOf("Физика", "История"), WakePreferences(context).conditions.first().single().subjects)
        } finally {
            context.userPreferences.updateData { previous }
        }
    }
}
