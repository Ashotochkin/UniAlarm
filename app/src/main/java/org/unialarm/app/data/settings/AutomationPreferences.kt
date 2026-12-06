package org.unialarm.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.map
import org.unialarm.app.domain.alarm.AlarmBackend
import org.unialarm.app.domain.alarm.AutomationOptions
import java.time.LocalTime

private val enabledKey = booleanPreferencesKey("automation_enabled")
private val backendKey = stringPreferencesKey("automation_backend")
private val reserveKey = longPreferencesKey("automation_reserve")
private val fallbackKey = stringPreferencesKey("automation_fallback")
private val noticeKey = stringPreferencesKey("automation_notice")
private val reportKey = stringPreferencesKey("automation_report")

internal class AutomationPreferences(context: Context) {
    private val store = context.userPreferences
    val options = store.data.map { preferences ->
        AutomationOptions(
            enabled = preferences[enabledKey] ?: false,
            primaryBackend = AlarmBackend.entries.firstOrNull { it.name == preferences[backendKey] } ?: AlarmBackend.NATIVE,
            reserveMinutes = preferences[reserveKey],
            fallbackTime = preferences[fallbackKey]?.let(LocalTime::parse),
        )
    }
    val lastReport = store.data.map { it[reportKey] }

    suspend fun save(options: AutomationOptions) {
        require(options.reserveMinutes == null || options.reserveMinutes in 1..120)
        store.edit {
            it[enabledKey] = options.enabled
            it[backendKey] = options.primaryBackend.name
            val reserve = options.reserveMinutes
            if (reserve == null) it.remove(reserveKey) else it[reserveKey] = reserve
            val fallback = options.fallbackTime
            if (fallback == null) it.remove(fallbackKey) else it[fallbackKey] = fallback.toString()
        }
    }

    suspend fun report(value: String) {
        store.edit { it[reportKey] = value }
    }

    suspend fun claimNotice(value: String): Boolean {
        var changed = false
        store.edit {
            if (it[noticeKey] != value) {
                it[noticeKey] = value
                changed = true
            }
        }
        return changed
    }
}
