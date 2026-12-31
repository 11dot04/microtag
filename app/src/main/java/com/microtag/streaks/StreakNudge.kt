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
 * The evening check. With Usage Access on, TAG knows when a streak app was last open for long enough. From [FROM_HOUR] one
 * brief chip says what is left. In the last two hours a progress card counts down to midnight and takes the streaks one at a
 * time, biggest first, with Done today (which teaches the threshold) and Do now. Without Usage Access nothing is raised.
 */
object StreakNudge {
    const val FROM_HOUR = 20
    private const val LAST_HOUR = 22
    private const val WINDOW_MS = 2 * 3_600_000L
    private const val ACTION_DONE = "com.microtag.streaks.DONE"
    private const val ACTION_HIDE = "com.microtag.streaks.HIDE"
    private const val EXTRA_PKG = "pkg"
    private const val PREFS = "microtag_streak_nudge"
    private const val ALL_KEY = "nudged.all"
    private const val ID_ALL = 0x57E000
    private const val ID_COUNTDOWN = 0x57F001
    private const val HIDDEN_KEY = "countdown.hidden"
    private const val FOLLOW_EVERY_MS = 20_000L
    private var lastFollow = 0L
    private var showing: String? = null

    private fun idFor(pkg: String) = 0x57E000 + (pkg.hashCode() and 0x3FF)

    fun nudgedToday(context: Context, pkg: String, now: Long = System.currentTimeMillis()): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("nudged.$pkg", -1L) ==
            StreakDays.dayOf(now, java.util.TimeZone.getDefault().getOffset(now).toLong())

    fun check(context: Context, now: Long = System.currentTimeMillis()) {
        val ctx = context.applicationContext
        val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
        if (!UsageSessions.hasAccess(ctx)) return
        for (pkg in TagSettings(ctx).streakApps) {
            StreakStore.settle(ctx, pkg, now)
            StreakStore.doneToday(ctx, pkg, now) // adds the day to the streak as soon as it is seen done
        }
        if (hour >= LAST_HOUR) return countdown(ctx, now)
        if (hour < FROM_HOUR) return
        val settings = TagSettings(ctx)
        if (!TileGate.isOn(MicrotagPrefs(ctx), TagKeys.STREAKS) || settings.quietReason() != null) return
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = StreakDays.dayOf(now, java.util.TimeZone.getDefault().getOffset(now).toLong())
        if (sp.getLong(ALL_KEY, -1L) == today) return
        val left = leftToday(ctx, now)
        if (left.isEmpty()) return
        sp.edit().putLong(ALL_KEY, today).apply()
        for (pkg in left) sp.edit().putLong("nudged.$pkg", today).apply()
        post(ctx, left)
    }

    /** The watched apps whose streak TAG has not seen done today, whether or not the app ever sent a streak notice. */
    fun leftToday(ctx: Context, now: Long = System.currentTimeMillis()): List<String> =
        TagSettings(ctx).streakApps.filter { !StreakStore.doneToday(ctx, it, now) }.sorted()

    private fun label(ctx: Context, pkg: String): String = runCatching {
        ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()?.ifBlank { null } ?: pkg.substringAfterLast('.')

    /** The evening chip: what is left, and nothing to press. */
    private fun post(ctx: Context, left: List<String>) {
        val names = byStreak(ctx, left).map { label(ctx, it) }
        val first = byStreak(ctx, left).first()
        MicrotagReminder.showCapsule(
            context = ctx,
            pillText = if (left.size == 1) "Not yet" else "${left.size} left",
            title = if (left.size == 1) "Streak not done today" else "${left.size} streaks left today",
            content = names.joinToString(", "),
            notificationId = ID_ALL, timeoutSeconds = 40, iconName = "ic_capsule_bolt",
            customIcon = AppIcons.icon(ctx, first), sourcePackage = first, showAppName = left.size == 1
        )
    }

    private fun byStreak(ctx: Context, left: List<String>) =
        left.sortedByDescending { StreakStore.peek(ctx, it)?.first ?: 0 }

    /** Called often by the listener; looks at most every [FOLLOW_EVERY_MS], and only in the last two hours. */
    fun follow(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastFollow < FOLLOW_EVERY_MS) return
        lastFollow = now
        if (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) < LAST_HOUR) return
        val ctx = context.applicationContext
        Thread { runCatching { countdown(ctx, now) } }.start()
    }

    /** Puts up, updates or takes down the midnight countdown for the streak next in line. */
    @Synchronized
    private fun countdown(ctx: Context, now: Long) {
        val settings = TagSettings(ctx)
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = StreakDays.dayOf(now, java.util.TimeZone.getDefault().getOffset(now).toLong())
        val midnight = Calendar.getInstance().run {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, 1)
            timeInMillis
        }
        val off = !UsageSessions.hasAccess(ctx) || !TileGate.isOn(MicrotagPrefs(ctx), TagKeys.STREAKS) ||
            settings.quietReason() != null || sp.getLong(HIDDEN_KEY, -1L) == today
        val left = if (off) emptyList() else byStreak(ctx, leftToday(ctx, now))
        val pkg = left.firstOrNull()
        if (pkg == null) {
            MicrotagReminder.cancelCapsule(ctx, ID_COUNTDOWN) // also one left up from before a restart
            showing = null
            return
        }
        val ms = midnight - now
        val mins = ((ms + 59_999) / 60_000).toInt()
        val state = "$pkg/$mins/${left.size}"
        if (state == showing) return
        showing = state
        MicrotagReminder.cancelCapsule(ctx, ID_ALL)
        val done = PendingIntent.getBroadcast(
            ctx, idFor(pkg), Intent(ctx, StreakReceiver::class.java).setAction(ACTION_DONE).putExtra(EXTRA_PKG, pkg),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val actions = mutableListOf(Notification.Action.Builder(null as Icon?, "Done today", done).build())
        ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { launch ->
            val open = PendingIntent.getActivity(ctx, idFor(pkg), launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            actions.add(Notification.Action.Builder(null as Icon?, "Do now", open).build())
        }
        val hide = PendingIntent.getBroadcast(
            ctx, ID_COUNTDOWN, Intent(ctx, StreakReceiver::class.java).setAction(ACTION_HIDE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val streak = StreakStore.peek(ctx, pkg)?.first
        MicrotagReminder.showCapsule(
            context = ctx,
            pillText = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m",
            title = label(ctx, pkg) + if (streak != null) " · $streak days" else "",
            content = if (left.size == 1) "The last one left today." else "${left.size - 1} more after this.",
            notificationId = ID_COUNTDOWN, timeoutSeconds = (ms / 1000).toInt().coerceAtLeast(1), iconName = "ic_capsule_bolt",
            customIcon = AppIcons.icon(ctx, pkg), sourcePackage = pkg, actions = actions, showAppName = false,
            chronometerTargetMillis = midnight, deleteIntent = hide,
            progress = (100 - ms * 100 / WINDOW_MS).toInt().coerceIn(0, 100)
        )
    }

    internal fun onDone(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: return
        val ctx = context.applicationContext
        StreakStore.markDone(ctx, pkg)
        countdown(ctx, System.currentTimeMillis())
    }

    /** Swiped away: not again tonight. */
    internal fun onHide(context: Context) {
        val now = System.currentTimeMillis()
        val today = StreakDays.dayOf(now, java.util.TimeZone.getDefault().getOffset(now).toLong())
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(HIDDEN_KEY, today).apply()
        showing = null
    }

    internal const val HIDE_ACTION = ACTION_HIDE
    internal const val DONE_ACTION = ACTION_DONE
}

class StreakReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == StreakNudge.DONE_ACTION) StreakNudge.onDone(context, intent)
        if (intent.action == StreakNudge.HIDE_ACTION) StreakNudge.onHide(context)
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
