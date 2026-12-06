package org.unialarm.app.domain.alarm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ScheduledChecksTest {
    @Test
    fun retriesThreeTimesAfterInitialFailureAndStopsOnSuccess() {
        assertEquals(listOf(true, true, true, false), (0..3).map { shouldRetryScheduleCheck(it, false) })
        assertFalse(shouldRetryScheduleCheck(0, true))
    }

    @Test
    fun waitsForEverySlotAndFallsBackOnlyIfNoSlotSucceeded() {
        val (early, late) = defaultScheduleChecks
        val lateFinishedFirst = CheckProgress().record(late, false)
        assertFalse(lateFinishedFirst.finishedFor(defaultScheduleChecks))
        assertFalse(lateFinishedFirst.requiresFallback(defaultScheduleChecks))
        assertNull(lateFinishedFirst.offeredAt)
        assertTrue(lateFinishedFirst.record(early, false).requiresFallback(defaultScheduleChecks))
        assertFalse(lateFinishedFirst.record(early, true).requiresFallback(defaultScheduleChecks))
    }

    @Test
    fun outageAlarmIsSixThirtyMoscowAndNeverArmsInThePast() {
        val day = LocalDate.parse("2026-12-07")
        val target = Instant.parse("2026-12-07T03:30:00Z")
        assertEquals(target, outageAlarmAt(day, target.minusSeconds(1)))
        assertNull(outageAlarmAt(day, target))
    }
}
