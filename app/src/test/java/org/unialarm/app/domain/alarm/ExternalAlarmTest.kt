package org.unialarm.app.domain.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

class ExternalAlarmTest {
    private val zone = ZoneId.of("Europe/Moscow")

    @Test
    fun onlyTheNextOccurrenceCanBeTransferred() {
        val now = Instant.parse("2026-12-06T19:00:00Z")
        val tomorrow = Instant.parse("2026-12-07T04:30:00Z")
        assertEquals(LocalTime.of(7, 30), nextRepresentableClockTime(tomorrow, now, zone))
        assertNull(nextRepresentableClockTime(tomorrow.plusSeconds(86_400), now, zone))
        assertNull(nextRepresentableClockTime(tomorrow.plusSeconds(1), now, zone))
        assertNull(nextRepresentableClockTime(now, now, zone))
    }

    @Test
    fun ambiguousWallTimeRequiresManualEntry() {
        assertNull(nextRepresentableClockTime(
            Instant.parse("2026-11-01T05:30:00Z"),
            Instant.parse("2026-11-01T04:00:00Z"),
            ZoneId.of("America/New_York"),
        ))
    }
}
