package org.unialarm.app.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.unialarm.app.R
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.core.network.RouteKind
import org.unialarm.app.core.network.RouteProblem
import org.unialarm.app.core.network.RoutingMode
import org.unialarm.app.core.network.RoutingOptions
import org.unialarm.app.core.network.RoutingReport
import org.unialarm.app.core.network.classifyRouteFailure
import org.unialarm.app.data.schedule.publishedYears
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.feature.alarms.alarmDisplayFormat
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
internal fun NetworkSettings(services: UniAlarmApplication) {
    val options by services.routing.options.collectAsStateWithLifecycle(RoutingOptions())
    val diagnostics = services.network.diagnostics
    val current by diagnostics.connections.collectAsStateWithLifecycle()
    val result by diagnostics.lastResult.collectAsStateWithLifecycle()
    val success by diagnostics.lastSuccess.collectAsStateWithLifecycle()
    val lastProbe by diagnostics.lastProbe.collectAsStateWithLifecycle()
    val paused by services.routing.pausedUntil.collectAsStateWithLifecycle(null)
    val cacheFlow = remember(services) {
        services.groups.primary.flatMapLatest { group ->
            if (group == null) flowOf(null) else services.schedule.observeWeek(
                group.key, LocalDate.now(services.clock.withZone(universityZone)).plusDays(1),
            )
        }
    }
    val cache by cacheFlow.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    var consentDialog by rememberSaveable { mutableStateOf(false) }
    var guide by rememberSaveable { mutableStateOf(false) }
    var testing by remember { mutableStateOf<RouteKind?>(null) }

    LaunchedEffect(options) { services.network.inspect() }

    Text(stringResource(R.string.network_title), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        RoutingMode.entries.forEach { mode ->
            FilterChip(options.mode == mode, { scope.launch { services.routing.update { it.copy(mode = mode) } } },
                label = { Text(stringResource(mode.label())) })
        }
    }
    NetworkSwitch(R.string.network_mobile, options.allowMobile) { allowed ->
        scope.launch { services.routing.update { it.copy(allowMobile = allowed) } }
    }
    NetworkSwitch(R.string.network_consent, options.allowDirectWithVpn) { allowed ->
        if (allowed) consentDialog = true
        else scope.launch { services.routing.update { it.copy(allowDirectWithVpn = false) } }
    }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(RouteKind.DIRECT to R.string.network_test_direct, RouteKind.VPN to R.string.network_test_vpn).forEach { (route, label) ->
            TextButton(enabled = testing == null, onClick = {
                testing = route
                scope.launch {
                    try {
                        services.network.probe(route, ::publishedYears)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        classifyRouteFailure(e)
                    } finally {
                        testing = null
                    }
                }
            }) { Text(stringResource(label)) }
        }
    }
    if (testing != null) Text(stringResource(R.string.network_testing))
    else lastProbe?.let { probe ->
        val target = probe.probe ?: return@let
        Text(stringResource(R.string.network_test_result, stringResource(target.label()), statusText(probe)))
    }
    TextButton(onClick = { guide = !guide }) { Text(stringResource(R.string.network_split_title)) }
    if (guide) Text(stringResource(R.string.network_split_help))

    Text(stringResource(R.string.network_diagnostics), style = MaterialTheme.typography.titleSmall)
    TextButton(onClick = { scope.launch { services.network.inspect() } }) { Text(stringResource(R.string.network_refresh_state)) }
    Text(stringResource(R.string.network_available, current.availableNetworks))
    Text(stringResource(if (current.vpnVisible) R.string.network_vpn_visible else R.string.network_vpn_not_visible))
    current.systemKind?.let { label ->
        Text(stringResource(R.string.network_system_hint, stringResource(label.label())))
    }
    Text(stringResource(R.string.network_selected_mode, stringResource(options.mode.label())))
    Text(stringResource(if (current.directCandidate) R.string.network_direct_candidate else R.string.network_direct_unavailable))
    current.directProblem?.let { Text(stringResource(it.label()), color = MaterialTheme.colorScheme.onSurfaceVariant) }
    success?.let {
        val route = it.route ?: return@let
        Text(stringResource(R.string.network_last_success, stringResource(route.label()), it.elapsedMillis))
    }
    result?.let {
        val route = it.route?.let { route -> stringResource(route.label()) } ?: stringResource(R.string.network_no_route)
        Text(stringResource(R.string.network_last_result, route, statusText(it), it.elapsedMillis))
        it.switchReason?.let { reason -> Text(stringResource(R.string.network_switch_reason, stringResource(reason.label()))) }
    }
    paused?.takeIf { it > services.clock.instant() }?.let {
        Text(stringResource(R.string.network_pause_until, it.atZone(universityZone).format(alarmDisplayFormat)))
    }
    val savedWeek = cache
    if (savedWeek == null) Text(stringResource(R.string.network_cache_empty))
    else Text(stringResource(R.string.network_cache_at, savedWeek.receivedAt.atZone(universityZone).format(alarmDisplayFormat)))

    if (consentDialog) AlertDialog(
        onDismissRequest = { consentDialog = false },
        title = { Text(stringResource(R.string.network_consent)) },
        text = { Text(stringResource(R.string.network_consent_detail)) },
        confirmButton = {
            Button(onClick = {
                scope.launch { services.routing.update { it.copy(allowDirectWithVpn = true) } }
                consentDialog = false
            }) { Text(stringResource(R.string.network_allow)) }
        },
        dismissButton = { TextButton({ consentDialog = false }) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@Composable
private fun NetworkSwitch(@StringRes label: Int, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked, onCheckedChange = null, modifier = Modifier.clearAndSetSemantics {})
    }
}

@Composable
private fun statusText(report: RoutingReport): String {
    val problem = report.problem ?: return stringResource(R.string.network_success)
    val text = stringResource(problem.label())
    return report.httpCode?.let { stringResource(R.string.network_status_http, text, it) } ?: text
}

private fun RoutingMode.label(): Int = when (this) {
    RoutingMode.SYSTEM_DEFAULT -> R.string.network_mode_system
    RoutingMode.DIRECT_FIRST -> R.string.network_mode_direct_first
    RoutingMode.VPN_FIRST -> R.string.network_mode_vpn_first
    RoutingMode.DIRECT_ONLY -> R.string.network_mode_direct_only
}

private fun RouteKind.label(): Int = when (this) {
    RouteKind.SYSTEM -> R.string.network_route_system
    RouteKind.DIRECT -> R.string.network_route_direct
    RouteKind.VPN -> R.string.network_route_vpn
}

private fun RouteProblem.label(): Int = when (this) {
    RouteProblem.NO_NETWORK -> R.string.network_error_no_network
    RouteProblem.NO_VPN -> R.string.network_error_no_vpn
    RouteProblem.NO_DIRECT -> R.string.network_direct_unavailable
    RouteProblem.CONSENT_REQUIRED -> R.string.network_error_consent
    RouteProblem.MOBILE_DISABLED -> R.string.network_error_mobile
    RouteProblem.NETWORK_LOST -> R.string.network_error_lost
    RouteProblem.BLOCKED -> R.string.network_error_blocked
    RouteProblem.PROXY_UNSUPPORTED -> R.string.network_error_proxy
    RouteProblem.PROXY_TUNNEL -> R.string.network_error_proxy_tunnel
    RouteProblem.DNS -> R.string.network_error_dns
    RouteProblem.CONNECT_TIMEOUT -> R.string.network_error_connect_timeout
    RouteProblem.READ_TIMEOUT -> R.string.network_error_read_timeout
    RouteProblem.TIMEOUT -> R.string.network_error_timeout
    RouteProblem.IO -> R.string.schedule_network_error
    RouteProblem.HTTP -> R.string.schedule_server_error
    RouteProblem.ACCESS_DENIED -> R.string.network_error_access
    RouteProblem.THROTTLED -> R.string.network_error_throttled
    RouteProblem.TLS -> R.string.network_error_tls
    RouteProblem.JSON -> R.string.network_error_json
    RouteProblem.AMBIGUOUS_EMPTY -> R.string.schedule_unpublished
    RouteProblem.UNKNOWN_GROUP -> R.string.schedule_unknown_group
    RouteProblem.UNKNOWN_TARGET -> R.string.schedule_unknown_target
    RouteProblem.API_REJECTED -> R.string.network_error_api_rejected
    RouteProblem.INVALID_RESPONSE -> R.string.schedule_invalid_response
    RouteProblem.POLICY_CHANGED -> R.string.network_error_changed
    RouteProblem.DESTINATION -> R.string.network_error_destination
}
