package org.unialarm.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.map
import org.unialarm.app.domain.alarm.ExternalAlarmReceipt
import org.unialarm.app.domain.alarm.ExternalAlarmState
import java.time.Instant
import java.time.LocalDate

internal class ExternalAlarmPreferences(context: Context) {
    private val store = context.userPreferences

    fun receipt(day: LocalDate) = store.data.map { preferences ->
        preferences[key(day)]?.let { raw ->
            runCatching {
                ExternalAlarmReceipt(Instant.parse(raw.substringBefore('|')), ExternalAlarmState.valueOf(raw.substringAfter('|')))
            }.getOrNull()
        }
    }

    suspend fun save(day: LocalDate, receipt: ExternalAlarmReceipt) {
        store.edit { it[key(day)] = "${receipt.instant}|${receipt.state.name}" }
    }

    private fun key(day: LocalDate) = stringPreferencesKey("clock_receipt_$day")
}
