package com.microtag.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** The ten digits on a 5 by 7 grid, one string per row. */
private val Glyphs = arrayOf(
    arrayOf("01110", "10001", "10011", "10101", "11001", "10001", "01110"),
    arrayOf("00100", "01100", "00100", "00100", "00100", "00100", "01110"),
    arrayOf("01110", "10001", "00001", "00010", "00100", "01000", "11111"),
    arrayOf("11110", "00001", "00001", "01110", "00001", "00001", "11110"),
    arrayOf("00010", "00110", "01010", "10010", "11111", "00010", "00010"),
    arrayOf("11111", "10000", "11110", "00001", "00001", "10001", "01110"),
    arrayOf("00110", "01000", "10000", "11110", "10001", "10001", "01110"),
    arrayOf("11111", "00001", "00010", "00100", "01000", "01000", "01000"),
    arrayOf("01110", "10001", "10001", "01110", "10001", "10001", "01110"),
    arrayOf("01110", "10001", "10001", "01111", "00001", "00010", "01100")
)

private const val GCOLS = 5
private const val GROWS = 7
private const val PITCH = GCOLS + 1          // a digit and the gap after it, in cells
private const val SLOTS = 8                  // digits that can be shown
private const val PER_SLOT = GCOLS * GROWS   // enough cells for any glyph

/** One little square: where it was, where it is going, and how it tumbles on the way (all in cell units). */
private class Cell(seed: Int) {
    var fx = 0f; var fy = 0f; var fa = 0f
    var tx = 0f; var ty = 0f; var ta = 0f
    private val rnd = Random(seed)
    val rx = (rnd.nextFloat() - 0.5f) * 8f
    val ry = (rnd.nextFloat() - 0.5f) * 8f
    val spin = (rnd.nextFloat() - 0.5f) * 160f
    val delay = rnd.nextFloat() * 0.35f
    fun local(p: Float) = (p - delay) / (1f - delay)
    fun x(p: Float): Float { val l = local(p); return fx + (tx - fx) * l + rx * sin(PI.toFloat() * l.coerceIn(0f, 1f)) }
    fun y(p: Float): Float { val l = local(p); return fy + (ty - fy) * l + ry * sin(PI.toFloat() * l.coerceIn(0f, 1f)) }
    fun angle(p: Float): Float = spin * sin(PI.toFloat() * local(p).coerceIn(0f, 1f))
    fun alpha(p: Float): Float { val l = local(p).coerceIn(0f, 1f); return fa + (ta - fa) * l }
}

private class Slot(index: Int) {
    val cells = Array(PER_SLOT) { Cell(index * 1000 + it) }
    val progress = Animatable(1f)
    var glyph = -2                           // -2 never shown, -1 blank
}

/**
 * A number made of small rounded squares on a faint grid. When a digit changes, its squares scatter, tumble and settle
 * into the next one; the first time it shows, they gather into place. With system animations off it just appears.
 */
@Composable
fun BlockDigits(text: String, modifier: Modifier = Modifier, color: Color = TagColors.White, maxCell: Dp = 10.dp) {
    val context = LocalContext.current
    val slots = remember { List(SLOTS) { Slot(it) } }
    val shown = text.take(SLOTS)
    val cols = max(1, shown.length * PITCH - 1)

    LaunchedEffect(shown) {
        val still = runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
        slots.forEachIndexed { i, slot ->
            val g = shown.getOrNull(i)?.digitToIntOrNull() ?: -1
            if (g == slot.glyph) return@forEachIndexed
            val first = slot.glyph == -2
            val p = slot.progress.value
            // Everything the slot holds is where it is right now; the new glyph picks its cells from those.
            val now = slot.cells.map { Triple(it.x(p), it.y(p), it.alpha(p)) }
            val used = BooleanArray(PER_SLOT)
            val targets = ArrayList<Pair<Float, Float>>()
            if (g >= 0) for (r in 0 until GROWS) for (c in 0 until GCOLS) if (Glyphs[g][r][c] == '1') targets.add((i * PITCH + c).toFloat() to r.toFloat())
            for ((tx, ty) in targets) {
                var best = -1; var bd = Float.MAX_VALUE
                for (k in 0 until PER_SLOT) {
                    if (used[k]) continue
                    val d = hypot(now[k].first - tx, now[k].second - ty) + if (now[k].third < 0.05f) 6f else 0f
                    if (d < bd) { bd = d; best = k }
                }
                used[best] = true
                val cell = slot.cells[best]
                cell.tx = tx; cell.ty = ty; cell.ta = 1f
            }
            slot.cells.forEachIndexed { k, c ->
                val (cx, cy, ca) = now[k]
                if (used[k]) {
                    if (ca < 0.05f || first) { c.fx = c.tx + c.rx * 0.6f; c.fy = c.ty + c.ry * 0.6f; c.fa = 0f }
                    else { c.fx = cx; c.fy = cy; c.fa = ca }
                } else {
                    c.fx = cx; c.fy = cy; c.fa = ca
                    c.tx = cx; c.ty = cy; c.ta = 0f
                }
            }
            slot.glyph = g
            if (still) launch { slot.progress.snapTo(1f) }
            else launch {
                slot.progress.snapTo(0f)
                slot.progress.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 70f))
            }
        }
    }

    BoxWithConstraints(modifier.semantics { contentDescription = text }) {
        val fit = maxWidth / cols
        val cell = if (fit < maxCell) fit else maxCell
        Canvas(Modifier.size(cell * cols, cell * GROWS)) {
            val u = cell.toPx()
            val side = u * 0.86f
            val inset = (u - side) / 2f
            // The faint grid the squares sit on.
            val grid = TagColors.White.copy(alpha = 0.07f)
            for (i in shown.indices) for (r in 0 until GROWS) for (c in 0 until GCOLS) {
                drawRoundRect(grid, Offset((i * PITCH + c) * u + inset, r * u + inset), Size(side, side), CornerRadius(side * 0.22f))
            }
            for (slot in slots) {
                val p = slot.progress.value
                for (c in slot.cells) {
                    val a = c.alpha(p)
                    if (a < 0.02f) continue
                    val s = side * a.coerceIn(0f, 1f)
                    val x = c.x(p) * u + (u - s) / 2f
                    val y = c.y(p) * u + (u - s) / 2f
                    rotate(c.angle(p), Offset(x + s / 2f, y + s / 2f)) {
                        drawRoundRect(color.copy(alpha = color.alpha * a.coerceIn(0f, 1f)), Offset(x, y), Size(s, s), CornerRadius(s * 0.22f))
                    }
                }
            }
        }
    }
}
