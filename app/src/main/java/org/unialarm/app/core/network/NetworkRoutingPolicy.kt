package org.unialarm.app.core.network

internal enum class RoutingMode { SYSTEM_DEFAULT, DIRECT_FIRST, VPN_FIRST, DIRECT_ONLY }

internal data class RoutingOptions(
    val mode: RoutingMode = RoutingMode.SYSTEM_DEFAULT,
    val allowMobile: Boolean = true,
    val allowDirectWithVpn: Boolean = false,
)

internal enum class RouteKind { SYSTEM, DIRECT, VPN }
internal enum class RouteProblem {
    NO_NETWORK, NO_VPN, NO_DIRECT, CONSENT_REQUIRED, MOBILE_DISABLED, NETWORK_LOST, BLOCKED,
    PROXY_UNSUPPORTED, PROXY_TUNNEL, DNS, CONNECT_TIMEOUT, READ_TIMEOUT, TIMEOUT, IO, HTTP, ACCESS_DENIED,
    THROTTLED, TLS, JSON, AMBIGUOUS_EMPTY, UNKNOWN_GROUP, UNKNOWN_TARGET, API_REJECTED, INVALID_RESPONSE, POLICY_CHANGED, DESTINATION,
}

internal data class NetworkLink<N : Any>(
    val id: N,
    val vpn: Boolean,
    val direct: Boolean,
    val validated: Boolean,
    val wifi: Boolean,
    val cellular: Boolean,
    val wired: Boolean = false,
    val blocked: Boolean = false,
) {
    val knownNonMobile get() = !cellular && (wifi || wired)
    val kind get() = when {
        vpn -> RouteKind.VPN
        direct -> RouteKind.DIRECT
        else -> RouteKind.SYSTEM
    }
}

internal data class NetworkSnapshot<N : Any>(val active: NetworkLink<N>?, val links: List<NetworkLink<N>>) {
    val vpnVisible get() = links.any { it.vpn } || active?.vpn == true
}

internal data class Route<N : Any>(val network: N, val kind: RouteKind, val pinned: Boolean)

internal data class RoutePlan<N : Any>(val routes: List<Route<N>>, val preferredUnavailable: RouteProblem? = null)

internal fun <N : Any> planRoutes(
    snapshot: NetworkSnapshot<N>,
    options: RoutingOptions,
    probe: RouteKind? = null,
    recentDirect: N? = null,
): RoutePlan<N> {
    val active = snapshot.active ?: return RoutePlan(emptyList(), RouteProblem.NO_NETWORK)
    if (active.blocked) return RoutePlan(emptyList(), RouteProblem.BLOCKED)
    val activeAllowed = !active.blocked && (options.allowMobile || active.knownNonMobile)
    val links = (snapshot.links + active).distinctBy { it.id }
    val vpn = active.takeIf { it.vpn && activeAllowed }?.let { Route(it.id, RouteKind.VPN, pinned = true) }
    val direct = links.asSequence()
        .filter { it.direct && !it.vpn && it.validated && !it.blocked }
        .filter { options.allowMobile || it.knownNonMobile }
        .filter { options.allowDirectWithVpn || (!snapshot.vpnVisible && active.direct && it.id == active.id) }
        .sortedWith(compareByDescending<NetworkLink<N>> { it.knownNonMobile }
            .thenByDescending { it.id == active.id }.thenByDescending { it.id == recentDirect })
        .firstOrNull()
        ?.let { Route(it.id, RouteKind.DIRECT, pinned = true) }
    val directProblem = when {
        snapshot.vpnVisible && !options.allowDirectWithVpn -> RouteProblem.CONSENT_REQUIRED
        links.any { it.direct && it.blocked } -> RouteProblem.BLOCKED
        !options.allowMobile && links.any { it.direct && !it.knownNonMobile } -> RouteProblem.MOBILE_DISABLED
        else -> RouteProblem.NO_DIRECT
    }
    val vpnProblem = when {
        !active.vpn -> RouteProblem.NO_VPN
        active.blocked -> RouteProblem.BLOCKED
        else -> RouteProblem.MOBILE_DISABLED
    }
    val system = if (activeAllowed) Route(active.id, RouteKind.SYSTEM, pinned = !options.allowMobile) else null
    val systemProblem = if (active.blocked) RouteProblem.BLOCKED else RouteProblem.MOBILE_DISABLED

    return when (probe) {
        RouteKind.DIRECT -> RoutePlan(listOfNotNull(direct), directProblem.takeIf { direct == null })
        RouteKind.VPN -> RoutePlan(listOfNotNull(vpn), vpnProblem.takeIf { vpn == null })
        RouteKind.SYSTEM, null -> when (options.mode) {
            RoutingMode.SYSTEM_DEFAULT -> RoutePlan(listOfNotNull(system), systemProblem.takeIf { system == null })
            RoutingMode.DIRECT_ONLY -> RoutePlan(listOfNotNull(direct), directProblem.takeIf { direct == null })
            RoutingMode.DIRECT_FIRST -> RoutePlan(listOfNotNull(direct, vpn).distinctBy { it.network },
                directProblem.takeIf { direct == null })
            RoutingMode.VPN_FIRST -> RoutePlan(listOfNotNull(vpn, direct).distinctBy { it.network },
                vpnProblem.takeIf { vpn == null })
        }
    }
}

internal data class ConnectivitySummary(
    val availableNetworks: Int = 0,
    val vpnVisible: Boolean = false,
    val directCandidate: Boolean = false,
    val directProblem: RouteProblem? = null,
    val systemKind: RouteKind? = null,
)

internal data class RoutingReport(
    val requestedMode: RoutingMode,
    val route: RouteKind?,
    val elapsedMillis: Long,
    val problem: RouteProblem? = null,
    val switchReason: RouteProblem? = null,
    val httpCode: Int? = null,
    val probe: RouteKind? = null,
)
