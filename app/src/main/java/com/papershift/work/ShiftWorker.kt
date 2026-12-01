package com.papershift.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.papershift.PaperShiftApp
import com.papershift.R

/**
 * Thin WorkManager adapter around ShiftEngine. Constraints were already checked by
 * WorkManager before this runs (PRD §2.2).
 */
class ShiftWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val graph = (applicationContext as PaperShiftApp).graph
        val result = graph.engine.run(
            manual = inputData.getBoolean(KEY_MANUAL, false),
            attempt = runAttemptCount,
        )
        if (result.stopsRotation) {
            // The engine has recorded the outcome and turned rotation off; drop the schedule.
            // This may cancel the work that is running now, which is fine at this point.
            graph.scheduler.cancelAll()
        }
        // Periodic work stays scheduled after success; FAILED_TRANSIENT also returns success
        // so the 12-hour cadence is unaffected (PRD §2.2 notes).
        return if (result.retry) Result.retry() else Result.success()
    }

    /**
     * Needed for expedited Shift Now. Android 12+ runs expedited work as a job and never
     * calls this; Android 10–11 run it as a short foreground task with this notification.
     */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                PROGRESS_CHANNEL_ID,
                applicationContext.getString(R.string.progress_channel_name),
                NotificationManager.IMPORTANCE_MIN,
            ).apply { description = applicationContext.getString(R.string.progress_channel_description) },
        )
        val notification = NotificationCompat.Builder(applicationContext, PROGRESS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(applicationContext.getString(R.string.status_running))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()
        return ForegroundInfo(PROGRESS_NOTIFICATION_ID, notification)
    }

    companion object {
        const val KEY_MANUAL = "manual"
        const val PROGRESS_CHANNEL_ID = "shift_progress"

        /** Distinct from ProblemNotifier.NOTIFICATION_ID so a problem alert is never replaced. */
        const val PROGRESS_NOTIFICATION_ID = 2
    }
}
