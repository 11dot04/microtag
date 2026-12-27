package com.microtag.listener

import android.content.Context
import android.content.Intent
import android.os.SystemClock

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

    @Volatile
    private var vpnProviders: Set<String> = emptySet()
    private var vpnReadAt = 0L

    /** Apps that ship a VPN service. Asked of Android again at most every ten minutes, so a new one is picked up. */
    fun readVpnApps(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (vpnReadAt != 0L && now - vpnReadAt < 600_000L) return
        vpnReadAt = now
        vpnProviders = runCatching {
            context.packageManager.queryIntentServices(Intent("android.net.VpnService"), 0).map { it.serviceInfo.packageName }.toSet()
        }.getOrDefault(emptySet()) - context.packageName
    }

    /** Has a VPN service, though it may well do other things too: its notices have to show they are about the VPN. */
    fun hasVpnService(pkg: String) = pkg in vpnProviders

    fun isClock(pkg: String) = pkg in clock
    fun isVpn(pkg: String) = pkg in vpn
    fun isWorkout(pkg: String) = pkg in workout || pkg.contains("workout") || pkg.contains("fitness")
}
