package com.microtag.core

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.provider.Settings

/** The Network tile's own watching, next to what VPN apps post: VPN dropped, no internet, sign-in pages, and falling back to mobile data. */
object NetworkWatcher {
    private const val ID = 0x58_0011
    /** A change has to last this long before it is announced; switching networks flickers through several states. */
    private const val SETTLE_MS = 4_000L

    private data class Link(val wifi: Boolean, val vpn: Boolean, val internet: Boolean, val portal: Boolean)

    private val handler = Handler(Looper.getMainLooper())
    private var context: Context? = null
    private var shown: (String) -> Unit = {}
    private var muted: () -> Boolean = { false }
    private var on: Set<String> = emptySet()
    private var latest: Link? = null
    private var announced: Link? = null
    private val settle = Runnable { announce() }

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            change(
                Link(
                    wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                    vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                    internet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                    portal = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
                )
            )
        }

        override fun onLost(network: Network) = change(Link(wifi = false, vpn = false, internet = false, portal = false))
    }

    private fun change(link: Link) {
        handler.post {
            if (link == latest) return@post
            latest = link
            handler.removeCallbacks(settle)
            handler.postDelayed(settle, SETTLE_MS)
        }
    }

    private fun announce() {
        val ctx = context ?: return
        val now = latest ?: return
        val before = announced
        announced = now
        // The state found on start is not news.
        if (before == null || before == now) return
        when {
            "portal" in on && now.portal && !before.portal -> post(ctx, "ic_feat_portal", "Sign in", "Wi-Fi needs a sign-in", "Open the network's page to get online.", 60)
            "vpn" in on && before.vpn && !now.vpn -> post(ctx, "ic_feat_vpn", "VPN off", "VPN disconnected", "Traffic is no longer going through the VPN.", 30)
            "offline" in on && !now.internet && before.internet -> post(ctx, "ic_feat_offline", "Offline", "No internet", if (now.wifi) "Connected to Wi-Fi, but nothing gets through." else "There is no connection.", 30)
            "mobile" in on && before.wifi && !now.wifi && now.internet -> post(ctx, "ic_feat_mobile", "Mobile", "On mobile data", "Wi-Fi dropped.", 8)
            now.internet && !before.internet -> MicrotagReminder.cancelCapsule(ctx, ID)
        }
    }

    /** Starts or stops to match the tile. Safe to call again. */
    fun refresh(ctx: Context, features: Set<String>, isMuted: () -> Boolean, onShown: (String) -> Unit) {
        muted = isMuted
        shown = onShown
        on = features
        if (features.none { it != "sessions" }) return stop()
        if (context != null) return
        val app = ctx.applicationContext
        context = app
        runCatching { (app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).registerDefaultNetworkCallback(callback) }
    }

    fun stop() {
        val app = context ?: return
        context = null
        runCatching { (app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).unregisterNetworkCallback(callback) }
        handler.removeCallbacks(settle)
        latest = null
        announced = null
        MicrotagReminder.cancelCapsule(app, ID)
    }

    private fun post(ctx: Context, icon: String, pill: String, title: String, content: String, seconds: Int) {
        if (muted()) return
        val tap = PendingIntent.getActivity(
            ctx, ID, Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        MicrotagReminder.showCapsule(
            context = ctx, pillText = pill, title = title, content = content, notificationId = ID,
            timeoutSeconds = seconds, iconName = icon, contentIntent = tap, showAppName = false
        )
        shown("network")
    }
}
