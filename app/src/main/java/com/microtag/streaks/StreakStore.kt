package com.microtag.streaks

import android.content.Context
import java.util.TimeZone

/** The streak book on Android: one preferences file, one entry per app. */
object StreakStore {
    private const val PREFS = "microtag_streaks"
    @Volatile private var book: StreakBook? = null

    @Volatile private var done: DoneModel? = null

    private fun zone(now: Long) = TimeZone.getDefault().getOffset(now).toLong()

    private fun done(context: Context): DoneModel {
        done?.let { return it }
        synchronized(this) {
            done?.let { return it }
            val sp = context.applicationContext.getSharedPreferences("microtag_streak_done", Context.MODE_PRIVATE)
            val d = DoneModel(object : StreakBook.Env {
                override fun get(key: String): String? = sp.getString(key, null)
                override fun put(key: String, value: String) { sp.edit().putString(key, value).apply() }
            }, zone(System.currentTimeMillis()))
            done = d
            return d
        }
    }

    /** Sessions of [pkg] over the last few days: yesterday's for the freeze check, the day before's for quiet-day learning. Empty without Usage Access. */
    private fun recentSessions(context: Context, pkg: String, now: Long): List<Session> =
        UsageSessions.sessions(context, setOf(pkg), now - 80 * 3_600_000L, now)[pkg].orEmpty()

    private fun book(context: Context): StreakBook {
        book?.let { return it }
        synchronized(this) {
            book?.let { return it }
            val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val b = StreakBook(object : StreakBook.Env {
                override fun get(key: String): String? = sp.getString(key, null)
                override fun put(key: String, value: String) { sp.edit().putString(key, value).apply() }
            })
            book = b
            return b
        }
    }

    /** What the listener calls for a notification from a picked streak app. Null means: nothing new, show nothing. */
    fun onNotification(context: Context, pkg: String, title: String, text: String, now: Long = System.currentTimeMillis()): StreakShow? {
        val ev = StreakParse.parse(title, text) ?: return null
        val show = book(context).onEvent(pkg, ev, now, zone(now))
        // Learn from how long the app was open. An at-risk notice means today is not done; a streak that grew means it is.
        if (UsageSessions.hasAccess(context)) {
            val d = done(context)
            when {
                ev.kind == StreakKind.AT_RISK && ev.yesterday -> {
                    val sessions = recentSessions(context, pkg, now)
                    d.onMissedYesterday(pkg, sessions, now)
                    d.onAtRisk(pkg, sessions, now)
                }
                ev.kind == StreakKind.AT_RISK -> d.onAtRisk(pkg, recentSessions(context, pkg, now), now)
                ev.kind == StreakKind.COUNT && show != null && !show.title.startsWith("New") -> d.onConfirmed(pkg, recentSessions(context, pkg, now), now)
            }
        }
        return show
    }

    /**
     * Today's streak looks done for [pkg]: the app counted it, or (with Usage Access) a long enough session ran since the
     * last reminder. Without access this is only what the app said, so it is never used to claim "not done" on its own.
     */
    fun doneToday(context: Context, pkg: String, now: Long = System.currentTimeMillis()): Boolean =
        book(context).countedToday(pkg, now, zone(now)) || done(context).doneToday(pkg, recentSessions(context, pkg, now), now)

    /** Quiet-day learning for [pkg]; the evening job calls it. */
    fun settle(context: Context, pkg: String, now: Long = System.currentTimeMillis()) {
        if (UsageSessions.hasAccess(context)) done(context).settle(pkg, recentSessions(context, pkg, now), now)
    }

    fun alive(context: Context, pkg: String, now: Long = System.currentTimeMillis()): Boolean = book(context).alive(pkg, now, zone(now))

    /** "Done" tapped on TAG's own reminder. */
    fun markDone(context: Context, pkg: String, now: Long = System.currentTimeMillis()) =
        done(context).onUserSaysDone(pkg, recentSessions(context, pkg, now), now)

    /** Everything the status page shows for one app. */
    class Report(
        val streak: Int?, val best: Int?, val countedByApp: Boolean, val alive: Boolean, val done: Boolean,
        val confirmed: Boolean, val thresholdMs: Long, val samples: Int, val floorMs: Long,
        val sessionsToday: List<Session>, val nudged: Boolean
    )

    fun report(context: Context, pkg: String, now: Long = System.currentTimeMillis()): Report {
        val d = done(context)
        val sessions = recentSessions(context, pkg, now)
        val offset = zone(now)
        val day = StreakDays.dayOf(now, offset)
        val peek = peek(context, pkg)
        return Report(
            streak = peek?.first, best = peek?.second,
            countedByApp = book(context).countedToday(pkg, now, offset), alive = alive(context, pkg, now),
            done = doneToday(context, pkg, now), confirmed = d.confirmedToday(pkg, now),
            thresholdMs = d.threshold(pkg), samples = d.learnedSamples(pkg), floorMs = d.floor(pkg),
            sessionsToday = sessions.filter { StreakDays.dayOf(it.startMs, offset) == day }.sortedBy { it.startMs },
            nudged = StreakNudge.nudgedToday(context, pkg, now)
        )
    }

    /** Forget what was learned for [pkg]. */
    fun forget(context: Context, pkg: String) = done(context).forget(pkg)

    /** True when the text reads as a streak notification at all, so the caller can tell "nothing new" from "not a streak". */
    fun reads(title: String, text: String): Boolean = StreakParse.parse(title, text) != null

    fun peek(context: Context, pkg: String): Pair<Int, Int>? = book(context).peek(pkg)
}
