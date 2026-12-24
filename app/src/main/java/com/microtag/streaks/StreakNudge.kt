package com.microtag.streaks

import android.app.Notification
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import com.microtag.core.MicrotagPrefs
import com.microtag.core.MicrotagReminder
import com.microtag.core.TileGate
import com.microtag.rules.AppIcons
import com.microtag.ui.TagKeys
import com.microtag.ui.TagSettings
import java.util.Calendar
import java.util.concurrent.TimeUnit

/**
 * The evening check. With Usage Access on, TAG knows when a streak app was last open for long enough, so once it is
 * late (from [FROM_HOUR]) and a streak that is still alive has not been done today, one chip says so. The chip has a
 * Done button for the times TAG got it wrong; that teaches the threshold. Without Usage Access nothing is raised.
 */
object StreakNudge {
    const val FROM_HOUR = 20
    private const val TO_HOUR = 23
    private const val ACTION_DONE = "com.microtag.streaks.DONE"
    private const val EXTRA_PKG = "pkg"
    private const val PREFS = "microtag_streak_nudge"

    private fun idFor(pkg: String) = 0x57E000 + (pkg.hashCode() and 0x3FF)

    fun nudgedToday(context: Context, pkg: String, now: Long = System.currentTimeMillis()): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("nudged.$pkg", -1L) ==
            StreakDays.dayOf(now, java.util.TimeZone.getDefault().getOffset(now).toLong())

    fun check(context: Context, now: Long = System.currentTimeMillis()) {
        val ctx = context.applicationContext
        val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        if (!UsageSessions.hasAccess(ctx)) return
        for (pkg in TagSettings(ctx).streakApps) StreakStore.settle(ctx, pkg, now)
        if (hour < FROM_HOUR || hour > TO_HOUR) return
        val settings = TagSettings(ctx)
        if (!TileGate.isOn(MicrotagPrefs(ctx), TagKeys.STREAKS) || settings.quietReason() != null) return
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = StreakDays.dayOf(now, java.util.TimeZone.getDefault().getOffset(now).toLong())
        for (pkg in settings.streakApps) {
            if (sp.getLong("nudged.$pkg", -1L) == today) continue
            if (!StreakStore.alive(ctx, pkg, now) || StreakStore.doneToday(ctx, pkg, now)) continue
            sp.edit().putLong("nudged.$pkg", today).apply()
            val streak = StreakStore.peek(ctx, pkg)?.first
            val done = PendingIntent.getBroadcast(
                ctx, idFor(pkg), Intent(ctx, StreakReceiver::class.java).setAction(ACTION_DONE).putExtra(EXTRA_PKG, pkg),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            MicrotagReminder.showCapsule(
                context = ctx,
                pillText = if (streak != null) "${streak}d · not yet" else "Not yet",
                title = "Streak not done today",
                content = "TAG did not see it today. Tap Done if it already counted.",
                notificationId = idFor(pkg), timeoutSeconds = 40, iconName = "ic_capsule_bolt",
                customIcon = AppIcons.icon(ctx, pkg), sourcePackage = pkg,
                actions = listOf(Notification.Action.Builder(null as Icon?, "Done", done).build()),
                showAppName = true
            )
        }
    }

    internal fun onDone(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: return
        StreakStore.markDone(context, pkg)
        MicrotagReminder.cancelCapsule(context, idFor(pkg))
    }

    internal const val DONE_ACTION = ACTION_DONE
}

class StreakReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == StreakNudge.DONE_ACTION) StreakNudge.onDone(context, intent)
    }
}

/** Hourly, because Android decides the exact minute; [StreakNudge.check] does nothing outside the evening hours. */
class StreakNudgeJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            runCatching { StreakNudge.check(applicationContext) }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val JOB_ID = 7_300_201

        /** Scheduled while Usage Access is on, dropped when it is not. Safe to call often. */
        fun sync(context: Context) {
            val app = context.applicationContext
            val scheduler = app.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            if (!UsageSessions.hasAccess(app)) { scheduler.cancel(JOB_ID); return }
            if (scheduler.getPendingJob(JOB_ID) != null) return
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(app, StreakNudgeJob::class.java))
                    .setPeriodic(TimeUnit.HOURS.toMillis(1))
                    .setPersisted(true)
                    .build()
            )
        }
    }
}
