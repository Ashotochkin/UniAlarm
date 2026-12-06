package org.unialarm.app.domain.alarm

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

internal enum class ExternalAlarmState { REQUESTED, CONFIRMED, FAILED }

internal data class ExternalAlarmReceipt(val instant: Instant, val state: ExternalAlarmState)

internal data class ExternalClockCapabilities(val canSet: Boolean, val canShow: Boolean)

internal fun nextRepresentableClockTime(target: Instant, now: Instant, zone: ZoneId): LocalTime? {
    if (target <= now || target.nano != 0) return null
    val local = target.atZone(zone)
    if (local.second != 0) return null
    val time = local.toLocalTime()
    val today = now.atZone(zone).toLocalDate()
    val todayAtTime = today.atTime(time)
    val chosenDate = if (todayAtTime.atZone(zone).toInstant() > now) today else today.plusDays(1)
    val nextWallTime = chosenDate.atTime(time)
    val offset = zone.rules.getValidOffsets(nextWallTime).singleOrNull() ?: return null
    return time.takeIf { nextWallTime.toInstant(offset) == target }
}

internal fun externalAlarmLabel(day: LocalDate): String = "UniAlarm · $day"
