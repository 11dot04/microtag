package com.microtag.core

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.microtag.core.MicrotagLog.Decision
import com.microtag.ui.TagSettings

/** The System tile: volume, torch, charging, Do Not Disturb, the next alarm, heat, and a torch offer in the dark. None of it needs a permission. */
object SystemWatcher {
    private const val TORCH_ID = 0x58_0001
    private const val CHARGE_ID = 0x58_0002
    private const val HEAT_ID = 0x58_0003
    private const val VOLUME_ID = 0x58_0004
    private const val DND_ID = 0x58_0005
    private const val ALARM_ID = 0x58_0006
    private const val DARK_ID = 0x58_0007
    private const val ACTION_TORCH_OFF = "com.microtag.TORCH_OFF"
    private const val ACTION_TORCH_ON = "com.microtag.TORCH_ON"
    private const val ACTION_TORCH_UP = "com.microtag.TORCH_UP"
    private const val ACTION_TORCH_DOWN = "com.microtag.TORCH_DOWN"
    private const val ACTION_VOLUME = "android.media.VOLUME_CHANGED_ACTION"
    // Smartspacer's reading of "dark". Many sensors never get down to zero in a dark room.
    private const val DARK_BELOW_LUX = 4f

    private var on: Set<String> = emptySet()
    private var lastAlarm = 0L
    /** Offered for this spell of dark: a swipe is not asked twice until it has been light, or the screen has been off. */
    private var darkOffered = false
    private var darkPending = false
    private var brightPending = false
    private var dndUp = false
    private var lux = -1f
    /** The time-to-full estimate TAG makes itself, for phones where Android has none: the first level seen change, and when. */
    private var etaFrom: Pair<Long, Int>? = null
    private var etaShown = false
    private var sensing = false
    private val handler = Handler(Looper.getMainLooper())

    private var context: Context? = null
    private var shown: (String) -> Unit = {}
    private var muted: () -> Boolean = { false }
    private var torchId: String? = null
    private var torchOn = false
    private var lastLevel = -1
    private var torchLevel = 1
    private var torchMax = 1
    private var thermal: PowerManager.OnThermalStatusChangedListener? = null
    private var hot = false
    private var wasCharging = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            val ctx = context ?: return
            if (enabled == torchOn && cameraId == torchId) return
            if (!enabled && cameraId != torchId) return
            torchId = cameraId
            torchOn = enabled
            if (enabled) MicrotagReminder.cancelCapsule(ctx, DARK_ID)
            if (!enabled) return MicrotagReminder.cancelCapsule(ctx, TORCH_ID)
            showTorch(ctx, null)
        }

        // Android 13 and later: the strength, on phones whose torch has levels.
        override fun onTorchStrengthLevelChanged(cameraId: String, newStrengthLevel: Int) {
            val ctx = context ?: return
            if (torchOn && cameraId == torchId) showTorch(ctx, newStrengthLevel)
        }
    }

    private fun showTorch(ctx: Context, level: Int?) {
        if ("torch" !in on) return
        val id = torchId ?: return
        val cameras = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        torchMax = 1
        if (Build.VERSION.SDK_INT >= 33) {
            torchMax = runCatching { cameras.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) }.getOrNull() ?: 1
            torchLevel = level ?: runCatching { cameras.getTorchStrengthLevel(id) }.getOrDefault(torchMax)
        }
        val off = action(ctx, ACTION_TORCH_OFF, "Off")
        // A notification has no slider, so a phone whose torch has levels gets a step down and a step up.
        val actions = if (torchMax > 1) listOf(action(ctx, ACTION_TORCH_DOWN, "\u2212"), action(ctx, ACTION_TORCH_UP, "+"), off) else listOf(off)
        post(
            ctx, TORCH_ID, "ic_feat_torch", if (torchMax > 1) "Torch $torchLevel/$torchMax" else "Torch", "Torch is on",
            if (torchMax > 1) "Level $torchLevel of $torchMax" else "Tap Off when you are done.", 0, actions, count = level == null
        )
    }

    private fun stepTorch(app: Context, up: Boolean) {
        val id = torchId ?: return
        if (Build.VERSION.SDK_INT < 33 || !torchOn) return
        val step = (torchMax / 5).coerceAtLeast(1)
        val next = (torchLevel + if (up) step else -step).coerceIn(1, torchMax)
        runCatching { (app.getSystemService(Context.CAMERA_SERVICE) as CameraManager).turnOnTorchWithStrengthLevel(id, next) }
    }

    private fun action(ctx: Context, what: String, label: String): Notification.Action {
        val pi = PendingIntent.getBroadcast(
            ctx, TORCH_ID, Intent(what).setPackage(ctx.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(null as Icon?, label, pi).build()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val app = ctx.applicationContext
            when (intent.action) {
                ACTION_TORCH_OFF, ACTION_TORCH_ON -> {
                    val id = torchId ?: return
                    runCatching { (app.getSystemService(Context.CAMERA_SERVICE) as CameraManager).setTorchMode(id, intent.action == ACTION_TORCH_ON) }
                }
                ACTION_TORCH_UP, ACTION_TORCH_DOWN -> stepTorch(app, intent.action == ACTION_TORCH_UP)
                ACTION_VOLUME -> volume(app, intent)
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> dnd(app)
                AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED -> alarm(app, announce = true)
                Intent.ACTION_SCREEN_ON -> sense(app, true)
                Intent.ACTION_SCREEN_OFF -> sense(app, false)
                // The sensor only speaks when the light changes, so the unlock has to ask again with the last reading.
                // The sensor only speaks when the light changes, so the unlock asks again with the last reading.
                Intent.ACTION_USER_PRESENT -> {
                    sense(app, true)
                    if (lux >= 0f) onLux(app)
                }
                Intent.ACTION_BATTERY_CHANGED -> battery(app, intent)
            }
        }
    }

    private fun battery(app: Context, intent: Intent) {
        val max = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / max
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val before = lastLevel
        val wasPlugged = wasCharging
        lastLevel = level
        wasCharging = plugged
        // Only what changes while TAG is watching, never what is found on start.
        if (!plugged || before < 0) {
            if (!plugged && wasPlugged) MicrotagReminder.cancelCapsule(app, CHARGE_ID)
            return
        }
        if (!wasPlugged) { etaFrom = null; etaShown = false }
        else if ("chargeEta" in on && !etaShown && level > before && level < 98) estimate(app, level)
        when {
            !wasPlugged -> if ("chargeEta" in on) handler.postDelayed({ timeToFull(app, 3) }, 5_000L) // the estimate needs a moment
            before < 100 && level >= 100 -> if ("chargeFull" in on) post(app, CHARGE_ID, "ic_feat_chargefull", "Full", "Fully charged", "You can unplug now.", 30)
            before < 80 && level >= 80 -> if ("charge80" in on) post(app, CHARGE_ID, "ic_feat_charge80", "$level%", "Charged to $level%", "Unplug here to go easy on the battery.", 30)
        }
    }

    /** Time to full from how fast the level is climbing: two percent after the first change is enough to say. */
    private fun estimate(app: Context, level: Int) {
        val now = SystemClock.elapsedRealtime()
        val from = etaFrom ?: run { etaFrom = now to level; return }
        if (level - from.second < 2) return
        val mins = ((100 - level) * (now - from.first) / (level - from.second) / 60_000).coerceAtLeast(1)
        etaShown = true
        showTimeToFull(app, mins)
    }

    private fun showTimeToFull(app: Context, mins: Long) {
        val left = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
        post(app, CHARGE_ID, "ic_feat_charge", left, "Full in about $left", "Charging, at $lastLevel%.", 15)
    }

    private fun timeToFull(app: Context, tries: Int) {
        if (context == null || !wasCharging || etaShown || Build.VERSION.SDK_INT < 28) return
        val ms = (app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).computeChargeTimeRemaining()
        // Some phones have no estimate yet this soon after plugging in.
        if (ms <= 0) {
            if (tries > 1) handler.postDelayed({ timeToFull(app, tries - 1) }, 20_000L)
            return
        }
        etaShown = true
        showTimeToFull(app, (ms / 60_000).coerceAtLeast(1))
    }

    private fun volume(app: Context, intent: Intent) {
        if ("volume" !in on) return
        val stream = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
        val value = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
        if (value < 0 || value == intent.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1)) return
        val name = when (stream) {
            AudioManager.STREAM_MUSIC -> "Media"
            AudioManager.STREAM_RING -> "Ring"
            AudioManager.STREAM_ALARM -> "Alarm"
            AudioManager.STREAM_VOICE_CALL -> "Call"
            else -> return
        }
        val max = (app.getSystemService(Context.AUDIO_SERVICE) as AudioManager).getStreamMaxVolume(stream)
        post(app, VOLUME_ID, "ic_feat_volume", "$value/$max", "$name volume", "$value of $max", 3, count = false)
    }

    private fun dnd(app: Context) {
        val filter = (app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).currentInterruptionFilter
        if ("dnd" !in on || filter == NotificationManager.INTERRUPTION_FILTER_ALL || filter == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
            MicrotagReminder.cancelCapsule(app, DND_ID)
            dndUp = false
        } else if (!dndUp && !muted()) {
            post(app, DND_ID, "ic_feat_dnd", "DND", "Do Not Disturb is on", "Notifications are being held back.", 0)
            dndUp = true
        }
    }

    /** Looks again at what stays up, in case the system's own announcement never came. */
    fun tick() {
        dnd(context ?: return)
    }

    private fun alarm(app: Context, announce: Boolean) {
        val next = (app.getSystemService(Context.ALARM_SERVICE) as AlarmManager).nextAlarmClock?.triggerTime ?: 0L
        val changed = next != lastAlarm
        lastAlarm = next
        if (next == 0L) return MicrotagReminder.cancelCapsule(app, ALARM_ID)
        if (!announce || !changed || "alarm" !in on || next - System.currentTimeMillis() > 24 * 3600_000L) return
        val at = android.text.format.DateFormat.getTimeFormat(app).format(java.util.Date(next))
        post(app, ALARM_ID, "ic_feat_alarm", at, "Next alarm", "Set for $at.", 8)
    }

    private val light = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            lux = event.values.firstOrNull() ?: return
            onLux(context ?: return)
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private fun onLux(app: Context) {
        if (lux >= DARK_BELOW_LUX) {
            handler.removeCallbacks(offerTorch)
            darkPending = false
            // Light has to last a moment too, so a reading on the line does not flicker the chip.
            if (darkOffered && !brightPending) {
                brightPending = true
                handler.postDelayed(brightAgain, 1_000L)
            }
        } else {
            handler.removeCallbacks(brightAgain)
            brightPending = false
            // Dark has to last: a hand over the sensor is not a dark room.
            if (!darkPending && !darkOffered) {
                darkPending = true
                handler.postDelayed(offerTorch, 1_500L)
            }
        }
    }

    private val brightAgain = Runnable {
        brightPending = false
        endDark(context ?: return@Runnable)
    }

    private fun endDark(app: Context) {
        if (darkOffered) MicrotagReminder.cancelCapsule(app, DARK_ID)
        darkOffered = false
    }

    private val offerTorch = Runnable {
        darkPending = false
        val app = context ?: return@Runnable
        val why = when {
            torchOn -> "the torch is already on"
            torchId == null -> "no torch was found"
            // Night hours do not hold this back (dark is when it is wanted); Disengage does.
            TagSettings(app).paused -> "TAG is disengaged"
            else -> null
        }
        if (why != null) return@Runnable darkLog(app, why)
        darkOffered = true
        darkLog(app, "offered the torch at $lux lux")
        // Stays for as long as it is dark, locked or not.
        post(app, DARK_ID, "ic_feat_dark", "Torch?", "It is dark", "Turn the torch on?", 0, listOf(action(app, ACTION_TORCH_ON, "Turn on")), always = true)
    }

    private fun darkLog(app: Context, what: String) = MicrotagLog.add(
        key = "system:dark", pkg = app.packageName, path = "SYSTEM",
        decision = if (what.startsWith("offered the")) Decision.PROMOTED else Decision.SKIPPED,
        reason = "torch in the dark: $what", pill = null, icon = null, title = "Torch in the dark", text = "", meta = ""
    )

    private fun sense(app: Context, start: Boolean) {
        val manager = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        if (start && "dark" in on && !sensing) {
            val sensor = manager.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return darkLog(app, "this phone has no light sensor")
            sensing = manager.registerListener(light, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            // Says in the log what the sensor gave, so a torch that never offers can be explained.
            handler.postDelayed({
                if (sensing && (lux < 0f || lux >= DARK_BELOW_LUX)) darkLog(app, if (lux < 0f) "the light sensor has sent no reading" else "the light sensor reads $lux lux, not dark")
            }, 3_000L)
        } else if (!start && sensing) {
            manager.unregisterListener(light)
            handler.removeCallbacks(offerTorch)
            handler.removeCallbacks(brightAgain)
            darkPending = false
            brightPending = false
            endDark(app)
            sensing = false
            lux = -1f
        }
    }

    /** Starts or stops to match the tile. Safe to call again. */
    fun refresh(ctx: Context, features: Set<String>, isMuted: () -> Boolean, onShown: (String) -> Unit) {
        muted = isMuted
        shown = onShown
        if (features == on && context != null) return
        stop()
        if (features.isEmpty()) return
        on = features
        val app = ctx.applicationContext
        context = app
        // Chips left up by an earlier run of TAG have nobody watching them; what still holds is put up again below.
        listOf(TORCH_ID, CHARGE_ID, HEAT_ID, VOLUME_ID, DND_ID, ALARM_ID, DARK_ID).forEach { MicrotagReminder.cancelCapsule(app, it) }
        dndUp = false
        val filter = IntentFilter().apply {
            listOf(
                Intent.ACTION_BATTERY_CHANGED, Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT,
                ACTION_TORCH_OFF, ACTION_TORCH_ON, ACTION_TORCH_UP, ACTION_TORCH_DOWN,
                ACTION_VOLUME, NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED, AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED
            ).forEach(::addAction)
        }
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        runCatching {
            val cameras = app.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            torchId = cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            cameras.registerTorchCallback(torchCallback, handler)
        }
        alarm(app, announce = false)
        dnd(app)
        if ((app.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive) sense(app, true)
        if (Build.VERSION.SDK_INT >= 29) {
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                val now = status >= PowerManager.THERMAL_STATUS_SEVERE
                if (now != hot) {
                    hot = now
                    if (now && "heat" in on) post(app, HEAT_ID, "ic_feat_heat", "Hot", "Phone is hot", "It is slowing itself down to cool off.", 60)
                    else MicrotagReminder.cancelCapsule(app, HEAT_ID)
                }
            }
            (app.getSystemService(Context.POWER_SERVICE) as PowerManager).addThermalStatusListener(listener)
            thermal = listener
        }
    }

    fun stop() {
        val app = context ?: return
        sense(app, false)
        handler.removeCallbacksAndMessages(null)
        on = emptySet()
        wasCharging = false
        context = null
        runCatching { app.unregisterReceiver(receiver) }
        runCatching { (app.getSystemService(Context.CAMERA_SERVICE) as CameraManager).unregisterTorchCallback(torchCallback) }
        if (Build.VERSION.SDK_INT >= 29) thermal?.let { (app.getSystemService(Context.POWER_SERVICE) as PowerManager).removeThermalStatusListener(it) }
        thermal = null
        torchOn = false
        hot = false
        lastLevel = -1
        listOf(TORCH_ID, CHARGE_ID, HEAT_ID, VOLUME_ID, DND_ID, ALARM_ID, DARK_ID).forEach { MicrotagReminder.cancelCapsule(app, it) }
    }

    private fun post(ctx: Context, id: Int, icon: String, pill: String, title: String, content: String, seconds: Int, actions: List<Notification.Action> = emptyList(), count: Boolean = true, always: Boolean = false) {
        if (!always && muted()) return
        MicrotagReminder.showCapsule(
            context = ctx, pillText = pill, title = title, content = content, notificationId = id,
            timeoutSeconds = seconds, iconName = icon, actions = actions, showAppName = false
        )
        if (count) shown("system$id")
    }
}
