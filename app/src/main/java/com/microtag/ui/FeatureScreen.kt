package com.microtag.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.microtag.core.Feature
import com.microtag.core.Features
import com.microtag.core.MicrotagPrefs
import com.microtag.streaks.UsageSessions

/** The screen behind a tile that does several things: the tile's main switch, then one for each thing. */
@Composable
fun FeatureScreen(title: String, tile: String, groups: List<List<Feature>>, prefs: MicrotagPrefs, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var tick by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val on = remember(tick) { prefs.isAppEnabled(tile) }
    SubScreen(onBack, spacing = 10.dp) {
        FormGap(12)
        FormTitle(title)
        InterlockedRows(listOf(Item("$title tile", null, on, { prefs.setAppEnabled(tile, it); tick++ })))
        if (on) {
            FormLabel("What it shows")
            groups.forEachIndexed { g, features ->
                // The Settings shell, without its headings: each block wears the next accent in turn.
                TileTone(g % 3) {
                    InterlockedRows(features.map { f ->
                        Item(f.title, f.sub, remember(tick) { Features.isOn(prefs, tile, f) }, { it: Boolean ->
                            prefs.setAppEnabled(Features.key(tile, f), it); tick++
                            // Android has no dialog for usage access, so switching this on opens the page that grants it.
                            if (it && f.id == "usage" && !UsageSessions.hasAccess(context)) {
                                runCatching { context.startActivity(UsageSessions.settingsIntent(context)) }
                            }
                        }, icon = f.icon)
                    })
                }
            }
        }
    }
}
