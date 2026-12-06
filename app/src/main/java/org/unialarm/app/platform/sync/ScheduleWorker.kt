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
import org.unialarm.app.core.network.mayRetryScheduledRequest
import org.unialarm.app.data.schedule.ScheduleRepository
import org.unialarm.app.data.settings.GroupSelection
import org.unialarm.app.domain.alarm.AlarmOperation
import org.unialarm.app.domain.alarm.AlarmSound
import org.unialarm.app.domain.alarm.AutomationOptions
import org.unialarm.app.domain.alarm.CheckBatch
import org.unialarm.app.domain.alarm.StudyAlarmChange
import org.unialarm.app.domain.alarm.WakeCondition
import org.unialarm.app.domain.alarm.WakeOverride
import org.unialarm.app.domain.alarm.WakePlanner
import org.unialarm.app.domain.alarm.WakeProblem
import org.unialarm.app.domain.alarm.WakeResult
import org.unialarm.app.domain.alarm.WakeRule
import org.unialarm.app.domain.alarm.outageAlarmAt
import org.unialarm.app.domain.alarm.shouldRetryScheduleCheck
import org.unialarm.app.domain.alarm.studyAlarmChange
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.ScheduleWeek
import org.unialarm.app.domain.schedule.universityZone
import org.unialarm.app.domain.schedule.weekStart
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

class ScheduleWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as UniAlarmApplication
        SyncWork.planUpcoming(app)
        val day = inputData.getString(SyncWork.DAY)?.let(LocalDate::parse)
        val outcome = if (day == null) {
            app.studySync.run(inputData.getBoolean(SyncWork.FORCE, false))
        } else {
            val time = LocalTime.parse(checkNotNull(inputData.getString(SyncWork.TIME)))
            app.studySync.runScheduled(day, time, inputData.getString(SyncWork.BATCH))
        }
        return if (day != null && (outcome == SyncOutcome.RETRYABLE || outcome == SyncOutcome.CHANGED)) Result.retry() else Result.success()
    }
}

internal enum class SyncOutcome {
    DISABLED, NO_PROFILE, COMPLETE, CACHED, EXACT_ACCESS, SCHEDULER_ERROR, RETRYABLE, CHANGED,
    WAITING_CHECKS, CHECKS_FAILED, FALLBACK_ARMED, FALLBACK_PRESERVED,
}

private enum class RefreshResult { UPDATED, RETRYABLE, UNAVAILABLE }

internal class StudySyncCoordinator(private val app: UniAlarmApplication, private val schedule: ScheduleRepository = app.schedule) {
    private val mutex = Mutex()
    private val planner = WakePlanner(app.clock)

    suspend fun run(force: Boolean): SyncOutcome = mutex.withLock {
        val options = app.automation.options.first()
        val outcome = when {
            !options.enabled -> {
                app.nativeAlarms.cancelAutomatic()
                SyncOutcome.DISABLED
            }
            else -> inputs(options)?.let { refreshHorizon(it, force) } ?: SyncOutcome.NO_PROFILE
        }
        report(outcome)
    }

    suspend fun runScheduled(day: LocalDate, time: LocalTime, key: String?): SyncOutcome = mutex.withLock {
        val options = app.automation.options.first()
        if (!options.enabled) return@withLock SyncOutcome.DISABLED
        val inputs = inputs(options) ?: return@withLock SyncOutcome.NO_PROFILE
        val batch = CheckBatch(day, inputs.profile.key, inputs.profile.subgroup, options)
        val today = today()
        if (key != batch.key || time !in batch.times || day < today || day > today.plusDays(2)) {
            return@withLock SyncOutcome.COMPLETE
        }

        var progress = app.automation.progress(batch.key).first()
        if (progress.finalized) return@withLock SyncOutcome.COMPLETE
        var fetched = false
        if (time.toString() !in progress.outcomes) {
            val refresh = refreshWeek(inputs.profile.key, day, force = true)
            fetched = refresh == RefreshResult.UPDATED
            if (!stillCurrent(inputs)) return@withLock report(SyncOutcome.CHANGED)
            if (!fetched) {
                val retry = refresh == RefreshResult.RETRYABLE && shouldRetryScheduleCheck(progress.previousFailures(time), false)
                progress = progress.fail(time)
                if (retry) {
                    app.automation.saveProgress(batch.key, progress, today)
                    return@withLock report(SyncOutcome.RETRYABLE)
                }
            }
            progress = progress.record(time, fetched)
            app.automation.saveProgress(batch.key, progress, today)
        }

        val complete = progress.finishedFor(batch.times)
        if (!complete && !fetched) return@withLock report(SyncOutcome.WAITING_CHECKS)
        val manual = app.wakeRules.override(day).first()
        val snapshot = schedule.observeWeek(inputs.profile.key, day).first()
        val value = calculate(inputs, day, snapshot, manual, allowCustomFallback = false)
        if (!stillCurrent(inputs) || manual != app.wakeRules.override(day).first()) return@withLock report(SyncOutcome.CHANGED)
        if (progress.requiresFallback(batch.times)) {
            val outcome = onAllChecksFailed(inputs, day, value)
            if (outcome != SyncOutcome.CHANGED) {
                app.automation.saveProgress(batch.key, progress.copy(finalized = true), today)
                val message = when (outcome) {
                    SyncOutcome.FALLBACK_ARMED -> R.string.sync_fallback_armed
                    SyncOutcome.FALLBACK_PRESERVED -> R.string.sync_fallback_preserved
                    SyncOutcome.CHECKS_FAILED -> R.string.sync_checks_failed
                    else -> R.string.sync_fallback_failed
                }
                notifyUser(day, null, message)
            }
            return@withLock report(outcome)
        }

        val native = setNativeIfNeeded(inputs, day, value, manual, refreshed = true, replaceNear = true)
        if (native == SyncOutcome.CHANGED) return@withLock report(native)
        if (!complete) return@withLock report(if (native == SyncOutcome.COMPLETE) SyncOutcome.WAITING_CHECKS else native)

        val external = (value as? WakeResult.Ready)?.instant?.takeIf { options.usesSystemClock }
            ?.let(options::clockTime)?.takeIf { it > app.clock.instant() }
        app.automation.saveProgress(batch.key, progress.copy(finalized = true, offeredAtMillis = external?.toEpochMilli()), today)
        if (external != null && app.externalAlarmPreferences.receipt(day).first() == null) {
            notifyUser(day, external, R.string.sync_clock_action)
        }
        report(native)
    }

    private suspend fun refreshHorizon(inputs: Inputs, force: Boolean): SyncOutcome {
        val days = (0L..7L).map(today()::plusDays)
        val weeks = mutableMapOf<LocalDate, ScheduleWeek?>()
        val refreshed = mutableSetOf<LocalDate>()
        for (monday in days.map(LocalDate::weekStart).distinct()) {
            if (refreshWeek(inputs.profile.key, monday, force) == RefreshResult.UPDATED) refreshed.add(monday)
            weeks[monday] = schedule.observeWeek(inputs.profile.key, monday).first()
        }

        var outcome = if (refreshed.size == weeks.size) SyncOutcome.COMPLETE else SyncOutcome.CACHED
        for (day in days) {
            if (!stillCurrent(inputs)) return SyncOutcome.CHANGED
            val monday = day.weekStart()
            val manual = app.wakeRules.override(day).first()
            val value = calculate(inputs, day, weeks[monday], manual, allowCustomFallback = true)
            val operation = setNativeIfNeeded(inputs, day, value, manual, monday in refreshed, replaceNear = true)
            if (operation == SyncOutcome.CHANGED) return operation
            if (operation != SyncOutcome.COMPLETE) outcome = operation
            if (inputs.options.usesSystemClock && day <= days.first().plusDays(1) &&
                (monday in refreshed || manual == WakeOverride.Disabled)) reviseOffer(inputs, day, value)
        }
        return outcome
    }

    private suspend fun reviseOffer(inputs: Inputs, day: LocalDate, value: WakeResult) {
        val batch = CheckBatch(day, inputs.profile.key, inputs.profile.subgroup, inputs.options)
        val progress = app.automation.progress(batch.key).first()
        if (!progress.finalized || progress.allFailed) return
        val target = (value as? WakeResult.Ready)?.instant?.let(inputs.options::clockTime)
            ?.takeIf { it > app.clock.instant() }?.toEpochMilli()
        if (target != progress.offeredAtMillis && stillCurrent(inputs)) {
            app.automation.saveProgress(batch.key, progress.copy(offeredAtMillis = target), today())
        }
    }

    private suspend fun setNativeIfNeeded(
        inputs: Inputs, day: LocalDate, value: WakeResult, manual: WakeOverride?, refreshed: Boolean, replaceNear: Boolean,
    ): SyncOutcome {
        if (!stillCurrent(inputs) || manual != app.wakeRules.override(day).first()) return SyncOutcome.CHANGED
        if (!inputs.options.usesNative) {
            if (value is WakeResult.Unavailable && value.problem == WakeProblem.DISABLED) app.nativeAlarms.cancelAutomatic(alarmKey(day))
            return SyncOutcome.COMPLETE
        }
        val key = alarmKey(day)
        val current = app.nativeAlarms.alarms.first().firstOrNull { it.key == key }
        return when (val change = studyAlarmChange(current, value, inputs.options, app.clock.instant(), refreshed, replaceNear)) {
            StudyAlarmChange.Keep -> SyncOutcome.COMPLETE
            StudyAlarmChange.Cancel -> {
                app.nativeAlarms.cancelAutomatic(key)
                SyncOutcome.COMPLETE
            }
            is StudyAlarmChange.Set -> {
                if (manual != app.wakeRules.override(day).first()) return SyncOutcome.CHANGED
                val result = app.nativeAlarms.set(key, change.at, inputs.sound, automatic = true)
                if (!stillCurrent(inputs) || manual != app.wakeRules.override(day).first()) {
                    app.nativeAlarms.cancelAutomatic(key)
                    return SyncOutcome.CHANGED
                }
                result.toSyncOutcome()
            }
        }
    }

    private suspend fun onAllChecksFailed(inputs: Inputs, day: LocalDate, value: WakeResult): SyncOutcome {
        val key = alarmKey(day)
        if (value is WakeResult.Unavailable && value.problem == WakeProblem.DISABLED) {
            app.nativeAlarms.cancelAutomatic(key)
            return SyncOutcome.CHECKS_FAILED
        }
        if (app.nativeAlarms.alarms.first().any { it.key == key }) return SyncOutcome.FALLBACK_PRESERVED
        if (value is WakeResult.Ready && value.explicitTime) {
            val outcome = setNativeIfNeeded(inputs, day, value, app.wakeRules.override(day).first(), refreshed = false, replaceNear = false)
            return if (outcome == SyncOutcome.COMPLETE) SyncOutcome.FALLBACK_PRESERVED else outcome
        }
        val at = outageAlarmAt(day, app.clock.instant()) ?: return SyncOutcome.CHECKS_FAILED
        val result = app.nativeAlarms.set(key, at, inputs.sound, automatic = true)
        if (!stillCurrent(inputs) || app.wakeRules.override(day).first() == WakeOverride.Disabled) {
            app.nativeAlarms.cancelAutomatic(key)
            return SyncOutcome.CHANGED
        }
        return if (result == AlarmOperation.APPLIED) SyncOutcome.FALLBACK_ARMED else result.toSyncOutcome()
    }

    private suspend fun refreshWeek(key: GroupKey, day: LocalDate, force: Boolean): RefreshResult = try {
        schedule.refreshWeek(key, day, force)
        if (schedule.observeWeek(key, day).first()?.sourceCache == false) RefreshResult.UPDATED else RefreshResult.RETRYABLE
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (mayRetryScheduledRequest(e)) RefreshResult.RETRYABLE else RefreshResult.UNAVAILABLE
    }

    private fun calculate(
        inputs: Inputs, day: LocalDate, week: ScheduleWeek?, manual: WakeOverride?, allowCustomFallback: Boolean,
    ) = planner.calculateWithFallback(
        day, inputs.profile.key, inputs.profile.subgroup, week, inputs.rule, manual,
        inputs.options.fallbackTime.takeIf { allowCustomFallback }, inputs.conditions,
    )

    private suspend fun inputs(options: AutomationOptions): Inputs? {
        val profile = app.groups.primary.first() ?: return null
        return Inputs(
            options, profile, app.wakeRules.rule.first() ?: WakeRule.Relative(0),
            app.wakeRules.conditions.first(), app.alarmSound.sound.first(),
        )
    }

    private suspend fun stillCurrent(inputs: Inputs) = inputs == inputs(app.automation.options.first())
    private fun today() = LocalDate.now(app.clock.withZone(universityZone))
    private fun alarmKey(day: LocalDate) = "study/$day"

    private suspend fun report(outcome: SyncOutcome): SyncOutcome {
        app.automation.report("${app.clock.instant()}|${outcome.name}")
        return outcome
    }

    private suspend fun notifyUser(day: LocalDate, target: Instant?, title: Int) {
        val manager = app.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 &&
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        if (!app.automation.claimNotice("$day|$target|$title")) return
        val channel = "schedule_changes"
        manager.createNotificationChannel(NotificationChannel(
            channel, app.getString(R.string.sync_channel), NotificationManager.IMPORTANCE_DEFAULT,
        ))
        val notificationId = day.toEpochDay().toInt()
        val open = PendingIntent.getActivity(app, notificationId, Intent(app, MainActivity::class.java)
            .putExtra(MainActivity.OPEN_ALARMS_DAY, day.toString()), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager.notify(notificationId, Notification.Builder(app, channel).setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(app.getString(title))
            .setContentText(day.toString())
            .setContentIntent(open).setAutoCancel(true).build())
    }

    private data class Inputs(
        val options: AutomationOptions,
        val profile: GroupSelection,
        val rule: WakeRule,
        val conditions: List<WakeCondition>,
        val sound: AlarmSound,
    )
}

private fun AlarmOperation.toSyncOutcome(): SyncOutcome = when (this) {
    AlarmOperation.APPLIED -> SyncOutcome.COMPLETE
    AlarmOperation.EXACT_PERMISSION_REQUIRED -> SyncOutcome.EXACT_ACCESS
    AlarmOperation.FAILED -> SyncOutcome.SCHEDULER_ERROR
    AlarmOperation.TOO_LATE -> SyncOutcome.COMPLETE
    AlarmOperation.OBSOLETE -> SyncOutcome.CHANGED
}
