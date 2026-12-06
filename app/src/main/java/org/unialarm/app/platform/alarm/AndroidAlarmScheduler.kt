package org.unialarm.app.platform.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import org.unialarm.app.MainActivity
import org.unialarm.app.domain.alarm.AlarmOperation
import org.unialarm.app.domain.alarm.AlarmScheduler
import org.unialarm.app.domain.alarm.NativeAlarm

internal class AndroidAlarmScheduler(private val context: Context) : AlarmScheduler {
    private val manager = context.getSystemService(AlarmManager::class.java)

    override fun canSchedule(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()

    override fun schedule(alarm: NativeAlarm): AlarmOperation {
        if (!canSchedule()) return AlarmOperation.EXACT_PERMISSION_REQUIRED
        val delivery = checkNotNull(delivery(alarm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        val details = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).setData(AlarmIntents.uri("details", alarm)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return try {
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(alarm.at.toEpochMilli(), details), delivery)
            AlarmOperation.APPLIED
        } catch (_: SecurityException) {
            AlarmOperation.EXACT_PERMISSION_REQUIRED
        } catch (_: IllegalArgumentException) {
            AlarmOperation.FAILED
        }
    }

    override fun cancel(alarm: NativeAlarm) {
        delivery(alarm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE)?.let {
            manager.cancel(it)
            it.cancel()
        }
        val details = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).setData(AlarmIntents.uri("details", alarm)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_NO_CREATE,
        )
        details?.cancel()
    }

    private fun delivery(alarm: NativeAlarm, flags: Int): PendingIntent? = PendingIntent.getBroadcast(
        context, 0, AlarmIntents.receiver(context, AlarmIntents.DELIVER, alarm), flags,
    )
}

@RequiresApi(Build.VERSION_CODES.S)
internal fun Context.exactAlarmSettings() =
    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", packageName, null))

internal object AlarmIntents {
    const val DELIVER = "org.unialarm.app.alarm.DELIVER"
    const val STOP = "org.unialarm.app.alarm.STOP"
    const val SNOOZE = "org.unialarm.app.alarm.SNOOZE"

    fun receiver(context: Context, action: String, alarm: NativeAlarm) =
        receiver(context, action, alarm.key, alarm.revision)

    fun receiver(context: Context, action: String, key: String, revision: String) =
        Intent(context, NativeAlarmReceiver::class.java).setAction(action).setData(uri(action, key, revision))

    fun uri(action: String, alarm: NativeAlarm): Uri = uri(action, alarm.key, alarm.revision)

    fun uri(action: String, key: String, revision: String): Uri =
        Uri.Builder().scheme("unialarm").authority("native")
            .appendPath(action).appendPath(key).appendPath(revision).build()

    fun Intent.withAlarm(action: String, alarm: NativeAlarm): Intent = setData(uri(action, alarm))

    fun reference(intent: Intent?): Pair<String, String>? {
        val data = intent?.data ?: return null
        if (data.scheme != "unialarm" || data.authority != "native") return null
        val segments = data.pathSegments
        if (segments.size != 3) return null
        return segments[1] to segments[2]
    }
}
