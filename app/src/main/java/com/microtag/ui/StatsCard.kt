package com.microtag.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.net.Uri
import android.provider.MediaStore
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.microtag.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * A poster of the current stats selection: the big number, the hourly curve, the headline facts.
 * Drawn straight onto a bitmap, saved to Pictures/TAG, then offered to the share sheet.
 */
object StatsCard {

    /**
     * Three posters, each about something else. Index: the long record (all time, streak, best day, the last two weeks).
     * Giant: who it came from, in the days picked. Signal: when it came, hour by hour, in the days picked.
     */
    enum class Style(val label: String) { Index("Record"), Giant("Sources"), Signal("Rhythm") }

    suspend fun share(
        context: Context,
        days: String,
        total: Int,
        values: IntArray,
        peakHour: Int?,
        sources: List<Pair<String, Int>>,
        style: Style = Style.Index
    ) {
        val uri = withContext(Dispatchers.IO) {
            runCatching { save(context, render(context, days, total, values, peakHour, sources, style)) }.getOrNull()
        } ?: return
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share stats").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** A small copy of a poster for the style picker. Null if it could not be drawn. Call off the main thread. */
    fun preview(
        context: Context, days: String, total: Int, values: IntArray, peakHour: Int?,
        sources: List<Pair<String, Int>>, style: Style, width: Int = 540
    ): Bitmap? = runCatching {
        val full = render(context, days, total, values, peakHour, sources, style)
        Bitmap.createScaledBitmap(full, width, width * H / W, true).also { if (it !== full) full.recycle() }
    }.getOrNull()

    private fun save(context: Context, bitmap: Bitmap): Uri? {
        val resolver = context.contentResolver
        val details = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "TAG-stats-${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/TAG")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, details) ?: return null
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        details.clear()
        details.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, details, null, null)
        return uri
    }

    private const val W = 1080
    private const val H = 1350

    /** Fonts, colours and a paint factory shared by every poster. Everything comes from the active palette. */
    private class Kit(val context: Context) {
        /** The TAG mark, joined, at the given width and colour. Null if the assets are missing. */
        fun mark(widthPx: Int, color: Int) = com.microtag.rules.SvgIcons.tagMark(context, widthPx, color)
        val accent = TagColors.Lime.toArgb()
        val base = TagColors.Black.toArgb()   // the palette's base (cream on a light palette)
        val ink = TagColors.White.toArgb()
        val grey = TagColors.Outline.toArgb()
        val faint = TagColors.White.copy(alpha = 0.22f).toArgb()
        val heavy: Typeface? = TagFonts.typeface(context, TagColors.DisplayBase) ?: ResourcesCompat.getFont(context, R.font.montserrat_black)
        val bold: Typeface? = ResourcesCompat.getFont(context, R.font.montserrat_bold)
        val medium: Typeface? = ResourcesCompat.getFont(context, R.font.montserrat_medium)
        val mono: Typeface = TagFonts.typeface(context, TagColors.MonoBase, listOf("medium", "regular", "")) ?: Typeface.MONOSPACE
        private val displayAxes = TagColors.Flex?.display

        fun paint(color: Int, size: Float, face: Typeface?, spacingEm: Float = 0f, align: Paint.Align = Paint.Align.LEFT) =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color; textSize = size; typeface = face; letterSpacing = spacingEm; textAlign = align
                if (face === heavy && displayAxes != null) setFontVariationSettings(TagFonts.variationString(900, displayAxes))
            }

        fun line(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color; strokeWidth = width; style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT
        }

        fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
    }

    /** The numbers the posters are made from. */
    private class Facts(
        val days: String, val total: Int, val values: IntArray, val peakHour: Int?, val sources: List<Pair<String, Int>>
    ) {
        val peakCount = peakHour?.let { values[it] } ?: 0
        val activeHours = values.count { it > 0 }
        val topName = sources.firstOrNull()?.first ?: "--"
        val topCount = sources.firstOrNull()?.second ?: 0
        val topShare = if (total > 0) (topCount * 100f / total).toInt() else 0
        val peakShare = if (total > 0) (peakCount * 100f / total).toInt() else 0
        val peakText = peakHour?.let { "%02d:00".format(it) } ?: "--"
        val date: String = SimpleDateFormat("dd.MM.yy", Locale.US).format(Date())
        val year: String = SimpleDateFormat("yyyy", Locale.US).format(Date())
    }

    /** All-time figures, read from the interception store rather than the days picked on screen. */
    private class History(val total: Int, val streak: Int, val bestCount: Int, val bestDate: String, val average: Int, val fortnight: IntArray) {
        companion object {
            fun read(): History {
                val zone = java.util.TimeZone.getDefault()
                fun day(ms: Long) = (ms + zone.getOffset(ms)) / 86_400_000L
                val now = System.currentTimeMillis()
                val today = day(now)
                val records = com.microtag.core.Interceptions.records()
                val byDay = records.groupBy { day(it.timeMs) }
                var d = if (today in byDay) today else today - 1
                var streak = 0
                while (d in byDay) { streak++; d-- }
                val best = byDay.maxByOrNull { it.value.size }
                return History(
                    total = com.microtag.core.Interceptions.total(),
                    streak = streak,
                    bestCount = best?.value?.size ?: 0,
                    bestDate = best?.let { SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(it.value.first().timeMs)).uppercase() } ?: "--",
                    average = if (byDay.isEmpty()) 0 else records.size / byDay.size,
                    fortnight = IntArray(14) { byDay[today - 13 + it]?.size ?: 0 }
                )
            }
        }
    }

    private fun render(
        context: Context,
        days: String,
        total: Int,
        values: IntArray,
        peakHour: Int?,
        sources: List<Pair<String, Int>>,
        style: Style
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        val k = Kit(context)
        val f = Facts(days, total, values, peakHour, sources)
        when (style) {
            Style.Index -> index(c, k, f)
            Style.Giant -> giant(c, k, f)
            Style.Signal -> signal(c, k, f)
        }
        return bitmap
    }

    /** Shrinks the size until the text fits the width. */
    private fun fit(p: Paint, text: String, maxWidth: Float, start: Float, min: Float = 40f): Paint {
        p.textSize = start
        while (p.measureText(text) > maxWidth && p.textSize > min) p.textSize -= 2f
        return p
    }

    // ---------------------------------------------------------------------------------------------
    // INDEX: ruled numbers that step across the sheet, tiny caps labels, one accent dot. After the
    // "year of freelancing in numbers" poster: a label and a rule, then the number, alternating sides.
    // ---------------------------------------------------------------------------------------------
    private fun index(c: Canvas, k: Kit, f: Facts) {
        c.drawColor(k.base)
        val right = 984f
        c.drawText("TAG, INTERCEPTIONS", 96f, 120f, k.paint(k.ink, 24f, k.mono, 0.1f))
        c.drawText("THE RECORD SO FAR", 96f, 154f, k.paint(k.grey, 24f, k.mono, 0.1f))
        c.drawRect(96f, 184f, 96f + 340f, 196f, k.fill(k.ink))
        k.mark(124, k.accent)?.let { c.drawBitmap(it, right - 124f, 96f, null) }

        data class Block(val label: String, val number: String)
        val h = History.read()
        val blocks = listOf(
            Block("NOTIFICATIONS TURNED\nINTO CHIPS, ALL TIME", h.total.toString()),
            Block("DAYS IN A ROW\nWITH AT LEAST ONE", h.streak.toString()),
            Block("THE BEST SINGLE DAY\n" + h.bestDate, h.bestCount.toString()),
            Block("AVERAGE ON A DAY\nWITH ANY ACTIVITY", h.average.toString())
        )
        // Each block reads as one: a rule, the caption right under it, the number right under that. The space after a
        // number is much bigger than the space inside a block, so a caption can only belong to the number below it.
        blocks.forEachIndexed { i, b ->
            val top = 236f + i * 258f
            val x0 = if (i % 2 == 0) 96f else 400f
            if (i % 2 == 0) c.drawLine(x0, top, right, top, k.line(k.ink, 2f))
            else c.drawRect(x0, top - 6f, right, top + 6f, k.fill(k.ink))
            b.label.split("\n").forEachIndexed { n, t -> c.drawText(t, x0, top + 40f + n * 30f, k.paint(k.ink, 24f, k.mono, 0.08f)) }
            val num = fit(k.paint(k.ink, 150f, k.heavy, -0.03f, if (i % 2 == 0) Paint.Align.RIGHT else Paint.Align.LEFT), b.number, right - x0 - 6f, 150f)
            c.drawText(b.number, if (i % 2 == 0) right else x0, top + 40f + 30f + 24f + 108f, num)
        }

        // The last fourteen days, today last and in the accent.
        val maxV = max(1, h.fortnight.max())
        val bx = 96f
        val bw = (right - bx) / h.fortnight.size
        h.fortnight.forEachIndexed { i, v ->
            val bh = 6f + v / maxV.toFloat() * 44f
            c.drawRect(bx + i * bw + 3f, 1276f - bh, bx + (i + 1) * bw - 3f, 1276f, k.fill(if (i == h.fortnight.lastIndex) k.accent else k.ink))
        }
        c.drawText("TAG  11DOT04", 96f, 1318f, k.paint(k.grey, 20f, k.mono, 0.1f))
        c.drawText(f.date, right, 1318f, k.paint(k.grey, 20f, k.mono, 0.1f, Paint.Align.RIGHT))
    }

    // ---------------------------------------------------------------------------------------------
    // GIANT: paper and one soft accent glow, an enormous tight numeral with a hairline caption beside
    // it, small outlined pills, a dotted card. After the research-report slide with the 38% and 53%.
    // ---------------------------------------------------------------------------------------------
    private fun giant(c: Canvas, k: Kit, f: Facts) {
        val paper = 0xFFF4F1E8.toInt()
        val ink = 0xFF141414.toInt()
        val mid = 0xFF6B6B66.toInt()
        c.drawColor(paper)
        // The glow: accent fading into the paper.
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = android.graphics.RadialGradient(260f, 210f, 560f, intArrayOf((k.accent and 0x00FFFFFF) or (0xE0 shl 24), (k.accent and 0x00FFFFFF)), floatArrayOf(0.15f, 1f), android.graphics.Shader.TileMode.CLAMP)
        }
        c.drawCircle(260f, 210f, 560f, glow)

        // Outlined pill, top left; report mark, top right.
        c.drawRoundRect(72f, 92f, 72f + 330f, 92f + 54f, 27f, 27f, k.line(ink, 3f))
        c.drawText("WHERE IT CAME FROM", 72f + 165f, 92f + 35f, k.paint(ink, 22f, k.mono, 0.08f, Paint.Align.CENTER))
        k.mark(104, ink)?.let { c.drawBitmap(it, 1008f - 104f, 94f, null) }
        c.drawText("TAG REPORT '" + f.year.takeLast(2), 1008f - 104f - 24f, 126f, k.paint(ink, 22f, k.mono, 0.08f, Paint.Align.RIGHT))
        c.drawLine(72f, 196f, 1008f, 196f, k.line(ink, 2f))

        // The leader's share, huge.
        val share = "${f.topShare}%"
        c.drawText(share, 52f, 600f, fit(k.paint(ink, 480f, k.heavy, -0.07f), share, 700f, 480f))
        c.drawLine(750f, 386f, 1008f, 386f, k.line(ink, 2f))
        listOf("came from", f.topName, "[ ${f.days} ]").forEachIndexed { i, t ->
            val face = if (i == 2) k.mono else k.medium
            c.drawText(t.take(28), 750f, 426f + i * 38f, fit(k.paint(if (i == 2) mid else ink, 28f, face), t.take(28), 258f, 28f, 16f))
        }
        c.drawLine(72f, 660f, 1008f, 660f, k.line(ink, 2f))

        // The ranking: up to five sources, each with its bar.
        val most = max(1, f.topCount)
        f.sources.take(5).forEachIndexed { i, (name, n) ->
            val y = 724f + i * 104f
            val label = TextUtils.ellipsize(name, android.text.TextPaint(k.paint(ink, 36f, k.heavy)), 700f, TextUtils.TruncateAt.END).toString()
            c.drawText("%02d".format(i + 1), 72f, y, k.paint(mid, 24f, k.mono, 0.08f))
            c.drawText(label, 140f, y, k.paint(ink, 36f, k.heavy))
            c.drawText(n.toString(), 1008f, y, k.paint(ink, 36f, k.heavy, 0f, Paint.Align.RIGHT))
            c.drawRect(140f, y + 18f, 140f + 868f * n / most, y + 34f, k.fill(ink))
        }
        val rest = f.sources.drop(5)
        if (rest.isNotEmpty()) c.drawText("+ ${rest.size} MORE, ${rest.sumOf { it.second }} CHIPS", 140f, 1250f, k.paint(mid, 24f, k.mono, 0.08f))

        c.drawText("INSIGHT 002, TAG", 72f, 1310f, k.paint(mid, 20f, k.mono, 0.08f))
        c.drawText(f.date, 1008f, 1310f, k.paint(mid, 20f, k.mono, 0.08f, Paint.Align.RIGHT))
    }

    // ---------------------------------------------------------------------------------------------
    // SIGNAL: a mono read-out. Dot matrix of the 24 hours, a dial pointing at the peak, a ruled scale,
    // registration marks in the corners, a sideways status strip. After the dotted decipher labels,
    // the device-link marks and the orange tape.
    // ---------------------------------------------------------------------------------------------
    private fun registration(c: Canvas, k: Kit, x: Float, y: Float) {
        val p = k.line(k.grey, 2f)
        c.drawCircle(x, y, 14f, p)
        c.drawLine(x - 24f, y, x + 24f, y, p)
        c.drawLine(x, y - 24f, x, y + 24f, p)
    }

    private fun signal(c: Canvas, k: Kit, f: Facts) {
        c.drawColor(k.base)
        // One registration mark, off to the side, like the one beside the numeral on the main screen.
        registration(c, k, W - 46f, 690f)
        k.mark(120, k.accent)?.let { c.drawBitmap(it, 984f - 120f, 96f, null) }

        // The sideways strip, reading upward along the left edge.
        val strip = TextUtils.ellipsize(
            "TERMINAL / HOURLY - ${f.days} - SYS.STATUS: OPERATIONAL - - - - -",
            android.text.TextPaint(k.paint(k.grey, 22f, k.mono, 0.1f)), 1100f, TextUtils.TruncateAt.END
        ).toString()
        c.save(); c.translate(84f, 1240f); c.rotate(-90f)
        c.drawText(strip, 0f, 0f, k.paint(k.grey, 22f, k.mono, 0.1f)); c.restore()
        c.drawLine(110f, 120f, 110f, 1240f, k.line(k.faint, 2f))

        val left = 150f
        val right = 984f
        c.drawText("[ TAG // OUTPUT ]", left, 130f, k.paint(k.accent, 30f, k.mono, 0.06f).apply { isFakeBoldText = true })
        c.drawText("WHEN IT HAPPENS - ${f.days}", left, 168f, k.paint(k.grey, 22f, k.mono, 0.12f))

        c.drawText(f.peakText, left - 8f, 500f, fit(k.paint(k.ink, 300f, k.heavy, -0.04f), f.peakText, right - left, 300f))
        c.drawText("THE BUSIEST HOUR", left, 556f, k.paint(k.accent, 28f, k.mono, 0.2f))

        // The day in four six-hour quarters, each with its share.
        val quarter = (right - left) / 4f
        listOf("NIGHT", "MORNING", "NOON", "EVENING").forEachIndexed { q, name ->
            val n = (q * 6 until q * 6 + 6).sumOf { f.values[it] }
            val pct = if (f.total > 0) n * 100 / f.total else 0
            val x = left + q * quarter
            c.drawRoundRect(x, 620f, x + quarter - 14f, 748f, 12f, 12f, k.line(k.ink, 2f))
            c.drawText("$pct%", x + 16f, 686f, fit(k.paint(k.ink, 52f, k.heavy), "$pct%", quarter - 46f, 52f, 28f))
            c.drawText(name, x + 16f, 726f, k.paint(k.grey, 20f, k.mono, 0.08f))
        }

        // The dot matrix: 24 columns, 6 rows, lit from the bottom. The peak column is in ink.
        c.drawText("[ HOURLY ]", left, 830f, k.paint(k.grey, 22f, k.mono, 0.12f))
        val maxV = max(1, f.values.max())
        val colW = (right - left) / 24f
        val lit = k.fill(k.accent); val peakLit = k.fill(k.ink); val off = k.fill(k.faint)
        for (h in 0 until 24) {
            val n = if (f.values[h] == 0) 0 else max(1, Math.ceil(f.values[h] * 6.0 / maxV).toInt())
            for (r in 0 until 6) {
                val x = left + colW * (h + 0.5f)
                val y = 1112f - r * 44f
                val on = r < n
                c.drawCircle(x, y, if (on) 11f else 6f, if (on) (if (h == f.peakHour) peakLit else lit) else off)
            }
        }
        // The scale.
        val base = 1160f
        c.drawLine(left, base, right, base, k.line(k.ink, 2f))
        for (h in 0..24) {
            val x = left + colW * h
            c.drawLine(x, base, x, base + if (h % 6 == 0) 22f else 10f, k.line(k.ink, 2f))
            if (h % 6 == 0) c.drawText("%02d".format(h), x, base + 52f, k.paint(k.grey, 20f, k.mono, 0.06f, Paint.Align.CENTER))
        }
        c.drawText("(C) ${f.year} TAG  11DOT04", left, 1296f, k.paint(k.grey, 20f, k.mono, 0.1f))
        c.drawText(f.date, right, 1296f, k.paint(k.grey, 20f, k.mono, 0.1f, Paint.Align.RIGHT))
    }
}
