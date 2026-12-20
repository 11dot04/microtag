package com.microtag.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.microtag.R
import com.microtag.ui.MainActivity
import com.microtag.ui.TagSettings
import java.util.concurrent.TimeUnit

/** Once a day, on any network: looks for a newer release and says so once. Nothing is downloaded without a tap. */
class UpdateJob : JobService() {
    @Volatile private var thread: Thread? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        if (!TagSettings(app).updateChecks) { jobFinished(params, false); return false }
        thread = Thread {
            val outcome = UpdateChecker.check(app)
            if (outcome == UpdateChecker.Outcome.NEWER) notifyOnce(app)
            jobFinished(params, outcome == UpdateChecker.Outcome.OFFLINE)
        }.also { it.start() }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val JOB_ID = 7_300_101
        private const val CHANNEL = "tag_updates"
        private const val NOTIFICATION_ID = 7_300_102

        /** Keeps the daily check scheduled when it is on, and unscheduled when it is off. Safe to call often. */
        fun sync(context: Context) {
            val app = context.applicationContext
            val scheduler = app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (!TagSettings(app).updateChecks) { scheduler.cancel(JOB_ID); return }
            if (scheduler.getPendingJob(JOB_ID) != null) return
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(app, UpdateJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(TimeUnit.HOURS.toMillis(24))
                    .setPersisted(true)
                    .build()
            )
        }

        fun notifyOnce(context: Context) {
            val rel = UpdateChecker.pending(context) ?: return
            if (UpdateChecker.notifiedTag(context) == rel.tag) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            nm.notify(
                NOTIFICATION_ID,
                Notification.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_capsule_bolt)
                    .setContentTitle("TAG ${rel.tag.removePrefix("v")} is out")
                    .setContentText("Open TAG to update.")
                    .setContentIntent(open).setAutoCancel(true).build()
            )
            UpdateChecker.markNotified(context, rel.tag)
        }
    }
}
