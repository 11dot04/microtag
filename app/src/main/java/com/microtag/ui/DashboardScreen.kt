package com.microtag.ui

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.em
import androidx.core.content.res.ResourcesCompat
import kotlin.math.roundToInt
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import com.microtag.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import com.microtag.core.MicrotagPrefs
import com.microtag.core.MicrotagReminder
import com.microtag.listener.BluetoothWatcher
import com.microtag.listener.MicrotagLogActivity
import com.microtag.listener.WeatherWatcher
import com.microtag.weather.Weather
import com.microtag.weather.WeatherCodes
import com.microtag.weather.WeatherEngine
import com.microtag.weather.WeatherFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ==========================================================
// STATE
// ==========================================================

/** One on/off tile backed by MicrotagPrefs. */
@Stable
class PrefToggle(private val prefs: MicrotagPrefs, private val key: String) {
    var on by mutableStateOf(prefs.isAppEnabled(key))
        private set

    fun set(value: Boolean) {
        on = value
        prefs.setAppEnabled(key, value)
    }

    fun toggle() = set(!on)
    val state: TileState get() = if (on) TileState.On else TileState.Off
}

@Composable
fun rememberToggle(prefs: MicrotagPrefs, key: String): PrefToggle = remember(key) { PrefToggle(prefs, key) }

private enum class DashSheet { Streaks, Calendar, City }

// ==========================================================
// DASHBOARD
// Grid: 4 columns. 1x1 and 2x2 are squares, 2x1 is two cells wide.
// Every tile is placed by (col, row). Frames sit in the gutter.
// ==========================================================

@Composable
fun DashboardScreen(
    prefs: MicrotagPrefs,
    onOpenInspect: () -> Unit,
    onOpenPin: () -> Unit = {},
    onOpenMoments: () -> Unit = {},
    onOpenRules: () -> Unit = {},
    onOpenMeds: () -> Unit = {},
    onOpenAi: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onBackdropChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val settings = remember { TagSettings(context) }
    var count by remember { mutableIntStateOf(prefs.interceptCount) }
    // Pick up interceptions as they happen, so the numeral rolls and the dot field ripples live.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1500)
            count = prefs.interceptCount
        }
    }

    val discord = rememberToggle(prefs, MicrotagPrefs.KEY_DISCORD)
    val strava = rememberToggle(prefs, MicrotagPrefs.KEY_STRAVA)
    val streaks = rememberToggle(prefs, TagKeys.STREAKS)
    val weather = rememberToggle(prefs, TagKeys.WEATHER)
    val upi = rememberToggle(prefs, TagKeys.UPI)
    val otp = rememberToggle(prefs, MicrotagPrefs.KEY_OTP)
    val print = rememberToggle(prefs, TagKeys.PRINT)
    val download = rememberToggle(prefs, MicrotagPrefs.KEY_DOWNLOADS)
    val upload = rememberToggle(prefs, TagKeys.UPLOADS)
    val clipboard = rememberToggle(prefs, MicrotagPrefs.KEY_CLIPBOARD)
    val calendar = rememberToggle(prefs, TagKeys.CALENDAR)
    val bluetooth = rememberToggle(prefs, TagKeys.BLUETOOTH)
    val sound = rememberToggle(prefs, TagKeys.SOUND_MODE)
    val songNext = rememberToggle(prefs, TagKeys.SONG_NEXT)
    val ambient = rememberToggle(prefs, TagKeys.AMBIENT_MUSIC)
    val proton = rememberToggle(prefs, MicrotagPrefs.KEY_PROTON)

    var paused by remember { mutableStateOf(settings.paused) }
    var pausedUntil by remember { mutableStateOf(settings.pausedUntil) }
    // Pausing dims the tile section with a scrim that runs edge to edge, so the group frames in the gutter dim too.
    val dimAlpha by animateFloatAsState(
        if (paused) 0.62f else 0f, TagMotion.effects(), label = "pausedDim"
    )
    var weatherOpen by remember { mutableStateOf(false) }
    var stravaOpen by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<DashSheet?>(null) }
    var weatherAuto by remember { mutableStateOf(settings.weatherAuto) }
    var weatherCity by remember { mutableStateOf(settings.weatherCity) }
    var weatherIdx by remember {
        mutableIntStateOf(WeatherSteps.indexOf(settings.weatherIntervalMin).coerceAtLeast(0))
    }
    var stravaMetric by remember { mutableStateOf(settings.stravaMetric) }
    var ringerModes by remember { mutableStateOf(settings.ringerModes) }
    val intervalLabels = remember { WeatherSteps.map(::intervalLabel) }

    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) calendar.set(true)
    }

    val bluetoothPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) bluetooth.set(true)
    }

    // Auto needs the phone's approximate location; without it the tile stays on the chosen city.
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) {
            WeatherEngine.setAuto(context)
            weatherAuto = true; settings.weatherAuto = true
            WeatherWatcher.refresh(context)
        }
    }
    // The live reading shown on the open tile. Fetched when it opens or the place changes (the engine rate-limits itself).
    var weatherNow by remember { mutableStateOf<Weather?>(WeatherEngine.cached(context)) }
    var weatherF by remember { mutableStateOf(false) }
    LaunchedEffect(weatherOpen, weatherAuto, weatherCity, sheet) {
        if (weatherOpen && sheet == null) {
            val r = withContext(Dispatchers.IO) { runCatching { WeatherEngine.refresh(context) }.getOrNull() }
            if (r is WeatherEngine.Result.Ok) { weatherNow = r.weather; weatherF = r.fahrenheit }
        }
    }
    // The chip follows the tile: switching it on or off, or changing how often, starts, stops or retimes it.
    var weatherFirst by remember { mutableStateOf(true) }
    LaunchedEffect(weather.on, weatherIdx) {
        if (weatherFirst) { weatherFirst = false; return@LaunchedEffect }
        delay(600)
        WeatherWatcher.refresh(context)
    }

    val perms = rememberPermissions()
    val scroll = rememberScrollState()
    // Arriving from a search result: scroll the tile into view once it has settled, ring it, then let go.
    LaunchedEffect(Unit) {
        if (SearchJump.tile == null) return@LaunchedEffect
        try {
            snapshotFlow { SearchJump.tileY }.first { it >= 0f }
            delay(450)
            val screenPx = context.resources.displayMetrics.heightPixels
            scroll.animateScrollTo((scroll.value + SearchJump.tileY - screenPx * 0.3f).toInt().coerceAtLeast(0))
            delay(2600)
        } finally { SearchJump.tile = null; SearchJump.tileY = -1f }
    }
    val hourly = remember(count) { todayHourCounts() }
    val togglePause: () -> Unit = {
        paused = !paused
        settings.paused = paused
        pausedUntil = 0L
        // Coming back on posts the same Live Update the old simulate button did.
        if (!paused) {
            MicrotagReminder.showCapsule(
                context = context,
                pillText = "TAG on",
                title = "TAG is back",
                content = "Interceptions resumed",
                notificationId = 9999,
                timeoutSeconds = 10,
                iconName = "ic_capsule_bolt"
            )
        }
    }

    // A timed pause ends by itself while this screen is open; the listener re-reads the setting on its own.
    LaunchedEffect(paused, pausedUntil) {
        if (paused && pausedUntil > 0L) {
            kotlinx.coroutines.delay((pausedUntil - System.currentTimeMillis()).coerceAtLeast(0L))
            if (settings.pausedUntil == pausedUntil) { paused = settings.paused; pausedUntil = settings.pausedUntil }
        }
    }
    val pauseFor: (Int) -> Unit = { minutes ->
        settings.pauseFor(minutes)
        paused = true
        pausedUntil = settings.pausedUntil
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(TagColors.Black)) {
        // The poster fills the screen except for a strip of tiles that peeks out below it.
        // Tall enough for the numeral and no taller: what is left of the screen goes to the tiles, which rise to fill it.
        val hug = monolithHugHeight(LocalContext.current, count, constraints.maxWidth.toFloat(), LocalDensity.current, WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
        val posterH = minOf(maxHeight - 150.dp, hug).coerceAtLeast(380.dp)
        val density = LocalDensity.current
        val view = LocalView.current
        val posterPx = with(density) { posterH.toPx() }
        // The poster is fully collapsed when its bottom edge sits exactly under the dock bar.
        val dockBarPx = with(density) { (WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 48.dp).toPx() }
        val collapse = (posterPx - dockBarPx).coerceAtLeast(1f)
        val posterVisible by remember { derivedStateOf { scroll.value < posterPx } }

        // Detent: never rest half-collapsed. Past 40% it settles collapsed, before that it bounces back open.
        //
        // This used to work once and then stop. A finger release ends the drag a beat before the fling
        // starts, so the settle animation could be interrupted by that fling (or by the next touch).
        // An interrupted animateScrollTo throws a CancellationException, and thrown inside collect it
        // silently ended this whole effect, so no later scroll was ever settled. Now the settle waits
        // for the fling to claim the scroll, and an interruption only ends that one animation.
        LaunchedEffect(collapse) {
            snapshotFlow { scroll.isScrollInProgress }.collect { scrolling ->
                if (scrolling) return@collect
                delay(80)
                if (scroll.isScrollInProgress) return@collect   // the fling took over; settle when it ends
                val v = scroll.value
                val end = collapse.toInt()
                if (v in 1 until end) {
                    view.tick(Tick.Detent)
                    try {
                        scroll.animateScrollTo(
                            if (v < collapse * 0.4f) 0 else end,
                            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                        )
                    } catch (e: CancellationException) {
                        // Interrupted by a new touch or fling: end this settle only. If the effect itself
                        // was cancelled (leaving the screen), this rethrows.
                        ensureActive()
                    }
                }
            }
        }

        // Status bar icons follow whatever is behind them. The poster is drawn on the palette's base, so
        // that is the palette's own light or dark at the top and after scrolling alike. (It used to ask for
        // dark icons whenever the Lime accent was bright, which made them vanish on the black poster.)
        val lightBackdrop = TagColors.IsLight
        LaunchedEffect(lightBackdrop) { onBackdropChange(lightBackdrop) }

      // No header band. As the poster docks, the content itself fades out under the status bar and the
      // numeral, so there is no solid strip and no edge where the header ends and the tiles begin.
      // Progressive blur under the docked numeral (Android 13+): the tiles get blurrier toward the top edge and keep
      // their colour. Older Androids get a short gradient fade.
      val blurShader = remember { ProgressiveBlur.newShader() }
      val blurMax = with(density) { 7.dp.toPx() }
      val blurBand = dockBarPx + with(density) { 28.dp.toPx() }
      val shortFadePx = with(density) { 24.dp.toPx() }
      // The foot: the same blur, mirrored, under the search bar and the floating buttons.
      val navPx = with(density) { WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx() }
      val footBand = navPx + with(density) { 150.dp.toPx() }
      Column(
          Modifier
              .fillMaxSize()
              .graphicsLayer {
                  compositingStrategy = CompositingStrategy.Offscreen
                  val p = (scroll.value / collapse).coerceIn(0f, 1f)
                  if (blurShader != null) ProgressiveBlur.apply(this, blurShader, dockBarPx * 0.55f, blurBand, blurMax, p, navPx, footBand, 1f)
              }
              .drawWithContent {
                  drawContent()
                  val p = (scroll.value / collapse).coerceIn(0f, 1f)
                  if (p > 0f && blurShader == null) {
                      val end = dockBarPx + shortFadePx
                      val hidden = Color.Black.copy(alpha = 1f - p)
                      drawRect(
                          Brush.verticalGradient(
                              colorStops = arrayOf(0f to hidden, (dockBarPx / end) to hidden, 1f to Color.Black),
                              startY = 0f, endY = end
                          ),
                          blendMode = BlendMode.DstIn
                      )
                  }
              }
              .verticalScroll(scroll)
      ) {
        MonolithPoster(
            height = posterH,
            count = count,
            hourly = hourly,
            paused = paused,
            perms = perms,
            onTogglePause = togglePause,
            pausedUntil = pausedUntil,
            onPauseFor = pauseFor,
            active = posterVisible
        )
        // Graphite's orange strip: a divider that is also a ticker. Other palettes have no highlight and skip it.
        InfoStrip()
        Box {
        Column(Modifier.padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(20.dp))

        // p glides 0 -> 1 as Weather opens. Everything below it follows the same number,
        // so the whole column moves as one piece instead of snapping.
        val p by animateFloatAsState(
            targetValue = if (weatherOpen) 1f else 0f,
            animationSpec = TagMotion.spatial(),
            label = "weatherOpen"
        )
        // Closed: Weather and Streaks are two 2x1 tiles stacked in the left column, beside Strava (2x2).
        // Open: Weather becomes 2x2, level with Strava. Streaks drops one row first, then stretches
        // to 4x1 across the whole row under both of them.
        val streakDrop = ease((p / 0.35f).coerceIn(0f, 1f))
        val streakSlide = ease(((p - 0.35f) / 0.30f).coerceIn(0f, 1f))
        val weatherGrow = ease(((p - 0.30f) / 0.70f).coerceIn(0f, 1f))
        val b = 4f + p + 0.4f   // first Micro Tags row, with room above it for the group's tab
        val b2 = b + 3f      // earbuds / sound mode
        val b3 = b2 + 2f     // music / VPN
        val hasMoments = remember { com.microtag.inspect.PillPrefs.attach(context); com.microtag.inspect.MomentsStore.any() }

        // Tones: 0 accent, 1 secondary, 2 tertiary. Neighbouring tiles never share one, so a palette with
        // three accents reads as a patchwork; a single-accent palette (Lime) looks exactly as before.
        TagGrid {
            // ---- rows 0-1: Discord + Inspect
            TileTone(0) { BigTile(Modifier.cell(0, 0, 2, 2), R.drawable.ic_discord, "Discord", "CALLS", discord) }
            InspectGroup(Modifier.cell(2, 0, 2, 2, outset = 6.dp), onOpenInspect)

            // ---- weather (top) / streaks (under it) / strava
            TileTone(2) {
                WeatherTile(
                    Modifier.cell(0f, 2f, 2f, 1f + weatherGrow),
                    // Pill when closed, settles to the standard tile radius as it opens.
                    RoundedCornerShape((100f + (26f - 100f) * weatherGrow).dp),
                    weather, weatherOpen, weatherIdx, intervalLabels,
                    auto = weatherAuto, city = weatherCity,
                    temp = weatherNow?.let { "${WeatherFormat.temp(it.tempC, weatherF)}°${if (weatherF) "F" else "C"}" } ?: "—°",
                    iconName = weatherNow?.let { WeatherCodes.icon(it.code, it.isDay, it.windKmh) },
                    onAuto = {
                        if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            WeatherEngine.setAuto(context)
                            weatherAuto = true; settings.weatherAuto = true
                            WeatherWatcher.refresh(context)
                        } else locationPermission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    },
                    onPickCity = { sheet = DashSheet.City },
                    onIndex = { weatherIdx = it; settings.weatherIntervalMin = WeatherSteps[it] },
                    onOpenChange = { weatherOpen = it }
                )
            }
            TileTone(0) {
                PillTile(
                    Modifier.cell(0f, 3f + streakDrop, 2f + 2f * streakSlide, 1f), null, "Streaks", null, streaks,
                    chevron = true, onChevron = { sheet = DashSheet.Streaks }
                )
            }
            TileTone(1) {
                StravaTile(
                    Modifier.cell(2, 2, 2, 2), strava, stravaOpen, { stravaOpen = !stravaOpen },
                    stravaMetric, { stravaMetric = it; settings.stravaMetric = it }
                )
            }

            // ---- Micro Tags: small, single-purpose chips
            // The band runs edge to edge: 20 dp of screen padding plus the 6 dp outset on each side.
            TagFrame("Micro Tags", TagColors.Outline, Modifier.cell(0f, b, 4f, 3f, outset = 6.dp), labelBias = 0.55f, bleed = 26.dp)
            TileTone(1) { MicroTile(Modifier.cell(0f, b, 2f, 1f), R.drawable.ic_upi_rupee, "UPI", "Credit", upi) }
            TileTone(1, always = true) { IconTile(Modifier.cell(2f, b), R.drawable.ic_download, download) }
            TileTone(1, always = true) { IconTile(Modifier.cell(3f, b), R.drawable.ic_upload, upload) }
            TileTone(2) { MicroTile(Modifier.cell(0f, b + 1f, 2f, 1f), R.drawable.ic_otp, "OTP", "2FA", otp) }
            TileTone(1) { MicroTile(Modifier.cell(2f, b + 1f, 2f, 1f), R.drawable.ic_print, "Print", "in\nProgress", print, inline = true) }
            TileTone(0) { MicroTile(Modifier.cell(0f, b + 2f, 2f, 1f), R.drawable.ic_clipboard, "Clipboard", "Context", clipboard) }
            TileTone(2) {
                PillTile(
                    Modifier.cell(2f, b + 2f, 2f, 1f), R.drawable.ic_calendar_countdown, "Events", null, calendar,
                    shape = TagShapes.Rect, chevron = true,
                    onToggle = {
                        if (!calendar.on && !hasCalendarPermission(context)) {
                            calendarPermission.launch(Manifest.permission.READ_CALENDAR)
                        } else calendar.toggle()
                    },
                    onChevron = { sheet = DashSheet.Calendar }
                )
            }

            // ---- earbuds + sound mode
            TileTone(1) {
                // Easter egg: on the Material You palette this tile morphs circle, cookie, gem each time it is pressed.
                val egg = rememberShapeEgg(TagColors.Id == "material")
                TagTile(
                    Modifier.cell(0f, b2, 2f, 2f), egg.shape, bluetooth.state,
                    onClick = {
                        egg.press()
                        if (!bluetooth.on && !BluetoothWatcher.hasPermission(context)) {
                            bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
                        } else bluetooth.toggle()
                    }
                ) { fg ->
                    TagIcon(R.drawable.ic_earbuds, fg, Modifier.align(Alignment.Center), 84.dp)
                }
            }
            TileTone(0) { PillTile(Modifier.cell(2f, b2, 2f, 1f), R.drawable.ic_sound, "Sound", "Mode", sound) }
            RingerSelector(
                Modifier.cell(2f, b2 + 1f, 2f, 1f), enabled = sound.on, modes = ringerModes,
                onChange = { ringerModes = it; settings.ringerModes = it }
            )

            // ---- music pair (one interlocked shape) + VPN
            TileTone(2) { MusicPair(Modifier.cell(0f, b3, 2f, 2f), songNext, ambient) }
            TileTone(1) { BigTile(Modifier.cell(2f, b3, 2f, 2f), R.drawable.ic_vpn, "ProtonVPN", "SESSIONS", proton) }

            // ---- Your own: Rules is the major feature, so it is the big tile. Pin and Meds stack beside it
            // in different shapes, AI runs the full width under them, Moments (once found) closes the column.
            val own = b3 + 2f
            TileTone(0) { NavBigTile(Modifier.cell(0f, own, 2f, 2f).containerBounds("screen-Rules", TagShapes.Big), "Rules", "BUILDER", onOpenRules) }
            TileTone(2) { NavTile(Modifier.cell(2f, own, 2f, 1f).containerBounds("screen-Ai", TagShapes.Pill), "AI", "Rule helper", onOpenAi) }
            TileTone(1) { NavTile(Modifier.cell(2f, own + 1f, 2f, 1f).containerBounds("screen-Meds", TagShapes.Pill), "Meds", "Reminders", onOpenMeds) }
            // Pin runs the full width. Once Moments has something to show, Pin narrows to 3 wide and Moments
            // takes the last square, so the row morphs instead of jumping.
            val momentsP by animateFloatAsState(if (hasMoments) 1f else 0f, TagMotion.spatial(), label = "momentsIn")
            TileTone(2) { PinTile(Modifier.cell(0f, own + 2f, 4f - momentsP, 1f).containerBounds("screen-Pin", TagShapes.Rect), onOpenPin) }
            if (momentsP > 0.01f) TileTone(1) {
                MomentsTile(Modifier.cell(4f - momentsP, own + 2f, momentsP, 1f).containerBounds("screen-Moments", TagShapes.Pill), onOpenMoments)
            }
            // A search result pointed at a tile: a lime ring round it, and its place so the page can scroll to it.
            SearchJump.tile?.let { key ->
                val hit: Pair<FloatArray, androidx.compose.ui.graphics.Shape>? = when (key) {
                    "Discord" -> floatArrayOf(0f, 0f, 2f, 2f) to TagShapes.Big
                    "Weather" -> floatArrayOf(0f, 2f, 2f, 1f) to TagShapes.Pill
                    "Streaks" -> floatArrayOf(0f, 3f + streakDrop, 2f + 2f * streakSlide, 1f) to TagShapes.Pill
                    "Strava" -> floatArrayOf(2f, 2f, 2f, 2f) to TagShapes.Big
                    "UPI" -> floatArrayOf(0f, b, 2f, 1f) to TagShapes.Rect
                    "Download" -> floatArrayOf(2f, b, 1f, 1f) to TagShapes.Rect
                    "Upload" -> floatArrayOf(3f, b, 1f, 1f) to TagShapes.Rect
                    "OTP" -> floatArrayOf(0f, b + 1f, 2f, 1f) to TagShapes.Rect
                    "Print" -> floatArrayOf(2f, b + 1f, 2f, 1f) to TagShapes.Rect
                    "Clipboard" -> floatArrayOf(0f, b + 2f, 2f, 1f) to TagShapes.Rect
                    "Events" -> floatArrayOf(2f, b + 2f, 2f, 1f) to TagShapes.Rect
                    "Earbuds" -> floatArrayOf(0f, b2, 2f, 2f) to TagShapes.Circle
                    "Sound" -> floatArrayOf(2f, b2, 2f, 1f) to TagShapes.Pill
                    "Music" -> floatArrayOf(0f, b3, 2f, 2f) to TagShapes.Big
                    "Proton" -> floatArrayOf(2f, b3, 2f, 2f) to TagShapes.Big
                    else -> null
                }
                if (hit != null) Box(
                    Modifier
                        .cell(hit.first[0], hit.first[1], hit.first[2], hit.first[3], outset = 5.dp)
                        .onGloballyPositioned { SearchJump.tileY = it.positionInRoot().y }
                        .border(3.dp, TagColors.Lime, hit.second)
                )
            }
        }
        // Room for the last tiles to scroll clear of the floating buttons.
        Spacer(Modifier.height(190.dp))
        }
        // Pause scrim: matches the whole section, margins and gutters included.
        Box(Modifier.matchParentSize().graphicsLayer { alpha = dimAlpha }.background(TagColors.Black))
        }
        EasterEgg(bottomSpace = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 96.dp)
      }

      MonolithOverlay(
          count = count,
          paused = paused,
          scroll = scroll,
          posterHeight = posterH,
          collapseDistance = collapse,
          onStats = onOpenStats,
          onTogglePause = togglePause
      )
      // The same fade the other screens put under their floating buttons, so the buttons never sit on a bare tile.
      Box(
          Modifier
              .align(Alignment.BottomCenter)
              .fillMaxWidth()
              .height(WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 150.dp)
              // With the blur the scrim is only a light veil, so the search bar still reads as glass; without it, a full fade.
              .background(Brush.verticalGradient(listOf(Color.Transparent, TagColors.Black.copy(alpha = if (blurShader != null) 0.55f else 1f))))
      )
      FloatingMenu(onSettings = onOpenSettings, onStats = onOpenStats, onLogs = onOpenLogs, onSearch = onOpenSearch)
    }

    when (sheet) {
        DashSheet.Streaks -> StreaksSheet(settings) { sheet = null }
        DashSheet.Calendar -> CalendarSheet(settings) { sheet = null }
        DashSheet.City -> WeatherPlaceSheet(settings) {
            sheet = null
            weatherAuto = settings.weatherAuto
            weatherCity = settings.weatherCity
            weatherNow = WeatherEngine.cached(context)
        }
        null -> Unit
    }
}

// ==========================================================
// HEADER + HERO
// ==========================================================

/** Shown while the listener or notification permission is off, because TAG does nothing without them. */
@Composable
internal fun PermissionBanner(perms: Permissions) {
    val noListener = !perms.hasListener
    val title = if (noListener) "I can’t see a thing" else "I can’t speak up"
    val sub = if (noListener) "Notification access is off. Tap to turn it on." else "Allow notifications so my chips can show."
    TagTile(
        Modifier.fillMaxWidth().height(84.dp),
        TagShapes.Rect,
        TileState.Signal,
        onClick = { if (noListener) perms.openListenerSettings() else perms.requestNotifications() }
    ) { fg ->
        Row(
            Modifier.fillMaxSize().padding(start = 20.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 10.dp)) {
                Text(
                    title,
                    style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = fg)
                )
                Text(
                    sub, maxLines = 2,
                    style = TextStyle(
                        fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 13.sp,
                        lineHeight = 17.sp, color = fg
                    )
                )
            }
            TagIcon(R.drawable.ic_chevron_right, fg, size = 26.dp)
        }
    }
}

// ==========================================================
// TILES
// ==========================================================

@Composable
private fun BigTile(modifier: Modifier, icon: Int, title: String, sub: String, t: PrefToggle) {
    TagTile(modifier, TagShapes.Big, t.state, t::toggle) { fg ->
        TagIcon(icon, fg, Modifier.align(Alignment.TopStart).padding(20.dp), 32.dp)
        BigLabel(title, sub, fg, Modifier.align(Alignment.BottomEnd).padding(20.dp))
    }
}

@Composable
private fun BigLabel(title: String, sub: String, fg: Color, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.End) {
        FitText(
            AnnotatedString(title),
            TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 21.sp, color = fg)
        )
        FitText(
            AnnotatedString(sub),
            TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 14.sp, letterSpacing = 0.3.sp, color = fg)
        )
    }
}

/** Label left, icon right. The Micro Tags look. */
@Composable
private fun MicroTile(
    modifier: Modifier, icon: Int, bold: String, light: String?, t: PrefToggle,
    inline: Boolean = false, size: TextUnit = 17.sp
) {
    TagTile(modifier, TagShapes.Rect, t.state, t::toggle) { fg ->
        Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            TagLabel(bold, light, fg, Modifier.weight(1f), size, inline = inline)
            TagIcon(icon, fg, size = 28.dp)
        }
    }
}

/** Opens the Moments screen. Only drawn once something has been found. */
@Composable
private fun MomentsTile(modifier: Modifier, onClick: () -> Unit) {
    // A single square: just the mark. The name is on the screen it opens.
    TagTile(modifier, TagShapes.Pill, TileState.Static, onClick) { fg ->
        TagIcon(R.drawable.ic_capsule_bolt, fg, Modifier.align(Alignment.Center), 30.dp)
    }
}

/** A plain tile that opens a screen: label, small line under it, no icon and no on/off. */
@Composable
private fun NavTile(
    modifier: Modifier, bold: String, light: String, onClick: () -> Unit,
    shape: androidx.compose.ui.graphics.Shape = TagShapes.Pill
) {
    TagTile(modifier, shape, TileState.Static, onClick) { fg ->
        Row(Modifier.fillMaxSize().padding(start = 26.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            TagLabel(bold, light, fg, Modifier.weight(1f), 16.sp)
            TagIcon(R.drawable.ic_chevron_right, fg, size = 22.dp)
        }
    }
}

/** Opens the Pin screen. A squarer tile than the pills around it: label left, pin right. */
@Composable
private fun PinTile(modifier: Modifier, onClick: () -> Unit) {
    TagTile(modifier, TagShapes.Rect, TileState.Static, onClick) { fg ->
        Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            TagLabel("Pin", "Keep a code up", fg, Modifier.weight(1f), 16.sp)
            TagIcon(R.drawable.ic_pin, fg, size = 28.dp)
        }
    }
}

/** A big tile that opens a screen: small caption top-left, arrow top-right, the name set large at the bottom. */
@Composable
private fun NavBigTile(modifier: Modifier, title: String, caption: String, onClick: () -> Unit) {
    TagTile(modifier, TagShapes.Big, TileState.Static, onClick) { fg ->
        TagIcon(R.drawable.ic_chevron_right, fg, Modifier.align(Alignment.TopEnd).padding(18.dp), 26.dp)
        // Name and its one line together at the bottom left, the line directly under the name.
        Column(Modifier.align(Alignment.BottomStart).padding(start = 22.dp, end = 16.dp, bottom = 20.dp)) {
            Text(
                title,
                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 28.sp, letterSpacing = (-0.5).sp, color = fg)
            )
            Text(
                caption,
                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp, color = fg)
            )
        }
    }
}

@Composable
private fun IconTile(modifier: Modifier, icon: Int, t: PrefToggle) {
    TagTile(modifier, TagShapes.Rect, t.state, t::toggle) { fg ->
        TagIcon(icon, fg, Modifier.align(Alignment.Center), 30.dp)
    }
}

/**
 * The Inspect group: Material's four-sided cookie in the palette's paper colour. The four function icons sit straight on it, one
 * in each lobe, with no tile behind them, and "inspect" runs across the middle in the card-title display face: black,
 * outlined in the accent so it stands out from the icons.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InspectGroup(modifier: Modifier, onOpen: () -> Unit) {
    val cookie = remember { RotatedPolygonShape(androidx.compose.material3.MaterialShapes.Cookie4Sided, 0f) }
    val view = LocalView.current
    BoxWithConstraints(modifier) {
        val side = minOf(maxWidth, maxHeight)
        val icon = side * 0.27f
        // Lobe centres, as fractions of the box. The icons are the glyphs themselves, so they need no frame.
        val at: (Float, Float) -> Modifier = { fx, fy ->
            Modifier.offset(x = maxWidth * fx - icon / 2f, y = maxHeight * fy - icon / 2f).size(icon)
        }
        val paper = TagColors.Paper
        val ink = TagColors.PaperInk
        Box(Modifier.fillMaxSize().clip(cookie).background(paper).clickable(
            interactionSource = remember { MutableInteractionSource() }, indication = null
        ) { view.tick(Tick.Press); onOpen() })
        listOf(
            Triple(0.27f, 0.27f, R.drawable.ic_inspect_calc),
            Triple(0.73f, 0.27f, R.drawable.ic_inspect_colour),
            Triple(0.27f, 0.73f, R.drawable.ic_inspect_convert),
            Triple(0.73f, 0.73f, R.drawable.ic_inspect_define)
        ).forEach { (fx, fy, res) ->
            Box(at(fx, fy), contentAlignment = Alignment.Center) { TagIcon(res, ink, Modifier.fillMaxSize(), icon) }
        }
        val title = TextStyle(
            fontFamily = com.microtag.inspect.DisplayFont, fontWeight = FontWeight.Black, fontSize = (side.value * 0.125f).sp,
            letterSpacing = (-0.5).sp, fontSynthesis = androidx.compose.ui.text.font.FontSynthesis.None
        )
        Box(Modifier.align(Alignment.Center).clearAndSetSemantics { }) {
            // The outline is drawn first and the black type over it, so only the outer half of the stroke shows.
            Text(
                "inspect", maxLines = 1, softWrap = false,
                style = title.copy(
                    color = TagColors.Lime,
                    drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = side.value * 0.034f * LocalDensity.current.density,
                        join = androidx.compose.ui.graphics.StrokeJoin.Round
                    )
                )
            )
            Text("inspect", maxLines = 1, softWrap = false, style = title.copy(color = ink))
        }
    }
}

/** Optional icon, label, optional chevron. Tapping the body toggles; tapping the chevron opens options. */
@Composable
private fun PillTile(
    modifier: Modifier, icon: Int?, bold: String, light: String?, t: PrefToggle,
    shape: androidx.compose.ui.graphics.Shape = TagShapes.Pill,
    size: TextUnit = 17.sp,
    chevron: Boolean = false,
    onToggle: () -> Unit = t::toggle,
    onChevron: () -> Unit = {}
) {
    TagTile(modifier, shape, t.state, onToggle) { fg ->
        Row(
            Modifier.fillMaxSize().padding(start = if (icon == null) 26.dp else 16.dp, end = if (chevron) 6.dp else 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                TagIcon(icon, fg, size = 28.dp)
                Spacer(Modifier.width(10.dp))
            }
            TagLabel(bold, light, fg, Modifier.weight(1f), size)
            if (chevron) ChevronButton(false, fg, onClick = onChevron)
        }
    }
}

/** One tile for both states. Its bounds glide; only the content swaps. */
@Composable
private fun WeatherTile(
    modifier: Modifier, shape: androidx.compose.ui.graphics.Shape, t: PrefToggle, open: Boolean, index: Int, labels: List<String>,
    auto: Boolean, city: String, temp: String, iconName: String?, onAuto: () -> Unit, onPickCity: () -> Unit,
    onIndex: (Int) -> Unit, onOpenChange: (Boolean) -> Unit
) {
    TagTile(modifier, shape, t.state, t::toggle) { fg ->
        val face = if (t.on) TagColors.tone(LocalTileTone.current) else TagColors.Black
        AnimatedContent(
            targetState = open,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = { fadeIn(TagMotion.effects()) togetherWith fadeOut(TagMotion.fastEffects()) },
            label = "weatherContent"
        ) { isOpen ->
            if (!isOpen) {
                Row(
                    Modifier.fillMaxSize().padding(start = 26.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TagLabel("Weather", null, fg, Modifier.weight(1f))
                    ChevronButton(false, fg) { onOpenChange(true) }
                }
            } else {
                // Off, a palette with several accents grades the wheel from its third accent to its second; otherwise
                // the marks fade from the tile's ink.
                val tones = !t.on && TagColors.HasTones
                val cool = if (tones) TagColors.Tertiary else fg.copy(alpha = 0.55f)
                val warm = if (tones) TagColors.Secondary else fg.copy(alpha = 0.85f)
                // The open tile is 2x2: about 150 to 180 dp square, so every line is sized to fit that and
                // nothing is allowed to wrap. Header, the two location buttons, temperature, one line for the
                // place and the refresh interval, and whatever is left over goes to the wheel.
                Column(Modifier.fillMaxSize().padding(start = 14.dp, top = 4.dp, end = 14.dp)) {
                    Row(Modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically) {
                        TagLabel("Weather", null, fg, Modifier.weight(1f), 15.sp)
                        ChevronButton(true, fg) { onOpenChange(false) }
                    }
                    LocationPair(auto, fg, face, onAuto, onPickCity)
                    Spacer(Modifier.height(4.dp))
                    val ctx = LocalContext.current
                    val iconRes = remember(iconName) { iconName?.let { ctx.resources.getIdentifier(it, "drawable", ctx.packageName) } ?: 0 }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (iconRes != 0) TagIcon(iconRes, fg, Modifier.padding(end = 6.dp), 22.dp)
                        Text(
                            temp, maxLines = 1, softWrap = false,
                            style = TextStyle(
                                fontFamily = TagFonts.display, fontWeight = FontWeight.Light, fontSize = 24.sp,
                                color = fg, fontSynthesis = TagFonts.NoSynthesis
                            )
                        )
                        // The refresh interval the wheel is set to, at the temperature's size on the right where it can be read.
                        Spacer(Modifier.weight(1f))
                        Text(
                            labels.getOrElse(index) { "" }, maxLines = 1, softWrap = false,
                            style = TextStyle(
                                fontFamily = TagFonts.display, fontWeight = FontWeight.Light, fontSize = 24.sp,
                                color = fg.copy(alpha = 0.85f), fontSynthesis = TagFonts.NoSynthesis
                            )
                        )
                    }
                    // The place gets the whole row, so a long name is not cut short.
                    Text(
                        if (auto) "Auto" else city.ifBlank { "Set city" },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = fg.copy(alpha = 0.85f))
                    )
                    // The wheel is far bigger than this box: its centre is below the bottom edge, so only the top of the arc shows.
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                        TagDial(labels, index, onIndex, ink = fg, cool = cool, warm = warm, modifier = Modifier.fillMaxSize(), showValue = false, compact = true)
                    }
                }
            }
        }
    }
}

/**
 * The search field and the auto-fetch button: one pill broken into two connected pieces. Pressing either opens
 * all of its corners out to a full round (Material 3 Expressive) and springs back.
 */
@Composable
private fun LocationPair(auto: Boolean, fg: Color, face: Color, onAuto: () -> Unit, onSearch: () -> Unit) {
    val view = LocalView.current
    val searchSrc = remember { MutableInteractionSource() }
    val autoSrc = remember { MutableInteractionSource() }
    val searchShape = PressCornerShape(20.dp, 6.dp, 6.dp, 20.dp, pressMorph(searchSrc))
    val autoShape = PressCornerShape(6.dp, 20.dp, 20.dp, 6.dp, pressMorph(autoSrc))
    Row(Modifier.fillMaxWidth().height(34.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(searchShape)
                .border(1.5.dp, if (auto) fg.copy(alpha = 0.5f) else fg, searchShape)
                .clickable(interactionSource = searchSrc, indication = null) { view.tick(Tick.Press); onSearch() }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            androidx.compose.foundation.Canvas(Modifier.size(16.dp)) {
                val st = 1.8.dp.toPx()
                drawCircle(fg, radius = size.minDimension * 0.30f, center = Offset(size.width * 0.42f, size.height * 0.42f), style = androidx.compose.ui.graphics.drawscope.Stroke(st))
                drawLine(fg, Offset(size.width * 0.64f, size.height * 0.64f), Offset(size.width * 0.9f, size.height * 0.9f), st, androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
        Box(
            Modifier
                .width(42.dp)
                .fillMaxHeight()
                .clip(autoShape)
                .background(if (auto) fg else Color.Transparent)
                .border(1.5.dp, fg, autoShape)
                .clickable(interactionSource = autoSrc, indication = null) { view.tick(Tick.Press); onAuto() },
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
                val c = if (auto) face else fg
                val w = size.width
                val h = size.height
                drawCircle(c, w * 0.34f, Offset(w / 2f, h * 0.38f))
                val tail = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.18f, h * 0.52f); lineTo(w / 2f, h * 0.96f); lineTo(w * 0.82f, h * 0.52f); close()
                }
                drawPath(tail, c)
                drawCircle(if (auto) fg else face, w * 0.13f, Offset(w / 2f, h * 0.38f))
            }
        }
    }
}

private fun ease(t: Float) = t * t * (3f - 2f * t)

@Composable
private fun StravaTile(
    modifier: Modifier, t: PrefToggle, open: Boolean, onOpen: () -> Unit,
    metric: String, onMetric: (String) -> Unit
) {
    TagTile(modifier, TagShapes.Big, t.state, t::toggle) { fg ->
        val face = if (t.on) TagColors.tone(LocalTileTone.current) else TagColors.Black
        if (!open) {
            TagIcon(R.drawable.ic_strava, fg, Modifier.align(Alignment.TopStart).padding(20.dp), 32.dp)
            BigLabel("Strava", "WORKOUTS", fg, Modifier.align(Alignment.BottomEnd).padding(20.dp))
        } else {
            // Heading and chevron share one row, and the chips split whatever height is left,
            // so nothing can overlap or run off the tile at any screen size.
            Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 14.dp, bottom = 14.dp)) {
                Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.CenterStart) {
                    TagLabel("Chip", "shows", fg, Modifier.padding(end = 40.dp), 14.sp, inline = true)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    val view = LocalView.current
                    listOf("state" to "State", "time" to "Time", "distance" to "Distance").forEach { (key, label) ->
                        val selected = key == metric
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .background(if (selected) fg else Color.Transparent)
                                .border(2.dp, fg, CircleShape)
                                .clickable { view.tick(Tick.Press); onMetric(key) },
                            contentAlignment = Alignment.Center
                        ) {
                            FitText(
                                AnnotatedString(label),
                                TextStyle(
                                    fontFamily = Montserrat, fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp, color = if (selected) face else fg
                                ),
                                Modifier.padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center
                            )
                        }
                    }
                }
            }
        }
        ChevronButton(open, fg, Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 4.dp), onClick = onOpen)
    }
}

/** Song Up Next and Now Playing: two tiles that meet with no gap and read as one shape. */
@Composable
private fun MusicPair(modifier: Modifier, song: PrefToggle, ambient: PrefToggle) {
    // Two outlined tiles would draw their shared edge twice, side by side. With both off they overlap by one border
    // width, so the two inner borders coincide and the join is a single line.
    val bothOff = song.state == TileState.Off && ambient.state == TileState.Off
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (bothOff) (-2).dp else 0.dp)) {
        TagTile(Modifier.weight(1f).fillMaxWidth(), TagShapes.CapRight, song.state, song::toggle) { fg ->
            Row(Modifier.fillMaxSize().padding(start = 22.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                TagLabel("Song", "Up Next", fg, Modifier.weight(1f), size = 16.sp)
                TagIcon(R.drawable.ic_song_next, fg, size = 28.dp)
            }
        }
        TagTile(Modifier.weight(1f).fillMaxWidth(), TagShapes.CapLeft, ambient.state, ambient::toggle, eraseTopBetweenCaps = bothOff) { fg ->
            Row(Modifier.fillMaxSize().padding(start = 24.dp, end = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                TagIcon(R.drawable.ic_ambient_music, fg, size = 28.dp)
                Spacer(Modifier.width(12.dp))
                TagLabel("Now", "Playing", fg, Modifier.weight(1f), size = 16.sp)
            }
        }
    }
}

/**
 * Doubles as the "modes to show" picker for Sound Mode.
 * A dot is a mode that stays quiet; a lime glyph is a mode that announces itself.
 */
@Composable
private fun RingerSelector(modifier: Modifier, enabled: Boolean, modes: Set<String>, onChange: (Set<String>) -> Unit) {
    val view = LocalView.current
    TagTile(modifier, TagShapes.Pill, TileState.Off) { fg ->
        Row(
            Modifier.fillMaxSize().padding(horizontal = 8.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f }
        ) {
            listOf(
                "ring" to R.drawable.ic_ringer_ring,
                "vibrate" to R.drawable.ic_ringer_vibrate,
                "silent" to R.drawable.ic_ringer_silent
            ).forEach { (key, icon) ->
                val on = key in modes
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable { view.tick(if (on) Tick.Off else Tick.On); onChange(if (on) modes - key else modes + key) },
                    contentAlignment = Alignment.Center
                ) {
                    if (on) TagIcon(icon, TagColors.Lime, size = 28.dp)
                    else Box(Modifier.size(10.dp).clip(CircleShape).background(fg))
                }
            }
        }
    }
}
