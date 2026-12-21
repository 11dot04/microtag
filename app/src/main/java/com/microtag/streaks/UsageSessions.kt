package com.microtag.streaks

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings

/**
 * Reads how long apps were open, from Android's Usage Access. Only the front-and-back times of the apps the person
 * chose for streaks are kept; nothing is stored beyond the learned thresholds, and nothing leaves the phone.
 */
object UsageSessions {

    fun hasAccess(context: Context): Boolean = try {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED
    } catch (_: Exception) { false }

    /** The system's Usage Access page. Android has no dialog for this permission; the person turns TAG on there. */
    fun settingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, android.net.Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Sessions of [packages] between [fromMs] and [nowMs]; empty without access. */
    @Suppress("DEPRECATION")
    fun sessions(context: Context, packages: Set<String>, fromMs: Long, nowMs: Long): Map<String, List<Session>> {
        if (packages.isEmpty() || !hasAccess(context)) return emptyMap()
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val events = ArrayList<UsageEv>()
        try {
            val it = usm.queryEvents(fromMs, nowMs)
            val e = UsageEvents.Event()
            while (it.hasNextEvent()) {
                it.getNextEvent(e)
                when (e.eventType) {
                    UsageEvents.Event.MOVE_TO_FOREGROUND -> if (e.packageName in packages) events.add(UsageEv(UsageEv.FOREGROUND, e.packageName, e.timeStamp))
                    UsageEvents.Event.MOVE_TO_BACKGROUND -> if (e.packageName in packages) events.add(UsageEv(UsageEv.BACKGROUND, e.packageName, e.timeStamp))
                    UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN -> events.add(UsageEv(UsageEv.SCREEN_OFF, "", e.timeStamp))
                }
            }
        } catch (_: Exception) { return emptyMap() }
        return SessionBuilder.build(events, nowMs)
    }
}
