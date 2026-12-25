package com.microtag.rules

import com.microtag.core.MicrotagLog
import com.microtag.listener.OtpExtractor

/**
 * What a notification is made of beyond its two lines of text: the style it was posted in and who it is from.
 * A messenger's sender or a call's caller is a field of its own, so a rule can read it without any pattern-hunting.
 * Kept in memory with the sample, never written to disk.
 */
data class NotificationShape(
    /** "MessagingStyle", "CallStyle", "InboxStyle", "BigTextStyle", "MediaStyle"..., or empty. */
    val template: String = "",
    val category: String = "",
    /** The sender of the latest message, or the caller. */
    val sender: String = "",
    /** The conversation's title (a group's name). */
    val conversation: String = "",
    val group: Boolean = false,
    /** Carries a progress bar. */
    val bar: Boolean = false,
    /** Carries a running timer. */
    val timer: Boolean = false
) {
    companion object { val NONE = NotificationShape() }
}

/**
 * What an app's notifications recently said, for the rule builder to pick a sample from. In memory only: never written
 * to disk, forgotten after [TTL_MS], and a notification that carries a code is never kept.
 */
object NotificationSamples {
    data class Sample(
        val pkg: String, val title: String, val text: String, val timeMs: Long,
        val shape: NotificationShape = NotificationShape.NONE,
        /** Seen while the app's notification was ongoing (the log keeps that with each entry). */
        val ongoing: Boolean = false
    )

    const val TTL_MS = 30 * 60 * 1000L
    private const val PER_APP = 15
    private const val MAX_APPS = 60

    private val lock = Any()
    private val byApp = LinkedHashMap<String, ArrayDeque<Sample>>()

    fun record(pkg: String, title: String, text: String, shape: NotificationShape = NotificationShape.NONE, now: Long = System.currentTimeMillis(), ongoing: Boolean = false) {
        if (title.isBlank() && text.isBlank()) return
        if (OtpExtractor.isCodeMessage("$title $text")) return
        synchronized(lock) {
            prune(now)
            val q = byApp.getOrPut(pkg) { ArrayDeque() }
            if (q.firstOrNull()?.let { it.title == title && it.text == text } == true) return
            q.addFirst(Sample(pkg, title, text, now, shape, ongoing))
            while (q.size > PER_APP) q.removeLast()
            if (byApp.size > MAX_APPS) byApp.remove(byApp.keys.first())
        }
    }

    fun recent(pkg: String, now: Long = System.currentTimeMillis()): List<Sample> = synchronized(lock) {
        prune(now); byApp[pkg]?.toList().orEmpty()
    }

    private fun key(title: String, text: String) = MicrotagLog.sanitize(title) to MicrotagLog.sanitize(text)

    /**
     * What an app has sent, newest first, one of each: the persistent log is the source, so it is not limited to the last
     * half hour. The in-memory ones come first for a message that was just seen, because they are whole and carry their shape;
     * the log keeps 140 characters and hides long digit runs.
     */
    fun history(pkg: String, limit: Int = 30): List<Sample> {
        val fromLog = MicrotagLog.snapshot().filter { it.pkg == pkg && (it.title.isNotBlank() || it.text.isNotBlank()) }
            .map { Sample(it.pkg, it.title, it.text, it.timeMs, ongoing = it.meta.startsWith("ongoing=true")) }
        return (recent(pkg) + fromLog).distinctBy { key(it.title, it.text) }.sortedByDescending { it.timeMs }.take(limit)
    }

    /** Apps with something in the log (or in memory), most recent first, with how many different notifications each sent. */
    fun apps(now: Long = System.currentTimeMillis()): List<Pair<String, Int>> {
        val pkgs = LinkedHashSet<String>()
        MicrotagLog.snapshot().forEach { pkgs.add(it.pkg) }
        synchronized(lock) { prune(now); pkgs.addAll(byApp.keys) }
        return pkgs.map { it to history(it, 99).size }.filter { it.second > 0 }
            .sortedByDescending { (p, _) -> history(p, 1).firstOrNull()?.timeMs ?: 0L }
    }

    fun clear() = synchronized(lock) { byApp.clear() }

    private fun prune(now: Long) {
        val it = byApp.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            while (e.value.isNotEmpty() && now - e.value.last().timeMs > TTL_MS) e.value.removeLast()
            if (e.value.isEmpty()) it.remove()
        }
    }
}
