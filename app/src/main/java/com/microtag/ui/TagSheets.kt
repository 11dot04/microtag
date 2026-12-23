package com.microtag.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Our own bottom sheet. The stock ModalBottomSheet lifts off the bottom edge when its list is
 * scrolled, which lets the dashboard show through under it. This one is bolted to the bottom,
 * its black runs under the gesture bar, and only the handle drags it away.
 */
@Composable
private fun TagSheet(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var shown by remember { mutableStateOf(false) }
    val drag = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown = true }

    fun close() {
        if (!shown) return
        shown = false
        scope.launch { delay(230); onDismiss() }
    }

    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.isNavigationBarContrastEnforced = false
        }
        val scrim by animateFloatAsState(if (shown) 0.6f else 0f, TagMotion.fastEffects(), label = "scrim")
        val noRipple = remember { MutableInteractionSource() }
        val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.88f
        val threshold = with(density) { 110.dp.toPx() }
        // Floats a little off the edges, rounded all round, with a chamfered notch bitten out of the bottom edge where the
        // gesture bar lives: the same language as the Inspect cards' chamfers and notches.
        // The notch is for the gesture bar. With three-button navigation the buttons fill that edge, so the bottom stays flat.
        val gestureNav = androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(density) < with(density) { 36.dp.toPx() }
        val topShape = remember(gestureNav) { SheetShape(top = 36.dp, bottom = 30.dp, notchWidth = 112.dp, notchDepth = if (gestureNav) 16.dp else 0.dp) }

        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = scrim))
                .clickable(interactionSource = noRipple, indication = null) { close() }
        ) {
            AnimatedVisibility(
                visible = shown,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(TagMotion.spatial()) { it },
                exit = slideOutVertically(TagMotion.fastEffects()) { it }
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .padding(bottom = 8.dp)
                        .heightIn(max = maxHeight)
                        .offset { IntOffset(0, drag.value.roundToInt()) }
                        .clip(topShape)
                        .background(TagColors.Black)
                        .border(2.dp, TagColors.Outline, topShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                ) {
                    // Handle: the only draggable part, so the list below scrolls freely.
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .draggable(
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState { d ->
                                    scope.launch { drag.snapTo((drag.value + d).coerceAtLeast(0f)) }
                                },
                                onDragStopped = { velocity ->
                                    if (drag.value > threshold || velocity > 1800f) close()
                                    else scope.launch { drag.animateTo(0f, spring(dampingRatio = 0.7f)) }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier
                                .size(width = 44.dp, height = 5.dp)
                                .clip(CircleShape)
                                .background(TagColors.Outline)
                        )
                    }
                    Column(
                        Modifier
                            .weight(1f, fill = false)
                            .padding(horizontal = 24.dp)
                            .navigationBarsPadding()
                            .padding(bottom = 16.dp)
                    ) {
                        TagLabel(title, subtitle, TagColors.White, size = 26.sp)
                        Spacer(Modifier.height(18.dp))
                        content()
                    }
                }
            }
        }
    }
}

@Composable
private fun TagChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (selected) TagColors.Lime else TagColors.Black)
            .border(2.dp, if (selected) TagColors.Lime else TagColors.Outline, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp)
    ) {
        Text(
            text,
            style = TextStyle(
                fontFamily = Montserrat,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = if (selected) TagColors.OnLime else TagColors.White
            )
        )
    }
}

// ==========================================================
// STREAKS: which apps to watch
// ==========================================================

private class AppEntry(val label: String, val pkg: String, val icon: ImageBitmap)

@Composable
private fun rememberLaunchableApps(): State<List<AppEntry>> {
    val ctx = LocalContext.current
    return produceState<List<AppEntry>>(emptyList()) {
        value = withContext(Dispatchers.Default) {
            val pm = ctx.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))
                .filter { it.activityInfo.packageName != ctx.packageName }
                .map {
                    AppEntry(
                        label = it.loadLabel(pm).toString(),
                        pkg = it.activityInfo.packageName,
                        icon = it.loadIcon(pm).toBitmap(96, 96).asImageBitmap()
                    )
                }
                .distinctBy { it.pkg }
                .sortedBy { it.label.lowercase() }
        }
    }
}

@Composable
fun StreaksSheet(settings: TagSettings, onDismiss: () -> Unit) {
    val apps by rememberLaunchableApps()
    var selected by remember { mutableStateOf(settings.streakApps) }
    var showStatus by remember { mutableStateOf(false) }

    val context = LocalContext.current
    var access by remember { mutableStateOf(com.microtag.streaks.UsageSessions.hasAccess(context)) }
    // Back from the system's Usage Access page: pick up the answer, and start or stop the evening check.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        access = com.microtag.streaks.UsageSessions.hasAccess(context)
        com.microtag.streaks.StreakNudgeJob.sync(context)
    }

    TagSheet("Streaks", "pick the apps to watch", onDismiss) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 4.dp).clip(RoundedCornerShape(18.dp)).border(1.dp, TagColors.Outline, RoundedCornerShape(18.dp)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Know when today is done", style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TagColors.White))
                Text(
                    if (access) "TAG learns how long each app has to be open to finish a streak, and says so in the evening when today is not done."
                    else "Allow usage access and TAG learns how long each app has to be open to finish a streak. Only the times these apps were open are read, and nothing leaves the phone.",
                    modifier = Modifier.padding(top = 3.dp),
                    style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 17.sp, color = TagColors.White.copy(alpha = 0.7f))
                )
            }
            TagChip(if (access) "On" else "Allow", access) {
                runCatching { context.startActivity(com.microtag.streaks.UsageSessions.settingsIntent(context)) }
            }
        }
        if (selected.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "See what TAG has recorded for your apps", modifier = Modifier.weight(1f).padding(end = 12.dp),
                    style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = TagColors.White.copy(alpha = 0.7f))
                )
                TagChip("Status", false) { showStatus = true }
            }
        }
        if (apps.isEmpty()) {
            Text(
                "Loading your apps",
                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Light, fontSize = 15.sp, color = TagColors.Outline)
            )
        }
        Box(Modifier.weight(1f, fill = false)) {
        LazyColumn(
            Modifier,
            contentPadding = PaddingValues(top = 20.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(apps, key = { it.pkg }) { app ->
                val on = app.pkg in selected
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        bitmap = app.icon,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Text(
                        app.label,
                        modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                        maxLines = 1,
                        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = TagColors.White)
                    )
                    TagSwitch(checked = on, onChange = { v ->
                        selected = if (v) selected + app.pkg else selected - app.pkg
                        settings.streakApps = selected
                    })
                }
            }
        }
        SheetFade(Modifier.align(Alignment.TopCenter), top = true)
        SheetFade(Modifier.align(Alignment.BottomCenter), top = false)
        }
    }
    if (showStatus) StreakStatusSheet(apps, selected, access) { showStatus = false }
}

/** What TAG has recorded for each streak app: the streak, today's sessions, what it has learned, and a way to start over. */
@Composable
private fun StreakStatusSheet(apps: List<AppEntry>, picked: Set<String>, access: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val now = remember(tick) { System.currentTimeMillis() }
    val clock = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    fun dur(ms: Long): String = when {
        ms < 60_000L -> "${ms / 1000}s"
        else -> "${ms / 60_000}m ${(ms % 60_000) / 1000}s"
    }
    val body = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 19.sp, color = TagColors.White.copy(alpha = 0.8f))
    TagSheet("Streak status", if (access) "what TAG has recorded" else "usage access is off", onDismiss) {
        Box(Modifier.weight(1f, fill = false)) {
            LazyColumn(contentPadding = PaddingValues(top = 16.dp, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(apps.filter { it.pkg in picked }, key = { it.pkg }) { app ->
                    val r = remember(app.pkg, tick, access) { com.microtag.streaks.StreakStore.report(context, app.pkg, now) }
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).border(1.dp, TagColors.Outline, RoundedCornerShape(18.dp)).padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)))
                            Text(app.label, modifier = Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1,
                                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TagColors.White))
                            Text(
                                when { r.done -> "DONE TODAY"; r.alive -> "NOT YET"; else -> "NO STREAK" },
                                style = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.sp,
                                    color = if (r.done) TagColors.Lime else TagColors.Outline)
                            )
                        }
                        Text(
                            if (r.streak != null) "Streak ${r.streak} days, best ${r.best}. " + (if (r.countedByApp) "The app counted today." else "The app has not counted today.")
                            else "No streak notification seen yet from this app.",
                            style = body, modifier = Modifier.padding(top = 6.dp)
                        )
                        if (access) {
                            Text(
                                "Counts as done after ${dur(r.thresholdMs)} open" +
                                    (if (r.samples > 0) ", learned from ${r.samples} ${if (r.samples == 1) "day" else "days"}" else " (the starting guess, nothing learned yet)") +
                                    (if (r.floorMs > 0) ". Raised after a false alarm." else "."),
                                style = body
                            )
                            Text(
                                if (r.sessionsToday.isEmpty()) "Not opened since the day began."
                                else "Opened today: " + r.sessionsToday.joinToString(", ") { "${clock.format(java.util.Date(it.startMs))} for ${dur(it.length)}" } + ".",
                                style = body
                            )
                            if (r.confirmed) Text("Confirmed by the app or by you.", style = body)
                            if (r.nudged) Text("TAG reminded you this evening.", style = body)
                            Row(Modifier.padding(top = 8.dp)) {
                                TagChip("Forget what it learned", false) {
                                    com.microtag.streaks.StreakStore.forget(context, app.pkg); tick++
                                }
                            }
                        } else {
                            Text("Allow usage access in the Streaks sheet to record session times.", style = body)
                        }
                    }
                }
            }
            SheetFade(Modifier.align(Alignment.TopCenter), top = true)
            SheetFade(Modifier.align(Alignment.BottomCenter), top = false)
        }
    }
}

/** A list in a sheet fades into the sheet at both ends instead of being cut off. The top fade is shorter, since the list starts just below it. */
@Composable
internal fun SheetFade(modifier: Modifier = Modifier, top: Boolean) {
    Box(
        modifier.fillMaxWidth().height(if (top) 24.dp else 48.dp)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    if (top) listOf(TagColors.Black, Color.Transparent) else listOf(Color.Transparent, TagColors.Black)
                )
            )
    )
}

// ==========================================================
// CALENDAR: lead time and which calendars count
// ==========================================================

private class CalEntry(val id: String, val name: String, val account: String, val color: Int)

private fun loadCalendars(ctx: Context): List<CalEntry> = try {
    ctx.contentResolver.query(
        CalendarContract.Calendars.CONTENT_URI,
        arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_COLOR
        ),
        null, null,
        "${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC"
    )?.use { c ->
        buildList {
            while (c.moveToNext()) {
                add(CalEntry(c.getString(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getInt(3)))
            }
        }
    } ?: emptyList()
} catch (_: SecurityException) {
    emptyList()
}

private val LeadTimes = listOf(5, 10, 15, 30)

fun hasCalendarPermission(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

@Composable
fun CalendarSheet(settings: TagSettings, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(hasCalendarPermission(ctx)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    // Longer lead times were dropped; a saved 1h or 2h counts as the longest one left.
    var lead by remember { mutableIntStateOf(settings.calendarLeadMin.takeIf { it in LeadTimes } ?: LeadTimes.last()) }
    var excluded by remember { mutableStateOf(settings.calendarExcluded) }
    val calendars by produceState(emptyList<CalEntry>(), granted) {
        value = if (granted) withContext(Dispatchers.IO) { loadCalendars(ctx) } else emptyList()
    }

    TagSheet("Countdown", "starts before each event", onDismiss) {
        // Four short choices side by side: a connected button group, so the picked one reads as part of the row.
        TagSegments(LeadTimes.map { intervalLabel(it) }, LeadTimes.indexOf(lead), { lead = LeadTimes[it]; settings.calendarLeadMin = lead })
        Spacer(Modifier.height(20.dp))
        if (!granted) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(TagColors.Lime)
                    .clickable { permission.launch(Manifest.permission.READ_CALENDAR) }
                    .padding(horizontal = 22.dp, vertical = 14.dp)
            ) {
                TagLabel("Allow calendar access", color = TagColors.OnLime, size = 15.sp)
            }
        } else {
            Text(
                "${calendars.count { it.id !in excluded }} OF ${calendars.size} CALENDARS",
                style = TextStyle(fontFamily = TagFonts.data, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 1.2.sp, color = TagColors.Dim)
            )
            Spacer(Modifier.height(10.dp))
            // The list fades into the sheet at the foot, so it never ends on a hard cut.
            Box(Modifier.weight(1f, fill = false)) {
            LazyColumn(
                Modifier,
                contentPadding = PaddingValues(top = 20.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // A stacked group like the Settings rows: big corners outside, tight where they meet, and a switched-on
                // calendar rounds its inner corners out.
                itemsIndexed(calendars, key = { _, c -> c.id }) { index, cal ->
                    val on = cal.id !in excluded
                    val onP by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, TagMotion.spatial(), label = "calOn")
                    val big = 22.dp
                    val small = 6.dp + (big - 6.dp) * onP
                    val top = if (index == 0) big else small
                    val bottom = if (index == calendars.lastIndex) big else small
                    val rowShape = RoundedCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
                    Row(
                        Modifier.fillMaxWidth().clip(rowShape).background(TagColors.Surface).padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(14.dp).clip(CircleShape).background(Color(cal.color)))
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(
                                cal.name, maxLines = 1,
                                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = TagColors.White)
                            )
                            Text(
                                cal.account, maxLines = 1,
                                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Light, fontSize = 12.sp, color = TagColors.Outline)
                            )
                        }
                        TagSwitch(checked = cal.id !in excluded, onChange = { on ->
                            excluded = if (on) excluded - cal.id else excluded + cal.id
                            settings.calendarExcluded = excluded
                        })
                    }
                }
            }
            SheetFade(Modifier.align(Alignment.TopCenter), top = true)
            SheetFade(Modifier.align(Alignment.BottomCenter), top = false)
            }
        }
    }
}

// ==========================================================
// CITY: where the weather comes from, when it is not the device
// Placeholder until a weather API is in the project: whatever is typed is saved as the city. Once there is a
// geocoding / search source, results go in the empty list below and tapping one calls the same save.
// ==========================================================

@Composable
fun CitySheet(settings: TagSettings, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf(settings.weatherCity) }

    fun use(city: String) {
        settings.weatherCity = city.trim()
        settings.weatherAuto = city.isBlank()      // clearing the city returns to the device's location
        onDismiss()
    }

    TagSheet("City", "where to get the weather for", onDismiss) {
        androidx.compose.foundation.text.BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = TagColors.White),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(TagColors.Lime),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .border(2.dp, TagColors.Outline, CircleShape)
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                ) {
                    if (query.isEmpty()) {
                        Text(
                            "Search a city",
                            style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 17.sp, color = TagColors.Outline)
                        )
                    }
                    inner()
                }
            }
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "City search switches on once the weather service is connected. Until then, whatever you type is used as typed.",
            style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeightStyle = TagLines, lineHeight = 18.sp, color = TagColors.Outline)
        )
        Spacer(Modifier.height(16.dp))
        if (query.isNotBlank()) {
            TagChip("Use “${query.trim()}”", true) { use(query) }
            Spacer(Modifier.height(8.dp))
        }
        if (settings.weatherCity.isNotBlank()) {
            TagChip("Back to Auto", false) { use("") }
        }
        Spacer(Modifier.height(40.dp))
    }
}

/**
 * The sheet's outline: big rounded corners all round, and a centred notch in the bottom edge with 45 degree sides.
 * The notch is where the system gesture bar sits, so the bar reads as part of the sheet instead of floating over it.
 */
private class SheetShape(
    private val top: Dp, private val bottom: Dp, private val notchWidth: Dp, private val notchDepth: Dp
) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density
    ): androidx.compose.ui.graphics.Outline {
        val w = size.width
        val h = size.height
        val t = with(density) { top.toPx() }.coerceAtMost(h / 2f)
        val b = with(density) { bottom.toPx() }.coerceAtMost(h / 2f)
        val nw = with(density) { notchWidth.toPx() }
        val d = with(density) { notchDepth.toPx() }
        val cx = w / 2f
        fun arc(left: Float, topY: Float, r: Float, start: Float, p: androidx.compose.ui.graphics.Path) =
            p.arcTo(androidx.compose.ui.geometry.Rect(left, topY, left + 2 * r, topY + 2 * r), start, 90f, false)
        val p = androidx.compose.ui.graphics.Path().apply {
            moveTo(0f, t)
            arc(0f, 0f, t, 180f, this)                    // top left
            lineTo(w - t, 0f)
            arc(w - 2 * t, 0f, t, 270f, this)             // top right
            lineTo(w, h - b)
            arc(w - 2 * b, h - 2 * b, b, 0f, this)        // bottom right
            if (d <= 0.5f) {
                lineTo(cx - nw / 2f - d, h)               // flat bottom (button navigation)
            } else {
                // The notch: two 45° chamfers and a floor, with every corner rounded off.
                val k = minOf(with(density) { 9.dp.toPx() }, d * 0.6f)
                val pts = listOf(
                    cx + nw / 2f + d to h, cx + nw / 2f to h - d,
                    cx - nw / 2f to h - d, cx - nw / 2f - d to h
                )
                var prev = w - b to h
                for (i in pts.indices) {
                    val (px, py) = pts[i]
                    val (nx, ny) = if (i + 1 < pts.size) pts[i + 1] else (b to h)
                    val l1 = kotlin.math.hypot(prev.first - px, prev.second - py)
                    val l2 = kotlin.math.hypot(nx - px, ny - py)
                    lineTo(px + (prev.first - px) / l1 * k, py + (prev.second - py) / l1 * k)
                    quadraticBezierTo(px, py, px + (nx - px) / l2 * k, py + (ny - py) / l2 * k)
                    prev = px to py
                }
            }
            lineTo(b, h)
            arc(0f, h - 2 * b, b, 90f, this)              // bottom left
            close()
        }
        return androidx.compose.ui.graphics.Outline.Generic(p)
    }
}
