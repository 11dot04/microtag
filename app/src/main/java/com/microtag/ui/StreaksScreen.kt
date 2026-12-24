package com.microtag.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
    fun dur(ms: Long): String = if (ms < 60_000L) "${ms / 1000}s" else "${ms / 60_000}m ${(ms % 60_000) / 1000}s"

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
        if (watching.isEmpty()) {
            item { FormCaption(if (apps.isEmpty()) "Loading your apps" else "No apps yet. Add one below.") }
        }
        items(watching, key = { "w${it.pkg}" }) { app ->
            val r = remember(app.pkg, tick, access) { StreakStore.report(context, app.pkg) }
            FormPlate {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(bitmap = app.icon, contentDescription = null, modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)))
                        Text(
                            app.label, maxLines = 1, modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                            style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TagColors.White)
                        )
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
                                (if (r.samples > 0) ", learned from ${r.samples} ${if (r.samples == 1) "day" else "days"}" else " (the starting guess: it learns from days the app confirms, from quiet days, from reminders that came too late, and from your Done taps)") +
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
                    } else {
                        Text("Allow usage access above to record session times.", style = body)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (access) FormButton("Forget", { StreakStore.forget(context, app.pkg); tick++ }, Modifier.weight(1f), filled = false)
                        FormButton("Stop watching", { save(picked - app.pkg) }, Modifier.weight(1f), filled = false)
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
