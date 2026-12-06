package org.unialarm.app.platform.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.platform.sync.SyncWork
import org.unialarm.app.platform.alarm.AlarmIntents.withAlarm

class NativeAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val services = context.applicationContext as UniAlarmApplication
        val pending = goAsync()
        services.alarmScope.launch {
            try {
                when (action) {
                    Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                        services.nativeAlarms.restore(resetRinging = true)
                        SyncWork.request(services)
                    }
                    Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
                    AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                        services.nativeAlarms.restore()
                        SyncWork.request(services)
                    }
                    else -> {
                        val (key, rev) = AlarmIntents.reference(intent) ?: return@launch
                        when (action) {
                            AlarmIntents.STOP -> services.nativeAlarms.cancel(key, rev)
                            AlarmIntents.SNOOZE -> services.nativeAlarms.snooze(key, rev)
                            AlarmIntents.DELIVER -> {
                                val alarm = services.nativeAlarms.deliver(key, rev) ?: return@launch
                                try {
                                    ContextCompat.startForegroundService(
                                        context,
                                        Intent(context, AlarmPlaybackService::class.java).withAlarm("playback", alarm),
                                    )
                                } catch (e: RuntimeException) {
                                    services.alarmPlaybackFailed.value = true
                                    Log.w("UniAlarm", "Unable to start alarm playback service", e)
                                }
                            }
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
