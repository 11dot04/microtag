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
 * late (from [FROM_HOUR]) and watched streaks are not done today, one chip lists what is left, even for apps that never send a streak notice. The chip has a
 * Done button for the times TAG got it wrong; that teaches the threshold. Without Usage Access nothing is raised.
 */
object StreakNudge {
    const val FROM_HOUR = 20
    private const val TO_HOUR = 23
    private const val ACTION_DONE = "com.microtag.streaks.DONE"
    private const val EXTRA_PKG = "pkg"
    private const val PREFS = "microtag_streak_nudge"
    private const val ALL_KEY = "nudged.all"
    private const val ID_ALL = 0x57E000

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
        if (sp.getLong(ALL_KEY, -1L) == today) return
        val left = leftToday(ctx, now)
        if (left.isEmpty()) return
        sp.edit().putLong(ALL_KEY, today).apply()
        for (pkg in left) sp.edit().putLong("nudged.$pkg", today).apply()
        post(ctx, left, now)
    }

    /** The watched apps whose streak TAG has not seen done today, whether or not the app ever sent a streak notice. */
    fun leftToday(ctx: Context, now: Long = System.currentTimeMillis()): List<String> =
        TagSettings(ctx).streakApps.filter { !StreakStore.doneToday(ctx, it, now) }.sorted()

    private fun label(ctx: Context, pkg: String): String = runCatching {
        ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()?.ifBlank { null } ?: pkg.substringAfterLast('.')

    private fun post(ctx: Context, left: List<String>, now: Long) {
        val names = left.map { label(ctx, it) }
        val first = left.first()
        val actions = left.take(3).mapIndexed { i, pkg ->
            val done = PendingIntent.getBroadcast(
                ctx, idFor(pkg), Intent(ctx, StreakReceiver::class.java).setAction(ACTION_DONE).putExtra(EXTRA_PKG, pkg),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            Notification.Action.Builder(null as Icon?, if (left.size == 1) "Done" else "Done: ${names[i]}".take(24), done).build()
        }
        MicrotagReminder.showCapsule(
            context = ctx,
            pillText = if (left.size == 1) (StreakStore.peek(ctx, first)?.first?.let { "${it}d · not yet" } ?: "Not yet") else "${left.size} left",
            title = if (left.size == 1) "Streak not done today" else "${left.size} streaks left today",
            content = names.joinToString(", ") + ". Tap Done if it already counted.",
            notificationId = ID_ALL, timeoutSeconds = 40, iconName = "ic_capsule_bolt",
            customIcon = AppIcons.icon(ctx, first), sourcePackage = first,
            actions = actions, showAppName = left.size == 1
        )
    }

    internal fun onDone(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: return
        StreakStore.markDone(context, pkg)
        val ctx = context.applicationContext
        MicrotagReminder.cancelCapsule(ctx, ID_ALL)
        val left = leftToday(ctx).filter { it != pkg }
        if (left.isNotEmpty()) post(ctx, left, System.currentTimeMillis())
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
