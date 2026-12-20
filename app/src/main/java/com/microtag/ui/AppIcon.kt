package com.microtag.ui

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The launcher icon. Two aliases of the main activity, one enabled at a time:
 * Brand (black mark on lime, the default, like the other apps) and Themed (the mark in the system palette, follows themed icons).
 * Switching uses DONT_KILL_APP; some launchers redraw slowly or drop the home-screen shortcut, and the person can add it back.
 */
object AppIcon {
    enum class Style(val alias: String) { BRAND(".ui.LauncherBrand"), THEMED(".ui.LauncherThemed") }

    private fun component(context: Context, s: Style) = ComponentName(context.packageName, context.packageName + s.alias)

    fun current(context: Context): Style {
        val pm = context.packageManager
        val themed = pm.getComponentEnabledSetting(component(context, Style.THEMED))
        return if (themed == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) Style.THEMED else Style.BRAND
    }

    fun set(context: Context, style: Style) {
        if (current(context) == style) return
        val pm = context.packageManager
        // Enable the new one first, so there is never a moment with no launcher entry.
        pm.setComponentEnabledSetting(component(context, style), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        val other = if (style == Style.BRAND) Style.THEMED else Style.BRAND
        pm.setComponentEnabledSetting(component(context, other), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
    }
}
