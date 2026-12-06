package org.unialarm.app.platform.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.first
import org.unialarm.app.UniAlarmApplication
import org.unialarm.app.domain.alarm.CheckBatch
import org.unialarm.app.domain.schedule.universityZone
import java.time.Duration
import java.time.LocalDate
import java.util.concurrent.TimeUnit

internal object SyncWork {
    private const val IMMEDIATE = "unialarm-immediate"
    private const val PLANNED = "unialarm-planned-checks"
    const val DAY = "day"
    const val TIME = "time"
    const val BATCH = "batch"
    const val FORCE = "force"

    fun configure(context: Context, enabled: Boolean, replacePlanned: Boolean = false) {
        val work = WorkManager.getInstance(context)
        work.cancelAllWorkByTag("unialarm-background")
        if (!enabled || replacePlanned) work.cancelAllWorkByTag(PLANNED)
        request(context)
    }

    fun request(context: Context, force: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<ScheduleWorker>()
            .setInputData(workDataOf(FORCE to force))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(IMMEDIATE, ExistingWorkPolicy.REPLACE, request)
    }

    fun immediateStatus(context: Context) =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(IMMEDIATE)

    suspend fun planUpcoming(app: UniAlarmApplication) {
        val options = app.automation.options.first()
        if (!options.enabled) return
        val profile = app.groups.primary.first() ?: return
        val now = app.clock.instant()
        val today = LocalDate.now(app.clock.withZone(universityZone))
        val work = WorkManager.getInstance(app)
        for (day in listOf(today.plusDays(1), today.plusDays(2))) {
            val batch = CheckBatch(day, profile.key, profile.subgroup, options)
            val progress = app.automation.progress(batch.key).first()
            for (time in batch.times) {
                if (time.toString() in progress.outcomes) continue
                val startsAt = day.minusDays(1).atTime(time).atZone(universityZone).toInstant()
                val delay = Duration.between(now, startsAt).coerceAtLeast(Duration.ZERO)
                val request = OneTimeWorkRequestBuilder<ScheduleWorker>()
                    .setInitialDelay(delay)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                    .setInputData(workDataOf(DAY to day.toString(), TIME to time.toString(), BATCH to batch.key))
                    .addTag(PLANNED)
                    .build()
                work.enqueueUniqueWork("$PLANNED/${batch.key}/$time", ExistingWorkPolicy.KEEP, request)
            }
        }
    }
}
