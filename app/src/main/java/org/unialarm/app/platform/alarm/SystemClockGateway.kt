package org.unialarm.app.platform.alarm

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.AlarmClock
import org.unialarm.app.domain.alarm.ExternalClockCapabilities
import org.unialarm.app.domain.alarm.externalAlarmLabel
import java.time.LocalDate
import java.time.LocalTime

internal class SystemClockGateway(private val context: Context) {
    fun capabilities() = ExternalClockCapabilities(
        canSet = handler(AlarmClock.ACTION_SET_ALARM) != null,
        canShow = handler(AlarmClock.ACTION_SHOW_ALARMS) != null,
    )

    fun open(activity: Context): Boolean =
        handler(AlarmClock.ACTION_SHOW_ALARMS)?.let { activity.launchClock(it) } ?: false

    fun set(activity: Context, day: LocalDate, time: LocalTime): Boolean {
        val intent = handler(AlarmClock.ACTION_SET_ALARM) ?: return false
        intent.putExtra(AlarmClock.EXTRA_HOUR, time.hour)
        intent.putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
        intent.putExtra(AlarmClock.EXTRA_MESSAGE, externalAlarmLabel(day))
        intent.putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        return activity.launchClock(intent)
    }

    internal fun handler(action: String): Intent? {
        val samsung = Intent(action).setPackage(SAMSUNG_CLOCK)
        if (samsung.resolveActivity(context.packageManager) != null) return samsung
        val standard = Intent(action)
        return standard.takeIf {
            context.packageManager.queryIntentActivities(it, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
        }
    }

    private fun Context.launchClock(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    companion object {
        const val SAMSUNG_CLOCK = "com.sec.android.app.clockpackage"
    }
}
