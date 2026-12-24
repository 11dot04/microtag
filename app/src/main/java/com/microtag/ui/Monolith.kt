package com.microtag.ui

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path as NativePath
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.microtag.R
import com.microtag.ui.Micro
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.width
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.abs
// ==========================================================
// THE MONOLITH
// The count is one huge numeral set on its side, reading up the left edge of the page. A big TAG mark, turned
// 90 degrees, is overprinted across its foot (where numeral and mark overlap, the colours mix), and a second,
// smaller mark sits under the annotation text on the right.
// A tiny annotation column and a vertical hour-by-hour readout sit to its right. There is no coloured slab:
// the poster is the page. Scroll, and the numeral swings upright and shrinks into the dock while the tiles take
// over. Pausing outlines the numeral.
// ==========================================================

private const val NUMERAL_LS = -0.02f   // em; tune to taste for the hero font
/** How thick the numeral may get, as a share of the page width (the annotation column lives in the rest). */
private const val NUMERAL_THICK = 0.42f
/** Clear space kept between the control buttons and the numeral's far end, as a share of the page width. */
private const val NUMERAL_TOP_GAP = 0.06f
/** The header is one line now (wordmark and Disengage), so the numeral starts this far below the status bar. */
private const val CONTROLS_DP = 92f

/** The big mark under the numeral is turned this far clockwise (90 points its apex right; -90 points it left, the way the numeral's tops point). */
private const val MARK_TURN = -75f
/** The hour ruler is 23 steps of 14dp tall plus its end caps; the poster must leave it clear of the buttons above. */
private const val RULER_SPAN_DP = 23 * 14f + 8f + 12f

/** Rough height of the annotation text block, in dp, so the small mark can sit just under it. Tune to taste. */
private const val TEXT_BLOCK_DP = 135f
/**
 * The least vertical room the annotation column and the small mark under it need, in dp. A short numeral (a count
 * of one or two digits) is shorter than that, so the poster is never made shorter than this: the column would
 * otherwise run off its foot and over the tiles.
 */
private const val META_SPAN_DP = 215f

/** The hero numeral's typeface: res/font/style.ttf. Swap the file, never the name. */
private fun heroTypeface(context: android.content.Context): Typeface? = ResourcesCompat.getFont(context, R.font.style)
private val Mono: FontFamily get() = TagFonts.data

/** The numeral always has at least this many digits ("0001"), so the poster keeps one height until a count reaches five. */
private const val NUMERAL_MIN_DIGITS = 4
/** How visible the leading zeros are next to the real digits. */
private const val LEAD_DIM = 0.22f

private fun numeralText(count: Int): String = count.toString().padStart(NUMERAL_MIN_DIGITS, '0')

/** How many of the leading characters are padding zeros. The last digit is always real, even when it is a zero. */
private fun leadingZeros(s: String): Int {
    var n = 0
    while (n < s.length - 1 && s[n] == '0') n++
    return n
}

private fun numeralInk(typeface: Typeface?, text: String): Rect {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = 100f
        letterSpacing = NUMERAL_LS
    }
    return Rect().also { p.getTextBounds(text, 0, text.length, it) }
}

private fun smooth(t: Float) = t * t * (3f - 2f * t)

/**
 * The numeral lies along the left edge. Its thickness is capped by the annotation column; its length by the room
 * between the control buttons and the foot of the poster. Both come from the measured ink, so a narrow digit string
 * and a wide one (the font is proportional) each get the size that fits them.
 */
private fun fitSize(
    l100: Float, h100: Float, wPx: Float, posterPx: Float, margin: Float, bottomMargin: Float, controlsBottom: Float
): Float {
    val availLen = (posterPx - bottomMargin - controlsBottom - wPx * NUMERAL_TOP_GAP).coerceAtLeast(1f)
    val availThick = (wPx * NUMERAL_THICK - margin).coerceAtLeast(1f)
    return min(availLen / l100 * 100f, availThick / h100 * 100f)
}

/**
 * The poster height that hugs the numeral: control buttons, a small gap, the numeral at its natural length, then the
 * bottom margin. The length is measured from the real digits, so it changes with the count. Never shorter than the
 * annotation column and the marks need.
 */
fun monolithPosterHeightPx(
    typeface: Typeface?, count: Int, wPx: Float, margin: Float, bottomMargin: Float, controlsBottom: Float,
    metaSpan: Float
): Float {
    val ink = numeralInk(typeface, numeralText(count))
    val l100 = (ink.right - ink.left).toFloat().coerceAtLeast(1f)
    val h100 = (ink.bottom - ink.top).toFloat().coerceAtLeast(1f)
    val size = (wPx * NUMERAL_THICK - margin).coerceAtLeast(1f) / h100 * 100f
    val hugging = controlsBottom + wPx * NUMERAL_TOP_GAP + max(l100 * size / 100f, metaSpan) + bottomMargin
    return max(hugging, controlsBottom + wPx * 0.9f)
}

/** The poster height that hugs the numeral, so the dashboard can cap the poster there and let the tiles come up. */
fun monolithHugHeight(context: android.content.Context, count: Int, wPx: Float, density: androidx.compose.ui.unit.Density, statusTop: Dp, topPush: Dp = 0.dp): Dp = with(density) {
    monolithPosterHeightPx(heroTypeface(context), count, wPx, 20.dp.toPx(), 28.dp.toPx(), (statusTop + CONTROLS_DP.dp + topPush).toPx(), max(META_SPAN_DP, RULER_SPAN_DP).dp.toPx()).toDp()
}

/** Where the numeral sits in the poster state (rotated -90°, starting at the bottom-left and reading upward). */
private class NumeralGeo(val size: Float, val capH: Float, val length: Float, val x0: Float, val y0: Float)

private fun numeralGeo(
    typeface: Typeface?, count: Int, wPx: Float, posterPx: Float, margin: Float, bottomMargin: Float, controlsBottom: Float
): NumeralGeo {
    val ink = numeralInk(typeface, numeralText(count))
    val l100 = (ink.right - ink.left).toFloat().coerceAtLeast(1f)
    val h100 = (ink.bottom - ink.top).toFloat().coerceAtLeast(1f)
    val size = fitSize(l100, h100, wPx, posterPx, margin, bottomMargin, controlsBottom)
    val capH = h100 * size / 100f
    return NumeralGeo(size, capH, l100 * size / 100f, margin + capH, posterPx - bottomMargin)
}

// ----------------------------------------------------------
// THE POSTER (scrolls with the page)
// ----------------------------------------------------------

@Composable
fun MonolithPoster(
    height: Dp,
    count: Int,
    hourly: IntArray,
    paused: Boolean,
    perms: Permissions,
    onTogglePause: () -> Unit,
    active: Boolean = true,
    /** When a timed pause ends (epoch ms), or 0. */
    pausedUntil: Long = 0L,
    /** Pause for this many minutes; 0 means until it is turned back on. */
    onPauseFor: (Int) -> Unit = {},
    /** How far the permission banner has pushed the numeral and everything under it down. */
    topPush: Dp = 0.dp,
    /** Reports the banner's full height (spacer included) in px, so the page can make room for it. */
    onBannerHeight: (Int) -> Unit = {}
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val ink = TagColors.White
    val versionName = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "dev"
    }
    val date = remember { SimpleDateFormat("dd—MM—yy", Locale.US).format(Date()) }
    val today = remember(hourly) { hourly.sum() }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    BoxWithConstraints(Modifier.fillMaxWidth().height(height)) {
        val typeface = remember { heroTypeface(context) }
        val wPx = constraints.maxWidth.toFloat()
        val posterPx = constraints.maxHeight.toFloat()
        val margin = with(density) { 20.dp.toPx() }
        val bottomMargin = with(density) { 28.dp.toPx() }
        val controlsBottom = with(density) { (statusTop + CONTROLS_DP.dp + topPush).toPx() }
        val geo = remember(count, wPx, posterPx, typeface, controlsBottom) {
            numeralGeo(typeface, count, wPx, posterPx, margin, bottomMargin, controlsBottom)
        }

        if (TagColors.MicroOn) PosterArt(geo, hourly, paused, active, margin, Modifier.fillMaxSize())

        // The annotation column, to the right of the numeral and level with its far end.
        // The hour ruler is a slim strip on the right edge (ticks reach 24dp, labels sit left of them).
        // Left-handed, everything swaps sides: the numeral (a big tap target) moves away from the scrolling thumb.
        val right = TagHand.right
        val ruler = with(density) { 54.dp.toPx() }
        val gutter = with(density) { 16.dp.toPx() }
        val metaX = if (right) geo.x0 + gutter else margin + ruler
        val metaEnd = if (right) wPx - margin - ruler else wPx - margin - geo.capH - gutter
        val captionTop = geo.y0 - geo.length
        // A short numeral still gets the column's full height, so the column ends at the foot and not below it.
        val metaTop = geo.y0 - max(geo.length, with(density) { META_SPAN_DP.dp.toPx() })
        val metaWidth = with(density) { (metaEnd - metaX).coerceAtLeast(60f).toDp() }
        val peakHour = hourly.indices.maxByOrNull { hourly[it] }?.takeIf { hourly[it] > 0 }
        if (!TagColors.MicroOn) {
            // Micrographics off: the caption runs up the numeral's right side, so it can never wrap.
            VerticalCaption(
                "INTERCEPTIONS SO FAR", with(density) { geo.length.toDp() },
                Modifier.offset {
                    val x = if (right) geo.x0 + 12.dp.toPx() else wPx - margin - geo.capH - 34.dp.toPx()
                    IntOffset(x.roundToInt(), captionTop.roundToInt())
                },
                ink
            )
        } else Column(
            Modifier
                .offset { IntOffset(metaX.roundToInt(), metaTop.roundToInt()) }
                .width(metaWidth),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MicroSysStatus(on = !paused)
                    MicroRunBlock(running = !paused, target = "Listener")
                }
                MicroKatakana(if (paused) "オフライン" else "オンライン", color = TagColors.Outline)
            }
            MicroLayerCaption(
                "Listener — " + (if (paused) "Idle" else "Active"),
                "Today " + today.toString().padStart(2, '0') + " | Peak " + (peakHour?.let { "%02dH".format(it) } ?: "--")
            )
        }

        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Spacer(Modifier.windowInsetsTopHeight(WindowInsets.statusBars))
            Spacer(Modifier.height(14.dp))
            // The wordmark on the left and Disengage on the right, on one line. The top of the screen is out of the thumb's
            // reach in either hand, so it never competes with the numeral, which is why it does not follow the handedness.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.ic_tag_wordmark),
                    contentDescription = "TAG",
                    colorFilter = ColorFilter.tint(ink),
                    modifier = Modifier.height(30.dp).aspectRatio(778f / 293f)
                )
                Spacer(Modifier.weight(1f))
                PauseSplitButton(paused, pausedUntil, onTogglePause, onPauseFor)
            }

            AnimatedVisibility(
                visible = !perms.hasListener || !perms.hasNotif,
                enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(Modifier.onSizeChanged { onBannerHeight(it.height) }) {
                    Spacer(Modifier.height(16.dp))
                    PermissionBanner(perms)
                }
            }

        }
    }
}

/**
 * Pause as a Material 3 split button: the leading half pauses or resumes, the trailing half opens how long to pause for.
 * Lit lime while paused, like the other poster buttons.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PauseSplitButton(
    paused: Boolean,
    pausedUntil: Long,
    onTogglePause: () -> Unit,
    onPauseFor: (Int) -> Unit
) {
    val view = LocalView.current
    var menuOpen by remember { mutableStateOf(false) }
    val colors = androidx.compose.material3.ButtonDefaults.buttonColors(
        containerColor = if (paused) TagColors.Lime else TagColors.Surface,
        contentColor = if (paused) TagColors.OnLime else TagColors.AccentText
    )
    val tint = if (paused) TagColors.OnLime else TagColors.AccentText
    val chevron by animateFloatAsState(if (menuOpen) 270f else 90f, TagMotion.fastSpatial(), label = "pauseChevron")
    val fmt = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }

    Box {
        androidx.compose.material3.SplitButtonLayout(
            leadingButton = {
                androidx.compose.material3.SplitButtonDefaults.LeadingButton(
                    onClick = { view.tick(Tick.Press); onTogglePause() },
                    modifier = Modifier.heightIn(min = 54.dp),
                    colors = colors
                ) {
                    EngageMark(paused, tint, 30.dp)
                }
            },
            trailingButton = {
                androidx.compose.material3.SplitButtonDefaults.TrailingButton(
                    checked = menuOpen,
                    onCheckedChange = { view.tick(Tick.Press); menuOpen = it },
                    modifier = Modifier.heightIn(min = 54.dp).semantics { contentDescription = "Disengage options" },
                    colors = colors
                ) {
                    TagIcon(R.drawable.ic_chevron_right, tint, Modifier.rotate(chevron), 20.dp)
                }
            }
        )
        androidx.compose.material3.DropdownMenu(
            expanded = menuOpen, onDismissRequest = { menuOpen = false },
            modifier = Modifier.background(TagColors.Surface)
        ) {
            @Composable
            fun item(text: String, enabled: Boolean = true, onClick: () -> Unit) = androidx.compose.material3.DropdownMenuItem(
                text = { Text(text, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = if (enabled) TagColors.White else TagColors.Dim)) },
                onClick = { menuOpen = false; onClick() }, enabled = enabled
            )
            if (paused && pausedUntil > 0L) item("Disengaged until ${fmt.format(java.util.Date(pausedUntil))}", enabled = false) {}
            if (paused) item("Engage now") { onTogglePause() }
            item("Disengage for 30 minutes") { onPauseFor(30) }
            item("Disengage for 1 hour") { onPauseFor(60) }
            item("Disengage for 3 hours") { onPauseFor(180) }
            item("Disengage until 8:00") {
                val c = java.util.Calendar.getInstance()
                val target = java.util.Calendar.getInstance().apply {
                    set(java.util.Calendar.HOUR_OF_DAY, 8); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0)
                    if (timeInMillis <= c.timeInMillis) add(java.util.Calendar.DAY_OF_YEAR, 1)
                }
                onPauseFor(((target.timeInMillis - c.timeInMillis) / 60_000L).toInt().coerceAtLeast(1))
            }
            item("Disengage until I turn it on") { onPauseFor(0) }
        }
    }
}

/** A line of text set on its side, reading upward from the bottom of [length]. */
@Composable
private fun VerticalCaption(text: String, length: Dp, modifier: Modifier, color: Color) {
    val context = LocalContext.current
    val face = remember { ResourcesCompat.getFont(context, R.font.montserrat_bold) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(modifier.width(22.dp).height(length).clearAndSetSemantics { }) {
        paint.typeface = face
        paint.letterSpacing = 0.12f
        paint.color = color.toArgb()
        // fit the whole line to the numeral's length, but never bigger than 14sp
        paint.textSize = 14.sp.toPx()
        val wide = paint.measureText(text)
        if (wide > size.height) paint.textSize *= size.height / wide
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            n.save()
            n.translate(size.width * 0.5f + paint.textSize * 0.35f, size.height)
            n.rotate(-90f)
            n.drawText(text, 0f, 0f, paint)
            n.restore()
        }
    }
}

private fun mono(size: Int, color: Color, weight: FontWeight, spacing: Float) = TextStyle(
    fontFamily = Mono, fontWeight = weight, fontSize = size.sp, lineHeightStyle = TagLines, lineHeight = (size + 4).sp,
    letterSpacing = spacing.sp, color = color
)

/** The TAG mark as a status light: fused while engaged, pulled into its two pieces while disengaged. */
@Composable
private fun EngageMark(disengaged: Boolean, tint: Color, size: Dp) {
    val apart by animateFloatAsState(if (disengaged) 1f else 0f, TagMotion.spatial(), label = "engageMark")
    val path = remember { NativePath() }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(Modifier.size(size).semantics { contentDescription = if (disengaged) "Engage" else "Disengage" }) {
        TagMark.buildSplit(path, apart)
        paint.color = tint.toArgb()
        val unit = this.size.width * 0.84f
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            n.save()
            n.translate((this.size.width - unit) / 2f, (this.size.height - unit * TagMark.HEIGHT) / 2f)
            n.scale(unit, unit)
            n.drawPath(path, paint)
            n.restore()
        }
    }
}

/**
 * The micrographic furniture of the poster: registration marks around the numeral, and a vertical
 * hour-by-hour readout (hour 0 at the numeral's foot, 23 at the top, so time reads upward like the numeral).
 * Each row is up to eight dots; the current hour pulses.
 */
@Composable
private fun PosterArt(
    geo: NumeralGeo, hourly: IntArray, paused: Boolean, active: Boolean, marginPx: Float, modifier: Modifier
) {
    val ripple = remember { Animatable(1f) }
    val total = hourly.sum()
    var lastTotal by remember { mutableIntStateOf(total) }
    LaunchedEffect(total) {
        if (total != lastTotal) {
            lastTotal = total
            if (TagMotion.enabled) {
                ripple.snapTo(0f)
                ripple.animateTo(1f, tween(1300, easing = FastOutSlowInEasing))
            }
        }
    }
    val pulse by rememberInfiniteTransition(label = "nowPulse").animateFloat(
        initialValue = if (TagMotion.enabled) 0.35f else 1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "pulse"
    )
    val nowHour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    val labelPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }

    Canvas(modifier) {
        val ink = TagColors.White
        val accent = TagColors.Lime
        val mark = TagColors.Outline
        val step = 14.dp.toPx()
        // A hairline ruler down the right margin. Each hour is one tick that grows leftward in proportion to
        // that hour's interceptions; the current hour's tick is the accent and pulses. Hour 0 is at the numeral's
        // foot and 23 at the top, so time reads upward like the numeral does.
        val right = TagHand.right
        val lineX = if (right) size.width - marginPx else marginPx
        val inward = if (right) -1f else 1f
        val bottomY = geo.y0
        val maxHour = max(1, hourly.max())
        val minTick = 3.dp.toPx()
        val maxTick = 24.dp.toPx()
        val pulseNow = if (active) pulse else 1f
        val stroke = 1.2.dp.toPx()

        drawLine(mark.copy(alpha = 0.35f), Offset(lineX, bottomY + 4.dp.toPx()), Offset(lineX, bottomY - 23 * step - 4.dp.toPx()), stroke)
        for (h in 0 until 24) {
            val y = bottomY - h * step
            val dRow = abs(h - nowHour) / 24f
            val w = if (ripple.value < 1f) exp(-((dRow - ripple.value) * (dRow - ripple.value)) / 0.004f) else 0f
            val v = if (hourly[h] <= 0) 0f else hourly[h] / maxHour.toFloat()
            val len = (minTick + v * (maxTick - minTick)) * (1f + 0.6f * w)
            val isNow = h == nowHour
            val color = when {
                isNow -> accent.copy(alpha = pulseNow)
                v > 0f -> (if (paused) TagColors.Dim else ink).copy(alpha = 0.55f)
                else -> mark.copy(alpha = 0.28f)
            }
            drawLine(color, Offset(lineX, y), Offset(lineX + inward * (len + (if (isNow) 3.dp.toPx() else 0f)), y), if (isNow) stroke * 1.6f else stroke)
        }
        labelPaint.textSize = 10.sp.toPx()
        labelPaint.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
        labelPaint.typeface = Typeface.MONOSPACE
        labelPaint.color = mark.toArgb()
        drawIntoCanvas { c ->
            for (h in listOf(0, 12, 23)) {
                c.nativeCanvas.drawText("%02d".format(h), lineX + inward * (maxTick + 10.dp.toPx()), bottomY - h * step + 4.dp.toPx(), labelPaint)
            }
        }

        // registration marks around the numeral's bounding box, and an arrow for the way it reads
        val boxLeft = if (right) marginPx else size.width - marginPx - geo.capH
        val boxRight = boxLeft + geo.capH
        val top = geo.y0 - geo.length
        val g = 9.dp.toPx()
        val sz = 9.dp.toPx()
        val outer = if (right) boxLeft - g else boxRight + g
        val inner = if (right) boxRight + g else boxLeft - g
        microGlyph(Micro.Cross, Offset(outer, top - g), sz, mark)
        microGlyph(Micro.Cross, Offset(outer, geo.y0 + g), sz, mark)
        microGlyph(Micro.Cross, Offset(inner, geo.y0 + g), sz, mark)
        microGlyph(Micro.ArrowUp, Offset((boxLeft + boxRight) / 2f, top - 16.dp.toPx()), 12.dp.toPx(), mark)
        microGlyph(Micro.Register, Offset(lineX + inward * 8.dp.toPx(), bottomY - 23 * step - 22.dp.toPx()), 12.dp.toPx(), mark)
    }
}

// ----------------------------------------------------------
// THE OVERLAY (fixed to the screen: bands, numeral, dock, gear)
// ----------------------------------------------------------

/** The counter spins up once per launch of the app (and after a long absence), not on every visit to this screen. */
private object SpinMemory {
    var played = false
}

/** Coming back after less than this is just moving between screens or apps, not opening TAG again. */
private const val AWAY_MS = 30_000L

@Composable
fun MonolithOverlay(
    count: Int,
    paused: Boolean,
    scroll: ScrollState,
    posterHeight: Dp,
    collapseDistance: Float,
    onStats: () -> Unit,
    onTogglePause: () -> Unit,
    topPush: Dp = 0.dp
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    val typeface = remember { heroTypeface(context) }

    // The numeral spins up from zero and lands with a detent (haptic tick plus a spring kick).
    // That runs once per launch, and again after the app has been away for a while, but not each time
    // the dashboard is shown again after another screen. After that it rolls digit by digit.
    val spin = remember { Animatable(0f) }
    val kick = remember { Animatable(1f) }
    // The two printed plates slide in from out of register each time the numeral spins up (1 = at rest).
    val reg = remember { Animatable(1f) }
    var spun by remember { mutableStateOf(!TagMotion.enabled || SpinMemory.played) }
    var replays by remember { mutableIntStateOf(0) }
    DisposableEffect(view) {
        var stopped = false
        var stoppedAt = 0L
        val owner = view.findViewTreeLifecycleOwner()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> { stopped = true; stoppedAt = android.os.SystemClock.elapsedRealtime() }
                // Attaching to a started lifecycle replays ON_START once; only a real return after a while counts.
                Lifecycle.Event.ON_START -> if (stopped) {
                    stopped = false
                    if (android.os.SystemClock.elapsedRealtime() - stoppedAt > AWAY_MS) replays++
                }
                else -> Unit
            }
        }
        owner?.lifecycle?.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer) }
    }
    LaunchedEffect(replays) {
        // Reduced motion, or the poster is scrolled away (the docked counter shouldn't spin): just show the value.
        // Also when it has already spun up in this launch and this is only the screen being shown again.
        if (!TagMotion.enabled || scroll.value > collapseDistance * 0.5f || (replays == 0 && SpinMemory.played)) {
            spun = true
            reg.snapTo(1f)
            return@LaunchedEffect
        }
        SpinMemory.played = true
        spun = false
        launch {
            reg.snapTo(0f)
            reg.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 90f))
        }
        spin.snapTo(0f)
        spin.animateTo(1f, tween(1100, easing = TagEase.Reveal))
        spun = true
        view.tick(Tick.Press)
        kick.snapTo(1.07f)
        kick.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium))
    }
    val digits = numeralText(if (spun) count else (count * spin.value).roundToInt())
    var lastCount by remember { mutableIntStateOf(count) }
    LaunchedEffect(count) {
        if (spun && count > lastCount && TagMotion.enabled) {
            kick.snapTo(1.07f)
            kick.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessMedium))
        }
        lastCount = count
    }
    val topDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat()
        val posterPx = with(density) { posterHeight.toPx() }
        val margin = with(density) { 20.dp.toPx() }
        val bottomMargin = with(density) { 28.dp.toPx() }
        val statusTop = with(density) { topDp.toPx() }
        val controlsBottom = statusTop + with(density) { (CONTROLS_DP.dp + topPush).toPx() }
        val dockInk = with(density) { 30.dp.toPx() }
        val dockDist = collapseDistance

        // Odometer: digits that changed roll up, aligned from the right.
        var shown by remember { mutableStateOf(digits) }
        var previous by remember { mutableStateOf(digits) }
        val roll = remember { Animatable(1f) }
        LaunchedEffect(digits) {
            if (digits != shown) {
                previous = shown
                shown = digits
                if (spun && TagMotion.enabled) {
                    roll.snapTo(0f)
                    roll.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 180f))
                } else roll.snapTo(1f)
            }
        }

        // Everything on screen is drawn from `shown`, the same value the roll animation is keyed to.
        // The size comes from the final number so the numeral doesn't breathe while it spins up.
        val ink = remember(shown, typeface) { numeralInk(typeface, shown) }
        val inkSize = remember(count, typeface) { numeralInk(typeface, numeralText(count)) }
        // In the dock only the real digits show, so that is the length the dock lays out for.
        val lPlain = remember(count, typeface) {
            val r = numeralInk(typeface, count.toString()); (r.right - r.left).toFloat().coerceAtLeast(1f)
        }
        val l100 = (inkSize.right - inkSize.left).toFloat().coerceAtLeast(1f)
        val h100 = (inkSize.bottom - inkSize.top).toFloat().coerceAtLeast(1f)
        val targetSize = fitSize(l100, h100, wPx, posterPx, margin, bottomMargin, controlsBottom)
        val sizePx by animateFloatAsState(
            targetValue = targetSize,
            animationSpec = if (TagMotion.enabled) spring(dampingRatio = 0.55f, stiffness = 140f) else snap(),
            label = "numeralSize"
        )

        fun dockProgress(): Float = smooth((scroll.value / dockDist).coerceIn(0f, 1f))

        val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
        val bandPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
        val overlapPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
        val plateBase = remember { NativePath() }
        // Disengaging pulls the printed marks into their two pieces; engaging fuses them again.
        val apart by animateFloatAsState(if (paused) 1f else 0f, TagMotion.spatial(), label = "markSplit")
        val plateA = remember { NativePath() }
        val plateB = remember { NativePath() }
        val arrowBase = remember { InspectArrowShape.build() }
        val glyph = remember { NativePath() }
        val tmp = remember { NativePath() }
        val matrix = remember { Matrix() }
        val accent = TagColors.Lime.toArgb()

        // Where the numeral is at dock progress p: its origin (the start of its baseline), turn and scale.
        // At p = 0 it lies on its side (-90°) at the foot of the poster; at p = 1 it is upright in the dock.
        class Pose(val ox: Float, val oy: Float, val angle: Float, val scale: Float)
        fun poseAt(p: Float, kickScale: Float): Pose {
            val capH = h100 * sizePx / 100f
            val x0 = if (TagHand.right) margin + capH else wPx - margin
            val y0 = posterPx - bottomMargin
            val dockX = if (TagHand.right) margin else wPx - margin - dockInk * lPlain / h100
            val dockY = statusTop + with(density) { 12.dp.toPx() } + dockInk
            val sEnd = dockInk / capH
            return Pose(
                ox = x0 + (dockX - x0) * p,
                oy = y0 + (dockY - y0) * p,
                angle = -90f * (1f - p),
                scale = (1f + (sEnd - 1f) * p) * (1f + (kickScale - 1f) * (1f - p))
            )
        }

        // the bands and the numeral
        Canvas(Modifier.fillMaxSize()) {
            val p = dockProgress()
            val s0 = sizePx
            val capH = h100 * s0 / 100f
            val inkLeft = ink.left * s0 / 100f
            val pose = poseAt(p, kick.value)
            val rolling = roll.value < 1f

            // --- the TAG mark, printed twice a little out of register. A big one lies on its side across the foot of
            // the numeral and bleeds off the left edge; a small upright one sits under the annotation text on the
            // right. Both scroll away with the poster; the big one slides into register each time the numeral spins up.
            val sy = -scroll.value.toFloat()
            val unitA = wPx * 0.46f
            val unitB = wPx * 0.12f
            val slide = 1f - reg.value
            val right = TagHand.right
            val side = if (right) 1f else -1f
            // The numeral lies the same way in both hands (its tops point left), so the mark is turned the same way too.
            val turn = MARK_TURN
            TagMark.buildSplit(plateBase, apart)
            fun place(path: NativePath, src: NativePath, srcW: Float, srcH: Float, cx: Float, cy: Float, scale: Float, angle: Float) {
                matrix.reset()
                matrix.postTranslate(-srcW / 2f, -srcH / 2f)
                matrix.postScale(scale, scale)
                matrix.postRotate(angle)
                matrix.postTranslate(cx, cy)
                path.set(src)
                path.transform(matrix)
            }
            val numeralFoot = posterPx - bottomMargin
            val numeralTop = numeralFoot - max(l100 * s0 / 100f, META_SPAN_DP.dp.toPx())
            val textBottom = numeralTop + TEXT_BLOCK_DP.dp.toPx()
            // where the annotation column starts (same rule as MonolithPoster), so the small mark lines up with it
            val metaX = if (right) margin + capH + 16.dp.toPx() else margin + 54.dp.toPx()
            val ax = (if (right) wPx * 0.20f else wPx * 0.80f) - side * slide * wPx * 0.30f
            val ay = numeralFoot + wPx * 0.03f - unitA / 2f + sy + slide * posterPx * 0.05f
            // The arrow does not slide in: it stays put under the annotation text with the rest of the micrographics.
            val bx = metaX + unitB / 2f
            val by = textBottom + 28.dp.toPx() + unitB * InspectArrowShape.HEIGHT / 2f + sy
            place(plateA, plateBase, TagMark.WIDTH, TagMark.HEIGHT, ax, ay, unitA, turn)
            // The small impression is the Inspect arrow, our other signature mark, so the TAG mark is not printed three times.
            place(plateB, arrowBase, InspectArrowShape.WIDTH, InspectArrowShape.HEIGHT, bx, by, unitB, 0f)
            val bandAlpha = (1f - p) * (if (paused) 0.22f else 1f)
            val c1 = TagColors.Lime
            // The arrow is printed in the surface grey the cards and buttons use, not in an accent.
            val c2 = TagColors.Surface
            val numeralColor = TagColors.White
            fun mixOf(plate: Color): Color = if (TagColors.IsLight) {
                // multiply, like ink printed over ink
                Color(numeralColor.red * plate.red, numeralColor.green * plate.green, numeralColor.blue * plate.blue)
            } else {
                lerp(plate, numeralColor, 0.55f)
            }

            drawIntoCanvas { canvas ->
                val n = canvas.nativeCanvas
                if (bandAlpha > 0.01f) {
                    bandPaint.color = c1.toArgb(); bandPaint.alpha = (c1.alpha * 255 * bandAlpha).toInt()
                    n.drawPath(plateA, bandPaint)
                    bandPaint.color = c2.toArgb(); bandPaint.alpha = (c2.alpha * 255 * bandAlpha).toInt()
                    n.drawPath(plateB, bandPaint)
                    // where the two impressions overlap, the colours mix
                    tmp.set(plateA)
                    if (tmp.op(plateB, NativePath.Op.INTERSECT)) {
                        val ab = if (TagColors.IsLight) {
                            Color(c1.red * c2.red, c1.green * c2.green, c1.blue * c2.blue)
                        } else lerp(c1, c2, 0.5f)
                        overlapPaint.color = ab.toArgb()
                        overlapPaint.alpha = (255 * bandAlpha).toInt()
                        n.drawPath(tmp, overlapPaint)
                    }
                    bandPaint.style = Paint.Style.FILL
                }

                paint.typeface = typeface
                paint.textSize = s0
                paint.letterSpacing = NUMERAL_LS
                if (paused) {
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 3.dp.toPx() / pose.scale
                    paint.color = accent
                } else {
                    paint.style = Paint.Style.FILL
                    paint.color = numeralColor.toArgb()
                }
                n.save()
                n.translate(pose.ox, pose.oy)
                n.rotate(pose.angle)
                n.scale(pose.scale, pose.scale)
                // Padding zeros are dimmed and fade out as the numeral docks; the real digits slide to the origin.
                val lead = leadingZeros(shown)
                var leadW = 0f
                for (k in 0 until lead) leadW += paint.measureText(shown[k].toString())
                val fullAlpha = paint.alpha
                var x = -inkLeft - leadW * p
                val adv = capH * 1.25f
                shown.forEachIndexed { i, ch ->
                    val str = ch.toString()
                    val w = paint.measureText(str)
                    paint.alpha = if (i < lead) (fullAlpha * LEAD_DIM * (1f - p)).toInt() else fullAlpha
                    val oldIndex = previous.length - (shown.length - i)
                    val old = if (oldIndex >= 0) previous[oldIndex] else null
                    if (rolling && old != ch) {
                        val e = roll.value
                        n.save()
                        n.clipRect(x - 4f, -capH * 1.35f, x + w + 4f, capH * 0.35f)
                        val baseAlpha = paint.alpha
                        if (old != null) {
                            paint.alpha = (baseAlpha * (1f - e).coerceIn(0f, 1f)).toInt()
                            n.drawText(old.toString(), x, -e * adv, paint)
                        }
                        paint.alpha = (baseAlpha * e.coerceIn(0f, 1f)).toInt()
                        n.drawText(str, x, (1f - e) * adv, paint)
                        paint.alpha = baseAlpha
                        n.restore()
                    } else {
                        n.drawText(str, x, 0f, paint)
                    }
                    x += w
                }
                paint.alpha = fullAlpha
                n.restore()

                // --- overprint: where numeral and band overlap, the two colours mix
                if (!paused && !rolling && bandAlpha > 0.05f) {
                    paint.style = Paint.Style.FILL
                    glyph.rewind()
                    // only the real digits take part; the dimmed padding zeros stay plain
                    val leadN = leadingZeros(shown)
                    var leadX = 0f
                    for (k in 0 until leadN) leadX += paint.measureText(shown[k].toString())
                    paint.getTextPath(shown, leadN, shown.length, -inkLeft + leadX - leadX * p, 0f, glyph)
                    matrix.reset()
                    matrix.postScale(pose.scale, pose.scale)
                    matrix.postRotate(pose.angle)
                    matrix.postTranslate(pose.ox, pose.oy)
                    glyph.transform(matrix)
                    fun overlap(plate: NativePath, fill: Color) {
                        tmp.set(glyph)
                        if (!tmp.op(plate, NativePath.Op.INTERSECT)) return
                        overlapPaint.color = mixOf(fill).toArgb()
                        overlapPaint.alpha = (255 * bandAlpha).toInt()
                        n.drawPath(tmp, overlapPaint)
                    }
                    overlap(plateA, c1)
                    overlap(plateB, c2)
                }
            }
        }

        // Tap the numeral for the stats. The hit box tracks the numeral (turn and all) through the dock animation.
        val lengthRatio = l100 / h100
        fun box(): IntArray {
            val pose = poseAt(dockProgress(), 1f)
            val capH = h100 * sizePx / 100f * pose.scale
            val len = capH * (lengthRatio + (lPlain / h100 - lengthRatio) * dockProgress())
            val a = Math.toRadians(pose.angle.toDouble())
            val ca = kotlin.math.cos(a).toFloat()
            val sa = kotlin.math.sin(a).toFloat()
            var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            for ((lx, ly) in listOf(0f to 0f, len to 0f, 0f to -capH, len to -capH)) {
                val sx = pose.ox + lx * ca - ly * sa
                val sy = pose.oy + lx * sa + ly * ca
                minX = min(minX, sx); maxX = max(maxX, sx); minY = min(minY, sy); maxY = max(maxY, sy)
            }
            return intArrayOf(minX.roundToInt(), minY.roundToInt(), (maxX - minX).roundToInt().coerceAtLeast(1), (maxY - minY).roundToInt().coerceAtLeast(1))
        }
        Box(
            Modifier
                .offset { val b = box(); IntOffset(b[0], b[1]) }
                .layout { measurable, _ ->
                    val b = box()
                    val placeable = measurable.measure(Constraints.fixed(b[2], b[3]))
                    layout(b[2], b[3]) { placeable.place(0, 0) }
                }
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    view.tick(Tick.Press)
                    onStats()
                }
        )

        // dock caption, on the numeral's inner side
        // the dock shows only the real digits, so the caption sits against their length, not the padded one
        val dockInkW = with(density) { ((lPlain / h100) * dockInk).toDp() }
        // Two lines, as tall as the docked numeral and level with its top; it keeps clear of the numeral, whose drawn ink runs a few dp wider than its measured width (the first version touched it).
        Text(
            "INTER-\nCEPTIONS",
            modifier = Modifier
                .align(if (TagHand.right) Alignment.TopStart else Alignment.TopEnd)
                .padding(horizontal = 20.dp + dockInkW + 22.dp)
                .padding(top = topDp + 12.dp)
                .graphicsLayer { alpha = dockProgress() },
            textAlign = if (TagHand.right) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.End,
            style = mono(11, TagColors.White, FontWeight.Bold, 1f).copy(lineHeight = with(density) { (dockInk / 2f).toSp() })
        )

        // disengage, once the poster has scrolled away
        // It is only in the tree while it can be used. Left in place and merely disabled, it sat invisibly over the
        // poster's own Disengage buttons and swallowed taps on their upper half.
        val dockShown by remember { derivedStateOf { scroll.value > dockDist * 0.6f } }
        if (dockShown) Box(
            Modifier
                .align(if (TagHand.right) Alignment.TopEnd else Alignment.TopStart)
                .padding(top = topDp + 4.dp)
                .padding(horizontal = 12.dp)
                .size(48.dp)
                .graphicsLayer { alpha = dockProgress() }
                .clip(CircleShape)
                .clickable { view.tick(Tick.Press); onTogglePause() },
            contentAlignment = Alignment.Center
        ) {
            EngageMark(paused, if (paused) TagColors.AccentText else TagColors.White, 30.dp)
        }
    }
}
