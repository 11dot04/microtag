package com.microtag.streaks

/** Infers daily streak completion from foreground session durations. Pure Kotlin. */
class Session(val startMs: Long, val endMs: Long) {
    val length: Long get() = endMs - startMs
}

/** Learns how long a session has to be to finish the streak, from the sessions that did. */
object DoneThreshold {
    const val DEFAULT_MS = 60_000L
    const val MIN_MS = 60_000L
    const val MAX_MS = 15 * 60_000L
    const val KEEP = 20
    const val SAMPLE_MAX_MS = 10 * 60_000L

/** Estimates completion threshold from confirmed session durations, dropping outliers. */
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

    fun auto(pkg: String): Long = maxOf(DoneThreshold.estimate(samples(pkg)), long(pkg, "floor")).coerceAtMost(DoneThreshold.MAX_MS)

    fun manual(pkg: String): Long = long(pkg, "manual")
    fun setManual(pkg: String, ms: Long) = put(pkg, "manual", if (ms <= 0L) 0L else ms.coerceIn(MANUAL_MIN_MS, DoneThreshold.MAX_MS))

    fun threshold(pkg: String): Long = manual(pkg).takeIf { it > 0L } ?: auto(pkg)

    private fun dayStart(day: Long) = day * 86_400_000L + StreakDays.ROLLOVER_HOUR * 3_600_000L - zoneOffsetMs

    /** Duration of [s] belonging to [day]; counts only sessions started on [day], capped at midnight. */
    private fun lengthIn(s: Session, day: Long): Long {
        if (StreakDays.dayOf(s.startMs, zoneOffsetMs) != day) return 0L
        return minOf(s.endMs, dayStart(day + 1)) - s.startMs
    }

    private fun endIn(s: Session, day: Long) = minOf(s.endMs, dayStart(day + 1))

    fun doneToday(pkg: String, sessions: List<Session>, now: Long): Boolean {
        val day = StreakDays.dayOf(now, zoneOffsetMs)
        if (long(pkg, "confirmed") == day + 1) return true       // stored as day + 1 so that 0 means never
        val after = long(pkg, "reset")
        val t = threshold(pkg)
        return sessions.any { endIn(it, day) > after && lengthIn(it, day) >= t }
    }

    fun learnedSamples(pkg: String): Int = samples(pkg).size
    fun floor(pkg: String): Long = long(pkg, "floor")
    fun confirmedToday(pkg: String, now: Long): Boolean = long(pkg, "confirmed") == StreakDays.dayOf(now, zoneOffsetMs) + 1

    fun forget(pkg: String) {
        for (w in listOf("samples", "floor", "reset", "confirmed", "evidence")) env.put(key(pkg, w), "")
    }

    private fun evidence(pkg: String) = env.get(key(pkg, "evidence"))?.split(',')?.mapNotNull { it.toLongOrNull() } ?: emptyList()
    private fun markEvidence(pkg: String, day: Long) {
        env.put(key(pkg, "evidence"), (evidence(pkg) + (day + 1)).distinct().takeLast(8).joinToString(","))
    }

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

    /** Records a missed/frozen day and raises the threshold floor above any session falsely marked done. */
    fun onMissedYesterday(pkg: String, sessions: List<Session>, now: Long) {
        val day = StreakDays.dayOf(now, zoneOffsetMs) - 1
        markEvidence(pkg, day)
        val longest = sessions.filter { StreakDays.dayOf(it.startMs, zoneOffsetMs) == day }.maxOfOrNull { lengthIn(it, day) } ?: return
        if (longest >= threshold(pkg)) put(pkg, "floor", maxOf(long(pkg, "floor"), (longest * 1.2).toLong()).coerceAtMost(DoneThreshold.MAX_MS))
    }

    /** Treats a silent day two days prior as a completion sample using the first qualifying session. */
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

    fun onConfirmed(pkg: String, sessions: List<Session>, now: Long) {
        put(pkg, "confirmed", StreakDays.dayOf(now, zoneOffsetMs) + 1)
        markEvidence(pkg, StreakDays.dayOf(now, zoneOffsetMs))
        // If the notice arrives mid-session, sample elapsed time so far; otherwise use the full session.
        val during = sessions.filter { it.startMs <= now && now <= it.endMs + 3_000L }.maxByOrNull { it.startMs }
        val behind = if (during != null && now - during.startMs in 3_000L..DoneThreshold.SAMPLE_MAX_MS) now - during.startMs
        else sessions.filter { it.endMs in now - 15 * 60_000L..now + 2 * 60_000L && it.length in 3_000L..DoneThreshold.SAMPLE_MAX_MS &&
                StreakDays.dayOf(it.startMs, zoneOffsetMs) == StreakDays.dayOf(it.endMs, zoneOffsetMs) }.maxOfOrNull { it.length } ?: return
        val kept = (samples(pkg) + behind).takeLast(DoneThreshold.KEEP)
        env.put(key(pkg, "samples"), kept.joinToString(","))
    }

    /** Manual completion override; records today's longest session and clears any raised floor. */
    fun onUserSaysDone(pkg: String, sessions: List<Session>, now: Long) {
        val day = StreakDays.dayOf(now, zoneOffsetMs)
        put(pkg, "confirmed", day + 1)
        markEvidence(pkg, day)
        val longest = sessions.filter { StreakDays.dayOf(it.startMs, zoneOffsetMs) == day && it.length in 3_000L..DoneThreshold.SAMPLE_MAX_MS }
            .maxOfOrNull { it.length } ?: return
        env.put(key(pkg, "samples"), (samples(pkg) + longest).takeLast(DoneThreshold.KEEP).joinToString(","))
        if (long(pkg, "floor") > longest) put(pkg, "floor", longest)
    }
}
