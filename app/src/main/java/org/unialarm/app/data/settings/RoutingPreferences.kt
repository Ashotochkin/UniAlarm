package org.unialarm.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.unialarm.app.core.network.RoutingMode
import org.unialarm.app.core.network.RoutingOptions
import java.time.Instant

private val modeKey = stringPreferencesKey("network_routing_mode")
private val mobileKey = booleanPreferencesKey("network_allow_mobile")
private val directConsentKey = booleanPreferencesKey("network_direct_vpn_consent")
private val pausedKey = longPreferencesKey("dstu_retry_after_epoch_ms")

internal class RoutingPreferences(context: Context) {
    private val store = context.userPreferences
    val options = store.data.map(Preferences::routingOptions).distinctUntilChanged()
    val pausedUntil = store.data.map { it[pausedKey]?.let(Instant::ofEpochMilli) }.distinctUntilChanged()

    suspend fun update(transform: (RoutingOptions) -> RoutingOptions) = store.edit {
        val options = transform(it.routingOptions())
        it[modeKey] = options.mode.name
        it[mobileKey] = options.allowMobile
        it[directConsentKey] = options.allowDirectWithVpn
    }

    suspend fun pauseUntil(instant: Instant) {
        store.edit { preferences ->
            val stamp = instant.toEpochMilli()
            if (stamp > (preferences[pausedKey] ?: 0L)) preferences[pausedKey] = stamp
        }
    }
}

private fun Preferences.routingOptions() = RoutingOptions(
    RoutingMode.entries.firstOrNull { it.name == this[modeKey] } ?: RoutingMode.SYSTEM_DEFAULT,
    this[mobileKey] ?: true,
    this[directConsentKey] ?: false,
)
