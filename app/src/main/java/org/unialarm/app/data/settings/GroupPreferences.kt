package org.unialarm.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.unialarm.app.domain.schedule.GroupKey
import java.io.IOException

internal val Context.userPreferences by preferencesDataStore("user_preferences")
private val source = stringPreferencesKey("primary_source")
private val year = stringPreferencesKey("primary_year")
private val id = longPreferencesKey("primary_id")
private val subgroup = intPreferencesKey("primary_subgroup")

internal data class GroupSelection(val key: GroupKey, val subgroup: Int?)

internal class GroupPreferences(context: Context) {
    private val store = context.userPreferences

    val primary = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }.map { prefs ->
        val selectedId = prefs[id] ?: return@map null
        val selectedYear = prefs[year] ?: return@map null
        GroupSelection(GroupKey(selectedYear, selectedId, prefs[source] ?: "dstu"), prefs[subgroup])
    }

    suspend fun setPrimary(key: GroupKey) {
        store.edit { prefs ->
            if (prefs[id] != key.id || prefs[year] != key.year || prefs[source] != key.source) {
                prefs.remove(subgroup)
            }
            prefs[id] = key.id
            prefs[year] = key.year
            prefs[source] = key.source
        }
    }

    suspend fun selectSubgroup(key: GroupKey, value: Int?) {
        store.edit { prefs ->
            if (prefs[id] == key.id && prefs[year] == key.year && prefs[source] == key.source) {
                if (value == null) prefs.remove(subgroup) else prefs[subgroup] = value
            }
        }
    }
}
