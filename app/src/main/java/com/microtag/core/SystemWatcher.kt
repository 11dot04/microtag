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
import androidx.core.content.ContextCompat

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
    private const val ACTION_VOLUME = "android.media.VOLUME_CHANGED_ACTION"
    private const val DARK_EVERY_MS = 30 * 60_000L

    private var on: Set<String> = emptySet()
    private var lastAlarm = 0L
    private var lastDark = 0L
    private var lux = -1f
    private var sensing = false
    private val handler = Handler(Looper.getMainLooper())

    private var context: Context? = null
    private var shown: (String) -> Unit = {}
    private var muted: () -> Boolean = { false }
    private var torchId: String? = null
    private var torchOn = false
    private var lastLevel = -1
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
        val max = if (Build.VERSION.SDK_INT >= 33) runCatching {
            (ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager).getCameraCharacteristics(torchId!!)
                .get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL)
        }.getOrNull() ?: 1 else 1
        val pill = if (level != null && max > 1) "Torch $level/$max" else "Torch"
        post(ctx, TORCH_ID, "ic_feat_torch", pill, "Torch is on", "Tap Turn off when you are done.", 0, listOf(action(ctx, ACTION_TORCH_OFF, "Turn off")))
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
                ACTION_VOLUME -> volume(app, intent)
                NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED -> dnd(app)
                AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED -> alarm(app, announce = true)
                Intent.ACTION_SCREEN_ON -> sense(app, true)
                Intent.ACTION_SCREEN_OFF -> sense(app, false)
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
        if (!plugged || before < 0 || "charge" !in on) {
            if (!plugged && wasPlugged) MicrotagReminder.cancelCapsule(app, CHARGE_ID)
            return
        }
        when {
            !wasPlugged -> handler.postDelayed({ timeToFull(app) }, 5_000L) // the estimate needs a moment
            before < 100 && level >= 100 -> post(app, CHARGE_ID, "ic_feat_charge", "Full", "Fully charged", "You can unplug now.", 30)
            before < 80 && level >= 80 -> post(app, CHARGE_ID, "ic_feat_charge", "$level%", "Charged to $level%", "Unplug here to go easy on the battery.", 30)
        }
    }

    private fun timeToFull(app: Context) {
        if (context == null || !wasCharging || Build.VERSION.SDK_INT < 28) return
        val ms = (app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager).computeChargeTimeRemaining()
        if (ms <= 0) return
        val mins = (ms / 60_000).coerceAtLeast(1)
        val left = if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
        post(app, CHARGE_ID, "ic_feat_charge", left, "Full in $left", "Charging, at $lastLevel%.", 10)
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
        } else post(app, DND_ID, "ic_feat_dnd", "DND", "Do Not Disturb is on", "Notifications are being held back.", 0)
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
            handler.removeCallbacks(offerTorch)
            // Dark has to last: a hand over the sensor is not a dark room.
            if (lux < 1f) handler.postDelayed(offerTorch, 2_000L)
        }
        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private val offerTorch = Runnable {
        val app = context ?: return@Runnable
        val locked = (app.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
        val now = System.currentTimeMillis()
        // Locked is left alone: a phone in a pocket reads zero too.
        if (lux >= 1f || locked || torchOn || torchId == null || now - lastDark < DARK_EVERY_MS) return@Runnable
        lastDark = now
        post(app, DARK_ID, "ic_feat_dark", "Torch?", "It is dark", "Turn the torch on?", 10, listOf(action(app, ACTION_TORCH_ON, "Turn on")))
    }

    private fun sense(app: Context, start: Boolean) {
        val manager = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        if (start && "dark" in on && !sensing) {
            val sensor = manager.getDefaultSensor(Sensor.TYPE_LIGHT) ?: return
            sensing = manager.registerListener(light, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        } else if (!start && sensing) {
            manager.unregisterListener(light)
            handler.removeCallbacks(offerTorch)
            sensing = false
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
        val filter = IntentFilter().apply {
            listOf(
                Intent.ACTION_BATTERY_CHANGED, Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, ACTION_TORCH_OFF, ACTION_TORCH_ON,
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

    private fun post(ctx: Context, id: Int, icon: String, pill: String, title: String, content: String, seconds: Int, actions: List<Notification.Action> = emptyList(), count: Boolean = true) {
        if (muted()) return
        MicrotagReminder.showCapsule(
            context = ctx, pillText = pill, title = title, content = content, notificationId = id,
            timeoutSeconds = seconds, iconName = icon, actions = actions, showAppName = false
        )
        if (count) shown("system$id")
    }
}
