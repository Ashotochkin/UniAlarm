package org.unialarm.app

import android.net.ConnectivityManager
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.unialarm.app.core.network.RouteKind
import org.unialarm.app.core.network.RouteProblem
import org.unialarm.app.core.network.RoutingException
import org.unialarm.app.core.network.RoutingOptions
import org.unialarm.app.core.network.RoutingReport
import org.unialarm.app.core.network.classifyRouteFailure
import org.unialarm.app.data.schedule.publishedYears

@RunWith(AndroidJUnit4::class)
class NetworkRoutingDeviceTest {
    @Test
    fun checksObservedRoutesWithoutChangingVpnOrGrantingConsent() = runBlocking {
        val instrument = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("unialarmVerifyLiveRouting") == "true")
        val app = instrument.targetContext.applicationContext as UniAlarmApplication
        val options = app.routing.options.first()
        assumeTrue(options == RoutingOptions())
        val manager = app.getSystemService(ConnectivityManager::class.java)
        val before = manager.boundNetworkForProcess
        app.network.inspect()
        val snapshot = app.network.diagnostics.connections.value
        val system = observed { app.schedule.years() }
        val systemReport = app.network.diagnostics.lastResult.value
        if (systemReport?.problem == null && systemReport != null) assertEquals(RouteKind.SYSTEM, systemReport.route)
        var directRefusal: RouteProblem? = null
        val probe = when {
            snapshot.vpnVisible -> {
                val refused = observed { app.network.probe(RouteKind.DIRECT, ::publishedYears) }
                assertTrue(refused is RoutingException)
                directRefusal = classifyRouteFailure(refused!!)
                assertTrue(directRefusal in setOf(RouteProblem.CONSENT_REQUIRED, RouteProblem.BLOCKED, RouteProblem.NO_NETWORK))
                if (snapshot.systemKind == RouteKind.VPN) observed { app.network.probe(RouteKind.VPN, ::publishedYears) }
                else refused
            }
            snapshot.systemKind == RouteKind.DIRECT && snapshot.directCandidate -> observed {
                app.network.probe(RouteKind.DIRECT, ::publishedYears)
            }
            else -> null
        }
        val report = app.network.diagnostics.lastProbe.value
        if (report != null && report.problem == null) assertEquals(report.probe, report.route)
        assertEquals(before, manager.boundNetworkForProcess)
        assertEquals(options, app.routing.options.first())
        instrument.sendStatus(0, Bundle().apply {
            putString("unialarmSystemNetwork", snapshot.systemKind?.name ?: "NONE")
            putBoolean("unialarmVpnVisible", snapshot.vpnVisible)
            putBoolean("unialarmDirectCandidate", snapshot.directCandidate)
            putString("unialarmDirectRefusal", directRefusal?.name ?: "NOT_RUN")
            putString("unialarmSystemApi", status(system, systemReport))
            putString("unialarmExplicitProbe", report?.probe?.name ?: "NONE")
            putString("unialarmProbeApi", status(probe, report))
        })
    }

    private fun status(error: Exception?, report: RoutingReport?) =
        error?.let(::classifyRouteFailure)?.name ?: if (report == null) "NOT_RUN" else "SUCCESS"

    private suspend fun observed(request: suspend () -> List<String>): Exception? = try {
        assertTrue(request().isNotEmpty())
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        classifyRouteFailure(e)
        e
    }
}
