package org.unialarm.app.core.network

import android.app.Application
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.unialarm.app.data.settings.RoutingPreferences
import org.unialarm.app.data.settings.userPreferences
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], application = Application::class)
class DstuThrottleTest {
    @Test
    fun retryAfterBlocksAnotherClientAndSurvivesRecreatingTheRouter() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val previous = app.userPreferences.data.first()
        try {
            val preferences = RoutingPreferences(app)
            val now = Instant.parse("2026-12-06T15:00:00Z")
            fun clock(at: Instant) = Clock.fixed(at, ZoneOffset.UTC)
            val gate = DstuThrottle(preferences, clock(now))
            gate.observeHttp(503, "60")
            assertEquals(RouteProblem.THROTTLED, (runCatching { gate.check() }.exceptionOrNull() as RoutingException).problem)
            gate.save()

            val recreated = DstuThrottle(preferences, clock(now.plusSeconds(59)))
            recreated.restore()
            assertEquals(RouteProblem.THROTTLED, (runCatching { recreated.check() }.exceptionOrNull() as RoutingException).problem)
            val expired = DstuThrottle(preferences, clock(now.plusSeconds(60)))
            expired.restore()
            assertNull(runCatching { expired.check() }.exceptionOrNull())
        } finally {
            app.userPreferences.updateData { previous }
        }
    }
}
