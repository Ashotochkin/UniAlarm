package org.unialarm.app.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import org.unialarm.app.R
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.domain.alarm.AutomationOptions
import org.unialarm.app.domain.alarm.CheckBatch
import org.unialarm.app.domain.alarm.CheckProgress
import org.unialarm.app.core.designsystem.ContentCard
import org.unialarm.app.feature.alarms.NativeAlarmPanel
import org.unialarm.app.feature.alarms.LessonConditionDraft
import org.unialarm.app.feature.alarms.ExternalClockPanel
import org.unialarm.app.feature.alarms.WakeViewModel
import org.unialarm.app.feature.alarms.WakeScreen
import org.unialarm.app.feature.home.HomeScreen
import org.unialarm.app.feature.misc.MiscScreen
import org.unialarm.app.feature.schedule.ScheduleScreen
import org.unialarm.app.feature.schedule.ScheduleViewModel
import org.unialarm.app.feature.settings.SettingsScreen
import org.unialarm.app.feature.settings.ThemePickerScreen
import java.time.LocalDate

private const val themesRoute = "themes"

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
    val scope = rememberCoroutineScope()
    val options by services.automation.options.collectAsStateWithLifecycle(AutomationOptions())
    val primary by services.groups.primary.collectAsStateWithLifecycle(null)
    val requestedDay by alarmDay.collectAsStateWithLifecycle()
    var draftSubject by rememberSaveable { mutableStateOf<String?>(null) }
    var draftDate by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(requestedDay) {
        requestedDay?.let {
            wake.day.value = it
            navController.navigate(Destination.ALARMS.route) { launchSingleTop = true }
            alarmDay.value = null
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge) },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) },
        bottomBar = {
            if (currentEntry?.destination?.route != themesRoute) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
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
                        label = { Text(stringResource(destination.title), style = MaterialTheme.typography.labelSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
            composable(Destination.SCHEDULE.route) {
                ScheduleScreen(schedule) { lesson ->
                    val date = lesson.start.toLocalDate()
                    draftSubject = lesson.subject
                    draftDate = date.toString()
                    wake.day.value = date
                    navController.navigate(Destination.ALARMS.route) { launchSingleTop = true }
                }
            }
            composable(Destination.ALARMS.route) {
                val lessonDraft = draftSubject?.let { subject -> draftDate?.let { LessonConditionDraft(subject, LocalDate.parse(it)) } }
                WakeScreen(wake, lessonDraft, { draftSubject = null; draftDate = null }) { day, preview ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val native = preview?.takeIf { options.usesNative }
                            ?.let { it.copy(instant = options.nativeTime(it.instant)) }
                        ContentCard { NativeAlarmPanel(services, day, native) }
                        val batch = primary?.let { CheckBatch(day, it.key, it.subgroup, options) }
                        key(batch?.key) {
                            val progressFlow = remember { batch?.let { services.automation.progress(it.key) } ?: flowOf(CheckProgress()) }
                            val progress by progressFlow.collectAsStateWithLifecycle(CheckProgress())
                            val externalTime = if (!options.usesSystemClock) null else if (options.enabled) progress.offeredAt
                                else preview?.instant?.let(options::clockTime)
                            ContentCard {
                                ExternalClockPanel(
                                    services, day, externalTime,
                                    waitingForChecks = options.enabled && options.usesSystemClock && batch != null && !progress.finalized,
                                    canTransfer = { target ->
                                        val latest = services.automation.options.first()
                                        val group = services.groups.primary.first()
                                        !latest.enabled && latest == options && group == primary ||
                                            latest.enabled && latest.usesSystemClock && group != null &&
                                            services.automation.progress(CheckBatch(day, group.key, group.subgroup, latest).key).first().offeredAt == target
                                    },
                                )
                            }
                        }
                    }
                }
            }
            composable(Destination.SETTINGS.route) {
                SettingsScreen(services) { navController.navigate(themesRoute) { launchSingleTop = true } }
            }
            composable(themesRoute) {
                val appearance by services.appearance.appearance.collectAsStateWithLifecycle(initialValue = null)
                appearance?.let { saved ->
                    ThemePickerScreen(saved, close = { navController.popBackStack() }) {
                        scope.launch {
                            services.appearance.save(it)
                            if (navController.currentDestination?.route == themesRoute) navController.popBackStack()
                        }
                    }
                }
            }
            composable(Destination.MISC.route) { MiscScreen() }
        }
    }
}
