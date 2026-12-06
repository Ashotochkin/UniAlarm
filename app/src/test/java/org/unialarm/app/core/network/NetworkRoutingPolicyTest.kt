package org.unialarm.app.core.network

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkRoutingPolicyTest {
    private val wifi = NetworkLink("wifi", vpn = false, direct = true, validated = true, wifi = true, cellular = false)
    private val mobile = wifi.copy(id = "mobile", wifi = false, cellular = true)
    private val vpn = NetworkLink("vpn", vpn = true, direct = false, validated = true, wifi = true, cellular = false)
    private val activeVpn = NetworkSnapshot(vpn, listOf(vpn, mobile, wifi))

    @Test
    fun modesChooseDistinctRoutesAndUseTheSystemByDefault() {
        fun routes(mode: RoutingMode) = planRoutes(activeVpn, RoutingOptions(mode, allowDirectWithVpn = true)).routes
        assertEquals(listOf(Route("vpn", RouteKind.SYSTEM, pinned = false)), routes(RoutingMode.SYSTEM_DEFAULT))
        assertEquals(listOf(RouteKind.DIRECT, RouteKind.VPN), routes(RoutingMode.DIRECT_FIRST).map { it.kind })
        assertEquals(listOf(RouteKind.VPN, RouteKind.DIRECT), routes(RoutingMode.VPN_FIRST).map { it.kind })
        assertEquals(listOf(Route("wifi", RouteKind.DIRECT, pinned = true)), routes(RoutingMode.DIRECT_ONLY))
        assertEquals("wifi", routes(RoutingMode.DIRECT_FIRST).first().network)
    }

    @Test
    fun consentAndAndroidBlockingAreSeparateRequirements() {
        val noConsent = planRoutes(activeVpn, RoutingOptions(RoutingMode.DIRECT_FIRST))
        assertEquals(RouteProblem.CONSENT_REQUIRED, noConsent.preferredUnavailable)
        assertEquals(listOf(RouteKind.VPN), noConsent.routes.map { it.kind })
        assertEquals(emptyList<Route<String>>(), planRoutes(activeVpn, RoutingOptions(), RouteKind.DIRECT).routes)

        val activeBlocked = activeVpn.copy(active = vpn.copy(blocked = true))
        assertEquals(RouteProblem.BLOCKED, planRoutes(activeBlocked, RoutingOptions(RoutingMode.DIRECT_ONLY, true, true)).preferredUnavailable)
        val wifiBlocked = activeVpn.copy(links = listOf(vpn, wifi.copy(blocked = true)))
        assertEquals(RouteProblem.BLOCKED, planRoutes(wifiBlocked, RoutingOptions(RoutingMode.DIRECT_ONLY, true, true)).preferredUnavailable)
        assertEquals(RouteProblem.NO_NETWORK, planRoutes(NetworkSnapshot(null, listOf(wifi)), RoutingOptions(RoutingMode.DIRECT_ONLY, true, true)).preferredUnavailable)
    }

    @Test
    fun directOnTheExistingPhysicalDefaultDoesNotInventAVpnOrASecondRoute() {
        val noVpn = NetworkSnapshot(wifi, listOf(wifi, mobile))
        val planned = planRoutes(noVpn, RoutingOptions(RoutingMode.VPN_FIRST))
        assertEquals(listOf(Route("wifi", RouteKind.DIRECT, pinned = true)), planned.routes)
        assertEquals(RouteProblem.NO_VPN, planned.preferredUnavailable)
        assertEquals(RouteProblem.NO_VPN, planRoutes(noVpn, RoutingOptions(), RouteKind.VPN).preferredUnavailable)
    }

    @Test
    fun mobileOptOutPinsTheAllowedDefaultAndRejectsUnknownOrCellularVpnTransport() {
        assertEquals(listOf(Route("wifi", RouteKind.SYSTEM, pinned = true)),
            planRoutes(NetworkSnapshot(wifi, listOf(wifi)), RoutingOptions(allowMobile = false)).routes)
        for (underlay in listOf(vpn.copy(cellular = true), vpn.copy(wifi = false))) {
            val snapshot = NetworkSnapshot(underlay, listOf(wifi, underlay))
            assertEquals(RouteProblem.MOBILE_DISABLED,
                planRoutes(snapshot, RoutingOptions(allowMobile = false), RouteKind.VPN).preferredUnavailable)
        }
    }

    @Test
    fun allowlistAcceptsOnlyTheKnownHttpsGetEndpoints() {
        assertTrue(isDstuEndpoint("https://lk.donstu.ru/api/Rasp?idGroup=42".toHttpUrl(), "GET"))
        assertTrue(isDstuEndpoint("https://lk.donstu.ru/api/GetRaspDates".toHttpUrl(), "GET"))
        for (url in listOf("https://lk.donstu.ru.example.com/api/Rasp", "http://lk.donstu.ru/api/Rasp",
            "https://lk.donstu.ru:8443/api/Rasp", "https://lk.donstu.ru/api/users",
            "https://account:password@lk.donstu.ru/api/Rasp")) {
            assertFalse(isDstuEndpoint(url.toHttpUrl(), "GET"))
        }
        assertFalse(isDstuEndpoint("https://lk.donstu.ru/api/Rasp".toHttpUrl(), "POST"))
    }
}
