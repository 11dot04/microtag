package com.microtag.rules

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.util.LruCache
import androidx.core.graphics.PathParser
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Material Symbols for a rule's chip, fetched on demand and kept as small SVG files in the app's own storage.
 * Nothing here ships inside the APK: an icon is downloaded the first time it is chosen, then drawn from the saved copy.
 */
object MaterialIcons {
    /** A few well-liked names to start from. Anything on fonts.google.com/icons works by typing its name. */
    val SUGGESTIONS = listOf(
        "bolt", "notifications", "mail", "call", "chat", "shopping_cart", "local_shipping", "flight", "directions_car", "train",
        "restaurant", "local_cafe", "payments", "credit_card", "receipt_long", "key", "lock", "shield", "vpn_key", "wifi",
        "bluetooth", "battery_full", "cloud", "wb_sunny", "bedtime", "alarm", "timer", "event", "schedule", "star",
        "favorite", "home", "work", "school", "fitness_center", "directions_run", "music_note", "movie", "photo_camera", "download",
        "upload", "sync", "check_circle", "warning", "error", "info", "package_2", "medication", "pets", "sports_esports"
    )

    private const val BASE = "https://raw.githubusercontent.com/google/material-design-icons/master/symbols/web"
    private const val MAX_BYTES = 40_000
    private val NAME = Regex("^[a-z0-9_]{1,60}$")
    private val cache = LruCache<String, Bitmap>(32)

    fun valid(name: String) = NAME.matches(name)

    private fun file(context: Context, name: String) = File(File(context.filesDir, "material_icons").apply { mkdirs() }, "$name.svg")

    fun isCached(context: Context, name: String) = valid(name) && file(context, name).exists()

    sealed class Fetch {
        object Ok : Fetch()
        object NotFound : Fetch()
        class Failed(val why: String) : Fetch()
    }

    /** Downloads [name] unless it is already saved. Blocking: call off the main thread. */
    fun fetch(context: Context, name: String): Fetch {
        if (!valid(name)) return Fetch.NotFound
        if (file(context, name).exists()) return Fetch.Ok
        return try {
            val conn = (URL("$BASE/$name/materialsymbolsoutlined/${name}_24px.svg").openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000; readTimeout = 8000; instanceFollowRedirects = true
            }
            try {
                when (conn.responseCode) {
                    200 -> {
                        val body = conn.inputStream.use { it.readBytes() }
                        val text = String(body, Charsets.UTF_8)
                        if (body.size > MAX_BYTES || !text.trimStart().startsWith("<svg") || parse(text) == null) Fetch.Failed("That is not an icon")
                        else {
                            val tmp = File(file(context, name).path + ".tmp")
                            tmp.writeText(text)
                            if (!tmp.renameTo(file(context, name))) { file(context, name).writeText(text); tmp.delete() }
                            Fetch.Ok
                        }
                    }
                    404 -> Fetch.NotFound
                    else -> Fetch.Failed("The server answered ${conn.responseCode}")
                }
            } finally { conn.disconnect() }
        } catch (e: Exception) {
            Fetch.Failed("No connection")
        }
    }

    private class Glyph(val window: RectF, val paths: List<Path>)

    private val PATH = Regex("""<path\b[^>]*?\bd\s*=\s*"([^"]*)"""")
    private val VIEWBOX = Regex("""viewBox\s*=\s*"([^"]*)"""")

    private fun parse(svg: String): Glyph? {
        val vb = VIEWBOX.find(svg)?.groupValues?.get(1)?.trim()?.split(Regex("[ ,]+"))?.mapNotNull { it.toFloatOrNull() }
        if (vb == null || vb.size != 4 || vb[2] <= 0f || vb[3] <= 0f) return null
        val paths = PATH.findAll(svg).mapNotNull { m ->
            try { PathParser.createPathFromPathData(m.groupValues[1]) } catch (_: RuntimeException) { null }
        }.toList()
        if (paths.isEmpty()) return null
        return Glyph(RectF(vb[0], vb[1], vb[0] + vb[2], vb[1] + vb[3]), paths)
    }

    /** The saved icon as a white, padded, square bitmap. Null if it has not been downloaded. */
    fun bitmap(context: Context, name: String, size: Int = 96, tint: Int = Color.WHITE): Bitmap? {
        if (!valid(name)) return null
        val key = "$name@$size@$tint"
        cache.get(key)?.let { return it }
        val f = file(context, name)
        if (!f.exists()) return null
        val g = runCatching { parse(f.readText()) }.getOrNull() ?: return null
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val pad = size * 0.1f
        val s = (size - 2 * pad) / maxOf(g.window.width(), g.window.height())
        c.translate(pad, pad)
        c.scale(s, s)
        c.translate(-g.window.left, -g.window.top)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint; style = Paint.Style.FILL }
        g.paths.forEach { c.drawPath(it, paint) }
        cache.put(key, bmp)
        return bmp
    }

    fun icon(context: Context, name: String): Icon? = bitmap(context, name)?.let { Icon.createWithBitmap(it) }

    fun forget(context: Context, name: String) { if (valid(name)) runCatching { file(context, name).delete() } }
}
