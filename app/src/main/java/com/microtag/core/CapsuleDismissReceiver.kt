package com.microtag.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** The Dismiss button and a swipe both land here. */
class CapsuleDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val id = intent?.getIntExtra("notification_id", -1) ?: -1
        if (id == -1) return
        if (intent?.getBooleanExtra(EXTRA_REMEMBER, false) == true) Dismissals.mute(context, id)
        // The events countdown is not driven by a notification, so it keeps its own record of what was dismissed.
        if (id == com.microtag.calendar.CalendarCountdown.NOTIFICATION_ID) com.microtag.calendar.CalendarCountdown.onDismissed(context)
        // Also stops a countdown's minute ticker, which would otherwise post it again.
        MicrotagReminder.cancelCapsule(context, id)
    }

    companion object {
        const val EXTRA_REMEMBER = "remember"
    }
}
