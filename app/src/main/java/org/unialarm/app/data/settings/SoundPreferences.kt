package org.unialarm.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.unialarm.app.domain.alarm.AlarmSound
import java.io.IOException

private val toneKey = stringPreferencesKey("alarm_tone")
private val volumeKey = floatPreferencesKey("alarm_volume")
private val vibrationKey = booleanPreferencesKey("alarm_vibration")

internal class SoundPreferences(context: Context) {
    private val store = context.userPreferences
    val sound = store.data.catch {
        if (it is IOException) emit(emptyPreferences()) else throw it
    }.map {
        AlarmSound(it[toneKey], (it[volumeKey] ?: 1f).coerceIn(0.1f, 1f), it[vibrationKey] ?: true)
    }

    suspend fun tone(value: String?) {
        store.edit { if (value == null) it.remove(toneKey) else it[toneKey] = value }
    }

    suspend fun volume(value: Float) {
        store.edit { it[volumeKey] = value.coerceIn(0.1f, 1f) }
    }

    suspend fun vibration(value: Boolean) {
        store.edit { it[vibrationKey] = value }
    }
}
