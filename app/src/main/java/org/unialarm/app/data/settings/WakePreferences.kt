package org.unialarm.app.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.unialarm.app.domain.alarm.WakeAction
import org.unialarm.app.domain.alarm.WakeCondition
import org.unialarm.app.domain.alarm.WakeOverride
import org.unialarm.app.domain.alarm.WakeRule
import java.io.IOException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset

private val ruleKey = stringPreferencesKey("wake_rule_v1")
private val conditionsKey = stringPreferencesKey("wake_conditions_v1")

internal class WakePreferences(context: Context) {
    private val store = context.userPreferences
    private val data = store.data.catch {
        if (it is IOException) emit(emptyPreferences()) else throw it
    }

    val rule = data.map { prefs -> decodeRule(prefs[ruleKey]) }
    val conditions = data.map { prefs -> decodeConditions(prefs[conditionsKey]) }

    suspend fun editConditions(transform: (List<WakeCondition>) -> List<WakeCondition>) {
        store.edit { prefs ->
            val updated = transform(decodeConditions(prefs[conditionsKey]))
            prefs[conditionsKey] = Json.encodeToString(updated.map(::StoredCondition))
        }
    }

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

private fun decodeConditions(raw: String?): List<WakeCondition> = if (raw == null) emptyList() else
    runCatching { Json.decodeFromString<List<StoredCondition>>(raw).map(StoredCondition::domain) }.getOrDefault(emptyList())

@Serializable
private data class StoredCondition(
    val id: String,
    val action: WakeAction,
    val from: String?,
    val through: String?,
    val weekdays: Set<Int>,
    val subject: String? = null,
    val lessonNumber: Int?,
    val onlyFirst: Boolean,
    val minutes: Long?,
    val time: String?,
    val enabled: Boolean,
    val subjects: Set<String> = emptySet(),
) {
    constructor(item: WakeCondition) : this(
        item.id, item.action, item.from?.toString(), item.through?.toString(), item.weekdays.map(DayOfWeek::getValue).toSet(), null,
        item.lessonNumber, item.onlyFirst, item.minutes, item.time?.toString(), item.enabled, item.subjects,
    )

    fun domain() = WakeCondition(
        id, action, from?.let(LocalDate::parse), through?.let(LocalDate::parse), weekdays.map(DayOfWeek::of).toSet(), subjects + listOfNotNull(subject),
        lessonNumber, onlyFirst, minutes, time?.let(LocalTime::parse), enabled,
    )
}

private fun Long?.orEmpty(): String = this?.toString().orEmpty()
