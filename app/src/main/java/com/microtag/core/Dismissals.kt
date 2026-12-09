package com.microtag.core

import android.content.Context

/**
 * Capsules the person swiped away or dismissed while their source was still there. Without this the listener's next look
 * at the source puts the capsule straight back. Remembered (across restarts) until the source notification goes away or
 * stops being something TAG shows.
 */
object Dismissals {
    private const val PREFS = "microtag_dismissed"
    private const val KEY = "ids"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun ids(context: Context): Set<String> = prefs(context).getStringSet(KEY, emptySet()).orEmpty()

    fun isMuted(context: Context, id: Int): Boolean = id.toString() in ids(context)

    fun mute(context: Context, id: Int) {
        prefs(context).edit().putStringSet(KEY, ids(context) + id.toString()).apply()
    }

    fun unmute(context: Context, id: Int) {
        val now = ids(context)
        if (id.toString() in now) prefs(context).edit().putStringSet(KEY, now - id.toString()).apply()
    }

    /** Forgets every id whose source is no longer posted. */
    fun keepOnly(context: Context, live: Set<Int>) {
        val now = ids(context)
        val kept = now.filter { it.toIntOrNull() in live }.toSet()
        if (kept.size != now.size) prefs(context).edit().putStringSet(KEY, kept).apply()
    }
}
