package org.unialarm.app.core.network

import android.content.Context
import android.net.Network
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.unialarm.app.data.schedule.DstuApi
import org.unialarm.app.data.schedule.DstuRequests
import org.unialarm.app.data.schedule.dstuApi
import org.unialarm.app.data.settings.RoutingPreferences
import java.time.Clock

internal class DstuNetworkRouter(context: Context, private val preferences: RoutingPreferences, clock: Clock) : DstuRequests {
    private val monitor = NetworkMonitor(context)
    private val throttle = DstuThrottle(preferences, clock)
    private val clients = NetworkBoundClientFactory(monitor.manager, throttle)
    val diagnostics = NetworkDiagnostics()
    private val fallback = NetworkFallbackExecutor(diagnostics)
    @Volatile private var recentDirect: Pair<Network, Long>? = null

    private fun recentNetwork() = recentDirect?.takeIf { it.second > SystemClock.elapsedRealtime() }?.first

    override suspend fun <T : Any> execute(block: suspend (DstuApi) -> T): T = execute(null, block)

    suspend fun inspect() = withContext(Dispatchers.IO) {
        val options = preferences.options.first()
        try {
            monitor.observe(discoverAlternatives = true) { diagnostics.update(it.snapshot(), options) }
        } catch (_: SecurityException) {
            diagnostics.update(NetworkSnapshot<Network>(null, emptyList()), options)
        }
    }

    suspend fun <T : Any> probe(route: RouteKind, block: suspend (DstuApi) -> T): T = execute(route, block)

    private suspend fun <T : Any> execute(probe: RouteKind?, block: suspend (DstuApi) -> T): T = withContext(Dispatchers.IO) {
        val options = preferences.options.first()
        throttle.restore()
        try {
            throttle.check()
        } catch (e: RoutingException) {
            diagnostics.report(RoutingReport(options.mode, null, 0, e.problem, probe = probe))
            throw e
        }
        try {
            withTimeoutOrNull(24_000) {
                val detailed = probe != null || options.mode != RoutingMode.SYSTEM_DEFAULT || !options.allowMobile
                monitor.observe(detailed) { observed ->
                    val snapshot = observed.snapshot()
                    diagnostics.update(snapshot, options)
                    val plan = planRoutes(snapshot, options, probe, recentNetwork())
                    fallback.run(options.mode, plan, afterFailure = {
                        planRoutes(observed.snapshot(), options, probe, recentNetwork()).routes
                    }, probe = probe) { route, trace ->
                        runAttempt(route, options, observed, trace, block).also {
                            if (route.kind == RouteKind.DIRECT) recentDirect = route.network to (SystemClock.elapsedRealtime() + 120_000)
                        }
                    }
                }
            } ?: run {
                diagnostics.report(RoutingReport(options.mode, null, 24_000, RouteProblem.TIMEOUT, probe = probe))
                throw RoutingException(RouteProblem.TIMEOUT)
            }
        } catch (e: SecurityException) {
            diagnostics.report(RoutingReport(options.mode, null, 0, RouteProblem.BLOCKED, probe = probe))
            throw RoutingException(RouteProblem.BLOCKED, e)
        } finally {
            withContext(NonCancellable) { throttle.save() }
        }
    }

    private suspend fun <T : Any> runAttempt(
        route: Route<Network>,
        options: RoutingOptions,
        observed: NetworkMonitor.Observation,
        trace: HttpAttempt,
        block: suspend (DstuApi) -> T,
    ): T = coroutineScope {
        val invalidated = async {
            combine(observed.changes, preferences.options) { snapshot, latest ->
                if (latest != options) RouteProblem.POLICY_CHANGED else routeProblem(route, latest, snapshot)
            }.filterNotNull().first()
        }
        val call = async {
            if (preferences.options.first() != options) throw RoutingException(RouteProblem.POLICY_CHANGED)
            routeProblem(route, options, observed.snapshot())?.let { throw RoutingException(it) }
            try {
                if (route.pinned) {
                    clients.bound(route, trace).use { block(dstuApi(client = it.calls)) }
                } else {
                    block(dstuApi(client = clients.system(route.network, trace)))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Retry-After applies to the host, including the other route and the next sync.
                throttle.check()
                if (trace.proxyConnection && classifyRouteFailure(e, trace.phase, proxyConnection = true) == RouteProblem.PROXY_TUNNEL) {
                    throw RoutingException(RouteProblem.PROXY_TUNNEL, e)
                }
                throw e
            }
        }
        try {
            select {
                call.onAwait { result -> result }
                invalidated.onAwait { problem -> throw RoutingException(problem) }
            }
        } finally {
            call.cancel()
            invalidated.cancel()
        }
    }

    private fun routeProblem(
        route: Route<Network>, options: RoutingOptions, snapshot: NetworkSnapshot<Network>,
    ): RouteProblem? {
        if (!route.pinned) return when {
            snapshot.active?.blocked == true -> RouteProblem.BLOCKED
            snapshot.active?.id != route.network -> RouteProblem.NETWORK_LOST
            else -> null
        }
        val link = snapshot.links.firstOrNull { it.id == route.network } ?: return RouteProblem.NETWORK_LOST
        return when {
            snapshot.active == null -> RouteProblem.NETWORK_LOST
            link.blocked -> RouteProblem.BLOCKED
            !options.allowMobile && !link.knownNonMobile -> RouteProblem.MOBILE_DISABLED
            route.kind == RouteKind.DIRECT && !options.allowDirectWithVpn &&
                (snapshot.vpnVisible || snapshot.active.id != route.network) -> RouteProblem.CONSENT_REQUIRED
            route.kind != RouteKind.DIRECT && snapshot.active.id != route.network -> RouteProblem.NETWORK_LOST
            else -> null
        }
    }
}
