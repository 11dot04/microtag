package com.microtag.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.microtag.ui.TagSettings
import java.util.Calendar

/** The last ten minutes of the year in the status bar, then a greeting. */
object NewYear {
    private const val ID = 0x58_0021
    private const val COUNT = "com.microtag.NY_COUNT"
    private const val TURN = "com.microtag.NY_TURN"
    private const val EXTRA_MIDNIGHT = "midnight"
    private const val LEAD_MS = 10 * 60_000L

    /** Sets the alarm for the coming year's end. Safe to call again; inside the last ten minutes it fires at once. */
    fun arm(context: Context) {
        val midnight = Calendar.getInstance().run {
            val next = get(Calendar.YEAR) + 1
            clear()
            set(next, Calendar.JANUARY, 1)
            timeInMillis
        }
        set(context, COUNT, midnight - LEAD_MS, midnight)
    }

    private fun set(context: Context, action: String, atMs: Long, midnight: Long) {
        val app = context.applicationContext
        val intent = Intent(app, Receiver::class.java).setAction(action).putExtra(EXTRA_MIDNIGHT, midnight)
        val pi = PendingIntent.getBroadcast(app, ID, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val alarms = app.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching {
            if (Build.VERSION.SDK_INT >= 31 && !alarms.canScheduleExactAlarms()) alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
            else alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, pi)
        }
    }

    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val midnight = intent.getLongExtra(EXTRA_MIDNIGHT, 0L)
            val left = midnight - System.currentTimeMillis()
            val year = Calendar.getInstance().apply { timeInMillis = midnight }.get(Calendar.YEAR)
            // Night hours do not hold it back (midnight is usually inside them); Disengage does.
            val paused = TagSettings(context).paused
            when (intent.action) {
                COUNT -> if (left > 0) {
                    if (!paused) MicrotagReminder.showCapsule(
                        context = context, pillText = "$year", title = "$year is nearly here", content = "Counting down.",
                        notificationId = ID, timeoutSeconds = (left / 1000).toInt() + 1, iconName = "ic_new_year",
                        chronometerTargetMillis = midnight, showAppName = false, chronometerInChip = true
                    )
                    set(context, TURN, midnight, midnight)
                }
                TURN -> {
                    // Not an hour late, if the phone slept through it.
                    if (!paused && -left in -60_000L..3_600_000L) MicrotagReminder.showCapsule(
                        context = context, pillText = "$year", title = "Happy New Year", content = "Welcome to $year.",
                        notificationId = ID, timeoutSeconds = 120, iconName = "ic_new_year", showAppName = false
                    )
                    arm(context)
                }
            }
        }
    }
}
