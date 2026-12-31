package com.microtag.listener

import android.app.Notification
import android.app.PendingIntent
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.microtag.core.Dismissals
import com.microtag.core.Interceptions
import com.microtag.core.MicrotagLog
import com.microtag.core.MicrotagLog.Decision
import com.microtag.core.MicrotagPrefs
import com.microtag.core.MicrotagReminder
import com.microtag.inspect.InspectEngine
import com.microtag.meds.MedicationReceiver
import com.microtag.core.TileGate
import com.microtag.ai.Ai
import com.microtag.rules.MatchResult
import com.microtag.rules.NotificationSamples
import com.microtag.rules.NotificationShape
import com.microtag.rules.UserRule
import com.microtag.rules.UserRules
import com.microtag.rules.AppIcons
import com.microtag.streaks.StreakStore
import com.microtag.calendar.CalendarCountdown
import com.microtag.rules.RuleEngine
import com.microtag.shizuku.ShizukuBridge
import com.microtag.ui.TagKeys
import com.microtag.ui.TagSettings
import androidx.core.content.ContextCompat
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

class MicrotagNotificationService : NotificationListenerService() {

    private lateinit var prefs: MicrotagPrefs
    private lateinit var settings: TagSettings
    private val handler = Handler(Looper.getMainLooper())

    // sbn.key -> owning dashboard tile / source package of the capsule we posted for it
    private val tiles = ConcurrentHashMap<String, String>()
    private val pkgs = ConcurrentHashMap<String, String>()
    // sbn.key -> pending "come back after the refresh interval" task
    private val deferred = ConcurrentHashMap<String, Runnable>()
    // sbn.key -> when the pill text last changed (drives the refresh interval, unlike lastShownAt)
    private val pillChangedAt = ConcurrentHashMap<String, Long>()

    // Held in a field on purpose: SharedPreferences keeps listeners weakly.
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        handler.post { onPrefChanged(key) }
    }

    private var ringerReceiverRegistered = false
    private var lastRingerMode = -1
    private val ringerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            onRingerChanged()
        }
    }

    // sbn.key -> signature of what we last showed (skip identical re-posts)
    private val lastShown = ConcurrentHashMap<String, String>()
    // sbn.key -> last title/content we showed, and when we last posted (for throttling)
    private val lastContent = ConcurrentHashMap<String, String>()
    private val lastShownAt = ConcurrentHashMap<String, Long>()
    // sbn.key -> capsule notification id we posted for it
    private val capsuleIds = ConcurrentHashMap<String, Int>()
    // keys whose capsule expires by itself (timeoutSeconds > 0)
    private val timedKeys = ConcurrentHashMap.newKeySet<String>()

    private val pollTask = object : Runnable {
        override fun run() {
            val power = getSystemService(Context.POWER_SERVICE) as PowerManager
            val delay = when {
                // Disengaged: everything comes down. Night hours / Battery Saver: the same, OTP aside. Check back slowly.
                settings.quietReason() != null -> {
                    val keepOtp = !settings.paused
                    tiles.filter { !(keepOtp && it.value == MicrotagPrefs.KEY_OTP) }.keys.toList().forEach(::clearCapsule)
                    QUIET_POLL_MS
                }
                !power.isInteractive -> { pollActiveNotifications(); IDLE_POLL_MS }
                else -> { pollActiveNotifications(); POLL_INTERVAL_MS }
            }
            // The last two hours' streak countdown follows along; it does nothing the rest of the day.
            com.microtag.streaks.StreakNudge.follow(applicationContext)
            com.microtag.core.SystemWatcher.tick()
            handler.postDelayed(this, delay)
        }
    }

    // Battery Saver flipping on or off should take effect at once, not at the next slow poll.
    private var powerReceiverRegistered = false
    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handler.removeCallbacks(pollTask)
            handler.post(pollTask)
        }
    }

    /** One interception per capsule session. Transient chips (OTP, songs, DMs) count each new headline. */
    private fun countsAsNew(key: String, tile: String?, timeoutSeconds: Int, headlineChanged: Boolean): Boolean {
        // Counted already and not over? Persisted, so a restart or an update does not count it again.
        if (!Interceptions.isOpen(key)) return true
        return timeoutSeconds > 0 && headlineChanged && tile != MicrotagPrefs.KEY_DOWNLOADS && tile != TagKeys.UPLOADS
    }

    /** OTP codes still come through at night and on Battery Saver; a manual Disengage stops them too. Everything else waits. */
    private fun quiet(tile: String?): Boolean =
        if (tile == MicrotagPrefs.KEY_OTP) settings.paused else settings.quietReason() != null

    override fun onCreate() {
        super.onCreate()
        prefs = MicrotagPrefs(applicationContext)
        settings = TagSettings(applicationContext)
        MicrotagLog.init(applicationContext)
        Interceptions.init(applicationContext)
        UserRules.init(applicationContext)
        Ai.init(applicationContext)
        migrateInterceptions()
        RuleEngine.init(applicationContext)
        CountryCodes.init(applicationContext)
        getSharedPreferences("microtag_prefs", Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(prefsListener)
        getSharedPreferences("tag_settings", Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(prefsListener)
        getSharedPreferences("microtag_weather", Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(prefsListener)
    }

    /** When the system last (re)connected us. Notifications it replays just after that were posted earlier. */
    private var connectedAt = 0L

    override fun onListenerConnected() {
        super.onListenerConnected()
        connectedAt = System.currentTimeMillis()
        Log.i(TAG, "Listener connected")
        handler.post { adoptCapsules() }
        com.microtag.core.NewYear.arm(applicationContext)
        handler.removeCallbacks(pollTask)
        handler.post(pollTask)
        if (!powerReceiverRegistered) {
            ContextCompat.registerReceiver(
                this, powerReceiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            powerReceiverRegistered = true
        }
        startSideSources()
        MomentsWatcher.start(applicationContext)
        // Pins survive a reboot: put back whatever is still pinned.
        try { com.microtag.inspect.PinEngine.restore(applicationContext) } catch (e: Exception) { Log.w(TAG, "Pin restore failed", e) }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.w(TAG, "Listener disconnected, requesting rebind")
        MicrotagLog.flush()
        handler.removeCallbacks(pollTask)
        try {
            requestRebind(ComponentName(this, MicrotagNotificationService::class.java))
        } catch (e: Exception) {
            Log.e(TAG, "Rebind failed", e)
        }
    }

    override fun onDestroy() {
        getSharedPreferences("microtag_prefs", Context.MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(prefsListener)
        getSharedPreferences("tag_settings", Context.MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(prefsListener)
        getSharedPreferences("microtag_weather", Context.MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(prefsListener)
        handler.removeCallbacksAndMessages(null)
        if (powerReceiverRegistered) {
            try { unregisterReceiver(powerReceiver) } catch (_: Exception) {}
            powerReceiverRegistered = false
        }
        setRingerWatching(false)
        BluetoothWatcher.stop()
        WeatherWatcher.stop()
        com.microtag.core.SystemWatcher.stop()
        com.microtag.core.NetworkWatcher.stop()
        MomentsWatcher.stop(applicationContext)
        CalendarCountdown.stop()
        MicrotagLog.flush()
        super.onDestroy()
    }

    // ---- Sources that don't come from a notification --------------------------------------------

    private fun startSideSources() {
        ShizukuBridge.init(applicationContext)
        CalendarCountdown.start(applicationContext)
        setRingerWatching(prefs.isAppEnabled(TagKeys.SOUND_MODE))
        BluetoothWatcher.refresh(applicationContext)
        WeatherWatcher.refresh(applicationContext)
        watchSystem()
        watchNetwork()
    }

    private fun watchSystem() = com.microtag.core.SystemWatcher.refresh(
        applicationContext, com.microtag.core.Features.on(prefs, MicrotagPrefs.KEY_SYSTEM, com.microtag.core.Features.system), { settings.quietReason() != null }
    ) { source -> if (Interceptions.debounced(source, 5_000L)) bump(source, packageName, "SYSTEM") }

    private fun watchNetwork() = com.microtag.core.NetworkWatcher.refresh(
        applicationContext, com.microtag.core.Features.on(prefs, MicrotagPrefs.KEY_NETWORK, com.microtag.core.Features.network), { settings.quietReason() != null }
    ) { source -> if (Interceptions.debounced(source, 5_000L)) bump(source, packageName, "NETWORK") }

    private fun setRingerWatching(on: Boolean) {
        if (on == ringerReceiverRegistered) return
        if (on) {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            lastRingerMode = am.ringerMode // sticky broadcast would replay this; only changes count
            ContextCompat.registerReceiver(
                this, ringerReceiver, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } else {
            try { unregisterReceiver(ringerReceiver) } catch (_: Exception) {}
            MicrotagReminder.cancelCapsule(applicationContext, RINGER_CAPSULE_ID)
        }
        ringerReceiverRegistered = on
    }

    private fun onRingerChanged() {
        if (!prefs.isAppEnabled(TagKeys.SOUND_MODE)) return
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val mode = am.ringerMode
        if (mode == lastRingerMode) return
        lastRingerMode = mode

        val (name, pill, icon) = when (mode) {
            AudioManager.RINGER_MODE_NORMAL -> Triple("ring", "Ring", "ic_ringer_ring")
            AudioManager.RINGER_MODE_VIBRATE -> Triple("vibrate", "Vibrate", "ic_ringer_vibrate")
            else -> Triple("silent", "Silent", "ic_ringer_silent")
        }
        if (name !in settings.ringerModes) {
            MicrotagReminder.cancelCapsule(applicationContext, RINGER_CAPSULE_ID)
            return
        }
        // A ringer change is its own interception, but a burst of toggles is one.
        if (Interceptions.debounced("ringer", 5_000L)) bump("ringer", packageName, "RINGER")
        MicrotagReminder.showCapsule(
            context = applicationContext,
            pillText = pill,
            title = "Sound mode",
            content = pill,
            notificationId = RINGER_CAPSULE_ID,
            timeoutSeconds = 4,
            iconName = icon,
            contentIntent = settingsIntent(Settings.ACTION_SOUND_SETTINGS, 7103)
        )
    }

    // ---- Dashboard changes take effect immediately ----------------------------------------------

    private fun onPrefChanged(key: String?) {
        when {
            key == null -> {
                startSideSources()
                pollActiveNotifications()
            }
            key.startsWith("app_toggle_") -> {
                val tile = key.removePrefix("app_toggle_")
                val enabled = prefs.isAppEnabled(tile)
                // Turning a tile off ends its live capsule, not just future ones.
                if (!enabled) clearCapsulesOfTile(tile)
                when (tile) {
                    MicrotagPrefs.KEY_CLIPBOARD -> ShizukuBridge.refresh()
                    TagKeys.CALENDAR -> CalendarCountdown.refresh()
                    TagKeys.SOUND_MODE -> setRingerWatching(enabled)
                    TagKeys.BLUETOOTH -> BluetoothWatcher.refresh(applicationContext)
                    TagKeys.WEATHER -> WeatherWatcher.refresh(applicationContext)
                    MicrotagPrefs.KEY_SYSTEM -> watchSystem()
                    MicrotagPrefs.KEY_NETWORK -> watchNetwork()
                }
                // A switch inside the System or Network screen.
                if (tile.startsWith("${MicrotagPrefs.KEY_SYSTEM}.")) watchSystem()
                if (tile.startsWith("${MicrotagPrefs.KEY_NETWORK}.")) watchNetwork()
                if (tile == "${MicrotagPrefs.KEY_NETWORK}.sessions" && !prefs.isAppEnabled(tile)) clearCapsulesOfTile(MicrotagPrefs.KEY_NETWORK)
                if (tile == "${MicrotagPrefs.KEY_SYSTEM}.timers" && !prefs.isAppEnabled(tile)) clearCapsulesOfTile(MicrotagPrefs.KEY_SYSTEM)
                if (enabled) pollActiveNotifications()
            }
            key == "streak_apps" -> {
                val picked = settings.streakApps
                val stale = tiles.filter { it.value == TagKeys.STREAKS }.keys
                    .filter { k -> picked.none { it.equals(pkgs[k], ignoreCase = true) } }
                stale.forEach(::clearCapsule)
                pollActiveNotifications()
            }
            // The place or units were changed on the dashboard (Auto, a picked city, °C/°F).
            key == "place" -> WeatherWatcher.refresh(applicationContext)
            key == "weather_from_system" -> {
                WeatherWatcher.refresh(applicationContext)   // starts or stops the API chip
                clearCapsulesOfTile(TagKeys.WEATHER)
                pollActiveNotifications()
            }
            key == "weather_interval_min" -> {
                WeatherWatcher.refresh(applicationContext)
                cancelAllDeferred()
                pollActiveNotifications()
            }
            key == "strava_metric" -> {
                // Force a re-evaluation so the chip switches metric right away.
                tiles.filter { it.value == MicrotagPrefs.KEY_HEALTH }.keys.forEach {
                    lastShown.remove(it); lastContent.remove(it)
                }
                pollActiveNotifications()
            }
            key == "ringer_modes" -> {
                lastRingerMode = -1
                if (ringerReceiverRegistered) {
                    val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    lastRingerMode = am.ringerMode
                }
            }
            key == "calendar_lead_min" || key == "calendar_excluded" -> CalendarCountdown.refresh()
            key in TagSettings.QUIET_KEYS -> {
                handler.removeCallbacks(pollTask); handler.post(pollTask)
                // The things TAG starts by itself follow the same switch.
                CalendarCountdown.refresh()
                if (settings.quietReason() != null) MicrotagReminder.cancelCapsule(applicationContext, InspectEngine.CLIPBOARD_ID)
                MedicationReceiver.refresh(applicationContext)
            }
        }
    }

    private fun clearCapsulesOfTile(tile: String) {
        tiles.filter { it.value == tile }.keys.forEach(::clearCapsule)
    }

    override fun onInterruptionFilterChanged(interruptionFilter: Int) {
        super.onInterruptionFilterChanged(interruptionFilter)
        handler.post { com.microtag.core.SystemWatcher.tick() }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return
        if (isReplay(sbn)) {
            Log.d(TAG, "SKIP   ${sbn.packageName} (posted before TAG reconnected)")
            return
        }
        try {
            process(sbn)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to process ${sbn.key}", e)
        }
    }

    /**
     * After an automatic restart the system hands back the notifications still in the shade. A one-off one (not ongoing)
     * that was posted well before we reconnected was almost certainly lifted already, and is too late to lift now.
     * Ongoing ones are still read: they are live state, and polling and adoption handle them.
     */
    private fun isReplay(sbn: StatusBarNotification): Boolean {
        if (isOurs(sbn.packageName) || sbn.isOngoing) return false
        if (capsuleIds.containsKey(sbn.key)) return false
        val now = System.currentTimeMillis()
        return now - connectedAt < REPLAY_WINDOW_MS && sbn.postTime < connectedAt - REPLAY_GRACE_MS
    }

    /** This app, and its release or debug twin when both are installed: a chip from one must never be read by the other. */
    private fun isOurs(pkg: String) = pkg == packageName || pkg == "com.microtag" || pkg == "com.microtag.debug"

    /** The reason tells an app taking its own notification down from the person swiping it away; a streak app doing the former means the streak is safe. */
    override fun onNotificationRemoved(sbn: StatusBarNotification?, rankingMap: NotificationListenerService.RankingMap?, reason: Int) {
        if (sbn != null && !isOurs(sbn.packageName) && (reason == NotificationListenerService.REASON_APP_CANCEL || reason == NotificationListenerService.REASON_APP_CANCEL_ALL)) {
            runCatching {
                val pkg = sbn.packageName
                if (TileGate.isOn(prefs, TagKeys.STREAKS) && settings.streakApps.any { it.equals(pkg, ignoreCase = true) }) {
                    val ex = sbn.notification.extras
                    StreakStore.onWithdrawn(
                        applicationContext, pkg,
                        ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                        ex.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                    )
                }
            }
        }
        super.onNotificationRemoved(sbn, rankingMap, reason)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        if (sbn == null || isOurs(sbn.packageName)) return

        Interceptions.end(sbn.key)
        Dismissals.unmute(applicationContext, capsuleIdFor(sbn.key))
        val id = capsuleIds[sbn.key]
        if (id != null) MicrotagReminder.cancelTicker(id)
        cancelDeferred(sbn.key)

        // Timed capsules (OTP, songs...) expire on their own; everything else follows the source.
        if (!timedKeys.contains(sbn.key)) {
            if (capsuleIds.containsKey(sbn.key)) {
                logDecision(sbn, "REMOVED", Decision.CLEARED, "source notification removed")
            }
            clearCapsule(sbn.key)
        } else {
            lastShown.remove(sbn.key)
            capsuleIds.remove(sbn.key)
            timedKeys.remove(sbn.key)
            tiles.remove(sbn.key)
            pkgs.remove(sbn.key)
            pillChangedAt.remove(sbn.key)
        }
    }

    // Some apps update in ways that never trigger a fresh post event, so re-check ongoing ones.
    private fun pollActiveNotifications() {
        val active = try {
            activeNotifications
        } catch (e: Exception) {
            Log.w(TAG, "Poll failed reading active notifications", e)
            null
        } ?: return

        sweepOrphans(active)
        for (sbn in active) {
            if (isOurs(sbn.packageName) || !sbn.isOngoing) continue
            try {
                process(sbn)
            } catch (e: Exception) {
                Log.e(TAG, "Poll failed for ${sbn.key}", e)
            }
        }
    }

    private fun sourceKeyOf(sbn: StatusBarNotification): String? =
        sbn.notification?.extras?.getString(MicrotagReminder.EXTRA_SOURCE_KEY)

    /** Takes down capsules whose source is gone: a removal TAG slept through, or one that arrived while it was restarting. */
    private fun sweepOrphans(active: Array<StatusBarNotification>) {
        val live = active.filter { it.packageName != packageName }.map { it.key }.toSet()
        for (mine in active) {
            if (mine.packageName != packageName) continue
            val source = sourceKeyOf(mine) ?: continue
            if (source in live) continue
            clearCapsule(source)
            MicrotagReminder.cancelCapsule(applicationContext, mine.id)
        }
    }

    /** After a restart: take ownership of capsules still up, and re-read their sources so stale ones are cleared. */
    private fun adoptCapsules() {
        val active = try { activeNotifications } catch (e: Exception) { null } ?: return
        Dismissals.keepOnly(applicationContext, active.filter { it.packageName != packageName }.map { capsuleIdFor(it.key) }.toSet())
        for (mine in active) {
            if (mine.packageName != packageName) continue
            val key = sourceKeyOf(mine) ?: continue
            val source = active.firstOrNull { it.key == key } ?: continue
            if (capsuleIds.containsKey(key)) continue
            capsuleIds[key] = mine.id
            lastShown[key] = ""
            try { process(source) } catch (e: Exception) { Log.e(TAG, "Adopt failed for $key", e) }
        }
        sweepOrphans(active)
    }

    /**
     * Whether [name] is the song last lifted for [pkg]. Pausing, resuming or a player re-posting its controls must not lift
     * the same song again. Kept on disk, so a restart does not forget it; two quiet hours do.
     */
    private fun sameTrack(pkg: String, name: String): Boolean {
        val sp = getSharedPreferences("microtag_last_track", Context.MODE_PRIVATE)
        val track = name.trim().lowercase()
        val now = System.currentTimeMillis()
        val same = sp.getString(pkg, null) == track && now - sp.getLong("$pkg.at", 0L) < SAME_TRACK_MS
        sp.edit().putString(pkg, track).putLong("$pkg.at", now).apply()
        return same
    }

    private fun process(sbn: StatusBarNotification) {
        val pkg = sbn.packageName ?: return
        if (isOurs(pkg)) return // never react to our own capsules
        val notif = sbn.notification ?: return
        Interceptions.touch(sbn.key) // still there: keeps its session alive
        val extras = notif.extras ?: return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val id = capsuleIdFor(sbn.key)

        // Night hours / Battery Saver: stay silent, except for OTP codes.
        AppFamilies.readVpnApps(applicationContext)
        val routedTile = CapsuleParser.tileFor(pkg, extras, notif.channelId)
        if (quiet(routedTile)) {
            if (capsuleIds.containsKey(sbn.key)) clearCapsule(sbn.key)
            logDecision(sbn, "PARSER", Decision.SKIPPED, "quiet: ${settings.quietReason()}")
            return
        }

        // Messaging and SMS apps post their unread notices afresh after a reboot, with yesterday's time still on them.
        if (routedTile == MicrotagPrefs.KEY_OTP && !sbn.isOngoing && !capsuleIds.containsKey(sbn.key) &&
            notif.`when` > 0 && System.currentTimeMillis() - notif.`when` > STALE_MESSAGE_MS
        ) {
            logDecision(sbn, "PARSER", Decision.SKIPPED, "an old message posted again")
            return
        }

        // One weather chip, from one source. By default it comes from Open-Meteo and the weather app's own notification
        // is left alone; with "System weather notification" on it is the other way round.
        if (routedTile == TagKeys.WEATHER && WeatherWatcher.usesApi(applicationContext)) {
            logDecision(sbn, "PARSER", Decision.SKIPPED, "weather chip comes from Open-Meteo (system weather is off in Settings)")
            return
        }

        // Streaks: one reader for any app the person picked. A chip shows when something changed (a new day, a risk, a loss),
        // not on every repeated reminder. Text that is not about a streak falls through to the rules below.
        if (TileGate.isOn(prefs, TagKeys.STREAKS) && settings.streakApps.any { it.equals(pkg, ignoreCase = true) } && StreakStore.reads(title, text)) {
            val sig = "streak|$title|$text"
            if (lastShown[sbn.key] == sig) return
            lastShown[sbn.key] = sig
            val show = StreakStore.onNotification(applicationContext, pkg, title, text)
            if (show == null) {
                logDecision(sbn, "STREAK", Decision.UNCHANGED, "streak: nothing new to show")
                return
            }
            val countKey = "streak:$pkg:${show.day}"
            if (!Interceptions.isOpen(countKey)) bump(countKey, pkg, "STREAK")
            val timeout = if (show.urgent) 30 else 12
            capsuleIds[sbn.key] = id
            remember(sbn.key, pkg, TagKeys.STREAKS)
            trackTimeout(sbn.key, timeout)
            logDecision(sbn, "STREAK", Decision.PROMOTED, "streak: ${show.title}", show.pill, null)
            MicrotagReminder.showCapsule(
                context = applicationContext,
                pillText = show.pill,
                title = show.title,
                content = show.content,
                notificationId = id,
                timeoutSeconds = timeout,
                iconName = "ic_capsule_bolt",
                customIcon = AppIcons.icon(applicationContext, pkg),
                sourcePackage = pkg,
                sourceIntent = notif.contentIntent,
                showAppName = true
            )
            return
        }

        // 1. Dynamic rules (custom_rules.json). The gate runs before each rule's regex, so a rule
        //    that is off (tile off, app not picked for streaks) is never matched against the text.
        //    Rules the person made (UserRules) come first, then the built-in file.
        val shape = shapeOf(notif)
        NotificationSamples.record(pkg, title, text, shape, ongoing = sbn.isOngoing) // memory only, for the rule builder's sample picker
        val userMatch = UserRules.evaluate(applicationContext, pkg, title, text, shape, ongoing = sbn.isOngoing)
        val match = userMatch?.let {
            MatchResult(pillText = it.pill, iconName = if (it.rule.iconMode == UserRule.IconMode.MATERIAL) "ic_capsule_bolt" else it.rule.iconName, timeoutSeconds = if (it.rule.ongoing) 0 else it.rule.timeoutSeconds, tile = UserRules.TILE)
        } ?: RuleEngine.evaluate(pkg, title, text) { rule ->
            TileGate.ruleAllowed(applicationContext, prefs, settings, rule)
        }
        if (match != null) {
            // Messaging apps route to the OTP tile, which quiet hours let through for codes. A rule of the person's own on such an
            // app is not a code, so it waits like everything else.
            if (userMatch != null && settings.quietReason() != null) {
                if (capsuleIds.containsKey(sbn.key)) clearCapsule(sbn.key)
                logDecision(sbn, "RULE", Decision.SKIPPED, "quiet: ${settings.quietReason()}", match.pillText, match.iconName)
                return
            }
            // A sequence follows one app's run of notifications as one progress chip, so it is not tied to this notification.
            if (userMatch != null && userMatch.rule.isSequence) {
                handleSequence(sbn, userMatch.rule, title, text, notif.contentIntent)
                return
            }
            if (match.timeoutSeconds == 0 && Dismissals.isMuted(applicationContext, id)) {
                logDecision(sbn, "RULE", Decision.SKIPPED, "you dismissed this one", match.pillText, match.iconName)
                return
            }
            // Say which rule fired, so the log answers "why did this match".
            val who = userMatch?.let { "your rule \"${it.rule.name}\"" } ?: "a built-in rule"
            val ruleId = userMatch?.rule?.id.orEmpty()
            val signature = "${match.pillText}|$title|$text|${match.iconName}"
            if (lastShown[sbn.key] == signature) {
                logDecision(sbn, "RULE", Decision.UNCHANGED, "$who matched, same as last shown",
                    match.pillText, match.iconName, ruleId)
                return
            }
            if (throttled(sbn, match.tile, if (userMatch?.rule?.ongoing == true) ONGOING_MIN_MS else 0L)) {
                logDecision(sbn, "RULE", Decision.UNCHANGED, "$who matched, held back by refresh interval",
                    match.pillText, match.iconName, ruleId)
                return
            }
            // Same pill as before (only the text moved on, e.g. a VPN's duration) is an update, not a new interception.
            val pillChanged = lastShown[sbn.key]?.startsWith("${match.pillText}|") != true
            val isNew = countsAsNew(sbn.key, match.tile, match.timeoutSeconds, pillChanged)
            Log.d(TAG, "RULE   $pkg pill='${match.pillText}' icon=${match.iconName}")
            logDecision(sbn, "RULE", if (isNew) Decision.PROMOTED else Decision.UNCHANGED,
                if (isNew) "$who matched" else "$who matched, update to a live capsule",
                match.pillText, match.iconName, ruleId)
            lastShown[sbn.key] = signature
            lastShownAt[sbn.key] = System.currentTimeMillis()
            pillChangedAt[sbn.key] = System.currentTimeMillis()
            capsuleIds[sbn.key] = id
            remember(sbn.key, pkg, match.tile)
            trackTimeout(sbn.key, match.timeoutSeconds)
            if (isNew) bump(sbn.key, pkg, "RULE")
            // A rule of the person's own can wear the app's monochrome icon, and can ask the model for a better pill.
            val ruleIcon = userMatch?.let { UserRules.iconFor(applicationContext, it.rule) }
            val showName = userMatch?.let { it.rule.iconMode != UserRule.IconMode.APP } ?: namesApp(match.tile)
            fun post(pill: String) = MicrotagReminder.showCapsule(
                context = applicationContext,
                pillText = pill,
                title = title.ifBlank { MicrotagReminder.appLabel(applicationContext, pkg) },
                content = text,
                notificationId = id,
                timeoutSeconds = match.timeoutSeconds,
                iconName = match.iconName,
                customIcon = ruleIcon,
                sourcePackage = pkg,
                sourceIntent = notif.contentIntent,
                showAppName = showName,
                sourceKey = if (match.timeoutSeconds == 0) sbn.key else null
            )
            post(match.pillText)
            if (userMatch?.aiCandidate == true) {
                Ai.condenseAsync(userMatch.rule.appLabel, title, text, match.pillText) { better ->
                    if (capsuleIds[sbn.key] == id) post(better)
                }
            }
            return
        }

        // 2. Capsule parser. The owning tile is known from package/extras alone, so an off tile
        //    never reaches the parser.
        if (!TileGate.isOn(prefs, routedTile)) {
            if (capsuleIds.containsKey(sbn.key)) clearCapsule(sbn.key)
            logDecision(sbn, "PARSER", Decision.SKIPPED, "tile is off in dashboard")
            return
        }

        val parsed = CapsuleParser.parse(
            sbn,
            ParseContext(
                stravaMetric = settings.stravaMetric,
                calendarProviderActive = CalendarCountdown.isActive(applicationContext),
                calendarLeadMin = settings.calendarLeadMin,
                timers = "timers" in com.microtag.core.Features.on(prefs, MicrotagPrefs.KEY_SYSTEM, com.microtag.core.Features.system)
            )
        )
        if (parsed != null && parsed.tile == MicrotagPrefs.KEY_NETWORK &&
            "sessions" !in com.microtag.core.Features.on(prefs, MicrotagPrefs.KEY_NETWORK, com.microtag.core.Features.network)
        ) {
            if (capsuleIds.containsKey(sbn.key)) clearCapsule(sbn.key)
            logDecision(sbn, "PARSER", Decision.SKIPPED, "VPN sessions are off", parsed.pillText, parsed.iconName)
            return
        }
        if (parsed != null) {
            // System UI notifications only get their tile after parsing (bluetooth / DND).
            if (!TileGate.isOn(prefs, parsed.tile)) {
                logDecision(sbn, "PARSER", Decision.SKIPPED, "tile is off in dashboard",
                    parsed.pillText, parsed.iconName)
                return
            }

            if ((parsed.timeoutSeconds == 0 || parsed.progress != null) && Dismissals.isMuted(applicationContext, id)) {
                logDecision(sbn, "PARSER", Decision.SKIPPED, "you dismissed this one", parsed.pillText, parsed.iconName)
                return
            }

            if (routedTile == TagKeys.SONG_NEXT || routedTile == TagKeys.AMBIENT_MUSIC) {
                // The song's name alone: players change the second line while paused, buffering or loading artwork.
                // A recognised song has the same title every time, so there it is the content.
                if (sameTrack(pkg, if (routedTile == TagKeys.SONG_NEXT) parsed.title else parsed.content)) {
                    logDecision(sbn, "PARSER", Decision.UNCHANGED, "same track (paused, resumed or controls re-posted)", parsed.pillText, parsed.iconName)
                    return
                }
            }

            // A pill/icon change posts immediately. Title/content-only changes (e.g. Strava's
            // per-second timer) are throttled so we don't re-post the capsule every second.
            val headline = "${parsed.pillText}|${parsed.iconName}"
            val content = "${parsed.title}|${parsed.content}"
            val now = System.currentTimeMillis()
            val headlineSame = lastShown[sbn.key] == headline
            val contentSame = lastContent[sbn.key] == content
            val recentlyPosted = now - (lastShownAt[sbn.key] ?: 0L) < contentRefreshMs(parsed.tile)
            if (headlineSame && (contentSame || recentlyPosted)) {
                logDecision(sbn, "PARSER", Decision.UNCHANGED,
                    if (contentSame) "same as last shown" else "same pill, content refresh throttled",
                    parsed.pillText, parsed.iconName)
                return
            }
            if (!headlineSame && throttled(sbn, parsed.tile)) {
                logDecision(sbn, "PARSER", Decision.UNCHANGED, "held back by refresh interval",
                    parsed.pillText, parsed.iconName)
                return
            }
            val isNew = countsAsNew(sbn.key, parsed.tile, parsed.timeoutSeconds, !headlineSame)
            Log.d(TAG, "PARSER $pkg pill='${parsed.pillText}' icon=${parsed.iconName}")
            logDecision(sbn, "PARSER", if (isNew) Decision.PROMOTED else Decision.UNCHANGED,
                if (headlineSame) "content refresh" else if (isNew) "parser produced a capsule" else "pill changed on a live capsule",
                parsed.pillText, parsed.iconName)
            lastShown[sbn.key] = headline
            lastContent[sbn.key] = content
            lastShownAt[sbn.key] = now
            // A content-only refresh must not restart the weather interval.
            if (!headlineSame) pillChangedAt[sbn.key] = now
            capsuleIds[sbn.key] = id
            remember(sbn.key, pkg, parsed.tile)
            trackTimeout(sbn.key, parsed.timeoutSeconds)

            if (isNew) bump(sbn.key, pkg, "PARSER")
            // System capsules (Bluetooth, DND, battery) open the matching settings page; every other
            // capsule names its app and opens what the original notification would have opened.
            val isSystem = pkg == "com.android.bluetooth" || pkg == "com.android.systemui"
            MicrotagReminder.showCapsule(
                context = applicationContext,
                pillText = parsed.pillText,
                title = parsed.title,
                content = parsed.content,
                notificationId = id,
                timeoutSeconds = parsed.timeoutSeconds,
                iconName = parsed.iconName,
                customIcon = null,
                detailPayload = parsed.payload,
                chronometerTargetMillis = parsed.chronometerTargetMillis,
                chronometerSinceMillis = parsed.chronometerSinceMillis,
                actions = parsed.actions,
                sourcePackage = if (isSystem) null else pkg,
                sourceIntent = if (isSystem) systemTap(pkg, "${parsed.title} ${parsed.content}") else notif.contentIntent,
                showAppName = namesApp(parsed.tile),
                progress = parsed.progress,
                sourceKey = if (parsed.timeoutSeconds == 0) sbn.key else null,
                tone = parsed.tone,
                metrics = parsed.metrics
            )
            return
        }

        // 3. Simple fallbacks (Teams / Maps)
        val handled = when {
            pkg == "com.microsoft.teams" && prefs.isAppEnabled(MicrotagPrefs.KEY_TEAMS) ->
                handleTeams(sbn, id, title, text)
            pkg == "com.google.android.apps.maps" && prefs.isAppEnabled(MicrotagPrefs.KEY_MAPS) ->
                handleMaps(sbn, id, title, text)
            else -> false
        }
        if (handled) return

        // The source stopped matching anything (VPN disconnected, call ended, workout stopped...)
        Dismissals.unmute(applicationContext, id)
        if (lastShown.containsKey(sbn.key) && !timedKeys.contains(sbn.key)) {
            Log.d(TAG, "CLEAR  $pkg (no longer matches)")
            logDecision(sbn, "PARSER", Decision.CLEARED, "source no longer matches any rule or parser")
            clearCapsule(sbn.key)
        } else {
            // A song source that was not read as a song says why, so a rule that works where the built-in one did not can be compared.
            val why = if (NowPlaying.isSource(pkg, notif.channelId, title))
                NowPlaying.whyNot(title, text, extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()) else null
            logDecision(sbn, "NONE", Decision.IGNORED, if (why != null) "song source, but $why" else "no rule, parser or fallback matched")
        }
    }

    /**
     * Once: the old log's promoted sessions become history in the new store, and the old counter carries over.
     * Sessions are folded the way Stats used to: a key's later updates inside 30 minutes belong to the first.
     */
    private fun migrateInterceptions() {
        if (Interceptions.migrated(applicationContext)) return
        val lastSeen = HashMap<String, Long>()
        val history = ArrayList<com.microtag.core.InterceptionBook.Record>()
        MicrotagLog.snapshot().filter { it.decision == Decision.PROMOTED }.sortedBy { it.timeMs }.forEach { e ->
            val previous = lastSeen[e.key]
            lastSeen[e.key] = e.timeMs
            if (previous == null || e.timeMs - previous > 30 * 60 * 1000L) history.add(com.microtag.core.InterceptionBook.Record(e.timeMs, e.pkg, e.path))
        }
        Interceptions.migrate(applicationContext, history)
    }

    /** One interception, written to the store at once. See [Interceptions] for what counts as one. */
    private fun bump(key: String, pkg: String, path: String) {
        Interceptions.record(applicationContext, key, pkg, path)
        MomentsWatcher.intercepted(applicationContext)
    }

    /**
     * The card names its source app only where the pill itself can't say it: a streak (which app?) and a transfer
     * (which app is downloading or backing up?). A workout or VPN pill already carries its own icon.
     */
    private fun namesApp(tile: String?): Boolean =
        tile == TagKeys.STREAKS || tile == MicrotagPrefs.KEY_DOWNLOADS || tile == TagKeys.UPLOADS

    private fun remember(key: String, pkg: String, tile: String?) {
        pkgs[key] = pkg
        if (tile != null) tiles[key] = tile else tiles.remove(key)
    }

    /**
     * How soon a content-only change may be posted again. Strava's and the VPN's cards carry live numbers (pace, speeds), so
     * while the screen is on they follow the source second by second; everything else, and the screen being off, waits.
     */
    private fun contentRefreshMs(tile: String?): Long {
        val live = tile == MicrotagPrefs.KEY_HEALTH || tile == MicrotagPrefs.KEY_NETWORK
        if (!live) return CONTENT_REFRESH_MS
        val on = (getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
        return if (on) LIVE_REFRESH_MS else CONTENT_REFRESH_MS
    }

    // ---- Refresh interval (weather) -------------------------------------------------------------

    private fun intervalMsFor(tile: String?): Long =
        if (tile == TagKeys.WEATHER) settings.weatherIntervalMin * 60_000L else 0L

    /**
     * True when this tile only updates every N minutes and the last update was more recent than that.
     * The first capsule for a notification shows immediately; later changes wait for the interval.
     * A deferred re-check is scheduled so the update still lands when the interval is up.
     */
    private fun throttled(sbn: StatusBarNotification, tile: String?, minMs: Long = 0L): Boolean {
        val interval = maxOf(intervalMsFor(tile), minMs)
        if (interval <= 0L) return false
        if (!capsuleIds.containsKey(sbn.key)) return false
        val last = pillChangedAt[sbn.key] ?: return false
        val remaining = interval - (System.currentTimeMillis() - last)
        if (remaining <= 0L) return false
        scheduleDeferred(sbn.key, remaining)
        return true
    }

    private fun scheduleDeferred(key: String, delayMs: Long) {
        if (deferred.containsKey(key)) return
        val task = Runnable {
            deferred.remove(key)
            val sbn = try { activeNotifications?.firstOrNull { it.key == key } } catch (e: Exception) { null }
            if (sbn != null) {
                try { process(sbn) } catch (e: Exception) { Log.e(TAG, "Deferred process failed", e) }
            }
        }
        deferred[key] = task
        handler.postDelayed(task, delayMs + 100L)
    }

    private fun cancelDeferred(key: String) {
        deferred.remove(key)?.let { handler.removeCallbacks(it) }
    }

    private fun cancelAllDeferred() {
        deferred.values.forEach { handler.removeCallbacks(it) }
        deferred.clear()
    }

    // ---- Where a tap should land ----------------------------------------------------------------

    private fun settingsIntent(action: String, requestCode: Int): PendingIntent? = try {
        PendingIntent.getActivity(
            applicationContext, requestCode,
            Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    } catch (_: Exception) {
        null
    }

    private fun systemTap(pkg: String, text: String): PendingIntent? {
        val t = text.lowercase()
        return when {
            pkg == "com.android.bluetooth" || t.contains("bluetooth") ->
                settingsIntent(Settings.ACTION_BLUETOOTH_SETTINGS, 7101)
            t.contains("batter") || t.contains("charg") ->
                settingsIntent(Intent.ACTION_POWER_USAGE_SUMMARY, 7102)
            else -> settingsIntent(Settings.ACTION_SOUND_SETTINGS, 7103)
        }
    }

    private fun handleTeams(sbn: StatusBarNotification, id: Int, title: String, text: String): Boolean {
        if (!(title.contains("meeting", ignoreCase = true) || text.contains("call", ignoreCase = true))) {
            return false
        }
        val signature = "Teams Live|$title|$text"
        if (lastShown[sbn.key] == signature) {
            logDecision(sbn, "FALLBACK", Decision.UNCHANGED, "Teams, same as last shown", "Teams Live")
            return true
        }
        val isNew = !capsuleIds.containsKey(sbn.key)
        logDecision(sbn, "FALLBACK", if (isNew) Decision.PROMOTED else Decision.UNCHANGED,
            if (isNew) "Teams meeting/call fallback" else "Teams update on a live capsule", "Teams Live")
        lastShown[sbn.key] = signature
        capsuleIds[sbn.key] = id
        trackTimeout(sbn.key, 15)
        remember(sbn.key, sbn.packageName, MicrotagPrefs.KEY_TEAMS)
        if (isNew) bump(sbn.key, sbn.packageName, "FALLBACK")
        MicrotagReminder.showCapsule(
            context = applicationContext,
            pillText = "Teams Live",
            title = title.ifBlank { "Microsoft Teams" },
            content = text,
            notificationId = id,
            timeoutSeconds = 15,
            actions = sbn.notification.actions?.toList() ?: emptyList(),
            sourcePackage = sbn.packageName,
            sourceIntent = sbn.notification.contentIntent,
            showAppName = false
        )
        return true
    }

    private fun handleMaps(sbn: StatusBarNotification, id: Int, title: String, text: String): Boolean {
        if (!sbn.isOngoing) return false
        val signature = "Nav|$title|$text"
        if (lastShown[sbn.key] == signature) {
            logDecision(sbn, "FALLBACK", Decision.UNCHANGED, "Maps, same as last shown", "Nav")
            return true
        }
        val isNew = !capsuleIds.containsKey(sbn.key)
        logDecision(sbn, "FALLBACK", if (isNew) Decision.PROMOTED else Decision.UNCHANGED,
            if (isNew) "Maps ongoing navigation fallback" else "Maps update on a live capsule", "Nav")
        lastShown[sbn.key] = signature
        capsuleIds[sbn.key] = id
        trackTimeout(sbn.key, 10)
        remember(sbn.key, sbn.packageName, MicrotagPrefs.KEY_MAPS)
        if (isNew) bump(sbn.key, sbn.packageName, "FALLBACK")
        MicrotagReminder.showCapsule(
            context = applicationContext,
            pillText = "Nav",
            title = title,
            content = text,
            notificationId = id,
            timeoutSeconds = 10,
            sourcePackage = sbn.packageName,
            sourceIntent = sbn.notification.contentIntent,
            showAppName = false
        )
        return true
    }

    private fun clearCapsule(key: String) {
        val id = capsuleIds.remove(key)
        lastShown.remove(key)
        lastContent.remove(key)
        lastShownAt.remove(key)
        timedKeys.remove(key)
        tiles.remove(key)
        pkgs.remove(key)
        pillChangedAt.remove(key)
        cancelDeferred(key)
        if (id != null) {
            MicrotagReminder.cancelTicker(id)
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.cancel(id)
        }
    }

    /** One segmented progress chip per sequence rule, moved on by whichever of its stages the app's notifications reach. */
    private fun handleSequence(sbn: StatusBarNotification, rule: UserRule, title: String, text: String, intent: android.app.PendingIntent?) {
        val sp = applicationContext.getSharedPreferences("microtag_sequences", MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val state = com.microtag.rules.Sequence.State.decode(sp.getString(rule.id, null))
        val body = when (rule.field) {
            UserRule.Field.TITLE -> title
            UserRule.Field.TEXT -> text
            else -> "$title $text".trim()
        }
        val rxs = rule.stages.map { com.microtag.rules.SafeRegex.compile(it.regex, rule.ignoreCase).getOrNull() }
        val r = com.microtag.rules.Sequence.advance(rule.stages.size, state, now, { i ->
            rxs[i]?.let { com.microtag.rules.SafeRegex.find(it, body) is com.microtag.rules.SafeRegex.Outcome.Found } == true
        }, body)
        if (r == null) {
            logDecision(sbn, "SEQUENCE", Decision.UNCHANGED, "sequence \"${rule.name}\": no new stage")
            return
        }
        val (u, next) = r
        val id = 0x5E9000 + (rule.id.hashCode() and 0xFFF)
        if (Dismissals.isMuted(applicationContext, id) && !u.finished) {
            logDecision(sbn, "SEQUENCE", Decision.SKIPPED, "you dismissed this one")
            return
        }
        sp.edit().putString(rule.id, next.encode()).apply()
        val stage = rule.stages[u.stage]
        val started = state.stage < 0 || now - state.atMs > com.microtag.rules.Sequence.IDLE_RESET_MS || state.stage >= rule.stages.size - 1
        if (started) bump("seq:${rule.id}", sbn.packageName, "SEQUENCE")
        logDecision(sbn, "SEQUENCE", Decision.PROMOTED, "sequence \"${rule.name}\": ${stage.label} (${u.filled}/${u.total})", stage.label, null)
        // A stage can have an icon of its own; one that is not saved yet is fetched now and shows from the next stage.
        val stageIcon = stage.icon.takeIf { it.isNotBlank() }?.let { n ->
            com.microtag.rules.MaterialIcons.icon(applicationContext, n) ?: run { Thread { com.microtag.rules.MaterialIcons.fetch(applicationContext, n) }.start(); null }
        }
        MicrotagReminder.showCapsule(
            context = applicationContext,
            pillText = u.etaMin?.takeIf { !u.finished }?.let { "${it}m" } ?: stage.label,
            title = rule.name.ifBlank { rule.appLabel },
            content = listOfNotNull(stage.label, "step ${u.filled} of ${u.total}", u.etaMin?.takeIf { !u.finished }?.let { "about $it min" }).joinToString(" · "),
            notificationId = id,
            timeoutSeconds = if (u.finished) com.microtag.rules.Sequence.DONE_SHOW_SECONDS else 0,
            iconName = "ic_capsule_bolt",
            customIcon = stageIcon ?: UserRules.iconFor(applicationContext, rule),
            sourcePackage = sbn.packageName,
            sourceIntent = intent,
            showAppName = stageIcon != null || rule.iconMode != UserRule.IconMode.APP,
            progress = u.percent,
            progressSegments = u.total
        )
        if (u.finished) Dismissals.unmute(applicationContext, id)
    }

    private fun trackTimeout(key: String, timeoutSeconds: Int) {
        if (timeoutSeconds > 0) timedKeys.add(key) else timedKeys.remove(key)
    }

    // Unique per source notification (package + id + tag), so apps can't overwrite each other.
    private fun capsuleIdFor(key: String): Int {
        val h = key.hashCode()
        return if (h == Int.MIN_VALUE) 0 else abs(h)
    }

    // ---- Logging -----------------------------------------------------------------------------

    private fun logDecision(
        sbn: StatusBarNotification,
        path: String,
        decision: Decision,
        reason: String,
        pill: String? = null,
        icon: String? = null,
        ruleId: String = ""
    ) {
        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val sub = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString().orEmpty()
        // UNCHANGED entries drop title/text so per-second timers don't defeat the log's repeat-collapsing.
        val quiet = decision == Decision.UNCHANGED
        MicrotagLog.add(
            key = sbn.key,
            pkg = sbn.packageName.orEmpty(),
            path = path,
            decision = decision,
            reason = reason,
            pill = pill,
            icon = icon,
            title = if (quiet) "" else title,
            text = if (quiet) "" else if (sub.isNotBlank()) "$text | sub: $sub" else text,
            meta = metaOf(sbn),
            ruleId = ruleId
        )
    }

    /**
     * What the notification is made of beyond its two lines: the style it was posted in, who sent the latest message
     * (or who is calling) and the chat's name. Rules can read these as fields, and the builder suggests presets from them.
     */
    private fun shapeOf(n: Notification): NotificationShape {
        val x = n.extras ?: return NotificationShape.NONE
        return try {
            val tmpl = x.getString(Notification.EXTRA_TEMPLATE)?.substringAfterLast('$').orEmpty()
            var sender = ""
            when (tmpl) {
                "MessagingStyle" -> {
                    @Suppress("DEPRECATION")
                    val arr = x.getParcelableArray(Notification.EXTRA_MESSAGES)
                    val last = arr?.let { Notification.MessagingStyle.Message.getMessagesFromBundleArray(it).lastOrNull() }
                    sender = (if (Build.VERSION.SDK_INT >= 28) last?.senderPerson?.name else null)?.toString()
                        ?: last?.sender?.toString().orEmpty()
                }
                "CallStyle" -> if (Build.VERSION.SDK_INT >= 31) {
                    @Suppress("DEPRECATION")
                    sender = (x.getParcelable<android.app.Person>(Notification.EXTRA_CALL_PERSON))?.name?.toString().orEmpty()
                }
            }
            NotificationShape(
                template = tmpl,
                category = n.category.orEmpty(),
                sender = sender,
                conversation = x.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString().orEmpty(),
                group = x.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION),
                bar = x.getInt(Notification.EXTRA_PROGRESS_MAX, 0) > 0 || x.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE),
                timer = x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
            )
        } catch (e: Exception) {
            NotificationShape.NONE
        }
    }

    private fun metaOf(sbn: StatusBarNotification): String {
        val n = sbn.notification ?: return ""
        val channel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) n.channelId.orEmpty() else ""
        val actions = n.actions?.joinToString("|") { it.title?.toString().orEmpty() }.orEmpty()
        val template = n.extras?.getString(Notification.EXTRA_TEMPLATE)
            ?.substringAfterLast('$').orEmpty()
        // 0x40000 = FLAG_PROMOTED_ONGOING: the source app is already showing its own Live Update
        val sourcePromoted = Build.VERSION.SDK_INT >= 36 && (n.flags and 0x40000) != 0
        return "ongoing=${sbn.isOngoing} clearable=${sbn.isClearable} cat=${n.category} " +
                "ch=$channel tmpl=$template promotedSrc=$sourcePromoted actions=[$actions]"
    }

    companion object {
        private const val TAG = "MicrotagListener"
        private const val STALE_MESSAGE_MS = 10 * 60_000L
        private const val SAME_TRACK_MS = 2 * 3_600_000L
        private const val REPLAY_WINDOW_MS = 30_000L   // after reconnecting, notifications replayed in this long are suspect
        private const val REPLAY_GRACE_MS = 5_000L     // posted this close to reconnecting still counts as new
        private const val ONGOING_MIN_MS = 5_000L     // an ongoing rule re-posts its chip at most this often
        private const val POLL_INTERVAL_MS = 3_000L
        private const val IDLE_POLL_MS = 10_000L    // screen off
        private const val QUIET_POLL_MS = 30_000L   // night hours / Battery Saver
        private const val CONTENT_REFRESH_MS = 10_000L
        private const val LIVE_REFRESH_MS = 1_000L     // Strava and VPN numbers, screen on
        private const val RINGER_CAPSULE_ID = 7_300_002
    }
}
