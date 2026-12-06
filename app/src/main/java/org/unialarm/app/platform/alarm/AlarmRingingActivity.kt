package org.unialarm.app.platform.alarm

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.unialarm.app.R
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.domain.alarm.AlarmOperation
import org.unialarm.app.domain.alarm.AlarmPhase
import org.unialarm.app.data.settings.Appearance
import org.unialarm.app.theme.UniAlarmTheme

class AlarmRingingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        enableEdgeToEdge()
        val services = application as UniAlarmApplication
        val reference = AlarmIntents.reference(intent)
        setContent {
            val appearance by services.appearance.appearance.collectAsStateWithLifecycle(Appearance())
            UniAlarmTheme(appearance, window) {
                val events by services.nativeAlarms.alarms.collectAsStateWithLifecycle(initialValue = emptyList())
                val failed by services.alarmPlaybackFailed.collectAsStateWithLifecycle()
                val ringing = events.filter { it.phase == AlarmPhase.RINGING }
                val event = reference?.let { (key, revision) ->
                    ringing.firstOrNull { it.key == key && it.revision == revision }
                } ?: ringing.firstOrNull()
                val scope = rememberCoroutineScope()
                Surface {
                    Column(
                        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            stringResource(when (event?.key) {
                                null -> R.string.native_no_ring
                                "test" -> R.string.native_test_title
                                else -> R.string.native_alarm_title
                            }),
                            style = MaterialTheme.typography.headlineMedium,
                        )
                        if (failed && event != null) Text(stringResource(R.string.native_sound_failure))
                        if (event != null) {
                            Button(onClick = {
                                scope.launch {
                                    services.nativeAlarms.cancel(event.key, event.revision)
                                    finish()
                                }
                            }) { Text(stringResource(R.string.native_stop)) }
                            TextButton(onClick = {
                                scope.launch {
                                    val result = services.nativeAlarms.snooze(event.key, event.revision)
                                    if (result == AlarmOperation.APPLIED) finish()
                                    else android.widget.Toast.makeText(
                                        this@AlarmRingingActivity, R.string.native_schedule_failure, android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            }) { Text(stringResource(R.string.native_snooze)) }
                        } else {
                            TextButton(onClick = ::finish) { Text(stringResource(R.string.native_close)) }
                        }
                    }
                }
            }
        }
    }
}
