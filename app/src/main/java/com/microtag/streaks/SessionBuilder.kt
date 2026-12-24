package com.microtag.streaks

/** One usage event: an app came to the front ([FOREGROUND]), left it ([BACKGROUND]), or the screen went off or locked ([SCREEN_OFF]). */
class UsageEv(val type: Int, val pkg: String, val timeMs: Long) {
    companion object {
        const val FOREGROUND = 1
        const val BACKGROUND = 2
        const val SCREEN_OFF = 3
    }
}

/**
 * Turns the event stream into sessions per app. A session starts when the app comes to the front and ends when it leaves,
 * or when the screen goes off (so a phone left open on the app is not an hour-long session). Quick hops back into the
 * same app (a share sheet, a permission dialog, under [JOIN_GAP_MS]) are one session, and so are two puzzles back to back. Pure Kotlin.
 */
object SessionBuilder {
    /** Half a minute: a puzzle, a pause to look something up, the next puzzle is one sitting. (Longer would count time spent elsewhere as time in the app.) */
    const val JOIN_GAP_MS = 30_000L

    fun build(events: List<UsageEv>, nowMs: Long): Map<String, List<Session>> {
        val open = HashMap<String, Long>()
        val out = HashMap<String, MutableList<Session>>()
        fun close(pkg: String, at: Long) {
            val start = open.remove(pkg) ?: return
            if (at <= start) return
            val list = out.getOrPut(pkg) { ArrayList() }
            val last = list.lastOrNull()
            if (last != null && start - last.endMs <= JOIN_GAP_MS) list[list.size - 1] = Session(last.startMs, at) else list.add(Session(start, at))
        }
        for (e in events.sortedBy { it.timeMs }) {
            when (e.type) {
                UsageEv.FOREGROUND -> open.putIfAbsent(e.pkg, e.timeMs)
                UsageEv.BACKGROUND -> close(e.pkg, e.timeMs)
                UsageEv.SCREEN_OFF -> open.keys.toList().forEach { close(it, e.timeMs) }
            }
        }
        // Still in the front at the end of the window.
        open.keys.toList().forEach { close(it, nowMs) }
        return out
    }
}
