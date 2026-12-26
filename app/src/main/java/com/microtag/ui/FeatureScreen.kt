package com.microtag.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.microtag.core.Feature
import com.microtag.core.Features
import com.microtag.core.MicrotagPrefs

/** The screen behind a tile that does several things: the tile's main switch, then one for each thing. */
@Composable
fun FeatureScreen(title: String, tile: String, features: List<Feature>, prefs: MicrotagPrefs, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var tick by remember { mutableIntStateOf(0) }
    val on = remember(tick) { prefs.isAppEnabled(tile) }
    SubScreen(onBack, spacing = 10.dp) {
        FormGap(12)
        FormTitle(title)
        FormSwitch("$title tile", null, on) { prefs.setAppEnabled(tile, it); tick++ }
        if (on) {
            FormLabel("What it shows")
            features.forEach { f ->
                val checked = remember(tick) { Features.isOn(prefs, tile, f) }
                FormSwitch(f.title, f.sub, checked, f.icon) { prefs.setAppEnabled(Features.key(tile, f), it); tick++ }
            }
        }
    }
}
