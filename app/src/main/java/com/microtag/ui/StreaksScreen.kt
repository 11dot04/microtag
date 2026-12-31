package com.microtag.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.microtag.R
import com.microtag.streaks.StreakNudgeJob
import com.microtag.streaks.StreakStore
import com.microtag.streaks.UsageSessions

/**
 * Streaks, on a screen of their own: whether TAG may read when the apps were open, one card for each app being watched
 * (how it stands today, what was recorded, what was learned), and a folded-away list to add more apps.
 */
@Composable
fun StreaksScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val settings = remember { TagSettings(context) }
    val apps by rememberLaunchableApps()
    var picked by remember { mutableStateOf(settings.streakApps) }
    var access by remember { mutableStateOf(UsageSessions.hasAccess(context)) }
    var tick by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    // Back from the system's Usage Access page: pick up the answer, refresh what was recorded, start or stop the evening check.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        access = UsageSessions.hasAccess(context)
        StreakNudgeJob.sync(context)
        tick++
    }
    fun save(next: Set<String>) { picked = next; settings.streakApps = next }

    val body = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 19.sp, color = TagColors.White.copy(alpha = 0.8f))
    val clock = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()) }
    fun dur(ms: Long): String = "${ms / 60_000}:${((ms % 60_000) / 1000).toString().padStart(2, '0')}"
    var editing by remember { mutableStateOf<String?>(null) }
    var counting by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }

    SubScreenLazy(onBack, spacing = 10.dp) {
        item { FormGap(12); FormTitle("Streaks") }
        item { FormCaption("Pick the apps whose streaks you keep. TAG shows the changes, and can tell you in the evening when today is not done yet.") }

        item {
            FormPlate {
                Column {
                    Text("Know when today is done", style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.White))
                    Text(
                        if (access) "On. TAG learns how long each app has to be open to finish a streak. Only the times these apps were open are read, and nothing leaves the phone."
                        else "Allow usage access and TAG learns how long each app has to be open to finish a streak. Only the times these apps were open are read, and nothing leaves the phone.",
                        style = body, modifier = Modifier.padding(top = 4.dp)
                    )
                    if (!access) {
                        FormGap(10)
                        FormButton("Allow usage access", {
                            runCatching { context.startActivity(UsageSessions.settingsIntent(context)) }
                        }, filled = false)
                    }
                }
            }
        }

        item { FormLabel("Watching") }
        val watching = apps.filter { it.pkg in picked }
        if (watching.isNotEmpty()) {
            val leftNames = watching.filter { !StreakStore.doneToday(context, it.pkg) }.map { it.label }
            item(key = "left$tick") {
                FormCaption(
                    if (leftNames.isEmpty()) "All done today." else "${leftNames.size} left today: ${leftNames.joinToString(", ")}",
                    color = if (leftNames.isEmpty()) TagColors.AccentText else TagColors.White
                )
            }
        }
        if (watching.isEmpty()) {
            item { FormCaption(if (apps.isEmpty()) "Loading your apps" else "No apps yet. Add one below.") }
        }
        items(watching, key = { "w${it.pkg}" }) { app ->
            val r = remember(app.pkg, tick, access) { StreakStore.report(context, app.pkg) }
            val mono = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.sp, color = TagColors.Outline)
            FormPlate {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Who, and where it stands.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)))
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(app.label, maxLines = 1, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TagColors.White))
                            Text(
                                when {
                                    r.streak == null -> "No streak notice seen yet"
                                    r.countedByApp -> "The app counted today"
                                    else -> "The app has not counted today"
                                },
                                maxLines = 1, style = body.copy(fontSize = 12.sp, lineHeight = 16.sp)
                            )
                        }
                        val on = r.done
                        Box(
                            Modifier.clip(CircleShape).background(if (on) TagColors.Lime else androidx.compose.ui.graphics.Color.Transparent)
                                .border(2.dp, if (on) TagColors.Lime else TagColors.Outline, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                when { r.done -> "DONE"; r.streak == 0 -> "NO STREAK"; else -> "NOT YET" },
                                style = mono.copy(color = if (on) TagColors.OnLime else TagColors.Outline)
                            )
                        }
                    }

                    // Three numbers. The middle one is the setting: tap it to change it.
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(TagColors.Black)
                                .clickable { counting = if (counting == app.pkg) null else app.pkg; typed = r.streak?.toString().orEmpty() }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text("STREAK", style = mono)
                            Text(r.streak?.let { "$it d" } ?: "–", maxLines = 1, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Black, fontSize = 22.sp, color = TagColors.White))
                        }
                        if (access) {
                            Column(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(TagColors.Black)
                                    .clickable { editing = if (editing == app.pkg) null else app.pkg }.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Text("DONE AFTER", style = mono, maxLines = 1)
                                Text(dur(r.thresholdMs), maxLines = 1, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Black, fontSize = 22.sp, color = if (r.manualMs > 0L) TagColors.Lime else TagColors.White))
                            }
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(TagColors.Black).padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text("BASED ON", style = mono, maxLines = 1)
                                Text("${r.samples} d", maxLines = 1, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Black, fontSize = 22.sp, color = TagColors.White))
                            }
                        }
                    }

                    // The number, typed in by hand. TAG adds to it, and the app's next notice has the last word.
                    if (counting == app.pkg) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.runtime.CompositionLocalProvider(LocalFormWell provides true) {
                                FormField(typed, { v -> typed = v.filter { it.isDigit() }.take(5) }, "Days so far", Modifier.weight(1f), number = true)
                            }
                            FormIconButton(com.microtag.R.drawable.ic_check, "Save", {
                                typed.toIntOrNull()?.let { StreakStore.setStreak(context, app.pkg, it) }
                                counting = null
                                tick++
                            })
                        }
                    }

                    // The setting, open while it is being changed; the tick closes it. The tile above keeps showing the value.
                    if (access && editing == app.pkg) {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TagColors.Black).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FormChoice("Auto", r.manualMs == 0L, { StreakStore.setThreshold(context, app.pkg, 0L); tick++ })
                                    FormChoice("Set by me", r.manualMs > 0L, {
                                        if (r.manualMs == 0L) { StreakStore.setThreshold(context, app.pkg, nearestStep(r.autoMs)); tick++ }
                                    })
                                }
                                Box(
                                    Modifier.width(52.dp).height(40.dp).clip(CircleShape).background(TagColors.Lime).clickable { editing = null },
                                    contentAlignment = Alignment.Center
                                ) {
                                    TagIcon(com.microtag.R.drawable.ic_check, TagColors.OnLime, size = 22.dp)
                                }
                            }
                            if (r.manualMs > 0L) {
                                val i = steps.indexOf(nearestStep(r.manualMs)).coerceAtLeast(0)
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                                    StepButton("−", enabled = i > 0) { StreakStore.setThreshold(context, app.pkg, steps[i - 1]); tick++ }
                                    Text(
                                        dur(r.manualMs), modifier = Modifier.width(130.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Black, fontSize = 28.sp, color = TagColors.White)
                                    )
                                    StepButton("+", enabled = i < steps.lastIndex) { StreakStore.setThreshold(context, app.pkg, steps[i + 1]); tick++ }
                                }
                                Text("Yours. TAG keeps learning underneath (it would say ${dur(r.autoMs)}) but follows you.", style = body)
                            } else {
                                Text(
                                    (if (r.samples > 0) "Learned from ${r.samples} ${if (r.samples == 1) "day" else "days"}" else "The starting guess") +
                                        (if (r.floorMs > 0) ", raised after a false alarm" else "") +
                                        ". It learns from confirmations, quiet days, reminders that came too late, and your Done taps.",
                                    style = body
                                )
                            }
                        }
                    }

                    if (!access) {
                        Text("Allow usage access above to record session times and learn how long this app has to be open.", style = body)
                    } else {
                        // Today's sittings, each marked as long enough or not.
                        Text("TODAY", style = mono)
                        if (r.sessionsToday.isEmpty()) {
                            Text("Not opened since the day began.", style = body)
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                r.sessionsToday.forEach { ses ->
                                    val enough = ses.length >= r.thresholdMs
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(clock.format(java.util.Date(ses.startMs)), style = body.copy(fontFamily = TagFonts.mono), modifier = Modifier.width(54.dp))
                                        Text(dur(ses.length), style = body.copy(fontWeight = FontWeight.Bold, color = TagColors.White), modifier = Modifier.weight(1f))
                                        Text(if (enough) "ENOUGH" else "SHORT", style = mono.copy(color = if (enough) TagColors.Lime else TagColors.Outline))
                                    }
                                }
                            }
                        }
                        val notes = listOfNotNull(
                            if (r.confirmed) "Confirmed by the app or by you." else null,
                            if (r.nudged) "TAG reminded you this evening." else null
                        )
                        if (notes.isNotEmpty()) Text(notes.joinToString(" "), style = body)
                    }
                    // Counted already? Say so here, and TAG learns from it.
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp).height(48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!r.done) FormIconButton(R.drawable.ic_done_today, "Done today", { StreakStore.markDone(context, app.pkg); tick++ }, Modifier.fillMaxHeight())
                        if (access) FormButton("Unlearn", { StreakStore.forget(context, app.pkg); tick++ }, Modifier.weight(1f).fillMaxHeight(), filled = false)
                        FormButton("Unwatch", { save(picked - app.pkg) }, Modifier.weight(1f).fillMaxHeight(), filled = false)
                    }
                }
            }
        }

        item {
            FormPlate(onClick = { adding = !adding }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Add an app", modifier = Modifier.weight(1f),
                        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.White)
                    )
                    Text(if (adding) "Close" else "Open", style = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.sp, color = TagColors.Outline))
                }
            }
        }
        if (adding) {
            item { FormField(query, { query = it }, "Search your apps") }
            val shown = apps.filter { it.pkg !in picked && it.label.contains(query.trim(), ignoreCase = true) }
            if (shown.isEmpty()) item { FormCaption(if (apps.isEmpty()) "Loading your apps" else "Nothing matches.") }
            items(shown, key = { "a${it.pkg}" }) { app ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)))
                    Text(
                        app.label, maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = TagColors.White)
                    )
                    TagSwitch(checked = false, onChange = { save(picked + app.pkg) })
                }
            }
        }
    }
}

/** The values the stepper moves through: fine below two minutes, coarser above. */
private val steps: List<Long> = ((15..120 step 15) + (150..300 step 30) + (360..900 step 60)).map { it * 1000L }
private fun nearestStep(ms: Long): Long = steps.minByOrNull { kotlin.math.abs(it - ms) } ?: steps.first()

@Composable
private fun StepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).border(2.dp, TagColors.Outline.copy(alpha = if (enabled) 1f else 0.35f), CircleShape)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = TagColors.White.copy(alpha = if (enabled) 1f else 0.35f)))
    }
}
