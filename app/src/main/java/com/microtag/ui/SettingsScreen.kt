package com.microtag.ui

import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.microtag.R
import java.util.Calendar

/** One row inside a block. `checked == null` means the row is a plain action. */
internal class Item(
    val title: String,
    val sub: String?,
    val checked: Boolean? = null,
    val onChange: (Boolean) -> Unit = {},
    val onClick: (() -> Unit)? = null,
    /** Shown in accent at the end of an action row instead of the chevron (a time, a choice). */
    val value: String? = null,
    /** Draw the value in the quiet outline colour instead of the accent (e.g. "Missing"). */
    val valueMuted: Boolean = false,
    /** Drawn before the title, in the block's accent while the row is on. */
    val icon: Int? = null
)


private fun clock(context: Context, minuteOfDay: Int): String {
    val c = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
        set(Calendar.MINUTE, minuteOfDay % 60)
    }
    return DateFormat.getTimeFormat(context).format(c.time)
}

private fun pickTime(context: Context, initial: Int, onPicked: (Int) -> Unit) {
    TimePickerDialog(
        context, { _, h, m -> onPicked(h * 60 + m) },
        initial / 60, initial % 60, DateFormat.is24HourFormat(context)
    ).show()
}

/**
 * Rows in a block interlock like the Simulate / Stats / Logs buttons on the dashboard,
 * only stacked: big radius on the block's outer corners, a tight 6dp where rows meet.
 */
/** Corner radii (top-left, top-right, bottom-right, bottom-left): big on the block's outside, tight where rows meet. */
private fun groupCorners(index: Int, count: Int): List<Dp> {
    val top = if (index == 0) 22.dp else 6.dp
    val bottom = if (index == count - 1) 22.dp else 6.dp
    return listOf(top, top, bottom, bottom)
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onReplayIntro: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { TagSettings(context) }
    val perms = rememberPermissions()

    var palette by remember { mutableStateOf(TagPalettes.migrate(settings.palette)) }
    var weatherSystem by remember { mutableStateOf(settings.weatherFromSystem) }
    var typeface by remember { mutableStateOf(settings.typeface.ifEmpty { TypefacePacks.legacyFor(settings.palette) }) }
    var micro by remember { mutableStateOf(settings.micro) }
    var amoled by remember { mutableStateOf(settings.amoled) }
    var appearance by remember { mutableStateOf(settings.appearance) }
    var rightHanded by remember { mutableStateOf(settings.rightHanded) }
    var reducedMotion by remember { mutableStateOf(settings.reducedMotion) }
    var haptics by remember { mutableStateOf(settings.haptics) }
    var nightPause by remember { mutableStateOf(settings.nightPause) }
    var nightStart by remember { mutableStateOf(settings.nightStartMin) }
    var nightEnd by remember { mutableStateOf(settings.nightEndMin) }
    var batterySaver by remember { mutableStateOf(settings.pauseOnBatterySaver) }
    var updates by remember { mutableStateOf(settings.updateChecks) }
    var updateStatus by remember { mutableStateOf<String?>(null) }
    var updateTick by remember { mutableIntStateOf(0) }
    var whatsNewPreview by remember { mutableStateOf<List<com.microtag.update.WhatsNew.Section>?>(null) }
    var icon by remember { mutableStateOf(AppIcon.current(context)) }
    var medsOff by remember { mutableStateOf(settings.medsIgnoreDisengage) }
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "dev"
    }

    SubScreen(onBack, spacing = 10.dp) {
        Spacer(Modifier.height(12.dp))
        FitText(
            AnnotatedString("Settings"),
            TextStyle(
                fontFamily = TagFonts.display, fontWeight = FontWeight.Black, fontSize = 56.sp,
                lineHeightStyle = TagLines, lineHeight = 60.sp, letterSpacing = (-1.5).sp, color = TagColors.White,
                fontSynthesis = TagFonts.NoSynthesis
            ),
            Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))

        Block(
            "Permissions",
            listOf(
                Item("Notification listener", "Lets TAG see notifications. Opens system settings.", perms.hasListener, { perms.openListenerSettings() }),
                Item("Post notifications", "Lets TAG show its chips.", perms.hasNotif, { perms.requestNotifications() }),
                Item("Calendar", "For the events countdown.", perms.hasCalendar, { perms.requestCalendar() }),
                Item("Nearby devices", "Lets the Bluetooth chip read a device's name.", perms.hasNearby, { perms.requestNearby() }),
                Item("Shizuku", "Optional. Clipboard access in the background.", perms.hasShizuku, { perms.requestShizuku() })
            ) + if (sensitiveNotificationsApply()) listOf(
                // State only, no switch: it is granted through Shizuku (or adb), not from this screen.
                Item(
                    "Read sensitive notifications",
                    when {
                        perms.hasSensitive -> "Granted through Shizuku. OTP codes are readable."
                        perms.hasShizuku -> "Not granted yet. Tap to copy the command that grants it."
                        else -> "Needs Shizuku. Grant Shizuku first, then tap here."
                    },
                    onClick = { if (perms.hasShizuku || perms.hasSensitive) perms.copySensitiveCommand() else perms.requestShizuku() },
                    value = if (perms.hasSensitive) "Granted" else "Missing",
                    valueMuted = !perms.hasSensitive
                )
            ) else emptyList()
        )
        Block(
            "Battery",
            buildList {
                add(Item("Disengage silences medication", "Off: medication reminders still come through while TAG is disengaged.", medsOff, {
                    medsOff = it
                    settings.medsIgnoreDisengage = it
                }))
                add(Item("Pause at night", "No chips overnight. OTP codes still come through.", nightPause, {
                    nightPause = it
                    settings.nightPause = it
                }))
                if (nightPause) {
                    add(Item("Off from", "Tap to change.", onClick = {
                        pickTime(context, nightStart) { nightStart = it; settings.nightStartMin = it }
                    }, value = clock(context, nightStart)))
                    add(Item("Back on at", "Tap to change.", onClick = {
                        pickTime(context, nightEnd) { nightEnd = it; settings.nightEndMin = it }
                    }, value = clock(context, nightEnd)))
                }
                add(Item("Pause on Battery Saver", "No chips while Android's Battery Saver is on. OTP codes still come through.", batterySaver, {
                    batterySaver = it
                    settings.pauseOnBatterySaver = it
                }))
            }
        )
        if (nightPause) {
            MicroHoursBar(
                nightStart, nightEnd, Modifier.padding(horizontal = 4.dp),
                nowMin = remember { Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) } }
            )
        }
        Block(
            "App icon",
            listOf(
                Item("Brand", "Black mark on lime, like the other apps.", onClick = { AppIcon.set(context, AppIcon.Style.BRAND); icon = AppIcon.Style.BRAND },
                    value = if (icon == AppIcon.Style.BRAND) "In use" else "Use", valueMuted = icon != AppIcon.Style.BRAND),
                Item("Themed", "The mark in your system colours. Follows themed icons.", onClick = { AppIcon.set(context, AppIcon.Style.THEMED); icon = AppIcon.Style.THEMED },
                    value = if (icon == AppIcon.Style.THEMED) "In use" else "Use", valueMuted = icon != AppIcon.Style.THEMED)
            )
        )
        FormCaption("Some launchers take a moment to change, or drop the home-screen icon. If it goes missing, add TAG from the app drawer again.")
        PalettePicker(selected = palette) { p ->
            palette = p.id
            settings.palette = p.id
            TagColors.usePalette(context, p.id)
        }
        TypefacePicker(selected = typeface) { pack ->
            typeface = pack.id
            settings.typeface = pack.id
            TagColors.useTypeface(context, pack.id)
        }
        Block(
            "Look and feel",
            listOf(
                Item("Micrographics", "The small technical marks on the main screen. Off keeps it clean.", micro, {
                    micro = it
                    settings.micro = it
                    TagColors.useMicro(it)
                }),
                Item("AMOLED black", "Pure black base on dark palettes, so OLED pixels switch off.", amoled, {
                    amoled = it
                    settings.amoled = it
                    TagColors.useAmoled(it)
                }),
                Item(
                    "Appearance", "Every palette, on a light or dark base. Tap to change.",
                    onClick = {
                        val next = Appearance.fromId(appearance).next()
                        appearance = next.id
                        settings.appearance = next.id
                        TagColors.useAppearance(next.id)
                    },
                    value = Appearance.fromId(appearance).label
                ),
                Item(
                    "Dominant hand", "The back button and the main control of each screen sit on this side. Tap to switch.",
                    onClick = {
                        rightHanded = !rightHanded
                        settings.rightHanded = rightHanded
                        TagHand.right = rightHanded
                    },
                    value = if (rightHanded) "Right" else "Left"
                ),
                Item("Reduce motion", "Skip the springs, flood fills and entrances.", reducedMotion, {
                    reducedMotion = it
                    settings.reducedMotion = it
                    TagMotion.enabled = !it
                }),
                Item("Haptics", "Taps, toggles and dial detents.", haptics, {
                    haptics = it
                    settings.haptics = it
                    TagMotion.haptics = it
                })
            )
        )
        Block(
            "Weather",
            listOf(
                Item(
                    "System weather notification",
                    "Turn the weather app's own notification into the chip instead of fetching from Open-Meteo. One source at a time.",
                    weatherSystem,
                    { weatherSystem = it; settings.weatherFromSystem = it }
                )
            )
        )
        Block(
            "Updates",
            listOf(
                Item("Check for updates", "Once a day TAG asks GitHub whether a newer release exists. Nothing about you is sent. Off means never.", updates, {
                    updates = it
                    settings.updateChecks = it
                    com.microtag.update.UpdateJob.sync(context)
                }),
                Item("Check now", "Looks right away.", onClick = {
                    updateStatus = "Checking…"
                    Thread {
                        updateStatus = when (com.microtag.update.UpdateChecker.check(context.applicationContext)) {
                            com.microtag.update.UpdateChecker.Outcome.NEWER -> { updateTick++; "Update found" }
                            com.microtag.update.UpdateChecker.Outcome.CURRENT -> "Up to date"
                            com.microtag.update.UpdateChecker.Outcome.OFFLINE -> "No connection"
                            com.microtag.update.UpdateChecker.Outcome.FAILED -> "Could not check"
                        }
                    }.start()
                }, value = updateStatus ?: "Check", valueMuted = updateStatus != "Update found" && updateStatus != null)
            ) + (if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0)
                listOf(
                    Item("Preview what's new", "Debug builds only: shows the sheet that follows an update, with the newest changelog sections.", onClick = {
                        whatsNewPreview = previewSections(context).takeIf { it.isNotEmpty() }
                    })
                )
            else emptyList())
        )
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            val limit = remember { com.microtag.listener.PillText.chipLimit(android.os.Build.MANUFACTURER, android.os.Build.BRAND) }
            var scrollText by remember { mutableStateOf("Bohemian Rhapsody") }
            var scrollStepMs by remember { mutableIntStateOf(450) }
            val testId = 0x5C8011
            FormPlate {
                androidx.compose.runtime.CompositionLocalProvider(LocalFormWell provides true) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "SCROLL TEST · ${limit}-CHAR WINDOW",
                                style = TextStyle(fontFamily = TagFonts.data, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.2.sp, color = TagColors.Outline),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "$scrollStepMs ms",
                                style = TextStyle(fontFamily = TagFonts.data, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TagColors.Lime)
                            )
                        }
                        FormField(scrollText, { scrollText = it }, "Chip text to scroll")
                        androidx.compose.material3.Slider(
                            value = scrollStepMs.toFloat(),
                            onValueChange = { scrollStepMs = ((it / 50f).let { v -> kotlin.math.round(v).toInt() } * 50).coerceIn(100, 1000) },
                            valueRange = 100f..1000f,
                            steps = 17,
                            colors = androidx.compose.material3.SliderDefaults.colors(
                                thumbColor = TagColors.Lime,
                                activeTrackColor = TagColors.Lime,
                                inactiveTrackColor = TagColors.Outline.copy(alpha = 0.35f)
                            )
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FormButton(
                                "Test scroll",
                                onClick = {
                                    val txt = scrollText.trim().ifBlank { "Bohemian Rhapsody" }
                                    com.microtag.core.MicrotagReminder.showCapsule(
                                        context = context.applicationContext,
                                        pillText = txt,
                                        title = "Scroll test",
                                        content = "$limit-char window · $scrollStepMs ms/step (2 passes).",
                                        notificationId = testId,
                                        timeoutSeconds = 60,
                                        iconName = "ic_ambient_music",
                                        showAppName = false,
                                        scrollPill = true,
                                        scrollStepMs = scrollStepMs.toLong()
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            FormButton(
                                "Stop",
                                onClick = { com.microtag.core.MicrotagReminder.cancelCapsule(context.applicationContext, testId) },
                                filled = false
                            )
                        }
                    }
                }
            }
        }
        whatsNewPreview?.let { WhatsNewSheet(settings, it) { whatsNewPreview = null } }
        UpdateBanner(refresh = updateTick)
        // Android may stop a background app to save battery. Unrestricted battery keeps the listener bound.
        var unrestricted by remember { mutableStateOf(isUnrestricted(context)) }
        androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { unrestricted = isUnrestricted(context) }
        Block(
            "Staying alive",
            listOf(
                Item(
                    "Unrestricted battery",
                    "If chips stop appearing after a while, the system has probably put TAG to sleep. Allowing it to run unrestricted stops that. Some phones also have an autostart list in their own settings.",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    value = if (unrestricted) "Allowed" else "Open"
                )
            )
        )
        Block("Intro", listOf(Item("Replay intro", "Walk through the welcome screens again.", onClick = onReplayIntro)))
        Block(
            "About",
            listOf(
                Item("TAG", "Version $version"),
                Item("Open-source licences", "The fonts, libraries and data TAG uses.", onClick = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/11dot04/microtag/blob/main/NOTICE.md"))
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                })
            )
        )
        MicroFooter("TAG_SYS_V$version", Micro.Slashes)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Block(label: String, items: List<Item>) {
    // Each block's switches wear their own accent: permissions the main one, battery the second, look and feel the third.
    val tone = when (label) { "Battery" -> 1; "Look and feel" -> 2; else -> 0 }
    TileTone(tone) { BlockBody(label, items) }
}

@Composable
private fun BlockBody(label: String, items: List<Item>) {
    TagSectionLabel(label, Modifier.padding(start = 4.dp, top = 8.dp))
    InterlockedRows(items)
}

/** A block without its heading: the rows alone, joined. Also what the System and Network screens are made of. */
@Composable
internal fun InterlockedRows(items: List<Item>) {
    Column(
        Modifier.then(
            if (TagMotion.enabled) Modifier.animateContentSize(TagMotion.spatial())
            else Modifier
        ),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        items.forEachIndexed { i, item -> SettingRow(item, groupCorners(i, items.size)) }
    }
}

@Composable
private fun SettingRow(item: Item, corners: List<Dp>) {
    val view = LocalView.current
    val interactive = item.checked != null || item.onClick != null
    // Rows in a block are a connected group: pressing one opens all four of its corners to a full round.
    val source = remember { MutableInteractionSource() }
    // A switched-on row also rounds its inner corners out, like a selected button in a button group.
    val onP by androidx.compose.animation.core.animateFloatAsState(if (item.checked == true) 1f else 0f, TagMotion.spatial(), label = "rowOn")
    // Pressed or on: the tight inner corners open to the same radius as the outer ones. Never to a full pill.
    val open = maxOf(if (interactive) pressMorph(source) else 0f, onP)
    val big = 22.dp
    val c = corners.map { (it + (big - it) * open).coerceAtLeast(0.dp) }
    val shape = RoundedCornerShape(topStart = c[0], topEnd = c[1], bottomEnd = c[2], bottomStart = c[3])
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(TagColors.Surface)
            .then(
                if (interactive) Modifier.clickable(interactionSource = source, indication = null) {
                    if (item.checked != null) item.onChange(!item.checked) else {
                        view.tick(Tick.Press)
                        item.onClick?.invoke()
                    }
                } else Modifier
            )
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (item.icon != null) TagIcon(
            item.icon, if (item.checked == true) TagColors.tone(LocalTileTone.current) else TagColors.Outline,
            Modifier.padding(end = 14.dp), size = 24.dp
        )
        Column(Modifier.weight(1f).padding(end = 14.dp)) {
            Text(
                item.title,
                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TagColors.White)
            )
            if (item.sub != null) Text(
                item.sub,
                style = TextStyle(
                    fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 13.sp,
                    lineHeightStyle = TagLines, lineHeight = 18.sp, color = TagColors.Outline
                )
            )
        }
        when {
            item.checked != null -> TagSwitch(checked = item.checked, onChange = item.onChange)
            item.onClick != null && item.value != null -> Text(
                item.value,
                style = TextStyle(
                    fontFamily = Montserrat, fontWeight = FontWeight.Black, fontSize = 17.sp,
                    color = if (item.valueMuted) TagColors.Outline else TagColors.AccentText
                )
            )
            item.onClick != null -> TagIcon(R.drawable.ic_chevron_right, TagColors.White, size = 24.dp)
        }
    }
}

/** The typeface packs as a row of cards, each showing "Aa" in its own display face. Independent of the palette. */
@Composable
private fun TypefacePicker(selected: String, onPick: (TypefacePack) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    TagSectionLabel("Typeface", Modifier.padding(start = 4.dp, top = 8.dp))
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TypefacePacks.All.forEach { pack ->
            val on = pack.id == selected
            val family = remember(pack.id) { TagFonts.displayPreview(context, pack) }
            val shape = RoundedCornerShape(22.dp)
            Column(
                Modifier
                    .width(112.dp).height(96.dp)
                    .clip(shape)
                    .background(TagColors.Surface)
                    .border(if (on) 3.dp else 0.dp, if (on) TagColors.Lime else Color.Transparent, shape)
                    .clickable { view.tick(Tick.On); onPick(pack) }
                    .padding(12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                val drop = remember(pack.id) { TagFonts.capDrop(context, pack.display) }
                Box(Modifier.fillMaxWidth().height(36.dp)) {
                    Text(
                        "Aa", maxLines = 1, softWrap = false,
                        modifier = Modifier.wrapContentHeight(Alignment.CenterVertically, unbounded = true).capLift(drop, 34.sp),
                        style = TextStyle(fontFamily = family, fontWeight = FontWeight.Black, fontSize = 34.sp, lineHeightStyle = TagLines, lineHeight = 36.sp, color = TagColors.White, fontSynthesis = TagFonts.NoSynthesis)
                    )
                }
                Text(
                    pack.name, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = TagColors.Outline)
                )
            }
        }
    }
}

/**
 * The palettes in a Material 3 multi-browse carousel: one big card, a medium one and a sliver
 * that squeezes in from the edge as you scroll. Each card is a strip of the palette's colours
 * (like a paint chip), with its name and an "Aa" in its own display face. Tapping applies it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PalettePicker(selected: String, onPick: (TagPalette) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    TagSectionLabel("Palette", Modifier.padding(start = 4.dp, top = 8.dp))
    val state = rememberCarouselState { TagPalettes.All.size }
    HorizontalMultiBrowseCarousel(
        state = state,
        preferredItemWidth = 210.dp,
        modifier = Modifier.fillMaxWidth().height(224.dp),
        itemSpacing = 6.dp,
        contentPadding = PaddingValues(0.dp)
    ) { i ->
        val p = TagColors.preview(TagPalettes.All[i])
        val on = p.id == selected
        val display = TagFonts.display
        val corner = RoundedCornerShape(28.dp)
        Box(
            Modifier
                .fillMaxSize()
                .maskClip(corner)
                .background(p.base)
                .clickable { view.tick(Tick.On); onPick(p) }
        ) {
            Column(Modifier.fillMaxSize().padding(10.dp)) {
                // The paint chip: surface, ink, a wide accent, then whatever extra colours the palette has.
                Row(
                    Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(20.dp))
                ) {
                    listOf(p.surface to 1f, p.ink to 1f, p.accent to 2.4f).plus(p.supporting.map { it to 1f }).plus(p.paper to 1f)
                        .forEach { (c, w) -> Box(Modifier.weight(w).fillMaxHeight().background(c)) }
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        p.name,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        softWrap = false,
                        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.ink)
                    )
                    Text(
                        "Aa",
                        maxLines = 1,
                        softWrap = false,
                        style = TextStyle(
                            fontFamily = display, fontWeight = FontWeight.Black, fontSize = 24.sp,
                            color = p.ink, fontSynthesis = TagFonts.NoSynthesis
                        )
                    )
                }
                MicroLabel(
                    "#%06X".format(p.accent.toArgb() and 0xFFFFFF),
                    modifier = Modifier.padding(start = 6.dp, bottom = 4.dp),
                    color = p.ink.copy(alpha = 0.55f), wrap = false
                )
            }
            if (on) {
                // The chosen palette wears a ring in its own ink.
                Box(Modifier.fillMaxSize().border(3.dp, p.ink, corner))
            }
        }
    }
}

private fun isUnrestricted(context: android.content.Context): Boolean =
    (context.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(context.packageName)
