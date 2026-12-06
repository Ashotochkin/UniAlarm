package org.unialarm.app.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal class NetworkMonitor(context: Context) {
    val manager: ConnectivityManager = context.getSystemService(ConnectivityManager::class.java)

    suspend fun <T> observe(discoverAlternatives: Boolean, action: suspend (Observation) -> T): T {
        val observation = Observation(manager)
        val request = NetworkRequest.Builder().removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        manager.registerNetworkCallback(request, observation.callback)
        try {
            // A passive registration observes existing links. It never brings up mobile data.
            if (discoverAlternatives) delay(180)
            return action(observation)
        } finally {
            manager.unregisterNetworkCallback(observation.callback)
        }
    }

    internal class Observation(private val manager: ConnectivityManager) {
        private data class LinkState(val link: NetworkLink<Network>? = null, val blocked: Boolean = false)
        private val states = MutableStateFlow<Map<Network, LinkState>>(emptyMap())
        val changes = states.map { snapshot() }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                states.update { current ->
                    val old = current[network] ?: LinkState()
                    current + (network to old.copy(link = caps.toLink(network)))
                }
            }

            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                states.update { current ->
                    val old = current[network] ?: LinkState()
                    current + (network to old.copy(blocked = blocked))
                }
            }

            override fun onLost(network: Network) {
                states.update { it - network }
            }
        }

        fun snapshot(): NetworkSnapshot<Network> {
            val current = states.value
            val active = manager.activeNetwork?.let { network ->
                manager.getNetworkCapabilities(network)?.takeIf {
                    it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }?.toLink(network)?.copy(blocked = current[network]?.blocked == true)
            }
            val links = current.values.mapNotNull { state -> state.link?.copy(blocked = state.blocked) }
                .filterNot { it.id == active?.id }
            return NetworkSnapshot(active, listOfNotNull(active) + links)
        }
    }
}

private fun NetworkCapabilities.toLink(network: Network) = NetworkLink(
    id = network,
    vpn = hasTransport(NetworkCapabilities.TRANSPORT_VPN),
    direct = hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN),
    validated = hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
    wifi = hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
    cellular = hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
    wired = hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
)
