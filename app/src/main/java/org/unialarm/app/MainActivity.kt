package org.unialarm.app

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.unialarm.app.feature.alarms.WakeViewModel
import org.unialarm.app.feature.schedule.ScheduleViewModel
import org.unialarm.app.navigation.UniAlarmApp
import org.unialarm.app.theme.UniAlarmTheme
import org.unialarm.app.platform.sync.SyncWork
import org.unialarm.app.data.settings.Appearance
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val alarmDay = MutableStateFlow<LocalDate?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val services = application as UniAlarmApplication
        openRequestedDay(intent)
        if (savedInstanceState == null) lifecycleScope.launch {
            if (services.automation.options.first().enabled) SyncWork.configure(services, enabled = true)
        }
        setContent {
            val appearance by services.appearance.appearance.collectAsStateWithLifecycle(Appearance())
            UniAlarmTheme(appearance, window) {
                val schedule = viewModel<ScheduleViewModel> {
                    ScheduleViewModel(services.schedule, services.browse, services.groups, services.clock) { SyncWork.request(services) }
                }
                val wake = viewModel<WakeViewModel> {
                    WakeViewModel(
                        services.schedule, services.groups, services.wakeRules, services.automation, services.clock,
                        disablePlannedAlarm = { day -> services.nativeAlarms.cancelKey("study/$day") },
                        requestSync = { SyncWork.request(services) },
                    )
                }
                LifecycleStartEffect(schedule, wake) {
                    val refresh = schedule.refreshOnEntry(alarmDay.value ?: wake.day.value)
                    onStopOrDispose { refresh.cancel() }
                }
                UniAlarmApp(schedule, wake, services, alarmDay)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequestedDay(intent)
    }

    private fun openRequestedDay(intent: Intent?) {
        alarmDay.value = intent?.getStringExtra(OPEN_ALARMS_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    }

    companion object {
        internal const val OPEN_ALARMS_DAY = "org.unialarm.app.OPEN_ALARMS_DAY"
    }
}
