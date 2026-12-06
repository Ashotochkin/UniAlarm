package org.unialarm.app.platform.sync

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.unialarm.app.MainActivity
import org.unialarm.app.R
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.domain.alarm.AlarmOperation
import org.unialarm.app.domain.alarm.ExternalAlarmState
import org.unialarm.app.domain.alarm.StudyAlarmChange
import org.unialarm.app.domain.alarm.WakeOverride
import org.unialarm.app.domain.alarm.WakePlanner
import org.unialarm.app.domain.alarm.WakeResult
import org.unialarm.app.domain.alarm.studyAlarmChange
import org.unialarm.app.domain.schedule.ScheduleWeek
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.domain.schedule.weekStart
import java.time.Instant
import java.time.LocalDate

class ScheduleWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val services = applicationContext as UniAlarmApplication
        val evening = inputData.getBoolean(SyncWork.EVENING, false)
        val outcome = services.studySync.run()
        if (evening && services.automation.options.first().enabled) SyncWork.planEvening(applicationContext)
        val retry = !evening && outcome == SyncOutcome.RETRYABLE && runAttemptCount < 2
        return if (retry) Result.retry() else Result.success()
    }
}

internal enum class SyncOutcome { DISABLED, NO_PROFILE, COMPLETE, CACHED, EXACT_ACCESS, SCHEDULER_ERROR, RETRYABLE, CHANGED }

internal class StudySyncCoordinator(private val app: UniAlarmApplication) {
    private val mutex = Mutex()
    private val planner = WakePlanner(app.clock)

    suspend fun run(): SyncOutcome = mutex.withLock {
        val outcome = execute()
        app.automation.report("${app.clock.instant()}|${outcome.name}")
        outcome
    }

    private suspend fun execute(): SyncOutcome {
        val options = app.automation.options.first()
        if (!options.enabled || !options.usesNative) app.nativeAlarms.cancelAutomatic()
        if (!options.enabled) return SyncOutcome.DISABLED
        val profile = app.groups.primary.first() ?: return SyncOutcome.NO_PROFILE
        val rule = app.wakeRules.rule.first() ?: return SyncOutcome.NO_PROFILE
        val sound = app.alarmSound.sound.first()
        val today = LocalDate.now(app.clock.withZone(universityZone))
        val days = (0L..7L).map(today::plusDays)
        val weeks = mutableMapOf<LocalDate, ScheduleWeek?>()
        val refreshed = mutableSetOf<LocalDate>()
        var retryable = false
        for (monday in days.map(LocalDate::weekStart).distinct()) {
            try {
                app.schedule.refreshWeek(profile.key, monday)
                refreshed.add(monday)
            } catch (e: CancellationException) {
                throw e
            } catch (e: java.io.IOException) {
                retryable = true
            } catch (e: retrofit2.HttpException) {
                // Rate-limited work waits for the next periodic run or an explicit refresh.
                retryable = retryable || e.code() >= 500
            } catch (_: org.unialarm.app.domain.schedule.ScheduleException) {
                // Published/cache status is checked below even when the new snapshot is unusable.
            } catch (_: kotlinx.serialization.SerializationException) {
            } catch (_: java.time.format.DateTimeParseException) {
            }
            weeks[monday] = app.schedule.observeWeek(profile.key, monday).first()
        }

        var permissionMissing = false
        var scheduleFailed = false
        var nextExternal: Pair<LocalDate, Instant>? = null
        for (day in days) {
            if (options != app.automation.options.first() || profile != app.groups.primary.first() ||
                rule != app.wakeRules.rule.first() || sound != app.alarmSound.sound.first()
            ) return SyncOutcome.CHANGED
            val monday = day.weekStart()
            val snapshot = weeks[monday]
            val override = app.wakeRules.override(day).first()
            val value = planner.calculateWithFallback(day, profile.key, profile.subgroup, snapshot, rule, override, options.fallbackTime)
            if (options.usesNative) {
                val key = "study/$day"
                val current = app.nativeAlarms.alarms.first().firstOrNull { it.key == key }
                when (val change = studyAlarmChange(current, value, options, app.clock.instant(), monday in refreshed)) {
                    StudyAlarmChange.Keep -> Unit
                    StudyAlarmChange.Cancel -> app.nativeAlarms.cancelAutomatic(key)
                    is StudyAlarmChange.Set -> {
                        if (override != app.wakeRules.override(day).first()) return SyncOutcome.CHANGED
                        val result = app.nativeAlarms.set(key, change.at, sound, automatic = true)
                        if (result == AlarmOperation.EXACT_PERMISSION_REQUIRED) permissionMissing = true
                        if (result == AlarmOperation.FAILED) scheduleFailed = true
                        if (options != app.automation.options.first() || profile != app.groups.primary.first()) {
                            app.nativeAlarms.cancelAutomatic(key)
                            return SyncOutcome.CHANGED
                        }
                        if (app.wakeRules.override(day).first() == WakeOverride.Disabled) app.nativeAlarms.cancelAutomatic(key)
                    }
                }
            }
            if (options.usesSystemClock && nextExternal == null && value is WakeResult.Ready && day <= today.plusDays(1)) {
                val target = options.clockTime(value.instant)
                val receipt = app.externalAlarmPreferences.receipt(day).first()
                if (target > app.clock.instant() && (receipt?.instant != target || receipt.state == ExternalAlarmState.FAILED)) {
                    nextExternal = day to target
                }
            }
        }
        nextExternal?.let { (day, target) -> remindExternal(day, target) }
        return when {
            permissionMissing -> SyncOutcome.EXACT_ACCESS
            scheduleFailed -> SyncOutcome.SCHEDULER_ERROR
            retryable -> SyncOutcome.RETRYABLE
            refreshed.size != weeks.size -> SyncOutcome.CACHED
            else -> SyncOutcome.COMPLETE
        }
    }

    private suspend fun remindExternal(day: LocalDate, target: Instant) {
        val manager = app.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!app.automation.claimNotice("$day|$target")) return
        val channel = "schedule_changes"
        manager.createNotificationChannel(NotificationChannel(
            channel, app.getString(R.string.sync_channel), NotificationManager.IMPORTANCE_DEFAULT,
        ))
        val open = PendingIntent.getActivity(app, 31, Intent(app, MainActivity::class.java)
            .putExtra(MainActivity.OPEN_ALARMS_DAY, day.toString()), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(103, Notification.Builder(app, channel).setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(app.getString(R.string.sync_clock_action))
            .setContentText(day.toString())
            .setContentIntent(open).setAutoCancel(true).build())
    }
}
