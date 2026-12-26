package com.microtag.listener

/** Apps a dashboard tile knows by package, so one tile covers a whole family rather than a single app. */
object AppFamilies {
    private val vpn = setOf(
        "ch.protonvpn.android", "com.nordvpn.android", "net.mullvad.mullvadvpn", "com.wireguard.android",
        "com.surfshark.vpnclient.android", "com.expressvpn.vpn", "com.windscribe.vpn", "com.cloudflare.onedotonedotonedotone",
        "com.tailscale.ipn", "com.privateinternetaccess.android", "de.blinkt.openvpn", "net.openvpn.openvpn"
    )
    private val workout = setOf(
        "com.strava", "com.garmin.android.apps.connectmobile", "com.sec.android.app.shealth", "com.google.android.apps.fitness",
        "com.fitbit.FitbitMobile", "com.nike.plusgps", "de.komoot.android", "com.onepeloton.callisto",
        "com.huami.watch.hmwatchmanager", "com.xiaomi.wearable", "com.runtastic.android", "com.mapmyrun.android2"
    )

    private val clock = setOf(
        "com.google.android.deskclock", "com.android.deskclock", "com.sec.android.app.clockpackage",
        "com.coloros.alarmclock", "com.oneplus.deskclock", "com.miui.clock"
    )

    fun isClock(pkg: String) = pkg in clock
    fun isVpn(pkg: String) = pkg in vpn
    fun isWorkout(pkg: String) = pkg in workout || pkg.contains("workout") || pkg.contains("fitness")
}
