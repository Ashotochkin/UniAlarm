package org.unialarm.app.core.network

import android.net.ConnectivityManager
import android.net.Network
import android.net.ProxyInfo
import android.net.Uri
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit

internal const val DSTU_BASE_URL = "https://lk.donstu.ru/"
internal const val DSTU_HOST = "lk.donstu.ru"
private val dstuPaths = setOf(
    "/api/Rasp/ListYears", "/api/raspGrouplist", "/api/raspTeacherlist", "/api/raspAudlist",
    "/api/Rasp", "/api/GetRaspDates",
)

internal fun isDstuEndpoint(url: HttpUrl, method: String): Boolean =
    method == "GET" && url.isHttps && url.host == DSTU_HOST && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty() && url.encodedPath in dstuPaths

internal class HttpAttempt {
    @Volatile var phase: HttpPhase = HttpPhase.CONNECTING
    @Volatile var proxyConnection: Boolean = false
    @Volatile var firstResponseMillis: Long? = null
}

internal class NetworkBoundClientFactory(
    private val manager: ConnectivityManager,
    private val throttle: DstuThrottle,
) {
    private var systemNetwork: Network? = null
    private val base = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(9, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .followRedirects(false)
        .followSslRedirects(false)
        .eventListenerFactory { call ->
            val trace = call.request().tag(HttpAttempt::class.java)
            object : EventListener() {
                private var started = 0L
                override fun callStart(call: Call) {
                    started = System.nanoTime()
                    trace?.phase = HttpPhase.CONNECTING
                    trace?.proxyConnection = false
                }
                override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
                    if (proxy.type() != Proxy.Type.DIRECT) trace?.proxyConnection = true
                }
                override fun requestHeadersEnd(call: Call, request: Request) { trace?.phase = HttpPhase.READING }
                override fun responseHeadersEnd(call: Call, response: Response) {
                    if (trace != null && trace.firstResponseMillis == null) {
                        trace.firstResponseMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
                    }
                }
            }
        }
        .addInterceptor { chain ->
            val request = chain.request()
            if (!isDstuEndpoint(request.url, request.method)) throw RoutingException(RouteProblem.DESTINATION)
            throttle.check()
            chain.proceed(request)
        }
        .addNetworkInterceptor { chain ->
            throttle.check()
            chain.proceed(chain.request()).also { response ->
                throttle.observeHttp(response.code, response.header("Retry-After"))
            }
        }
        .build()

    @Synchronized
    fun system(network: Network, trace: HttpAttempt): Call.Factory {
        if (systemNetwork != network) {
            base.connectionPool.evictAll()
            systemNetwork = network
        }
        return tagged(base, trace)
    }

    fun bound(route: Route<Network>, trace: HttpAttempt): BoundClient {
        val link = manager.getLinkProperties(route.network) ?: throw RoutingException(RouteProblem.NETWORK_LOST)
        val active = manager.activeNetwork
        val defaultProxy = manager.defaultProxy
        val activeProxy = active?.let(manager::getLinkProperties)?.httpProxy
        val proxy = if (route.network == active) defaultProxy else {
            // A differing effective proxy can be a global managed proxy. Do not skirt it.
            if (defaultProxy != null && defaultProxy != activeProxy) throw RoutingException(RouteProblem.PROXY_UNSUPPORTED)
            link.httpProxy
        }
        val explicitProxy = proxyForDstu(proxy)
        try {
            // This unconnected socket asks Android for permission before any network-bound DNS or HTTP.
            Socket().use(route.network::bindSocket)
        } catch (e: IOException) {
            val problem = if (manager.getNetworkCapabilities(route.network) == null) RouteProblem.NETWORK_LOST
                else if (classifyRouteFailure(e) == RouteProblem.BLOCKED) RouteProblem.BLOCKED else RouteProblem.IO
            throw RoutingException(problem, e)
        } catch (e: SecurityException) {
            throw RoutingException(RouteProblem.BLOCKED, e)
        }
        val client = base.newBuilder()
            .dispatcher(okhttp3.Dispatcher())
            .connectionPool(okhttp3.ConnectionPool())
            .proxy(explicitProxy)
            .socketFactory(route.network.socketFactory)
            .dns { host -> route.network.getAllByName(host).toList() }
            .build()
        return BoundClient(tagged(client, trace), client)
    }

    private fun tagged(client: OkHttpClient, trace: HttpAttempt): Call.Factory = Call.Factory { request ->
        client.newCall(request.newBuilder().tag(HttpAttempt::class.java, trace).build())
    }
}

internal class BoundClient(val calls: Call.Factory, private val client: OkHttpClient) : AutoCloseable {
    override fun close() {
        client.dispatcher.cancelAll()
        client.connectionPool.evictAll()
        client.dispatcher.executorService.shutdown()
    }
}

private fun proxyForDstu(proxy: ProxyInfo?): Proxy {
    if (proxy == null) return Proxy.NO_PROXY
    if (proxy.pacFileUrl != Uri.EMPTY) throw RoutingException(RouteProblem.PROXY_UNSUPPORTED)
    if (proxy.exclusionList.any { pattern ->
            val parts = pattern.split('*').map(Regex::escape)
            Regex(parts.joinToString(".*"), RegexOption.IGNORE_CASE).matches(DSTU_HOST)
        }) return Proxy.NO_PROXY
    val host = proxy.host?.takeIf(String::isNotBlank) ?: throw RoutingException(RouteProblem.PROXY_UNSUPPORTED)
    if (proxy.port !in 1..65535) throw RoutingException(RouteProblem.PROXY_UNSUPPORTED)
    return Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(host, proxy.port))
}
