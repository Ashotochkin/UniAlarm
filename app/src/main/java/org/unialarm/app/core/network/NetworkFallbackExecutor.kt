package org.unialarm.app.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import retrofit2.HttpException
import kotlin.time.TimeSource

internal class NetworkDiagnostics {
    private val state = MutableStateFlow<RoutingReport?>(null)
    private val success = MutableStateFlow<RoutingReport?>(null)
    private val probe = MutableStateFlow<RoutingReport?>(null)
    private val connectivity = MutableStateFlow(ConnectivitySummary())
    val lastResult = state.asStateFlow()
    val lastSuccess = success.asStateFlow()
    val lastProbe = probe.asStateFlow()
    val connections = connectivity.asStateFlow()

    fun report(result: RoutingReport) {
        state.value = result
        if (result.problem == null) success.value = result
        if (result.probe != null) probe.value = result
    }

    fun <N : Any> update(snapshot: NetworkSnapshot<N>, options: RoutingOptions) {
        val direct = planRoutes(snapshot, options, RouteKind.DIRECT)
        connectivity.value = ConnectivitySummary(
            snapshot.links.count { !it.blocked }, snapshot.vpnVisible, direct.routes.isNotEmpty(),
            direct.preferredUnavailable, snapshot.active?.kind,
        )
    }
}

internal class NetworkFallbackExecutor(private val diagnostics: NetworkDiagnostics) {
    suspend fun <T : Any, N : Any> run(
        mode: RoutingMode,
        plan: RoutePlan<N>,
        afterFailure: () -> List<Route<N>>,
        probe: RouteKind? = null,
        attempt: suspend (Route<N>, HttpAttempt) -> T,
    ): T {
        val start = TimeSource.Monotonic.markNow()
        var reason = plan.preferredUnavailable
        var route = plan.routes.firstOrNull() ?: run {
            val problem = reason ?: RouteProblem.NO_NETWORK
            diagnostics.report(RoutingReport(mode, null, start.elapsedNow().inWholeMilliseconds, problem, probe = probe))
            throw RoutingException(problem)
        }
        repeat(2) { index ->
            val trace = HttpAttempt()
            val tried = route
            val attemptStarted = TimeSource.Monotonic.markNow()
            try {
                val value = attempt(tried, trace)
                val elapsed = trace.firstResponseMillis ?: attemptStarted.elapsedNow().inWholeMilliseconds
                diagnostics.report(RoutingReport(mode, tried.kind, elapsed, switchReason = reason, probe = probe))
                return value
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val problem = classifyRouteFailure(e, trace.phase, trace.proxyConnection)
                val code = (e as? HttpException)?.code()
                val alternate = if (index == 0 && mayTryAnotherRoute(problem, code)) {
                    afterFailure().firstOrNull {
                        it.network != tried.network && it.kind != tried.kind &&
                            (problem != RouteProblem.BLOCKED || it.kind == RouteKind.VPN)
                    }
                } else null
                if (alternate == null) {
                    diagnostics.report(RoutingReport(mode, tried.kind, attemptStarted.elapsedNow().inWholeMilliseconds, problem, reason, code, probe))
                    throw e
                }
                reason = problem
                route = alternate
            }
        }
        error("The last allowed network attempt must return or throw")
    }
}
