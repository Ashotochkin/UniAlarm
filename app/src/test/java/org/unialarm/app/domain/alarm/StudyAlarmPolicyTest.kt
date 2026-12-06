package org.unialarm.app.domain.alarm

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class StudyAlarmPolicyTest {
    private val now = Instant.parse("2026-12-06T09:00:00Z")
    private val original = NativeAlarm("study/test", "revision", now.plusSeconds(10_800), AlarmSound(), AlarmPhase.ARMED, automatic = true)

    @Test
    fun networkFailureAndUncertainAbsencePreserveAnArmedAlarm() {
        val unknown = WakeResult.Unavailable(WakeProblem.UNVERIFIED_DAY)
        val empty = WakeResult.Unavailable(WakeProblem.NO_LESSONS)
        assertEquals(StudyAlarmChange.Keep, change(original, unknown))
        assertEquals(StudyAlarmChange.Keep, change(original, empty, refreshed = false))
        assertEquals(StudyAlarmChange.Cancel, change(original, empty))
    }

    @Test
    fun laterWakingIsConservativeButEarlierReplacementIsAllowed() {
        val late = WakeResult.Ready(original.at.plusSeconds(1_200), emptyList(), provisional = false)
        assertEquals(StudyAlarmChange.Set(late.instant), change(original, late))
        assertEquals(StudyAlarmChange.Keep, change(original, late.copy(provisional = true)))
        assertEquals(StudyAlarmChange.Keep, change(original.copy(at = now.plusSeconds(3_600)), late))
        assertEquals(StudyAlarmChange.Set(late.instant), change(original.copy(at = late.instant.plusSeconds(1_200)), late))
    }

    @Test
    fun primarySystemClockUsesOnlyTheOptedInNativeReserve() {
        val result = WakeResult.Ready(original.at, emptyList(), provisional = false)
        val options = AutomationOptions(primaryBackend = AlarmBackend.SYSTEM_CLOCK, reserveMinutes = 7)
        assertEquals(StudyAlarmChange.Set(original.at.plusSeconds(420)), studyAlarmChange(null, result, options, now, true))
        assertEquals(StudyAlarmChange.Keep, change(original.copy(automatic = false), result))
    }

    private fun change(event: NativeAlarm, result: WakeResult, refreshed: Boolean = true) =
        studyAlarmChange(event, result, AutomationOptions(), now, refreshed)
}
