package org.unialarm.app.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import org.unialarm.app.R
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.domain.alarm.AutomationOptions
import org.unialarm.app.feature.alarms.NativeAlarmPanel
import org.unialarm.app.feature.alarms.ExternalClockPanel
import org.unialarm.app.feature.alarms.WakeViewModel
import org.unialarm.app.feature.alarms.WakeScreen
import org.unialarm.app.feature.home.HomeScreen
import org.unialarm.app.feature.schedule.ScheduleScreen
import org.unialarm.app.feature.schedule.ScheduleViewModel
import org.unialarm.app.feature.settings.SettingsScreen
import java.time.LocalDate

@Composable
internal fun UniAlarmApp(
    schedule: ScheduleViewModel,
    wake: WakeViewModel,
    services: UniAlarmApplication,
    alarmDay: MutableStateFlow<LocalDate?>,
) {
    val navController = rememberNavController()
    val currentEntry by navController.currentBackStackEntryAsState()
    val currentDestination = Destination.fromRoute(currentEntry?.destination?.route)
    val options by services.automation.options.collectAsStateWithLifecycle(AutomationOptions())
    val requestedDay by alarmDay.collectAsStateWithLifecycle()
    LaunchedEffect(requestedDay) {
        requestedDay?.let {
            wake.day.value = it
            navController.navigate(Destination.ALARMS.route) { launchSingleTop = true }
            alarmDay.value = null
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = currentDestination == destination,
                        onClick = {
                            if (currentDestination != destination) {
                                navController.navigate(destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        },
                        icon = {
                            Icon(painterResource(destination.icon), contentDescription = null)
                        },
                        label = { Text(stringResource(destination.title)) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Destination.HOME.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(Destination.HOME.route) {
                HomeScreen(
                    schedule, services,
                    openSchedule = { navController.navigate(Destination.SCHEDULE.route) },
                    openAlarms = { navController.navigate(Destination.ALARMS.route) },
                    openSettings = { navController.navigate(Destination.SETTINGS.route) },
                )
            }
            composable(Destination.SCHEDULE.route) { ScheduleScreen(schedule) }
            composable(Destination.ALARMS.route) {
                WakeScreen(wake) { day, preview ->
                    Column {
                        val native = preview?.takeIf { options.usesNative }
                            ?.let { it.copy(instant = options.nativeTime(it.instant)) }
                        NativeAlarmPanel(services, day, native)
                        val externalTime = preview?.instant?.takeIf { options.usesSystemClock }?.let(options::clockTime)
                        ExternalClockPanel(services, day, externalTime)
                    }
                }
            }
            composable(Destination.SETTINGS.route) { SettingsScreen(services) }
        }
    }
}
