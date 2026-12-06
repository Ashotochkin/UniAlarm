package org.unialarm.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.map

internal enum class AppearanceMode { SYSTEM, LIGHT, DARK }
internal enum class AppearancePalette { CLASSIC, WINTER, NEW_YEAR }
internal data class Appearance(
    val mode: AppearanceMode = AppearanceMode.SYSTEM,
    val dynamic: Boolean = false,
    val palette: AppearancePalette = AppearancePalette.CLASSIC,
)

private val modeKey = stringPreferencesKey("appearance_mode")
private val dynamicKey = booleanPreferencesKey("appearance_dynamic")
private val paletteKey = stringPreferencesKey("appearance_palette")

internal class AppearancePreferences(context: Context) {
    private val store = context.userPreferences
    val appearance = store.data.map { preferences ->
        Appearance(AppearanceMode.entries.firstOrNull { it.name == preferences[modeKey] } ?: AppearanceMode.SYSTEM,
            preferences[dynamicKey] ?: false,
            AppearancePalette.entries.firstOrNull { it.name == preferences[paletteKey] } ?: AppearancePalette.CLASSIC)
    }

    suspend fun save(appearance: Appearance) = store.edit {
        it[modeKey] = appearance.mode.name
        it[dynamicKey] = appearance.dynamic
        it[paletteKey] = appearance.palette.name
    }
}
