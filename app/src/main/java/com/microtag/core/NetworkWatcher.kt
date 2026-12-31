package com.microtag.core

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import com.microtag.streaks.UsageSessions
import java.util.Calendar
import java.util.Locale

/**
 * The Network tile's own watching, next to what VPN apps post: changes to the connection (VPN dropped, no internet, sign-in
 * pages, weak Wi-Fi, mobile data, roaming, private DNS), the live speed, and the mobile data used today.
 */
object NetworkWatcher {
    private const val ID = 0x58_0011
    private const val SPEED_ID = 0x58_0012
    private const val USAGE_ID = 0x58_0013

    /** A change has to last this long before it is announced; switching networks flickers through several states. */
    private const val SETTLE_MS = 4_000L
    private const val SPEED_EVERY_MS = 3_000L
    /** Below this, in bytes a second, nothing worth a chip is moving. */
    private const val SPEED_FLOOR = 50_000L
    private const val USAGE_EVERY_MS = 5 * 60_000L
    private const val USAGE_STEP = 500_000_000L

    private val eventFeatures = setOf("portal", "vpn", "offline", "mobile", "weak", "roaming", "dns")

    private data class Link(
        val wifi: Boolean = false, val vpn: Boolean = false, val internet: Boolean = false, val portal: Boolean = false,
        val weak: Boolean = false, val roaming: Boolean = false, val privateDns: Boolean = false
    )

    private val handler = Handler(Looper.getMainLooper())
    private var context: Context? = null
    private var shown: (String) -> Unit = {}
    private var muted: () -> Boolean = { false }
    private var on: Set<String> = emptySet()
    private var caps: NetworkCapabilities? = null
    private var properties: LinkProperties? = null
    private var latest: Link? = null
    private var announced: Link? = null
    /** The icon of the event chip that is up, which says what it was about. */
    private var upIcon: String? = null
    private val settle = Runnable { announce() }

    private var lastBytes: Pair<Long, Long>? = null
    private var lastAt = 0L
    private var lastIface: String? = null
    private var quietReads = 0
    private var speedUp = false
    /** Set when the speed chip is swiped away: it stays away until the screen has been off. */
    private var hushed = false
    private var usageStep = -1L
    private var usageDay = -1

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            handler.post { caps = networkCapabilities; update() }
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            handler.post { properties = linkProperties; update() }
        }

        override fun onLost(network: Network) {
            handler.post { caps = null; properties = null; update() }
        }
    }

    private fun update() {
        if (context == null) return
        val c = caps
        val link = if (c == null) Link() else {
            val wifi = c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val strength = if (Build.VERSION.SDK_INT >= 29) c.signalStrength else NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED
            Link(
                wifi = wifi,
                vpn = c.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                internet = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                portal = c.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
                // Poor at -80 dBm, and not fine again until -72, so it does not flap at the edge.
                weak = wifi && strength != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED &&
                    (strength <= -80 || (latest?.weak == true && strength < -72)),
                roaming = Build.VERSION.SDK_INT >= 28 && c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                    !c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING),
                privateDns = Build.VERSION.SDK_INT >= 28 && properties?.isPrivateDnsActive == true
            )
        }
        if (link == latest) return
        latest = link
        handler.removeCallbacks(settle)
        handler.postDelayed(settle, SETTLE_MS)
    }

    private fun announce() {
        val ctx = context ?: return
        val now = latest ?: return
        val before = announced
        announced = now
        // The state found on start is not news.
        if (before == null || before == now) return
        // A chip goes as soon as what it said stops being true.
        val holds = when (upIcon) {
            "ic_feat_portal" -> now.portal
            "ic_feat_vpn" -> !now.vpn
            "ic_feat_offline" -> !now.internet
            "ic_feat_roaming" -> now.roaming
            "ic_feat_mobile" -> !now.wifi
            "ic_feat_dns" -> !now.privateDns
            "ic_feat_weak" -> now.weak
            else -> true
        }
        if (!holds) { MicrotagReminder.cancelCapsule(ctx, ID); upIcon = null }
        when {
            "portal" in on && now.portal && !before.portal -> post(ctx, "ic_feat_portal", "Sign in", "Wi-Fi needs a sign-in", "Open the network's page to get online.", 60)
            "vpn" in on && before.vpn && !now.vpn -> post(ctx, "ic_feat_vpn", "VPN off", "VPN disconnected", "Traffic is no longer going through the VPN.", 30)
            "offline" in on && !now.internet && before.internet -> post(ctx, "ic_feat_offline", "Offline", "No internet", if (now.wifi) "Connected to Wi-Fi, but nothing gets through." else "There is no connection.", 30)
            "roaming" in on && now.roaming && !before.roaming -> post(ctx, "ic_feat_roaming", "Roaming", "Roaming", "Mobile data may cost more here.", 30)
            "mobile" in on && before.wifi && !now.wifi && now.internet -> post(ctx, "ic_feat_mobile", "Mobile", "On mobile data", "Wi-Fi dropped.", 8)
            "dns" in on && before.privateDns && !now.privateDns && before.internet && now.internet -> post(ctx, "ic_feat_dns", "DNS off", "Private DNS is off", "Lookups are no longer encrypted by it.", 30)
            "weak" in on && now.weak && !before.weak -> post(ctx, "ic_feat_weak", "Weak", "Weak Wi-Fi", "The signal is poor here.", 15)
        }
    }

    private val speedTick = object : Runnable {
        override fun run() {
            val ctx = context ?: return
            readSpeed(ctx)
            handler.postDelayed(this, SPEED_EVERY_MS)
        }
    }

    private fun readSpeed(ctx: Context) {
        if (!(ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive) {
            lastBytes = null
            hushed = false
            dropSpeed(ctx)
            return
        }
        // The default network's own counters where they can be read: the total counts VPN traffic twice.
        val iface = properties?.interfaceName
        var down = -1L
        var up = -1L
        if (Build.VERSION.SDK_INT >= 31 && iface != null) {
            down = TrafficStats.getRxBytes(iface)
            up = TrafficStats.getTxBytes(iface)
        }
        val used = if (down >= 0 && up >= 0) iface else null
        if (used == null) {
            down = TrafficStats.getTotalRxBytes()
            up = TrafficStats.getTotalTxBytes()
        }
        val at = SystemClock.elapsedRealtime()
        val before = lastBytes.takeIf { used == lastIface }
        val ms = at - lastAt
        lastBytes = down to up
        lastAt = at
        lastIface = used
        if (before == null || ms <= 0) return
        val downRate = ((down - before.first) * 1000 / ms).coerceAtLeast(0)
        val upRate = ((up - before.second) * 1000 / ms).coerceAtLeast(0)
        if (maxOf(downRate, upRate) < SPEED_FLOOR) {
            if (++quietReads >= 3) dropSpeed(ctx)
            return
        }
        quietReads = 0
        val notifications = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (speedUp && notifications.activeNotifications.none { it.id == SPEED_ID }) hushed = true
        if (muted()) return dropSpeed(ctx)
        if (hushed) return
        val main = if (downRate >= upRate) "\u2193${short(downRate)}" else "\u2191${short(upRate)}"
        MicrotagReminder.showCapsule(
            context = ctx, pillText = main, title = "Network speed",
            content = "\u2193 ${short(downRate)}/s\n\u2191 ${short(upRate)}/s",
            notificationId = SPEED_ID, iconName = "ic_feat_speed", contentIntent = tap(ctx), showAppName = false,
            metrics = listOf(MetricSpec("Down", "${short(downRate)}/s"), MetricSpec("Up", "${short(upRate)}/s"))
        )
        if (!speedUp) shown("speed")
        speedUp = true
    }

    private fun dropSpeed(ctx: Context) {
        if (speedUp) MicrotagReminder.cancelCapsule(ctx, SPEED_ID)
        speedUp = false
        quietReads = 0
    }

    private val usageTick = object : Runnable {
        override fun run() {
            val ctx = context ?: return
            readUsage(ctx)
            handler.postDelayed(this, USAGE_EVERY_MS)
        }
    }

    private fun readUsage(ctx: Context) {
        if (Build.VERSION.SDK_INT < 29 || !UsageSessions.hasAccess(ctx)) return
        val midnight = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val day = midnight.get(Calendar.DAY_OF_YEAR)
        val used = runCatching {
            @Suppress("DEPRECATION")
            val bucket = (ctx.getSystemService(Context.NETWORK_STATS_SERVICE) as NetworkStatsManager)
                .querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, midnight.timeInMillis, System.currentTimeMillis())
            bucket.rxBytes + bucket.txBytes
        }.getOrNull() ?: return
        val step = used / USAGE_STEP
        // The first reading is where counting starts; a new day starts from nothing.
        val before = if (usageDay == day) usageStep else if (usageDay == -1) step else 0L
        usageDay = day
        usageStep = step
        if (step <= before || muted()) return
        val amount = if (used >= 1_000_000_000L) String.format(Locale.US, "%.1f GB", used / 1e9) else "${used / 1_000_000} MB"
        MicrotagReminder.showCapsule(
            context = ctx, pillText = amount, title = "$amount of mobile data today", content = "Counted since midnight.",
            notificationId = USAGE_ID, timeoutSeconds = 30, iconName = "ic_feat_usage", contentIntent = tap(ctx), showAppName = false
        )
        shown("usage")
    }

    /** "820K", "1.2M": short enough for the chip. */
    private fun short(bytes: Long): String = when {
        bytes >= 10_000_000 -> "${bytes / 1_000_000}M"
        bytes >= 1_000_000 -> String.format(Locale.US, "%.1fM", bytes / 1e6)
        else -> "${bytes / 1_000}K"
    }

    /** Starts or stops to match the tile. Safe to call again. */
    fun refresh(ctx: Context, features: Set<String>, isMuted: () -> Boolean, onShown: (String) -> Unit) {
        muted = isMuted
        shown = onShown
        val changed = features != on
        on = features
        if (features.none { it in eventFeatures || it == "speed" || it == "usage" }) return stop()
        val app = ctx.applicationContext
        if (context == null) {
            context = app
            listOf(ID, SPEED_ID, USAGE_ID).forEach { MicrotagReminder.cancelCapsule(app, it) } // left up by an earlier run
            runCatching { (app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).registerDefaultNetworkCallback(callback) }
        } else if (!changed) return
        handler.removeCallbacks(speedTick)
        handler.removeCallbacks(usageTick)
        if ("speed" in on) handler.post(speedTick) else dropSpeed(app)
        if ("usage" in on) handler.post(usageTick) else MicrotagReminder.cancelCapsule(app, USAGE_ID)
    }

    fun stop() {
        val app = context ?: return
        context = null
        runCatching { (app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(callback) }
        handler.removeCallbacksAndMessages(null)
        caps = null
        properties = null
        latest = null
        announced = null
        lastBytes = null
        hushed = false
        speedUp = false
        quietReads = 0
        listOf(ID, SPEED_ID, USAGE_ID).forEach { MicrotagReminder.cancelCapsule(app, it) }
    }

    private fun tap(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx, ID, Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun post(ctx: Context, icon: String, pill: String, title: String, content: String, seconds: Int) {
        if (muted()) return
        upIcon = icon
        MicrotagReminder.showCapsule(
            context = ctx, pillText = pill, title = title, content = content, notificationId = ID,
            timeoutSeconds = seconds, iconName = icon, contentIntent = tap(ctx), showAppName = false
        )
        shown("network")
    }
}
