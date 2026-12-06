package org.unialarm.app.platform.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import org.unialarm.app.domain.schedule.universityZone
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.util.concurrent.TimeUnit

internal object SyncWork {
    private const val PERIODIC = "unialarm-periodic"
    private const val IMMEDIATE = "unialarm-immediate"
    private const val BACKGROUND = "unialarm-background"
    const val EVENING = "evening"

    fun configure(context: Context, enabled: Boolean) {
        val work = WorkManager.getInstance(context)
        if (enabled) {
            val periodic = PeriodicWorkRequestBuilder<ScheduleWorker>(6, TimeUnit.HOURS)
                .setConstraints(network).addTag(BACKGROUND).build()
            work.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, periodic)
            planEvening(context)
        } else {
            work.cancelAllWorkByTag(BACKGROUND)
        }
        request(context)
    }

    fun request(context: Context) {
        val request = OneTimeWorkRequestBuilder<ScheduleWorker>()
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(IMMEDIATE, ExistingWorkPolicy.REPLACE, request)
    }

    fun immediateStatus(context: Context) =
        WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(IMMEDIATE)

    fun planEvening(context: Context) {
        val now = Instant.now().atZone(universityZone)
        val today = now.toLocalDate().atTime(LocalTime.of(20, 0)).atZone(universityZone)
        val next = if (today > now) today else today.plusDays(1)
        val request = OneTimeWorkRequestBuilder<ScheduleWorker>()
            .setInitialDelay(Duration.between(now, next))
            .setConstraints(network)
            .setInputData(workDataOf(EVENING to true))
            .addTag(BACKGROUND)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "unialarm-evening-${next.toLocalDate()}", ExistingWorkPolicy.KEEP, request,
        )
    }

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
}
