package org.unialarm.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.map

internal enum class AppearanceMode { SYSTEM, LIGHT, DARK }
internal data class Appearance(
    val mode: AppearanceMode = AppearanceMode.SYSTEM,
    val dynamic: Boolean = false,
    val palette: AppearancePalette = AppearancePalette.CLASSIC,
    val favorites: Set<AppearancePalette> = setOf(AppearancePalette.CLASSIC),
)

private val modeKey = stringPreferencesKey("appearance_mode")
private val dynamicKey = booleanPreferencesKey("appearance_dynamic")
private val paletteKey = stringPreferencesKey("appearance_palette")
private val favoritesKey = stringSetPreferencesKey("appearance_favorites")

internal class AppearancePreferences(context: Context) {
    private val store = context.userPreferences
    val appearance = store.data.map { preferences ->
        Appearance(AppearanceMode.entries.firstOrNull { it.name == preferences[modeKey] } ?: AppearanceMode.SYSTEM,
            preferences[dynamicKey] ?: false,
            AppearancePalette.entries.firstOrNull { it.name == preferences[paletteKey] } ?: AppearancePalette.CLASSIC,
            preferences[favoritesKey]?.let { saved -> AppearancePalette.entries.filter { it.name in saved }.toSet() }
                ?: setOf(AppearancePalette.CLASSIC))
    }

    suspend fun save(appearance: Appearance) = store.edit {
        it[modeKey] = appearance.mode.name
        it[dynamicKey] = appearance.dynamic
        it[paletteKey] = appearance.palette.name
        it[favoritesKey] = appearance.favorites.map(AppearancePalette::name).toSet()
    }
}
