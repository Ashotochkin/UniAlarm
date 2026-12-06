package org.unialarm.app.core.network

import kotlinx.coroutines.flow.first
import org.unialarm.app.data.settings.RoutingPreferences
import java.time.Clock
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

internal class DstuThrottle(private val preferences: RoutingPreferences, private val clock: Clock) {
    private val until = AtomicReference(Instant.EPOCH)

    suspend fun restore() {
        preferences.pausedUntil.first()?.let(::extend)
    }

    fun check() {
        if (clock.instant() < until.get()) throw RoutingException(RouteProblem.THROTTLED)
    }

    fun observeHttp(code: Int, retryAfter: String?) {
        retryAfterDeadline(code, retryAfter, clock.instant())?.let(::extend)
    }

    suspend fun save() {
        val deadline = until.get()
        if (deadline > clock.instant() && deadline > (preferences.pausedUntil.first() ?: Instant.EPOCH)) {
            preferences.pauseUntil(deadline)
        }
    }

    private fun extend(deadline: Instant) {
        until.updateAndGet { maxOf(it, deadline) }
    }
}
