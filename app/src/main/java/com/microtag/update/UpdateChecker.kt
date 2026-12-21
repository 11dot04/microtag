package com.microtag.update

import android.content.Context
import androidx.core.content.edit
import com.microtag.inspect.Http
import org.json.JSONObject

/** What the newest GitHub release offers. */
data class Release(
    val tag: String,
    val notes: String,
    val apkUrl: String,
    /** Lower-case hex SHA-256 of the APK, or "" when GitHub did not give one. */
    val sha256: String,
    val size: Long,
    val pageUrl: String
)

/**
 * Asks GitHub for the latest release of 11dot04/microtag and remembers the answer. Nothing else is sent: no id, no
 * account, just the public releases endpoint. Pure parsing and comparison live here so they can be tested on the JVM.
 */
object UpdateChecker {
    private const val LATEST = "https://api.github.com/repos/11dot04/microtag/releases/latest"
    private const val PREFS = "tag_update"

    /** "v1.10.0" > "v1.9.2". Missing parts count as 0; anything that is not a number is ignored. */
    fun isNewer(candidate: String, installed: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").removePrefix("V").split('.', '-', '+')
            .map { p -> p.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
        val a = parts(candidate); val b = parts(installed)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    fun parse(json: String): Release? = try {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) null
        else {
            val assets = o.optJSONArray("assets")
            var apk: JSONObject? = null
            if (assets != null) for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                if (a.optString("name").endsWith(".apk", ignoreCase = true)) { apk = a; break }
            }
            val url = apk?.optString("browser_download_url").orEmpty()
            if (apk == null || !url.startsWith("https://")) null
            else Release(
                tag = o.optString("tag_name"), notes = o.optString("body").trim(), apkUrl = url,
                sha256 = apk.optString("digest").removePrefix("sha256:").lowercase().takeIf { it.length == 64 }.orEmpty(),
                size = apk.optLong("size", 0L), pageUrl = o.optString("html_url")
            ).takeIf { it.tag.isNotBlank() }
        }
    } catch (_: Exception) { null }

    fun installedVersion(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0"

    enum class Outcome { NEWER, CURRENT, OFFLINE, FAILED }

    /** One request. Stores what it found; [Outcome.NEWER] means [pending] now returns a release. */
    fun check(context: Context): Outcome {
        // A debug build is a different app signed with a different key: it never offers the release as its own update.
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) return Outcome.CURRENT
        val r = Http.get(LATEST, timeoutMs = 10_000, accept = "application/vnd.github+json")
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (r.networkError) return Outcome.OFFLINE
        if (r.code == 404) { p.edit { putLong("checked", System.currentTimeMillis()); remove("release") }; return Outcome.CURRENT }
        val rel = if (r.ok) parse(r.body) else null
        if (rel == null) return Outcome.FAILED
        p.edit {
            putLong("checked", System.currentTimeMillis())
            if (isNewer(rel.tag, installedVersion(context))) putString("release", toJson(rel)) else remove("release")
        }
        return if (isNewer(rel.tag, installedVersion(context))) Outcome.NEWER else Outcome.CURRENT
    }

    /** The newer release found by the last check, or null. A release this install already caught up with is dropped. */
    fun pending(context: Context): Release? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rel = p.getString("release", null)?.let { fromJson(it) } ?: return null
        return rel.takeIf { isNewer(it.tag, installedVersion(context)) }
    }

    fun lastChecked(context: Context): Long = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("checked", 0L)

    /** The tag the person was last told about, so one release means one notification. */
    fun notifiedTag(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("notified", null)
    fun markNotified(context: Context, tag: String) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString("notified", tag) }

    private fun toJson(r: Release) = JSONObject().put("tag", r.tag).put("notes", r.notes).put("url", r.apkUrl)
        .put("sha", r.sha256).put("size", r.size).put("page", r.pageUrl).toString()

    private fun fromJson(s: String): Release? = try {
        JSONObject(s).let { Release(it.getString("tag"), it.optString("notes"), it.getString("url"), it.optString("sha"), it.optLong("size"), it.optString("page")) }
    } catch (_: Exception) { null }
}
