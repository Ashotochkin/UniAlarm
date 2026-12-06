package org.unialarm.app.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DestinationTest {
    @Test
    fun eachTopLevelRouteResolvesToItsOwnTab() {
        assertEquals(Destination.HOME, Destination.fromRoute("home"))
        assertEquals(Destination.SCHEDULE, Destination.fromRoute("schedule"))
        assertEquals(Destination.ALARMS, Destination.fromRoute("alarms"))
        assertEquals(Destination.MISC, Destination.fromRoute("misc"))
        assertEquals(Destination.SETTINGS, Destination.fromRoute("settings"))
    }

    @Test
    fun missingOrUnregisteredRouteDoesNotSelectATab() {
        assertNull(Destination.fromRoute(null))
        assertNull(Destination.fromRoute("schedule/day"))
        assertNull(Destination.fromRoute("themes"))
    }
}
