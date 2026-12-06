package org.unialarm.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.unialarm.app.domain.alarm.WakeOverride
import org.unialarm.app.domain.alarm.WakeRule
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

private val ruleKey = stringPreferencesKey("wake_rule_v1")

internal class WakePreferences(context: Context) {
    private val store = context.userPreferences
    private val data = store.data.catch {
        if (it is IOException) emit(emptyPreferences()) else throw it
    }

    val rule = data.map { prefs -> decodeRule(prefs[ruleKey]) }

    fun override(day: LocalDate) = data.map { prefs ->
        when (val encoded = prefs[overrideKey(day)]) {
            null -> null
            "disabled" -> WakeOverride.Disabled
            else -> runCatching {
                WakeOverride.At(
                    LocalDateTime.parse(encoded.substringBefore('|')),
                    encoded.substringAfter('|', "").takeIf(String::isNotBlank)?.let(ZoneOffset::of),
                )
            }.getOrNull()
        }
    }

    suspend fun save(rule: WakeRule) {
        store.edit { it[ruleKey] = when (rule) {
            is WakeRule.Relative -> "relative|${rule.minutes}"
            is WakeRule.Preparation -> "preparation|${rule.gettingReady}|${rule.travel}|${rule.buffer}"
            is WakeRule.Fixed -> {
                val times = rule.times.toSortedMap().entries.joinToString(",") { "${it.key}=${it.value}" }
                "fixed|${rule.fallbackMinutes.orEmpty()}|$times"
            }
        } }
    }

    suspend fun save(day: LocalDate, override: WakeOverride?) {
        store.edit {
            val key = overrideKey(day)
            when (override) {
                null -> it.remove(key)
                WakeOverride.Disabled -> it[key] = "disabled"
                is WakeOverride.At -> it[key] = "${override.time}|${override.offset?.toString().orEmpty()}"
            }
        }
    }

    private fun overrideKey(day: LocalDate) = stringPreferencesKey("wake_override_$day")

    private fun decodeRule(raw: String?): WakeRule? {
        val parts = raw?.split('|') ?: return null
        return runCatching {
            when (parts.first()) {
                "relative" -> WakeRule.Relative(parts[1].toLong())
                "preparation" -> WakeRule.Preparation(parts[1].toLong(), parts[2].toLong(), parts[3].toLong())
                "fixed" -> WakeRule.Fixed(
                    parts[2].split(',').filter(String::isNotBlank).associate { entry ->
                        entry.substringBefore('=').toInt() to LocalTime.parse(entry.substringAfter('='))
                    },
                    parts[1].toLongOrNull(),
                )
                else -> null
            }
        }.getOrNull()
    }
}

private fun Long?.orEmpty(): String = this?.toString().orEmpty()
