package com.microtag.streaks

/**
 * "Did I do today's streak?", worked out from how long the app was open, since an app only sends a notification
 * for the streak that is NOT done yet. Pure Kotlin, tested on the JVM.
 *
 *  - A session counts as "done" when it lasted at least the app's threshold.
 *  - The threshold is learned from sessions that were followed by a confirmed completion (the app said the streak
 *    grew, or took its own reminder down).
 *  - An at-risk reminder that arrives after a "done" session proves the threshold was too low: today's done mark is
 *    cleared and the threshold goes above that session. A wrong "not done" is cheap; a wrong "done" hides a reminder.
 */
class Session(val startMs: Long, val endMs: Long) {
    val length: Long get() = endMs - startMs
}

/** Learns how long a session has to be to finish the streak, from the sessions that did. */
object DoneThreshold {
    const val DEFAULT_MS = 60_000L
    /** Nobody finishes a streak in under a minute, so the threshold never goes below it. */
    const val MIN_MS = 60_000L
    const val MAX_MS = 15 * 60_000L
    const val KEEP = 20
    /** A session longer than this is not a sample: nobody needs ten minutes to finish a streak, so it is someone who stayed. */
    const val SAMPLE_MAX_MS = 10 * 60_000L

    /**
     * [samples] are session lengths that ended in a completion. Sessions far longer than the typical one (the user
     * stayed to scroll) are dropped first. A clear cluster (a third or more of the samples within a half-octave
     * of each other) sets the threshold just under its shortest member; otherwise it is just under the median.
     */
    fun estimate(samples: List<Long>): Long {
        if (samples.size < 3) return if (samples.isEmpty()) DEFAULT_MS else (samples.min() * 0.8).toLong().coerceIn(MIN_MS, MAX_MS)
        val sorted = samples.sorted()
        val median = sorted[sorted.size / 2]
        val kept = sorted.filter { it <= median * 3 }
        // Bin by half-octave; the busiest bin and its neighbours form the cluster.
        fun bin(ms: Long) = Math.floor(Math.log(ms.coerceAtLeast(1L).toDouble()) / Math.log(2.0) * 2).toInt()
        val counts = kept.groupingBy { bin(it) }.eachCount()
        val best = counts.maxByOrNull { (b, c) -> c * 10 + (counts[b - 1] ?: 0) + (counts[b + 1] ?: 0) }!!.key
        val cluster = kept.filter { bin(it) in best - 1..best + 1 }
        val t = if (cluster.size * 100 >= kept.size * 35 && cluster.size >= 3) cluster.min() * 0.85 else kept[kept.size / 2] * 0.7
        return t.toLong().coerceIn(MIN_MS, MAX_MS)
    }
}

class DoneModel(private val env: StreakBook.Env, private val zoneOffsetMs: Long = 0L) {
    companion object { const val MANUAL_MIN_MS = 15_000L }


    private fun key(pkg: String, what: String) = "done.$what.$pkg"
    private fun long(pkg: String, what: String) = env.get(key(pkg, what))?.toLongOrNull() ?: 0L
    private fun put(pkg: String, what: String, v: Long) = env.put(key(pkg, what), v.toString())
    private fun samples(pkg: String) = env.get(key(pkg, "samples"))?.split(',')?.mapNotNull { it.toLongOrNull() } ?: emptyList()

    /** What TAG works out by itself from what it has seen. */
    fun auto(pkg: String): Long = maxOf(DoneThreshold.estimate(samples(pkg)), long(pkg, "floor")).coerceAtMost(DoneThreshold.MAX_MS)

    /** A threshold the person set by hand, or 0 for "let TAG learn it". */
    fun manual(pkg: String): Long = long(pkg, "manual")
    fun setManual(pkg: String, ms: Long) = put(pkg, "manual", if (ms <= 0L) 0L else ms.coerceIn(MANUAL_MIN_MS, DoneThreshold.MAX_MS))

    /** How long a session must last to count for [pkg] today. A hand-set value wins; learning carries on underneath. */
    fun threshold(pkg: String): Long = manual(pkg).takeIf { it > 0L } ?: auto(pkg)

    private fun dayStart(day: Long) = day * 86_400_000L + StreakDays.ROLLOVER_HOUR * 3_600_000L - zoneOffsetMs

    /**
     * How much of [s] belongs to [day]: only a session that STARTED that day counts, cut off where the day ends. So an
     * app left open when the person fell asleep does not finish the next morning's streak, and a session that started
     * late at night counts for the night it started.
     */
    private fun lengthIn(s: Session, day: Long): Long {
        if (StreakDays.dayOf(s.startMs, zoneOffsetMs) != day) return 0L
        return minOf(s.endMs, dayStart(day + 1)) - s.startMs
    }

    private fun endIn(s: Session, day: Long) = minOf(s.endMs, dayStart(day + 1))

    /** True once today's streak looks done: the app confirmed it, or a long enough session ended after the last reminder. */
    fun doneToday(pkg: String, sessions: List<Session>, now: Long): Boolean {
        val day = StreakDays.dayOf(now, zoneOffsetMs)
        if (long(pkg, "confirmed") == day + 1) return true       // stored as day + 1 so that 0 means never
        val after = long(pkg, "reset")
        val t = threshold(pkg)
        return sessions.any { endIn(it, day) > after && lengthIn(it, day) >= t }
    }

    /** What has been learned for [pkg], for the status page: the threshold, how many sessions it rests on, and the raised floor. */
    fun learnedSamples(pkg: String): Int = samples(pkg).size
    fun floor(pkg: String): Long = long(pkg, "floor")
    fun confirmedToday(pkg: String, now: Long): Boolean = long(pkg, "confirmed") == StreakDays.dayOf(now, zoneOffsetMs) + 1

    /** Throws away what was learned for [pkg]; the default threshold applies again. */
    fun forget(pkg: String) {
        for (w in listOf("samples", "floor", "reset", "confirmed", "evidence")) env.put(key(pkg, w), "")
    }

    /** Days (day + 1) on which the app said something about the streak; silence is only learned from days without any. */
    private fun evidence(pkg: String) = env.get(key(pkg, "evidence"))?.split(',')?.mapNotNull { it.toLongOrNull() } ?: emptyList()
    private fun markEvidence(pkg: String, day: Long) {
        env.put(key(pkg, "evidence"), (evidence(pkg) + (day + 1)).distinct().takeLast(8).joinToString(","))
    }

    /** The app sent an "at risk" reminder: nothing before this moment counts. If a session had counted, it was too short. */
    fun onAtRisk(pkg: String, sessions: List<Session>, now: Long) {
        if (doneToday(pkg, sessions, now)) {
            val day = StreakDays.dayOf(now, zoneOffsetMs)
            val longest = sessions.filter { endIn(it, day) > long(pkg, "reset") && it.startMs <= now }
                .maxOfOrNull { lengthIn(it, day) }
            if (longest != null) put(pkg, "floor", maxOf(long(pkg, "floor"), (longest * 1.2).toLong()).coerceAtMost(DoneThreshold.MAX_MS))
        }
        put(pkg, "reset", now)
        put(pkg, "confirmed", 0L)
        markEvidence(pkg, StreakDays.dayOf(now, zoneOffsetMs))
    }

    /**
     * The app said yesterday did not count (a freeze was used on it). If a session yesterday was long enough for TAG to call
     * it done, that was a false positive: the threshold goes above the longest of them.
     */
    fun onMissedYesterday(pkg: String, sessions: List<Session>, now: Long) {
        val day = StreakDays.dayOf(now, zoneOffsetMs) - 1
        markEvidence(pkg, day)
        val longest = sessions.filter { StreakDays.dayOf(it.startMs, zoneOffsetMs) == day }.maxOfOrNull { lengthIn(it, day) } ?: return
        if (longest >= threshold(pkg)) put(pkg, "floor", maxOf(long(pkg, "floor"), (longest * 1.2).toLong()).coerceAtMost(DoneThreshold.MAX_MS))
    }

    /**
     * A quiet day: two days ago the app said nothing (no reminder, no confirmation, no freeze notice the next day) and a session
     * crossed the threshold, so by the app's own silence it counted. The first session that crossed it is the sample (the
     * first, not the longest, so that staying on to scroll does not push the threshold up). Runs once per day.
     */
    fun settle(pkg: String, sessions: List<Session>, now: Long) {
        val day = StreakDays.dayOf(now, zoneOffsetMs) - 2
        if (long(pkg, "settled") == day + 1) return
        put(pkg, "settled", day + 1)
        if (day + 1 in evidence(pkg)) return
        val first = sessions.filter { StreakDays.dayOf(it.startMs, zoneOffsetMs) == day && lengthIn(it, day) >= threshold(pkg) }
            .minByOrNull { it.startMs } ?: return
        val len = lengthIn(first, day)
        if (len > DoneThreshold.SAMPLE_MAX_MS) return
        env.put(key(pkg, "samples"), (samples(pkg) + len).takeLast(DoneThreshold.KEEP).joinToString(","))
    }

    /** The app said the streak grew or took its own reminder down: today is done, and the session behind it teaches the threshold. */
    fun onConfirmed(pkg: String, sessions: List<Session>, now: Long) {
        put(pkg, "confirmed", StreakDays.dayOf(now, zoneOffsetMs) + 1)
        markEvidence(pkg, StreakDays.dayOf(now, zoneOffsetMs))
        // A notice that lands while the app is open says when the streak ticked: the time from the start of that sitting. One that
        // lands after the app was left can only say "within this session", so the whole session is the sample.
        val during = sessions.filter { it.startMs <= now && now <= it.endMs + 3_000L }.maxByOrNull { it.startMs }
        val behind = if (during != null && now - during.startMs in 3_000L..DoneThreshold.SAMPLE_MAX_MS) now - during.startMs
        else sessions.filter { it.endMs in now - 15 * 60_000L..now + 2 * 60_000L && it.length in 3_000L..DoneThreshold.SAMPLE_MAX_MS &&
                StreakDays.dayOf(it.startMs, zoneOffsetMs) == StreakDays.dayOf(it.endMs, zoneOffsetMs) }.maxOfOrNull { it.length } ?: return
        val kept = (samples(pkg) + behind).takeLast(DoneThreshold.KEEP)
        env.put(key(pkg, "samples"), kept.joinToString(","))
    }

    /**
     * The person said "done" on a reminder TAG raised: believe them, and learn from the longest session today, which is
     * evidently long enough. (This is what lowers a threshold that grew too high.)
     */
    fun onUserSaysDone(pkg: String, sessions: List<Session>, now: Long) {
        val day = StreakDays.dayOf(now, zoneOffsetMs)
        put(pkg, "confirmed", day + 1)
        markEvidence(pkg, day)
        val longest = sessions.filter { StreakDays.dayOf(it.startMs, zoneOffsetMs) == day && it.length in 3_000L..DoneThreshold.SAMPLE_MAX_MS }
            .maxOfOrNull { it.length } ?: return
        env.put(key(pkg, "samples"), (samples(pkg) + longest).takeLast(DoneThreshold.KEEP).joinToString(","))
        // A floor raised by an earlier false alarm must not outlast the correction.
        if (long(pkg, "floor") > longest) put(pkg, "floor", longest)
    }
}
