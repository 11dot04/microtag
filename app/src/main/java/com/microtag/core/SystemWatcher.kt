package com.microtag.core

import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat

/** The System tile: torch left on, charge reaching 80% or full, and the phone running hot. None of it needs a permission. */
object SystemWatcher {
    private const val TORCH_ID = 0x58_0001
    private const val CHARGE_ID = 0x58_0002
    private const val HEAT_ID = 0x58_0003
    private const val ACTION_TORCH_OFF = "com.microtag.TORCH_OFF"

    private var context: Context? = null
    private var shown: (String) -> Unit = {}
    private var muted: () -> Boolean = { false }
    private var torchId: String? = null
    private var torchOn = false
    private var lastLevel = -1
    private var thermal: PowerManager.OnThermalStatusChangedListener? = null
    private var hot = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            val ctx = context ?: return
            if (enabled == torchOn && cameraId == torchId) return
            if (!enabled && cameraId != torchId) return
            torchId = cameraId
            torchOn = enabled
            if (!enabled) return MicrotagReminder.cancelCapsule(ctx, TORCH_ID)
            val off = PendingIntent.getBroadcast(
                ctx, TORCH_ID, Intent(ACTION_TORCH_OFF).setPackage(ctx.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            post(ctx, TORCH_ID, "Torch", "Torch is on", "Tap Turn off when you are done.", 0,
                listOf(Notification.Action.Builder(null as Icon?, "Turn off", off).build()))
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action == ACTION_TORCH_OFF) {
                val id = torchId ?: return
                runCatching { (ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager).setTorchMode(id, false) }
                return
            }
            val max = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) * 100 / max
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val before = lastLevel
            lastLevel = level
            // Only a level crossed while charging, never the one found on start.
            if (!plugged || before < 0) return
            val app = ctx.applicationContext
            when {
                before < 100 && level >= 100 -> post(app, CHARGE_ID, "Full", "Fully charged", "You can unplug now.", 30)
                before < 80 && level >= 80 -> post(app, CHARGE_ID, "$level%", "Charged to $level%", "Unplug here to go easy on the battery.", 30)
            }
        }
    }

    /** Starts or stops to match the tile. Safe to call again. */
    fun refresh(ctx: Context, on: Boolean, isMuted: () -> Boolean, onShown: (String) -> Unit) {
        muted = isMuted
        shown = onShown
        if (!on) return stop()
        if (context != null) return
        val app = ctx.applicationContext
        context = app
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply { addAction(ACTION_TORCH_OFF) }
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        runCatching {
            val cameras = app.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            torchId = cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            cameras.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val listener = PowerManager.OnThermalStatusChangedListener { status ->
                val now = status >= PowerManager.THERMAL_STATUS_SEVERE
                if (now != hot) {
                    hot = now
                    if (now) post(app, HEAT_ID, "Hot", "Phone is hot", "It is slowing itself down to cool off.", 60)
                    else MicrotagReminder.cancelCapsule(app, HEAT_ID)
                }
            }
            (app.getSystemService(Context.POWER_SERVICE) as PowerManager).addThermalStatusListener(listener)
            thermal = listener
        }
    }

    fun stop() {
        val app = context ?: return
        context = null
        runCatching { app.unregisterReceiver(receiver) }
        runCatching { (app.getSystemService(Context.CAMERA_SERVICE) as CameraManager).unregisterTorchCallback(torchCallback) }
        if (Build.VERSION.SDK_INT >= 29) thermal?.let { (app.getSystemService(Context.POWER_SERVICE) as PowerManager).removeThermalStatusListener(it) }
        thermal = null
        torchOn = false
        hot = false
        lastLevel = -1
        listOf(TORCH_ID, CHARGE_ID, HEAT_ID).forEach { MicrotagReminder.cancelCapsule(app, it) }
    }

    private fun post(ctx: Context, id: Int, pill: String, title: String, content: String, seconds: Int, actions: List<Notification.Action> = emptyList()) {
        if (muted()) return
        MicrotagReminder.showCapsule(
            context = ctx, pillText = pill, title = title, content = content, notificationId = id,
            timeoutSeconds = seconds, iconName = "ic_system", actions = actions, showAppName = false
        )
        shown("system$id")
    }
}
