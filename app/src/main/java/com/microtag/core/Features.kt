package com.microtag.core

import com.microtag.R

/** The switches inside a dashboard tile's own screen. Each is stored as "<tile key>.<id>", under the tile's main switch. */
data class Feature(val id: String, val title: String, val sub: String, val byDefault: Boolean = true) {
    /** The same drawable on the switch and, by name, on the chip. */
    val icon: Int get() = Features.icons.getValue(id)
}

object Features {
    /** Grouped by kind: each group is drawn as one block of rows, without a heading. */
    val systemGroups = listOf(
        listOf(
            Feature("volume", "Volume number", "The exact level as you press the buttons."),
            Feature("dnd", "Do Not Disturb", "Stays up while it is on.")
        ),
        listOf(
            Feature("torch", "Torch", "Stays up while the torch is on, with its level and Off."),
            Feature("dark", "Torch in the dark", "Offers the torch when the light sensor reads zero.", byDefault = false)
        ),
        listOf(
            Feature("chargeEta", "Time to full", "When you plug in."),
            Feature("charge80", "At 80%", "A good point to unplug."),
            Feature("chargeFull", "Full", "When the battery reaches 100%.")
        ),
        listOf(
            Feature("heat", "Phone is hot", "When it starts slowing itself down.")
        ),
        listOf(
            Feature("alarm", "Next alarm", "When an alarm is set or changed."),
            Feature("timers", "Timers and stopwatch", "Your clock app's running timer, kept in the status bar.")
        )
    )
    val networkGroups = listOf(
        listOf(
            Feature("sessions", "VPN sessions", "The country your VPN app says it is connected to."),
            Feature("vpn", "VPN dropped", "When traffic stops going through the VPN.")
        ),
        listOf(
            Feature("offline", "No internet", "Connected, but nothing gets through."),
            Feature("portal", "Wi-Fi sign-in", "Networks that want you to log in first."),
            Feature("mobile", "Mobile data", "When Wi-Fi drops and data takes over."),
            Feature("weak", "Weak Wi-Fi", "When the signal gets poor."),
            Feature("roaming", "Roaming", "When mobile data starts roaming."),
            Feature("dns", "Private DNS off", "When it stops being used.")
        ),
        listOf(
            Feature("speed", "Live speed", "While something is transferring.", byDefault = false),
            Feature("usage", "Data used today", "Every 500 MB of mobile data. Needs usage access.", byDefault = false)
        )
    )
    val system = systemGroups.flatten()
    val network = networkGroups.flatten()

    internal val icons = mapOf(
        "volume" to R.drawable.ic_feat_volume,
        "torch" to R.drawable.ic_feat_torch,
        "chargeEta" to R.drawable.ic_feat_charge,
        "charge80" to R.drawable.ic_feat_charge80,
        "chargeFull" to R.drawable.ic_feat_chargefull,
        "dnd" to R.drawable.ic_feat_dnd,
        "alarm" to R.drawable.ic_feat_alarm,
        "timers" to R.drawable.ic_feat_timers,
        "heat" to R.drawable.ic_feat_heat,
        "dark" to R.drawable.ic_feat_dark,
        "sessions" to R.drawable.ic_feat_sessions,
        "vpn" to R.drawable.ic_feat_vpn,
        "offline" to R.drawable.ic_feat_offline,
        "portal" to R.drawable.ic_feat_portal,
        "mobile" to R.drawable.ic_feat_mobile,
        "weak" to R.drawable.ic_feat_weak,
        "roaming" to R.drawable.ic_feat_roaming,
        "dns" to R.drawable.ic_feat_dns,
        "speed" to R.drawable.ic_feat_speed,
        "usage" to R.drawable.ic_feat_usage
    )

    fun key(tile: String, f: Feature) = "$tile.${f.id}"

    fun isOn(prefs: MicrotagPrefs, tile: String, f: Feature) = prefs.isAppEnabled(key(tile, f), f.byDefault)

    /** The features running now: none when the tile itself is off. */
    fun on(prefs: MicrotagPrefs, tile: String, all: List<Feature>): Set<String> =
        if (!prefs.isAppEnabled(tile)) emptySet() else all.filter { isOn(prefs, tile, it) }.map { it.id }.toSet()
}
