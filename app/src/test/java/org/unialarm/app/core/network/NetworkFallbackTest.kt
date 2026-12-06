package org.unialarm.app.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.Protocol
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.unialarm.app.data.schedule.DstuScheduleSource
import org.unialarm.app.data.schedule.dstuApi
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import org.unialarm.app.domain.schedule.ScheduleException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Clock
import java.time.Instant
import javax.net.ssl.SSLHandshakeException

class NetworkFallbackTest {
    private val direct = Route("direct", RouteKind.DIRECT, pinned = true)
    private val vpn = Route("vpn", RouteKind.VPN, pinned = true)
    private val plan = RoutePlan(listOf(direct, vpn))

    @Test
    fun malformedJsonSwitchesToAnotherRouteBeforePublishingTheResult() = runBlocking {
        MockWebServer().use { physical ->
            MockWebServer().use { tunnel ->
                physical.start()
                tunnel.start()
                physical.enqueue(MockResponse(body = """{"state":1,"data":{"years":false}}"""))
                tunnel.enqueue(MockResponse(body = """{"state":1,"data":{"years":["2026-2027"]}}"""))
                val diagnostics = NetworkDiagnostics()
                val executor = NetworkFallbackExecutor(diagnostics)
                val years = executor.run(RoutingMode.DIRECT_FIRST, plan, afterFailure = { plan.routes }) { selected, _ ->
                    val server = if (selected == direct) physical else tunnel
                    DstuScheduleSource(dstuApi(server.url("/").toString()), Clock.systemUTC()).years()
                }
                assertEquals(listOf("2026-2027"), years)
                assertEquals(1, physical.requestCount)
                assertEquals(1, tunnel.requestCount)
                assertEquals(RouteProblem.JSON, diagnostics.lastResult.value?.switchReason)
                assertEquals(RouteKind.VPN, diagnostics.lastSuccess.value?.route)
            }
        }
    }

    @Test
    fun lossDuringFirstRequestUsesTheOtherNetworkOnlyOnce() = runBlocking {
        val diagnostics = NetworkDiagnostics()
        val attempts = mutableListOf<Route<String>>()
        val result = NetworkFallbackExecutor(diagnostics).run(RoutingMode.VPN_FIRST,
            RoutePlan(listOf(vpn, direct)), afterFailure = { listOf(direct) }) { route, _ ->
            attempts.add(route)
            if (route == vpn) throw RoutingException(RouteProblem.NETWORK_LOST)
            "fresh"
        }
        assertEquals("fresh", result)
        assertEquals(listOf(vpn, direct), attempts)
        assertEquals(RouteProblem.NETWORK_LOST, diagnostics.lastResult.value?.switchReason)
    }

    @Test
    fun failureOnBothRoutesStopsAfterTwoAttemptsAndDoesNotReportSuccess() = runBlocking {
        val diagnostics = NetworkDiagnostics()
        val attempts = mutableListOf<Route<String>>()
        val failure = runCatching {
            NetworkFallbackExecutor(diagnostics).run<String, String>(RoutingMode.DIRECT_FIRST, plan,
                afterFailure = { plan.routes }) { route, _ ->
                attempts.add(route)
                throw UnknownHostException()
            }
        }.exceptionOrNull()
        assertTrue(failure is UnknownHostException)
        assertEquals(listOf(direct, vpn), attempts)
        assertEquals(RouteProblem.DNS, diagnostics.lastResult.value?.problem)
        assertNull(diagnostics.lastSuccess.value)
    }

    @Test
    fun socketAccessDenialDoesNotSwitchFromVpnToDirect() = runBlocking {
        val attempts = mutableListOf<Route<String>>()
        val blocked = RoutingException(RouteProblem.BLOCKED)
        val result = runCatching {
            NetworkFallbackExecutor(NetworkDiagnostics()).run<String, String>(RoutingMode.VPN_FIRST,
                RoutePlan(listOf(vpn, direct)), afterFailure = { listOf(vpn, direct) }) { route, _ ->
                attempts.add(route)
                throw blocked
            }
        }
        assertEquals(blocked, result.exceptionOrNull())
        assertEquals(listOf(vpn), attempts)
    }

    @Test
    fun terminalErrorsAndCancellationNeverSwitchRoutes() = runBlocking {
        val redirect = okhttp3.Response.Builder().code(302).message("Found").protocol(Protocol.HTTP_1_1)
            .request(Request.Builder().url("https://lk.donstu.ru/api/Rasp/ListYears").build()).build()
        val failures = listOf(SSLHandshakeException("bad certificate"), CancellationException(),
            ScheduleException(ScheduleException.Reason.API_REJECTED),
            HttpException(Response.error<String>("".toResponseBody(), redirect))) +
            listOf(401, 403, 407, 429, 451).map { HttpException(Response.error<String>(it, "".toResponseBody())) }
        for (error in failures) {
            var attempts = 0
            val result = runCatching {
                NetworkFallbackExecutor(NetworkDiagnostics()).run<String, String>(RoutingMode.DIRECT_FIRST, plan,
                    afterFailure = { plan.routes }) { _, _ ->
                    attempts++
                    throw error
                }
            }
            assertEquals(error, result.exceptionOrNull())
            assertEquals(1, attempts)
        }
    }

    @Test
    fun anUnclassifiedProxyTunnelRefusalCannotSwitchToAPhysicalLink() = runBlocking {
        val diagnostics = NetworkDiagnostics()
        var count = 0
        val result = runCatching {
            NetworkFallbackExecutor(diagnostics).run<String, String>(RoutingMode.VPN_FIRST,
                RoutePlan(listOf(vpn, direct)), afterFailure = { listOf(vpn, direct) }) { _, trace ->
                count++
                trace.proxyConnection = true
                throw IOException("Proxy refused to establish a tunnel")
            }
        }
        assertTrue(result.isFailure)
        assertEquals(1, count)
        assertEquals(RouteProblem.PROXY_TUNNEL, diagnostics.lastResult.value?.problem)
    }

    @Test
    fun retryAfterIsSharedAcrossRoutesAndTimeoutPhaseIsDistinguished() {
        val now = Instant.parse("2026-12-06T15:00:00Z")
        assertEquals(now.plusSeconds(180), retryAfterDeadline(429, "180", now))
        assertEquals(now.plusSeconds(600), retryAfterDeadline(503, "Sun, 6 Dec 2026 15:10:00 GMT", now))
        assertEquals(now.plusSeconds(300), retryAfterDeadline(429, null, now))
        assertNull(retryAfterDeadline(503, null, now))
        assertFalse(mayRetryScheduledRequest(RoutingException(RouteProblem.THROTTLED)))
        assertEquals(RouteProblem.CONNECT_TIMEOUT, classifyRouteFailure(SocketTimeoutException()))
        assertEquals(RouteProblem.READ_TIMEOUT, classifyRouteFailure(SocketTimeoutException(), HttpPhase.READING))
    }
}
