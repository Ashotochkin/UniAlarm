package org.unialarm.app

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.unialarm.app.domain.schedule.universityZone
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class ForegroundRefreshTest {
    @Test
    fun returningFromBackgroundFetchesAnAlreadyFreshWeek() = runBlocking {
        val instrument = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("unialarmVerifyLiveResume") == "true")
        val app = instrument.targetContext.applicationContext as UniAlarmApplication
        val day = LocalDate.now(app.clock.withZone(universityZone)).plusDays(1)
        val profile = app.groups.primary.first()
        assumeTrue(profile != null)
        val key = checkNotNull(profile).key
        val observed = app.schedule.observeWeek(key, day)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            withTimeout(45_000) { observed.first { it != null && !it.sourceCache } }
            scenario.moveToState(Lifecycle.State.CREATED)
            delay(300)
            val before = checkNotNull(observed.first()).receivedAt
            scenario.moveToState(Lifecycle.State.RESUMED)
            val after = withTimeout(45_000) { observed.first { it != null && it.receivedAt > before } }
            assertTrue(checkNotNull(after).receivedAt > before)
        }
    }
}
