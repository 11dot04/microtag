package com.microtag.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.microtag.core.MicrotagLog
import com.microtag.rules.UserRules

/** Where a search result leads. There are no deep links, so a result opens the screen that holds it. */
enum class SearchTarget { Settings, Inspect, Pin, Moments, Rules, Meds, Ai, Stats, Logs }

private class Hit(val title: String, val sub: String, val target: SearchTarget)

private class Entry(val title: String, val where: String, val target: SearchTarget, val words: String)

private val INDEX = listOf(
    Entry("Notification listener", "Settings", SearchTarget.Settings, "access permission read notifications"),
    Entry("Post notifications", "Settings", SearchTarget.Settings, "permission chips live updates"),
    Entry("Calendar", "Settings", SearchTarget.Settings, "events permission"),
    Entry("Nearby devices", "Settings", SearchTarget.Settings, "bluetooth permission"),
    Entry("Shizuku", "Settings", SearchTarget.Settings, "adb hide original"),
    Entry("Pause at night", "Settings", SearchTarget.Settings, "quiet hours off from back on at schedule sleep"),
    Entry("Pause on Battery Saver", "Settings", SearchTarget.Settings, "power"),
    Entry("Micrographics", "Settings", SearchTarget.Settings, "dots field background"),
    Entry("AMOLED black", "Settings", SearchTarget.Settings, "dark theme"),
    Entry("Multicolour tiles", "Settings", SearchTarget.Settings, "colours palette accent"),
    Entry("Reduce motion", "Settings", SearchTarget.Settings, "animation"),
    Entry("Haptics", "Settings", SearchTarget.Settings, "vibration"),
    Entry("Replay intro", "Settings", SearchTarget.Settings, "onboarding welcome"),
    Entry("About TAG", "Settings", SearchTarget.Settings, "version licence source"),
    Entry("Weather", "Dashboard tile", SearchTarget.Settings, "temperature forecast"),
    Entry("Streaks", "Dashboard tile", SearchTarget.Settings, "duolingo days"),
    Entry("Events", "Dashboard tile", SearchTarget.Settings, "calendar upcoming"),
    Entry("Print in progress", "Dashboard tile", SearchTarget.Settings, "3d printer"),
    Entry("Discord calls", "Dashboard tile", SearchTarget.Settings, "voice"),
    Entry("Sound mode", "Dashboard tile", SearchTarget.Settings, "silent vibrate ring"),
    Entry("Song up next", "Dashboard tile", SearchTarget.Settings, "music"),
    Entry("Now Playing", "Dashboard tile", SearchTarget.Rules, "song music ambient"),
    Entry("Rules", "Screen", SearchTarget.Rules, "custom regex pattern chip"),
    Entry("Inspect", "Screen", SearchTarget.Inspect, "clipboard copy define wikipedia contexts colour"),
    Entry("Pin", "Screen", SearchTarget.Pin, "ongoing keep"),
    Entry("Meds", "Screen", SearchTarget.Meds, "medicine dose reminder"),
    Entry("AI", "Screen", SearchTarget.Ai, "model key assistant"),
    Entry("Moments", "Screen", SearchTarget.Moments, "timer countdown"),
    Entry("Stats", "Screen", SearchTarget.Stats, "count intercepted poster"),
    Entry("Logs", "Screen", SearchTarget.Logs, "history decisions debug")
)

private fun hay(vararg s: String) = s.joinToString(" ").lowercase()

/** One search box over the settings and screens, the user's rules, and the recent log. */
@Composable
fun SearchScreen(onBack: () -> Unit, onOpen: (SearchTarget) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val q = query.trim().lowercase()
    val terms = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
    fun matches(h: String) = terms.isNotEmpty() && terms.all { h.contains(it) }

    val features = if (terms.isEmpty()) emptyList() else INDEX
        .filter { matches(hay(it.title, it.where, it.words)) }
        .take(6).map { Hit(it.title, it.where, it.target) }
    val rules = if (terms.isEmpty()) emptyList() else runCatching { UserRules.book(context).all() }.getOrDefault(emptyList())
        .filter { matches(hay(it.name, it.appLabel, it.pkg, it.pill)) }
        .take(6).map { Hit(it.name.ifBlank { it.appLabel }, "Rule · " + it.appLabel, SearchTarget.Rules) }
    val log = if (terms.isEmpty()) emptyList() else runCatching { MicrotagLog.snapshot() }.getOrDefault(emptyList())
        .asReversed()
        .filter { matches(hay(it.title, it.text, it.pkg, it.reason)) }
        .take(6).map { Hit(it.title.ifBlank { it.pkg }, "Log · " + it.pkg, SearchTarget.Logs) }

    SubScreen(onBack, spacing = 10.dp) {
        FormGap(12)
        FormTitle("Search")
        FormField(query, { query = it }, "Settings, rules, tiles, recent log", modifier = Modifier.focusRequester(focus))
        if (terms.isEmpty()) {
            FormCaption("Type to look through settings, tiles, your rules and the recent log.")
        } else if (features.isEmpty() && rules.isEmpty() && log.isEmpty()) {
            FormCaption("Nothing matches “$query”.")
        } else {
            Group("Settings and screens", features, onOpen)
            Group("Rules", rules, onOpen)
            Group("Log", log, onOpen)
        }
    }
}

@Composable
private fun Group(label: String, hits: List<Hit>, onOpen: (SearchTarget) -> Unit) {
    if (hits.isEmpty()) return
    FormLabel(label)
    hits.forEach { h ->
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(TagColors.Surface)
                .clickable { onOpen(h.target) }
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            Text(h.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = TagColors.White))
            Text(h.sub, Modifier.padding(top = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = TagColors.Outline))
        }
    }
}
