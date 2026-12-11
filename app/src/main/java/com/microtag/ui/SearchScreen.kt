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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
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

import androidx.compose.foundation.border
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
/** Which screen a search result opens. */
enum class SearchTarget { Dashboard, Settings, Inspect, Pin, Moments, Rules, Meds, Ai, Stats, Logs }

/** A result's destination, down to the tile, the setting, the rule or the log filter it points at. */
class SearchDest(
    val screen: SearchTarget,
    val tile: String? = null,
    val setting: String? = null,
    val ruleId: String? = null,
    val apps: Set<String> = emptySet(),
    val query: String = ""
)

/**
 * What the next screen should do when it opens, set by a search result and read once. The dashboard scrolls to the tile and
 * rings it, Settings scrolls to the row and rings it, Logs opens with the filters applied, Rules opens the rule.
 */
object SearchJump {
    var tile by mutableStateOf<String?>(null)
    var tileY by mutableFloatStateOf(-1f)
    var setting by mutableStateOf<String?>(null)
    var settingY by mutableFloatStateOf(-1f)
    var logApps by mutableStateOf<Set<String>>(emptySet())
    var logQuery by mutableStateOf("")
    var ruleId: String? = null

    fun clear() {
        tile = null; tileY = -1f; setting = null; settingY = -1f
        logApps = emptySet(); logQuery = ""; ruleId = null
    }

    fun go(d: SearchDest) {
        clear()
        tile = d.tile; setting = d.setting; ruleId = d.ruleId; logApps = d.apps; logQuery = d.query
    }
}

/** A ring on whatever a search result pointed at, and a note of where it sits so the screen can scroll to it. */
@Composable
fun Modifier.searchTarget(key: String, shape: androidx.compose.ui.graphics.Shape): Modifier {
    val on = SearchJump.setting == key
    return this
        .onGloballyPositioned { if (on) SearchJump.settingY = it.positionInRoot().y }
        .then(if (on) Modifier.border(3.dp, TagColors.Lime, shape) else Modifier)
}

private class Hit(val title: String, val sub: String, val dest: SearchDest)

private class Entry(val title: String, val where: String, val dest: SearchDest, val words: String)

private fun setting(title: String, block: String, words: String = "") = Entry(title, "Settings · $block", SearchDest(SearchTarget.Settings, setting = title), words)
private fun tile(title: String, tile: String, words: String = "") = Entry(title, "Dashboard tile", SearchDest(SearchTarget.Dashboard, tile = tile), words)
private fun screen(title: String, target: SearchTarget, words: String = "") = Entry(title, "Screen", SearchDest(target), words)

private val INDEX = listOf(
    setting("Notification listener", "Permissions", "access permission read notifications"),
    setting("Post notifications", "Permissions", "permission chips live updates"),
    setting("Calendar", "Permissions", "events permission"),
    setting("Nearby devices", "Permissions", "bluetooth permission"),
    setting("Shizuku", "Permissions", "adb clipboard background"),
    setting("Read sensitive notifications", "Permissions", "otp codes redacted"),
    setting("Pause at night", "Battery", "quiet hours off from back on at schedule sleep"),
    setting("Pause on Battery Saver", "Battery", "power"),
    setting("Palette", "Look and feel", "colours theme accent"),
    setting("Typeface", "Look and feel", "font"),
    setting("Micrographics", "Look and feel", "dots field marks background"),
    setting("AMOLED black", "Look and feel", "dark theme pure black"),
    setting("Appearance", "Look and feel", "light dark mode"),
    setting("Dominant hand", "Look and feel", "left right handed side one-handed"),
    setting("Multicolour tiles", "Look and feel", "colours accents"),
    setting("Reduce motion", "Look and feel", "animation springs"),
    setting("Haptics", "Look and feel", "vibration"),
    setting("System weather notification", "Weather", "open-meteo source"),
    setting("Replay intro", "Intro", "onboarding welcome"),
    setting("TAG", "About", "about version licence"),
    tile("Discord calls", "Discord", "voice call"),
    tile("Weather", "Weather", "temperature forecast city"),
    tile("Streaks", "Streaks", "duolingo days"),
    tile("Strava", "Strava", "run ride activity"),
    tile("UPI credit", "UPI", "money payment rupee"),
    tile("Download speed", "Download", "network"),
    tile("Upload speed", "Upload", "network"),
    tile("OTP codes", "OTP", "2fa code verification"),
    tile("Print in progress", "Print", "3d printer"),
    tile("Clipboard context", "Clipboard", "copy"),
    tile("Events", "Events", "calendar countdown upcoming"),
    tile("Earbuds", "Earbuds", "bluetooth headphones battery"),
    tile("Sound mode", "Sound", "silent vibrate ring"),
    tile("Song up next", "Music", "music playing ambient now"),
    tile("ProtonVPN sessions", "Proton", "vpn"),
    screen("Rules", SearchTarget.Rules, "builder custom regex pattern chip"),
    screen("Inspect", SearchTarget.Inspect, "select text define wikipedia calculations colour clipboard"),
    screen("Pin", SearchTarget.Pin, "keep a code up ongoing"),
    screen("Meds", SearchTarget.Meds, "medicine dose reminder"),
    screen("AI", SearchTarget.Ai, "model key rule helper assistant"),
    screen("Moments", SearchTarget.Moments, "timer countdown"),
    screen("Stats", SearchTarget.Stats, "count intercepted interceptions poster"),
    screen("Logs", SearchTarget.Logs, "history decisions debug")
)

private fun hay(vararg s: String) = s.joinToString(" ").lowercase()

/** One search box over the settings, the tiles, your rules and the recent log. A result goes straight to the thing it found. */
@Composable
fun SearchScreen(onBack: () -> Unit, onOpen: (SearchDest) -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val logs = remember { runCatching { MicrotagLog.snapshot() }.getOrDefault(emptyList()) }
    val labels = remember {
        val pm = context.packageManager
        logs.map { it.pkg }.distinct().associateWith { p ->
            runCatching { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() }.getOrDefault(p.substringAfterLast('.'))
        }
    }
    val rulesAll = remember { runCatching { UserRules.book(context).all() }.getOrDefault(emptyList()) }

    val q = query.trim().lowercase()
    val terms = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
    fun matches(h: String) = terms.isNotEmpty() && terms.all { h.contains(it) }

    val features = if (terms.isEmpty()) emptyList() else INDEX
        .filter { matches(hay(it.title, it.where, it.words)) }
        .take(8).map { Hit(it.title, it.where, it.dest) }
    val rules = if (terms.isEmpty()) emptyList() else rulesAll
        .filter { matches(hay(it.name, it.appLabel, it.pkg, it.pill)) }
        .take(6).map { Hit(it.name.ifBlank { it.appLabel }, "Rule · " + it.appLabel, SearchDest(SearchTarget.Rules, ruleId = it.id)) }
    // The log, grouped by app: a match on the app's name opens its whole log, a match on the words opens the log with them typed in.
    val log = if (terms.isEmpty()) emptyList() else logs.groupBy { it.pkg }.mapNotNull { (pkg, es) ->
        val label = labels[pkg] ?: pkg
        val byApp = matches(hay(label, pkg))
        val hits = if (byApp) es else es.filter { matches(hay(it.title, it.text, it.reason)) }
        if (hits.isEmpty()) null else Triple(pkg, label, hits to byApp)
    }.sortedByDescending { it.third.first.size }.take(6).map { (pkg, label, p) ->
        val n = p.first.size
        Hit(label, "Log · " + (if (n == 1) "1 entry" else "$n entries") + (if (p.second) "" else " with \u201C$query\u201D"),
            SearchDest(SearchTarget.Logs, apps = setOf(pkg), query = if (p.second) "" else query.trim()))
    }

    SubScreen(onBack, spacing = 10.dp) {
        FormGap(12)
        FormTitle("Search")
        FormField(query, { query = it }, "Settings, tiles, rules, recent log", modifier = Modifier.focusRequester(focus))
        if (terms.isEmpty()) {
            FormCaption("Type to look through settings, tiles, your rules and the recent log. A result opens the thing itself.")
        } else if (features.isEmpty() && rules.isEmpty() && log.isEmpty()) {
            FormCaption("Nothing matches \u201C$query\u201D.")
        } else {
            Group("Settings, tiles and screens", features, onOpen)
            Group("Rules", rules, onOpen)
            Group("Log", log, onOpen)
        }
    }
}

@Composable
private fun Group(label: String, hits: List<Hit>, onOpen: (SearchDest) -> Unit) {
    if (hits.isEmpty()) return
    FormLabel(label)
    hits.forEach { h ->
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(TagColors.Surface)
                .clickable { onOpen(h.dest) }
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            Text(h.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = TagColors.White))
            Text(h.sub, Modifier.padding(top = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = TagColors.Outline))
        }
    }
}
