package com.microtag.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.Log
import com.microtag.R
import com.microtag.inspect.InspectPayload
import com.microtag.inspect.InspectDetailActivity
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

object MicrotagReminder {
    private const val TAG = "MicrotagReminder"
    private const val CHANNEL_ID = "microtag_live_capsules_v3"
    private const val CHANNEL_NAME = "Live Status Capsules"
    const val EXTRA_SOURCE_KEY = "microtag.source"

    // Android 16 (API 36) Live Update extras
    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    private const val EXTRA_SHORT_CRITICAL_TEXT = "android.shortCriticalText"

    // Engine to manage per-minute chip updates for calendar/events without IPC spam
    private val handler = Handler(Looper.getMainLooper())
    private val tickerTasks = ConcurrentHashMap<Int, Runnable>()

    fun cancelTicker(notificationId: Int) {
        tickerTasks.remove(notificationId)?.let { handler.removeCallbacks(it) }
    }

    /** Removes a capsule and stops its minute ticker. */
    fun cancelCapsule(context: Context, notificationId: Int) {
        cancelTicker(notificationId)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(notificationId)
    }

    // ---- Source app helpers -------------------------------------------------------------------

    private val labelCache = ConcurrentHashMap<String, String>()

    /** The name the user sees under the app's icon, e.g. "Discord". Falls back to the package name. */
    fun appLabel(context: Context, packageName: String): String =
        labelCache.getOrPut(packageName) {
            try {
                val pm = context.packageManager
                val info = if (Build.VERSION.SDK_INT >= 33) {
                    pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION") pm.getApplicationInfo(packageName, 0)
                }
                pm.getApplicationLabel(info).toString().ifBlank { packageName }
            } catch (_: Exception) {
                packageName
            }
        }

    private fun launchPendingIntent(context: Context, packageName: String): PendingIntent? {
        val launch = try {
            context.packageManager.getLaunchIntentForPackage(packageName)
        } catch (_: Exception) {
            null
        } ?: return null
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return PendingIntent.getActivity(
            context,
            packageName.hashCode(),
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // ---- Action tinting -----------------------------------------------------------------------

    private const val DESTRUCTIVE_RED = 0xFFFF5A5A.toInt()
    private val destructiveTitles = setOf(
        "disconnect", "leave", "leave call", "hang up", "end call", "end", "decline", "reject", "delete", "sign out"
    )

    /** Only the label can be coloured. Everything else on the action is copied across unchanged. */
    private fun tintIfDestructive(action: Notification.Action): Notification.Action {
        val title = action.title?.toString() ?: return action
        if (title.trim().lowercase(Locale.ROOT) !in destructiveTitles) return action
        return try {
            val coloured: CharSequence = if (LiveStyles.supported) LiveStyles.tinted(title, Tone.DANGER) else SpannableString(title).apply {
                setSpan(ForegroundColorSpan(DESTRUCTIVE_RED), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            val b = Notification.Action.Builder(action.getIcon(), coloured, action.actionIntent)
            action.extras?.let { b.addExtras(it) }
            action.remoteInputs?.forEach { b.addRemoteInput(it) }
            b.setAllowGeneratedReplies(action.allowGeneratedReplies)
            b.setSemanticAction(action.semanticAction)
            b.setContextual(action.isContextual)
            if (Build.VERSION.SDK_INT >= 31) b.setAuthenticationRequired(action.isAuthenticationRequired)
            b.build()
        } catch (e: Exception) {
            Log.w(TAG, "Could not tint action '$title': ${e.message}")
            action
        }
    }

    /** 15 -> "15m", 60 -> "1h", 75 -> "1h 15m". */
    private fun formatMinutes(mins: Int): String = when {
        mins < 60 -> "${mins}m"
        mins % 60 == 0 -> "${mins / 60}h"
        else -> "${mins / 60}h ${mins % 60}m"
    }

    fun InspectPayload(
        domain: String = "",
        title: String = "",
        subtitle: String = "",
        fullContent: String = "",
        copyText: String = "",
        primaryText: String = "",
        secondaryText: String = "",
        actionType: String = "COPY",
        copyContent: String = "",
        extraData: String = ""
    ): InspectPayload = com.microtag.inspect.InspectPayload(
        domain = domain,
        title = title,
        subtitle = subtitle,
        fullContent = fullContent,
        copyText = copyText,
        primaryText = primaryText,
        secondaryText = secondaryText,
        actionType = actionType,
        copyContent = copyContent,
        extraData = extraData
    )

    /**
     * A bare "copy me" payload (the OTP) copies on tap. Anything richer opens the overlay.
     * The overlay lives in its own task so tapping never drags the main app forward.
     */
    private fun payloadPendingIntent(context: Context, payload: InspectPayload, notificationId: Int): PendingIntent {
        if (payload.isCopyOnTap) {
            val copy = Intent(context, CapsuleCopyReceiver::class.java).apply {
                putExtra(CapsuleCopyReceiver.EXTRA_TEXT, payload.copyValue)
                putExtra(CapsuleCopyReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            return PendingIntent.getBroadcast(
                context, notificationId + 2000, copy,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val open = Intent(context, InspectDetailActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(InspectDetailActivity.EXTRA_PAYLOAD, payload)
            putExtra(InspectDetailActivity.EXTRA_NOTIFICATION_ID, notificationId)
        }
        return PendingIntent.getActivity(
            context, notificationId + 1000, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun createNotificationChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return

        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Live Updates and ongoing activity status capsules"
            setShowBadge(true)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    fun showCapsule(
        context: Context,
        pillText: String,
        title: String,
        content: String,
        notificationId: Int,
        timeoutSeconds: Int = 0,
        iconName: String? = null,
        customIcon: Icon? = null,
        detailPayload: InspectPayload? = null,
        chronometerTargetMillis: Long? = null,
        actions: List<Notification.Action> = emptyList(),
        contentIntent: PendingIntent? = null,
        /** The app this capsule is about. Its name is shown on the card and tapping opens it. */
        sourcePackage: String? = null,
        /** The original notification's own tap action, so a tap lands where the source would have. */
        sourceIntent: PendingIntent? = null,
        /** False posts an ordinary ongoing notification: no status-bar chip. Pins use it once their chip window is over. */
        promote: Boolean = true,
        /** Hide the text on the lock screen (a pin can hold a password or a code). */
        secret: Boolean = false,
        /** Runs when the user swipes the notification away, never when it times out or the app cancels it. */
        deleteIntent: PendingIntent? = null,
        /** Whether the card names the source app. Off where the icon already says it; kept for streaks, downloads and uploads. */
        showAppName: Boolean = true,
        /** 0-100: draws the notification's own progress bar (Android 16 progress style). */
        progress: Int? = null,
        /** The source notification's key. Lets the listener take the capsule down if the source vanishes while it was not looking. */
        sourceKey: String? = null,
        /** Android 17 semantic colour for the card's text and progress bar. */
        tone: Int = Tone.NONE,
        /** Android 17 MetricStyle values. Ignored below API 37. */
        metrics: List<MetricSpec> = emptyList(),
        /** More than 1 draws the progress bar as this many equal segments, [progress] filling them from the left (a sequence's stages). */
        progressSegments: Int = 1,
        /** A running stopwatch's start. Android then draws the time in the chip, in place of [pillText]. */
        chronometerSinceMillis: Long? = null,
        /** With a countdown: the chip shows Android's own ticking clock instead of [pillText]. */
        chronometerInChip: Boolean = false
    ) {
        createNotificationChannel(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // 1. Process the Per-Minute Ticker Template
        cancelTicker(notificationId)
        var currentPillText = pillText

        val hasToken = pillText.contains("{MINS}") || pillText.contains("{DUR}")
        val countdownActive = chronometerTargetMillis != null &&
            chronometerTargetMillis > System.currentTimeMillis()

        if (chronometerTargetMillis != null && hasToken) {
            val diffMillis = chronometerTargetMillis - System.currentTimeMillis()

            if (diffMillis > 0) {
                // Round up so 14m 10s shows as "in 15m"
                val minsLeft = ceil(diffMillis / 60000.0).toInt()
                currentPillText = pillText
                    .replace("{MINS}", minsLeft.toString())
                    .replace("{DUR}", formatMinutes(minsLeft))

                // The shown value drops at the moment diffMillis falls to (minsLeft - 1) minutes.
                val delayToNextMinute = diffMillis - (minsLeft - 1) * 60000L + 50L
                val task = Runnable {
                    // Everything is passed on, or the first minute's refresh would quietly drop the app name, tone and delete intent.
                    showCapsule(
                        context, pillText, title, content, notificationId,
                        timeoutSeconds, iconName, customIcon, detailPayload,
                        chronometerTargetMillis, actions, contentIntent,
                        sourcePackage, sourceIntent,
                        promote = promote, secret = secret, deleteIntent = deleteIntent, showAppName = showAppName,
                        progress = progress, sourceKey = sourceKey, tone = tone, metrics = metrics, progressSegments = progressSegments
                    )
                }
                tickerTasks[notificationId] = task
                handler.postDelayed(task, delayToNextMinute)
            } else {
                currentPillText = "Now"
            }
        }

        // 2. Build the Notification Intents
        val dismissIntent = Intent(context, CapsuleDismissReceiver::class.java).apply {
            putExtra("notification_id", notificationId)
            // A capsule that stays (or a transfer that keeps updating) must not come back once dismissed.
            putExtra(CapsuleDismissReceiver.EXTRA_REMEMBER, timeoutSeconds == 0 || progress != null)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentPendingIntent: PendingIntent? =
            contentIntent
                ?: detailPayload?.let { payloadPendingIntent(context, it, notificationId) }
                ?: sourceIntent
                ?: sourcePackage?.let { launchPendingIntent(context, it) }

        val finalIcon = customIcon ?: run {
            // A named drawable wins; otherwise a dropped-in assets/icons/<name>.svg; otherwise the bolt.
            val named = iconName?.takeIf { it.isNotBlank() }?.let { context.resources.getIdentifier(it, "drawable", context.packageName) } ?: 0
            if (named != 0) Icon.createWithResource(context, named)
            else iconName?.takeIf { it.isNotBlank() }?.let { com.microtag.rules.SvgIcons.icon(context, it) }
                ?: Icon.createWithResource(context, resolveDrawable(context, null))
        }

        // 3. Construct Android 16 Native Builder
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(LiveStyles.tinted(content, tone))
            .setSmallIcon(finalIcon)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_WORKOUT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)

        // Once a pin has left the status bar it is an ordinary ongoing card: lime, so it still reads as TAG's. Android only paints
        // the whole card for some kinds of notification, so on a phone that refuses this it is a lime accent and nothing more.
        // While it is a Live Update, Android refuses a colourised card, but the accent is still allowed: the progress bar and the chip
        // take it. That is the lime on the bar. (Some skins, HyperOS among them, draw their own bar and ignore it.)
        if (promote) builder.setColor(BRAND_COLOR) else builder.setColor(BRAND_COLOR).setColorized(true)

        // Let the expanded card run the live per-second ticking chronometer 
        if (countdownActive && chronometerTargetMillis != null) {
            builder.setWhen(chronometerTargetMillis)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }

        if (chronometerSinceMillis != null) builder.setWhen(chronometerSinceMillis).setShowWhen(true).setUsesChronometer(true)

        // Name the app the capsule is about, unless the title already says it.
        if (showAppName && !sourcePackage.isNullOrBlank() && sourcePackage != context.packageName) {
            val label = appLabel(context, sourcePackage)
            if (label.isNotBlank() && !title.contains(label, ignoreCase = true)) builder.setSubText(label)
        }

        progress?.let { applyProgress(context, builder, it, tone, progressSegments) }
        if (progress == null) LiveStyles.applyMetrics(builder, metrics)
        if (sourceKey != null) builder.extras.putString(EXTRA_SOURCE_KEY, sourceKey)

        // Attach native actions (Pause, Next, Disconnect, etc.); destructive ones in red.
        actions.forEach { builder.addAction(tintIfDestructive(it)) }
        
        // Provide a fallback dismiss button if no actions were mapped
        if (actions.isEmpty()) {
            builder.addAction(
                Notification.Action.Builder(null, "Dismiss", dismissPendingIntent).build()
            )
        }

        if (contentPendingIntent != null) {
            builder.setContentIntent(contentPendingIntent)
        }
        builder.setDeleteIntent(deleteIntent ?: dismissPendingIntent)
        if (secret) {
            builder.setVisibility(Notification.VISIBILITY_PRIVATE)
            builder.setPublicVersion(
                Notification.Builder(context, CHANNEL_ID).setContentTitle("Pinned note").setSmallIcon(finalIcon).build()
            )
        }

        if (timeoutSeconds > 0) {
            builder.setTimeoutAfter(timeoutSeconds * 1000L)
        }

        // 4. Attach Live Status Promotion
        if (promote) {
            if (chronometerSinceMillis == null && !(chronometerInChip && countdownActive)) applyShortCriticalText(builder, currentPillText)
            applyPromotedOngoing(builder)
            builder.extras.putString("oplus.liveNotificationType", "capsule")
        }

        manager.notify(notificationId, builder.build())
    }

    /**
     * Sets the status-bar pill text. The platform setter takes a String (not a CharSequence), so the
     * old reflection lookup with CharSequence.class failed silently and the system fell back to the
     * notification title. The extra is written directly as well, so the pill text is set even if the
     * setter can't be found.
     */
    private fun applyShortCriticalText(builder: Notification.Builder, text: String) {
        builder.extras.putString(EXTRA_SHORT_CRITICAL_TEXT, text)

        val applied = listOf<Class<*>>(String::class.java, CharSequence::class.java).any { type ->
            try {
                Notification.Builder::class.java
                    .getMethod("setShortCriticalText", type)
                    .invoke(builder, text)
                true
            } catch (_: NoSuchMethodException) {
                false
            } catch (e: Exception) {
                Log.w(TAG, "setShortCriticalText(${type.simpleName}) failed: ${e.message}")
                false
            }
        }
        Log.d(TAG, "pill='$text' via ${if (applied) "setter+extra" else "extra only"}")
    }

    /** TAG's lime, fixed: a notification cannot follow the in-app palette. */
    private val BRAND_COLOR: Int = 0xFFCCFF00.toInt()

    private val trackerCache = HashMap<Int, Icon>()

    /** The whole TAG mark turned 90° clockwise, so its apex points the way the bar fills. One per ink colour. */
    private fun trackerIcon(context: Context, tint: Int): Icon? = synchronized(trackerCache) {
        trackerCache[tint] ?: com.microtag.rules.SvgIcons.tagMark(context, 128, tint)?.let { mark ->
            val turned = android.graphics.Bitmap.createBitmap(mark, 0, 0, mark.width, mark.height, android.graphics.Matrix().apply { postRotate(90f) }, true)
            Icon.createWithBitmap(turned).also { trackerCache[tint] = it }
        }
    }

    /** The Android 16 progress style, by reflection so it still builds on older SDKs; falls back to the classic bar. */
    private fun applyProgress(context: Context, builder: Notification.Builder, percent: Int, tone: Int = Tone.NONE, segments: Int = 1) {
        val p = percent.coerceIn(0, 100)
        try {
            val styleCls = Class.forName("android.app.Notification\$ProgressStyle")
            val segCls = Class.forName("android.app.Notification\$ProgressStyle\$Segment")
            val style = styleCls.getConstructor().newInstance()
            val n = segments.coerceIn(1, 8)
            val segList = List(n) { segCls.getConstructor(Int::class.javaPrimitiveType).newInstance(100) }
            // The bar is the brand colour; a meaningful tone (danger, caution...) still takes over.
            if (tone == Tone.NONE || !LiveStyles.supported) {
                runCatching {
                    segList.forEach { segCls.getMethod("setColor", Int::class.javaPrimitiveType).invoke(it, BRAND_COLOR) }
                    val back = segCls.getMethod("getColor").invoke(segList[0]) as Int
                    Log.d(TAG, "progress segment colour set, reads back #${Integer.toHexString(back)}")
                }.onFailure { Log.w(TAG, "progress segment colour not set: ${it.javaClass.simpleName} ${it.message}") }
            } else {
                segList.forEach { LiveStyles.tintSegment(it, tone) }
            }
            styleCls.getMethod("setProgressSegments", java.util.List::class.java).invoke(style, segList)
            styleCls.getMethod("setProgress", Int::class.javaPrimitiveType).invoke(style, p * n)
            // The TAG mark turned a quarter clockwise: its apex leads, so it reads as an arrowhead travelling along the bar.
            // It sits on the notification background, so it is drawn dark in light mode and light in dark mode.
            val night = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            trackerIcon(context, if (night) android.graphics.Color.WHITE else android.graphics.Color.BLACK)?.let { ic ->
                runCatching { styleCls.getMethod("setProgressTrackerIcon", android.graphics.drawable.Icon::class.java).invoke(style, ic) }
                    .onFailure { Log.w(TAG, "tracker icon not set: ${it.message}") }
            }
            builder.setStyle(style as Notification.Style)
        } catch (e: Exception) {
            Log.w(TAG, "ProgressStyle unavailable, using the classic bar: ${e.message}")
            builder.setProgress(100, p, false)
        }
    }

    private fun applyPromotedOngoing(builder: Notification.Builder) {
        builder.extras.putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
        try {
            Notification.Builder::class.java
                .getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
                .invoke(builder, true)
        } catch (_: NoSuchMethodException) {
            // Extra above is enough
        } catch (e: Exception) {
            Log.w(TAG, "setRequestPromotedOngoing failed: ${e.message}")
        }
    }

    private fun resolveDrawable(context: Context, name: String?): Int {
        if (name.isNullOrBlank()) return R.drawable.ic_capsule_bolt
        val resId = context.resources.getIdentifier(name, "drawable", context.packageName)
        return if (resId != 0) resId else R.drawable.ic_capsule_bolt
    }
}
