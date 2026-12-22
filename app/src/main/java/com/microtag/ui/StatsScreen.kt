package com.microtag.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.drawText
import androidx.compose.runtime.rememberCoroutineScope
import com.microtag.R
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import com.microtag.core.MicrotagLog
import com.microtag.core.Interceptions
import com.microtag.core.MicrotagPrefs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.util.Calendar
import kotlin.math.max
import kotlin.math.min

private class Session(val timeMs: Long, val pkg: String, val path: String, val day: Int, val hour: Int, val epochDay: Long)

private class StatsData(
    val sessions: List<Session>,
    val entries: List<MicrotagLog.Entry> 
)

private const val SESSION_GAP_MS = 30 * 60 * 1000L

private fun dayIndexOf(ms: Long): Int {
    val c = Calendar.getInstance().apply { timeInMillis = ms }
    return (c.get(Calendar.DAY_OF_WEEK) + 5) % 7
}

private fun epochDayOf(ms: Long): Long = (ms + TimeZone.getDefault().getOffset(ms)) / 86_400_000L

private fun loadStats(): StatsData {
    val all = MicrotagLog.snapshot()
    val c = Calendar.getInstance()
    // The interception store keeps one record per interception for good, so this reaches back far beyond the 500 log entries.
    val sessions = Interceptions.records().map { r ->
        c.timeInMillis = r.timeMs
        Session(r.timeMs, r.pkg, r.path, (c.get(Calendar.DAY_OF_WEEK) + 5) % 7, c.get(Calendar.HOUR_OF_DAY), epochDayOf(r.timeMs))
    }
    return StatsData(sessions, all)
}

fun todayHourCounts(): IntArray {
    val out = IntArray(24)
    val today = epochDayOf(System.currentTimeMillis())
    loadStats().sessions.filter { it.epochDay == today }.forEach { out[it.hour]++ }
    return out
}

private val DayLabels = listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU")

/** The seven weekday indexes, the day after today first and today last, so "now" is always the rightmost chip. */
private fun rollingOrder(today: Int): List<Int> = List(7) { (today + 1 + it) % 7 }

@Composable
fun StatsScreen(prefs: MicrotagPrefs, onBack: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val data = remember { loadStats() }
    val today = remember { dayIndexOf(System.currentTimeMillis()) }
    val todayEpoch = remember { epochDayOf(System.currentTimeMillis()) }
    val order = remember(today) { rollingOrder(today) }
    val nowHour = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) }
    var selected by remember { mutableStateOf(setOf(today)) }
    // Share opens the picker; the poster is only made once a look has been chosen there.
    var pickerOpen by remember { mutableStateOf(false) }

    // A screenshot of this screen is a hint that the person wants to share it: offer the poster instead (Android 14+).
    var offerShare by remember { mutableStateOf(false) }
    val activity = remember(context) {
        var c = context
        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
        c as? android.app.Activity
    }
    if (android.os.Build.VERSION.SDK_INT >= 34) {
        DisposableEffect(activity) {
            val cb = android.app.Activity.ScreenCaptureCallback { offerShare = true }
            runCatching { activity?.registerScreenCaptureCallback(androidx.core.content.ContextCompat.getMainExecutor(context), cb) }
            onDispose { runCatching { activity?.unregisterScreenCaptureCallback(cb) } }
        }
    }
    LaunchedEffect(offerShare) { if (offerShare) { kotlinx.coroutines.delay(7000); offerShare = false } }
    var apps by remember { mutableStateOf(emptySet<String>()) }

    // How far back to look. The day chips then pick weekdays inside that range; with a long range a weekday is every one of them.
    var range by remember { mutableIntStateOf(7) }   // days, 0 = everything
    val allByApp = remember(apps) { data.sessions.filter { apps.isEmpty() || it.pkg in apps } }
    val byApp = remember(apps, range) { allByApp.filter { range == 0 || it.epochDay > todayEpoch - range } }
    val scoped = remember(selected, apps) { byApp.filter { it.day in selected } }
    val values = remember(scoped) { IntArray(24).also { v -> scoped.forEach { v[it.hour]++ } } }
    val total = scoped.size
    val peakHour = values.indices.maxByOrNull { values[it] }?.takeIf { values[it] > 0 }
    val heat = remember(byApp) { Array(7) { IntArray(24) }.also { g -> byApp.forEach { g[it.day][it.hour]++ } } }

    val rate = remember(selected, apps) {
        val rows = data.entries.filter { e ->
            (apps.isEmpty() || e.pkg in apps) && dayIndexOf(e.timeMs) in selected &&
                (e.decision == MicrotagLog.Decision.PROMOTED || e.decision == MicrotagLog.Decision.SKIPPED)
        }
        val promoted = rows.count { it.decision == MicrotagLog.Decision.PROMOTED }
        if (rows.isEmpty()) null else promoted * 100 / rows.size
    }
    val daysActive = remember(allByApp) { allByApp.map { it.epochDay }.toSet() }   // the streak ignores the range
    val streak = remember(daysActive) {
        var d = if (todayEpoch in daysActive) todayEpoch else todayEpoch - 1
        var n = 0
        while (d in daysActive) { n++; d-- }
        n
    }
    val best = remember(byApp) {
        byApp.groupingBy { it.epochDay }.eachCount().maxByOrNull { it.value }
    }
    val allPkgs = remember { data.sessions.map { it.pkg }.distinct() }
    val meta by rememberAppMeta(allPkgs)
    val topApps = remember { data.sessions.groupingBy { it.pkg }.eachCount().toList().sortedByDescending { it.second }.take(8) }

    Box(Modifier.fillMaxSize()) {
    SubScreen(
        onBack = onBack,
        action = {
            FloatingButton(filled = false, onClick = { pickerOpen = true }) { tint -> TagIcon(R.drawable.ic_share, tint, size = 26.dp) }
        }
    ) {
        Spacer(Modifier.height(12.dp))
        FitText(
            AnnotatedString("Interceptions"),
            TextStyle(
                fontFamily = TagFonts.display, fontWeight = FontWeight.Black, fontSize = 48.sp,
                lineHeightStyle = TagLines, lineHeight = 52.sp, letterSpacing = (-1.2).sp, color = TagColors.White,
                fontSynthesis = TagFonts.NoSynthesis
            ),
            Modifier.fillMaxWidth()
        )

        DayChips(selected, today, order) { day ->
            selected = if (day in selected) (if (selected.size > 1) selected - day else selected) else selected + day
        }

        // How far back: the ledger keeps every interception, so the range can go well beyond a week.
        val ranges = listOf(7, 30, 90, 0)
        TagSegments(listOf("7 days", "30 days", "90 days", "All"), ranges.indexOf(range), { range = ranges[it] })

        if (topApps.isNotEmpty()) {
            Row(
                Modifier.bleed(20.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip("All apps", apps.isEmpty()) { apps = emptySet() }
                topApps.forEach { (pkg, n) ->
                    val m = meta[pkg]
                    FilterChip("${m?.label ?: pkg.substringAfterLast('.')}  $n", pkg in apps, icon = m?.icon) {
                        apps = if (pkg in apps) apps - pkg else apps + pkg
                    }
                }
            }
        }

        HourChart(
            values = values,
            nowHour = if (today in selected) nowHour else null,
            dashFuture = selected == setOf(today),
            modifier = Modifier.fillMaxWidth().height(260.dp)
        )

        // Four numbers as one block: the all-time count is the hero, the streak and the best day stack beside it, and the
        // promoted rate runs underneath as a meter. Best day and promoted follow the days and range picked above.
        SectionLabel("THE NUMBERS")
        val week = List(7) { i -> (todayEpoch - 6 + i) in daysActive }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                StatTile(
                    "ALL TIME", prefs.interceptCount.toString(), "INTERCEPTIONS",
                    RoundedCornerShape(6.dp),
                    Modifier.weight(1.2f), height = 187.dp, hero = true
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    StatTile(
                        "STREAK", if (streak > 0) "$streak d" else "--", null,
                        RoundedCornerShape(6.dp), Modifier,
                        foot = { WeekDots(week) }
                    )
                    StatTile(
                        "BEST DAY", best?.let { "${it.value}" } ?: "--",
                        best?.let { SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(it.key * 86_400_000L)).uppercase() },
                        RoundedCornerShape(6.dp), Modifier
                    )
                }
            }
            StatTile(
                "PROMOTED", rate?.let { "$it%" } ?: "--", "OF NOTIFICATIONS CHECKED",
                RoundedCornerShape(6.dp), Modifier.fillMaxWidth(), height = 112.dp,
                meter = rate
            )
        }

        // The one micrographic on this screen: a ruled caption with live figures, and a row of rings.
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MicroLayerCaption(
                "Listener — Active",
                "Selected $total | Peak " + (peakHour?.let { "%02dH".format(it) } ?: "--"),
                Modifier.weight(1f), rule = false
            )
            MicroRings(arrow = false)
        }
        SectionLabel("WEEK AT A GLANCE")
        Text(
            "Tap a row to look at just that day.",
            style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = TagColors.Outline)
        )
        Heatmap(heat, selected, order, Modifier.fillMaxWidth()) { day ->
            view.tick(Tick.Detent)
            selected = setOf(day)
        }

        SectionLabel("TIME OF DAY")
        TimeOfDay(values)

        ByType(scoped)
        Sources(sourcesOf(context, scoped))
        MicroFooter("TAG_STATS_V01", Micro.DotGrid)
        Spacer(Modifier.height(110.dp))
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = offerShare,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp, start = 20.dp, end = 20.dp),
        enter = androidx.compose.animation.slideInVertically(TagMotion.spatial()) { it } + androidx.compose.animation.fadeIn(TagMotion.effects()),
        exit = androidx.compose.animation.slideOutVertically(TagMotion.fastEffects()) { it } + androidx.compose.animation.fadeOut(TagMotion.fastEffects())
    ) {
        Row(
            Modifier.clip(CircleShape).background(TagColors.Lime).padding(start = 22.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Screenshot taken. Share it as a poster?",
                Modifier.weight(1f, fill = false),
                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = TagColors.OnLime)
            )
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier.clip(CircleShape).background(TagColors.OnLime).clickable {
                    offerShare = false
                    pickerOpen = true
                }.padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text("SHARE", style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 1.sp, color = TagColors.Lime))
            }
        }
    }
    if (pickerOpen) {
        val days = selected.sorted().joinToString(" ") { DayLabels[it] }
        val sources = remember(scoped) { sourcesOf(context, scoped) }
        PosterPicker(
            preview = { st -> StatsCard.preview(context, days, total, values, peakHour, sources, st) },
            onShare = { st ->
                pickerOpen = false
                scope.launch { StatsCard.share(context, days, total, values, peakHour, sources, st) }
            },
            onDismiss = { pickerOpen = false }
        )
    }
    }
}

/**
 * Where the poster's look is chosen: all three, side by side as real previews, swiped through. Sharing makes the image
 * in the look that is showing.
 */
@Composable
private fun PosterPicker(
    preview: (StatsCard.Style) -> android.graphics.Bitmap?,
    onShare: (StatsCard.Style) -> Unit,
    onDismiss: () -> Unit
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val styles = StatsCard.Style.entries
    val pager = androidx.compose.foundation.pager.rememberPagerState(pageCount = { styles.size })
    val chosen = styles[pager.currentPage.coerceIn(0, styles.lastIndex)]
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            Modifier.fillMaxSize().background(TagColors.Black.copy(alpha = 0.97f))
                .statusBarsPadding().navigationBarsPadding().padding(vertical = 20.dp)
        ) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text(
                    "Share as",
                    style = TextStyle(
                        fontFamily = TagFonts.display, fontWeight = FontWeight.Black, fontSize = 40.sp, lineHeightStyle = TagLines, lineHeight = 44.sp,
                        letterSpacing = (-1).sp, color = TagColors.White, fontSynthesis = TagFonts.NoSynthesis
                    )
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Swipe to compare. The image is made when you share.",
                    style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = TagColors.Outline)
                )
            }
            Spacer(Modifier.height(16.dp))
            androidx.compose.foundation.pager.HorizontalPager(
                state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 44.dp),
                pageSpacing = 14.dp
            ) { page ->
                val st = styles[page]
                val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, st) {
                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { preview(st) }?.asImageBitmap()
                }
                val shape = RoundedCornerShape(20.dp)
                Box(
                    Modifier.fillMaxSize().padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier.aspectRatio(1080f / 1350f).clip(shape).background(TagColors.Surface)
                            .border(if (st == chosen) 3.dp else 1.dp, if (st == chosen) TagColors.Lime else TagColors.Outline.copy(alpha = 0.4f), shape)
                            .clickable { scope.launch { pager.animateScrollToPage(page) } }
                    ) {
                        bmp?.let {
                            androidx.compose.foundation.Image(
                                it, st.label, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                styles.forEachIndexed { i, st ->
                    FormChoice(st.label, chosen == st, { view.tick(Tick.Detent); scope.launch { pager.animateScrollToPage(i) } })
                    if (i < styles.lastIndex) Spacer(Modifier.width(8.dp))
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(CircleShape).border(2.dp, TagColors.Outline, CircleShape).clickable { onDismiss() }
                        .padding(horizontal = 22.dp, vertical = 14.dp)
                ) {
                    Text("Cancel", style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.White))
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.weight(1f).clip(CircleShape).background(TagColors.Lime).clickable { view.tick(Tick.Confirm); onShare(chosen) }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Share " + chosen.label,
                        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.OnLime)
                    )
                }
            }
        }
    }
}

private fun sourcesOf(context: android.content.Context, sessions: List<Session>): List<Pair<String, Int>> {
    val pm = context.packageManager
    return sessions.groupingBy { it.pkg }.eachCount().toList()
        .sortedByDescending { it.second }
        .take(5)
        .map { (pkg, n) ->
            val label = runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }
                .getOrDefault(pkg.substringAfterLast('.'))
            label to n
        }
}

@Composable
private fun DayChips(selected: Set<Int>, today: Int, order: List<Int>, onToggle: (Int) -> Unit) {
    val view = LocalView.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        order.forEach { i ->
            val label = DayLabels[i]
            val on = i in selected
            val scale by animateFloatAsState(
                if (on) 1f else 0.94f,
                TagMotion.fastSpatial(), label = "chip"
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(42.dp)
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .clip(CircleShape)
                        .background(if (on) TagColors.Lime else TagColors.Black)
                        .border(2.dp, if (on) TagColors.Lime else TagColors.Outline, CircleShape)
                        .clickable {
                            view.tick(if (on) Tick.Off else Tick.On)
                            onToggle(i)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = TextStyle(
                            fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            color = if (on) TagColors.OnLime else TagColors.White
                        )
                    )
                }
                Spacer(Modifier.height(5.dp))
                Box(
                    Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(if (i == today) TagColors.Lime else Color.Transparent)
                )
            }
        }
    }
}

@Composable
private fun HourChart(values: IntArray, nowHour: Int?, dashFuture: Boolean, modifier: Modifier) {
    val view = LocalView.current
    val measurer = rememberTextMeasurer()
    val anim = remember { List(24) { Animatable(0f) } }
    var scrub by remember { mutableIntStateOf(-1) }

    LaunchedEffect(values.toList()) {
        anim.forEachIndexed { i, a ->
            launch { a.animateTo(values[i].toFloat(), spring(dampingRatio = 0.75f, stiffness = 180f)) }
        }
    }

    Canvas(
        modifier
            .pointerInput(Unit) {
                fun hourAt(x: Float): Int {
                    val padL = 12.dp.toPx()
                    val cw = size.width - padL - 12.dp.toPx()
                    return ((x - padL) / cw * 24f).toInt().coerceIn(0, 23)
                }
                detectDragGestures(
                    onDragStart = { scrub = hourAt(it.x); view.tick(Tick.Detent) },
                    onDragEnd = { scrub = -1 },
                    onDragCancel = { scrub = -1 },
                    onDrag = { change, _ ->
                        change.consume()
                        val h = hourAt(change.position.x)
                        if (h != scrub) { scrub = h; view.tick(Tick.Detent) }
                    }
                )
            }
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        val padL = 12.dp.toPx()
        val padR = 12.dp.toPx()
        val top = 64.dp.toPx()
        val bottom = size.height - 30.dp.toPx()
        val cw = size.width - padL - padR
        val ch = bottom - top
        val vals = FloatArray(24) { anim[it].value }
        val maxV = max(1f, vals.max())

        fun px(h: Float) = padL + (h + 0.5f) / 24f * cw
        fun py(v: Float) = bottom - (v / maxV) * ch * 0.9f
        val accent = TagColors.Lime
        val labelStyle = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 11.sp, color = TagColors.Outline)

        for (t in 0..24 step 4) {
            val x = padL + t / 24f * cw
            drawLine(TagColors.White.copy(alpha = 0.28f), Offset(x, top - 8.dp.toPx()), Offset(x, bottom), 1.5.dp.toPx())
            if (t < 24) {
                val text = measurer.measure("%02d:00".format(t), labelStyle)
                drawText(text, topLeft = Offset(x - text.size.width / 2f, bottom + 8.dp.toPx()))
            }
        }

        if (nowHour != null) {
            val l = padL + nowHour / 24f * cw
            val r = l + cw / 24f
            drawRect(accent.copy(alpha = 0.12f), Offset(l, top - 8.dp.toPx()), androidx.compose.ui.geometry.Size(r - l, bottom - top + 8.dp.toPx()))
            clipRect(l, top - 8.dp.toPx(), r, bottom) {
                var x = l - (bottom - top)
                while (x < r) {
                    drawLine(accent, Offset(x, bottom), Offset(x + (bottom - top), top - 8.dp.toPx()), 1.5.dp.toPx())
                    x += 6.dp.toPx()
                }
            }
        }

        val pts = List(24) { Offset(px(it.toFloat()), py(vals[it])) }
        val path = Path().apply {
            moveTo(pts[0].x, pts[0].y)
            for (i in 0 until 23) {
                val p0 = pts[max(i - 1, 0)]
                val p1 = pts[i]
                val p2 = pts[i + 1]
                val p3 = pts[min(i + 2, 23)]
                cubicTo(
                    p1.x + (p2.x - p0.x) / 6f, (p1.y + (p2.y - p0.y) / 6f).coerceIn(top, bottom),
                    p2.x - (p3.x - p1.x) / 6f, (p2.y - (p3.y - p1.y) / 6f).coerceIn(top, bottom),
                    p2.x, p2.y
                )
            }
        }
        val splitX = if (dashFuture && nowHour != null) padL + (nowHour + 1) / 24f * cw else size.width
        clipRect(0f, 0f, splitX, size.height) {
            drawPath(path, TagColors.White, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (splitX < size.width) {
            clipRect(splitX, 0f, size.width, size.height) {
                drawPath(
                    path, accent,
                    style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 12f)))
                )
            }
        }

        val focus = if (scrub >= 0) scrub else vals.indices.maxByOrNull { vals[it] } ?: 0
        val focusValue = vals[focus]
        if (scrub >= 0 || focusValue > 0.5f) {
            val fx = px(focus.toFloat())
            val fy = py(focusValue)
            if (scrub >= 0) {
                drawLine(TagColors.White, Offset(fx, top - 8.dp.toPx()), Offset(fx, bottom), 2.dp.toPx())
            } else {
                drawLine(
                    TagColors.White.copy(alpha = 0.7f), Offset(fx, fy), Offset(fx, top - 6.dp.toPx()), 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                )
            }
            drawCircle(TagColors.Black, 7.dp.toPx(), Offset(fx, fy))
            drawCircle(if (scrub >= 0) TagColors.White else accent, 5.dp.toPx(), Offset(fx, fy))

            val label = measurer.measure(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontSize = 30.sp, fontWeight = FontWeight.Medium)) { append(focusValue.toInt().toString()) }
                    withStyle(SpanStyle(fontSize = 11.sp)) { append(if (scrub >= 0) "  ${"%02d:00".format(scrub)}" else "  peak") }
                },
                TextStyle(fontFamily = Montserrat, color = TagColors.White)
            )
            val lx = (fx - label.size.width / 2f).coerceIn(0f, size.width - label.size.width)
            drawText(label, topLeft = Offset(lx, 0f))
        }
    }
}

@Composable
private fun StatTile(
    caption: String, value: String, sub: String?, shape: Shape, modifier: Modifier,
    height: androidx.compose.ui.unit.Dp = 92.dp,      // fixed, so every tile of a size is the same whatever it holds
    lime: Boolean = false, valueSize: androidx.compose.ui.unit.TextUnit = 28.sp, hero: Boolean = false,
    foot: (@Composable () -> Unit)? = null, meter: Int? = null
) {
    val ink = if (lime) TagColors.OnLime else TagColors.White
    val dim = if (lime) TagColors.OnLime.copy(alpha = 0.7f) else TagColors.Outline
    val accent = if (lime) TagColors.OnLime else TagColors.AccentText
    Box(modifier.height(height).clip(shape).background(if (lime) TagColors.Lime else TagColors.Surface)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            val capStyle = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.sp, color = dim)
            val subStyle = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Medium, fontSize = 10.sp, letterSpacing = 0.8.sp, color = accent)
            if (meter != null) {
                // The rate: caption and what it is of on one line, the figure, then a lime pill with a knob and a hatched rest.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(caption, style = capStyle)
                    Text(sub ?: " ", maxLines = 1, style = subStyle)
                }
                FitText(AnnotatedString(value), TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Black, fontSize = valueSize, color = ink))
                RatePill(meter, Modifier.fillMaxWidth().height(30.dp))
            } else if (hero) {
                // The figure is made of little squares that gather and re-form as it changes, and it stands on its label.
                Text(caption, style = capStyle)
                Column {
                    BlockDigits(value, Modifier.fillMaxWidth(), ink)
                    Spacer(Modifier.height(10.dp))
                    Text(sub ?: " ", maxLines = 1, style = subStyle)
                }
            } else {
                Text(caption, style = capStyle)
                FitText(AnnotatedString(value), TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Black, fontSize = valueSize, color = ink))
                if (foot != null) foot() else Text(sub ?: " ", maxLines = 1, style = subStyle)
            }
        }
    }
}

/**
 * A rate as a lime pill that springs out to its length, with a round glass knob at the end carrying three dots. What is
 * left of the track is hatched, like the band on the hour chart.
 */
@Composable
private fun RatePill(percent: Int, modifier: Modifier) {
    val grow = remember { Animatable(0f) }
    LaunchedEffect(percent) { grow.animateTo(percent.coerceIn(0, 100) / 100f, spring(dampingRatio = 0.7f, stiffness = 140f)) }
    Canvas(modifier.clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val full = CornerRadius(h / 2f)
        val knobR = h / 2f + 3.dp.toPx()
        // The track: dark, with diagonal hatching.
        drawRoundRect(TagColors.Black, Offset.Zero, Size(w, h), full)
        clipPath(Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, full)) }) {
            var x = -h
            while (x < w) { drawLine(TagColors.Outline.copy(alpha = 0.4f), Offset(x, h), Offset(x + h, 0f), 1.5.dp.toPx()); x += 7.dp.toPx() }
            // The filled part, with room for the knob at its end.
            val end = (w * grow.value).coerceIn(h, w)
            drawRoundRect(TagColors.Lime, Offset.Zero, Size(end, h), full)
        }
        val kx = (w * grow.value).coerceIn(knobR, w - knobR)
        val c = Offset(kx - 3.dp.toPx(), h / 2f)
        drawCircle(TagColors.White.copy(alpha = 0.92f), knobR, c)
        drawCircle(TagColors.Black.copy(alpha = 0.18f), knobR, c, style = Stroke(1.dp.toPx()))
        for (i in -1..1) drawCircle(TagColors.Black.copy(alpha = 0.7f), 1.8.dp.toPx(), Offset(c.x + i * 5.5.dp.toPx(), c.y))
    }
}

/** The last seven days, today last: a filled square for each day with an interception. */
@Composable
private fun WeekDots(days: List<Boolean>) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        days.forEach { on ->
            Box(Modifier.size(9.dp).clip(RoundedCornerShape(2.5.dp)).background(if (on) TagColors.AccentText else TagColors.Outline.copy(alpha = 0.3f)))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    TagSectionLabel(text, Modifier.padding(top = 8.dp))
}

@Composable
private fun Heatmap(grid: Array<IntArray>, selected: Set<Int>, order: List<Int>, modifier: Modifier, onDay: (Int) -> Unit) {
    val measurer = rememberTextMeasurer()
    val maxV = max(1, grid.maxOf { row -> row.max() })
    BoxWithConstraints(modifier) {
        val gap = 3.dp
        val labelW = 26.dp
        val cell = (maxWidth - labelW - gap * 23) / 24
        val height = (cell + gap) * 7 + 22.dp
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(height)
                .pointerInput(cell) {
                    detectTapGestures { o ->
                        val row = (o.y / (cell + gap).toPx()).toInt()
                        if (row in 0..6) onDay(order[row])
                    }
                }
        ) {
            val g = gap.toPx()
            val lw = labelW.toPx()
            val c = cell.toPx()
            val accent = TagColors.patch(1)
            val label = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 10.sp, color = TagColors.Outline)
            for (r in 0 until 7) {
                val day = order[r]
                val y = r * (c + g)
                val t = measurer.measure(DayLabels[day], label)
                drawText(t, topLeft = Offset(0f, y + (c - t.size.height) / 2f))
                for (h in 0 until 24) {
                    val v = grid[day][h]
                    val intensity = if (v == 0) 0f else (v / maxV.toFloat()).coerceIn(0f, 1f)
                    val base = 0.09f + 0.91f * Math.pow(intensity.toDouble(), 0.7).toFloat()
                    val alpha = if (day in selected) base else base * 0.4f
                    drawRoundRect(
                        color = if (v == 0) TagColors.White.copy(alpha = if (day in selected) 0.10f else 0.05f) else accent.copy(alpha = alpha),
                        topLeft = Offset(lw + h * (c + g), y),
                        size = androidx.compose.ui.geometry.Size(c, c),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
                    )
                }
            }
            for (h in listOf(0, 6, 12, 18)) {
                val t = measurer.measure("%02d".format(h), label)
                drawText(t, topLeft = Offset(lw + h * (c + g), 7 * (c + g) + 4.dp.toPx()))
            }
        }
    }
}

@Composable
private fun TimeOfDay(values: IntArray) {
    val buckets = listOf("NIGHT" to 0..5, "MORNING" to 6..11, "AFTERNOON" to 12..17, "EVENING" to 18..23)
    val counts = buckets.map { (_, range) -> range.sumOf { values[it] } }
    val total = counts.sum()
    if (total == 0) {
        Text(
            "No activity on these days yet.",
            style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = TagColors.Outline)
        )
        return
    }
    val alphas = listOf(0.35f, 0.6f, 1f, 0.8f)
    val visible = counts.indices.filter { counts[it] > 0 }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(38.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            visible.forEachIndexed { i, idx ->
                val big = CornerSize(14.dp)
                val small = CornerSize(4.dp)
                val shape = RoundedCornerShape(
                    topStart = if (i == 0) big else small, bottomStart = if (i == 0) big else small,
                    topEnd = if (i == visible.lastIndex) big else small, bottomEnd = if (i == visible.lastIndex) big else small
                )
                Box(
                    Modifier
                        .weight(counts[idx].toFloat())
                        .fillMaxHeight()
                        .clip(shape)
                        .background(TagColors.series(idx, alphas[idx]))
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            buckets.forEachIndexed { i, (name, _) ->
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(TagColors.series(i, alphas[i])))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            name,
                            style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 0.8.sp, color = TagColors.Outline)
                        )
                    }
                    Text(
                        "${counts[i] * 100 / total}%",
                        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Black, fontSize = 18.sp, color = TagColors.White)
                    )
                }
            }
        }
    }
}

/**
 * What the interceptions were, as a ring of rounded segments: the top four types and the rest together. The segments
 * spring out when it opens; tap one, or its row, and it swells and the others dim while the middle names it.
 */
@Composable
private fun ByType(sessions: List<Session>) {
    val view = LocalView.current
    val rows = remember(sessions) {
        val all = sessions.groupingBy { it.path }.eachCount().toList().sortedByDescending { it.second }
        val top = all.take(4).map { (path, n) ->
            path.replace('_', ' ').replace('-', ' ').replaceFirstChar { it.uppercase() } to n
        }
        val rest = all.drop(4).sumOf { it.second }
        if (rest > 0) top + ("Other" to rest) else top
    }
    if (rows.isEmpty()) return
    val total = rows.sumOf { it.second }
    val palette = listOf(TagColors.Lime, TagColors.White, TagColors.Outline, TagColors.Dim, TagColors.Dim.copy(alpha = 0.55f))
    var selected by remember(rows) { mutableIntStateOf(-1) }
    val reveal = remember(rows.size) { List(rows.size) { Animatable(0f) } }
    val pick = remember(rows.size) { List(rows.size) { Animatable(0f) } }
    LaunchedEffect(rows) {
        reveal.forEachIndexed { i, a -> launch { delay(i * 70L); a.animateTo(1f, spring(dampingRatio = 0.7f, stiffness = 90f)) } }
    }
    LaunchedEffect(selected) {
        pick.forEachIndexed { i, a -> launch { a.animateTo(if (i == selected) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 280f)) } }
    }
    fun choose(i: Int) { selected = if (selected == i) -1 else i; view.tick(Tick.Detent) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("BY TYPE")
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(TagColors.Surface).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(Modifier.size(148.dp), contentAlignment = Alignment.Center) {
                Canvas(
                    Modifier.fillMaxSize().pointerInput(rows) {
                        detectTapGestures { p ->
                            val c = Offset(size.width / 2f, size.height / 2f)
                            val dx = p.x - c.x
                            val dy = p.y - c.y
                            val dist = kotlin.math.hypot(dx, dy)
                            val ring = size.width / 2f - 14.dp.toPx()
                            if (dist < ring - 26.dp.toPx() || dist > ring + 26.dp.toPx()) { if (selected != -1) choose(selected); return@detectTapGestures }
                            var deg = Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat() + 90f
                            if (deg < 0f) deg += 360f
                            var from = 0f
                            rows.forEachIndexed { i, r ->
                                val sweep = r.second / total.toFloat() * 360f
                                if (deg >= from && deg < from + sweep) choose(i)
                                from += sweep
                            }
                        }
                    }
                ) {
                    val base = 15.dp.toPx()
                    val radius = size.width / 2f - 14.dp.toPx()
                    val anySel = pick.maxOf { it.value }
                    var start = -90f
                    rows.forEachIndexed { i, r ->
                        val share = r.second / total.toFloat() * 360f
                        val sel = pick[i].value
                        val stroke = base + 6.dp.toPx() * sel
                        val rad = radius + 3.dp.toPx() * sel
                        val color = palette[i % palette.size].copy(alpha = 1f - 0.6f * anySel * (1f - sel))
                        if (rows.size == 1) {
                            drawArc(color, -90f, 360f * reveal[i].value, false, Offset(size.width / 2f - rad, size.height / 2f - rad), Size(rad * 2, rad * 2), style = Stroke(stroke))
                        } else {
                            // A round cap pokes out half the stroke past each end; trim that and a hair more for the gap.
                            val trim = Math.toDegrees((stroke / 2f / rad).toDouble()).toFloat() + 2.5f
                            val sweep = max(0.1f, share - 2f * trim) * reveal[i].value
                            drawArc(
                                color, start + trim, sweep, false,
                                Offset(size.width / 2f - rad, size.height / 2f - rad), Size(rad * 2, rad * 2),
                                style = Stroke(stroke, cap = StrokeCap.Round)
                            )
                        }
                        start += share
                    }
                }
                androidx.compose.animation.Crossfade(selected, label = "typeCentre") { i ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val n = if (i in rows.indices) rows[i].second else total
                        Text(
                            n.toString(),
                            style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Black, fontSize = 26.sp, color = TagColors.White)
                        )
                        Text(
                            if (i in rows.indices) "${(rows[i].second * 100f / total).roundToInt()}%" else "TOTAL",
                            style = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.sp, color = TagColors.Outline)
                        )
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                rows.forEachIndexed { i, (name, n) ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).clickable { choose(i) },
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(palette[i % palette.size]))
                        Text(
                            name, maxLines = 1, modifier = Modifier.weight(1f),
                            style = TextStyle(fontFamily = Montserrat, fontWeight = if (i == selected) FontWeight.Bold else FontWeight.Medium, fontSize = 14.sp, color = TagColors.White)
                        )
                        Text(n.toString(), style = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TagColors.Outline))
                    }
                }
            }
        }
    }
}

@Composable
private fun Sources(rows: List<Pair<String, Int>>) {
    if (rows.isEmpty()) {
        Text(
            "Nothing logged on these days yet. Promotions show up here as they happen.",
            style = TextStyle(
                fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 14.sp,
                lineHeightStyle = TagLines, lineHeight = 20.sp, color = TagColors.Outline
            )
        )
        return
    }
    val maxN = rows.maxOf { it.second }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("TOP SOURCES")
        Text(
            "One notification is one interception, however many times it updates.",
            style = TextStyle(
                fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 12.sp,
                lineHeightStyle = TagLines, lineHeight = 16.sp, color = TagColors.Outline
            )
        )
        rows.forEachIndexed { rank, (label, n) ->
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        label, maxLines = 1, modifier = Modifier.weight(1f),
                        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = TagColors.White)
                    )
                    Text(
                        n.toString(),
                        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.White)
                    )
                }
                Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth(n / maxN.toFloat()).height(4.dp).clip(CircleShape).background(TagColors.patch(rank)))
            }
        }
    }
}
