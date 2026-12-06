package org.unialarm.app.core.network

import android.system.ErrnoException
import android.system.OsConstants
import kotlinx.serialization.SerializationException
import org.unialarm.app.domain.schedule.ScheduleException
import org.unialarm.app.domain.schedule.TargetScheduleException
import retrofit2.HttpException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import javax.net.ssl.SSLException

internal class RoutingException(val problem: RouteProblem, cause: Throwable? = null) : IOException(problem.name, cause)

internal enum class HttpPhase { CONNECTING, READING }
private val transientHttpCodes = setOf(408, 500, 502, 503, 504)

internal fun classifyRouteFailure(
    error: Exception,
    phase: HttpPhase = HttpPhase.CONNECTING,
    proxyConnection: Boolean = false,
): RouteProblem = when {
    error is RoutingException -> error.problem
    error is HttpException -> when (error.code()) {
        429 -> RouteProblem.THROTTLED
        401, 403, 407, 451 -> RouteProblem.ACCESS_DENIED
        else -> RouteProblem.HTTP
    }
    error is ScheduleException -> when (error.reason) {
        ScheduleException.Reason.UNPUBLISHED_WEEK -> RouteProblem.AMBIGUOUS_EMPTY
        ScheduleException.Reason.UNKNOWN_GROUP -> RouteProblem.UNKNOWN_GROUP
        ScheduleException.Reason.API_REJECTED -> RouteProblem.API_REJECTED
        ScheduleException.Reason.INVALID_RESPONSE -> RouteProblem.INVALID_RESPONSE
    }
    error is TargetScheduleException -> if (error.target == null) RouteProblem.UNKNOWN_TARGET else RouteProblem.AMBIGUOUS_EMPTY
    error is SerializationException -> RouteProblem.JSON
    error is DateTimeParseException -> RouteProblem.INVALID_RESPONSE
    error.hasCause { it is SSLException || it is java.security.cert.CertificateException } -> RouteProblem.TLS
    error.hasCause { it is SecurityException || it is ErrnoException && it.errno in listOf(OsConstants.EACCES, OsConstants.EPERM) } ->
        RouteProblem.BLOCKED
    error is UnknownHostException -> RouteProblem.DNS
    error is SocketTimeoutException -> if (phase == HttpPhase.CONNECTING) RouteProblem.CONNECT_TIMEOUT else RouteProblem.READ_TIMEOUT
    error is InterruptedIOException -> RouteProblem.TIMEOUT
    error is IOException && proxyConnection && phase == HttpPhase.CONNECTING -> RouteProblem.PROXY_TUNNEL
    error is IOException -> RouteProblem.IO
    else -> throw error
}

private fun Exception.hasCause(check: (Throwable) -> Boolean) = generateSequence<Throwable>(this) { it.cause }
    .take(10).any(check)

internal fun mayTryAnotherRoute(problem: RouteProblem, httpCode: Int?): Boolean = when (problem) {
    RouteProblem.DNS, RouteProblem.CONNECT_TIMEOUT, RouteProblem.READ_TIMEOUT, RouteProblem.TIMEOUT,
    RouteProblem.NETWORK_LOST, RouteProblem.IO, RouteProblem.BLOCKED, RouteProblem.PROXY_UNSUPPORTED,
    RouteProblem.JSON, RouteProblem.INVALID_RESPONSE, RouteProblem.AMBIGUOUS_EMPTY -> true
    RouteProblem.HTTP -> httpCode in transientHttpCodes
    else -> false
}

internal fun mayRetryScheduledRequest(error: Exception): Boolean = when (val problem = classifyRouteFailure(error)) {
    RouteProblem.NO_NETWORK, RouteProblem.NO_DIRECT, RouteProblem.NO_VPN -> true
    RouteProblem.BLOCKED, RouteProblem.PROXY_UNSUPPORTED -> false
    else -> mayTryAnotherRoute(problem, (error as? HttpException)?.code())
}

internal fun retryAfterDeadline(httpCode: Int, header: String?, now: Instant): Instant? {
    if (httpCode != 429 && (httpCode !in transientHttpCodes || header.isNullOrBlank())) return null
    val date = header?.trim()?.let { value ->
        value.toLongOrNull()?.takeIf { it >= 0 }?.let { seconds ->
            runCatching { now.plusSeconds(seconds).also(Instant::toEpochMilli) }.getOrNull()
        } ?: runCatching { ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant() }.getOrNull()
    }
    return date?.takeIf { it > now } ?: now.plusSeconds(if (header.isNullOrBlank()) 300 else 60)
}
