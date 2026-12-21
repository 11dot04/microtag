package com.microtag.ui

import android.content.Context
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.core.content.edit
import java.util.Calendar

/** Preference keys for the tiles that don't already have a MicrotagPrefs.KEY_* constant. */
object TagKeys {
    const val UPI = "tag_upi_credit"
    const val PRINT = "tag_print_progress"
    const val STREAKS = "tag_streaks"
    const val CALENDAR = "tag_calendar_countdown"
    const val SOUND_MODE = "tag_sound_mode"
    const val BLUETOOTH = "tag_bluetooth"
    const val SONG_NEXT = "tag_song_up_next"
    const val AMBIENT_MUSIC = "tag_ambient_music_mod"
    const val UPLOADS = "tag_uploads"
    const val WEATHER = "tag_weather"
}

/**
 * Which hand holds the phone more. The major control of a screen (the back button, the pause split button) sits on that
 * side, within the thumb's reach; its counterpart goes to the other side. Backed by Compose state, so flipping it in
 * Settings moves the buttons live.
 */
object TagHand {
    private var _right by mutableStateOf(true)

    var right: Boolean
        get() = _right
        set(v) { _right = v }

    /** Bottom corner of the major control. */
    val major: Alignment get() = if (_right) Alignment.BottomEnd else Alignment.BottomStart

    /** Bottom corner of the counterpart. */
    val minor: Alignment get() = if (_right) Alignment.BottomStart else Alignment.BottomEnd
}

/** Values behind the chevron tiles. On/off lives in MicrotagPrefs; "how" lives here. */
class TagSettings(context: Context) {
    private val appContext = context.applicationContext
    private val sp = context.getSharedPreferences("tag_settings", Context.MODE_PRIVATE)

    /**
     * Master pause switch for all interceptions. A timed pause ends by itself: reading this clears it once its time is up.
     */
    var paused: Boolean
        get() {
            val p = sp.getBoolean("master_paused", false)
            val until = pausedUntil
            if (p && until > 0L && System.currentTimeMillis() >= until) {
                sp.edit { putBoolean("master_paused", false); putLong("master_paused_until", 0L) }
                return false
            }
            return p
        }
        set(v) = sp.edit { putBoolean("master_paused", v); if (!v) putLong("master_paused_until", 0L) }

    /** When a timed pause ends, in epoch milliseconds, or 0 for a pause that lasts until it is turned off. */
    var pausedUntil: Long
        get() = sp.getLong("master_paused_until", 0L)
        set(v) = sp.edit { putLong("master_paused_until", v) }

    /** Pauses for [minutes], or until turned off when it is 0 or less. */
    fun pauseFor(minutes: Int) = sp.edit {
        putBoolean("master_paused", true)
        putLong("master_paused_until", if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L)
    }

    /**
     * Where the weather chip comes from. False (default): Open-Meteo, and the weather app's own notification is left alone.
     * True: that notification is turned into the chip instead and Open-Meteo is not used. Never both, so there is one chip.
     */
    var weatherFromSystem: Boolean
        get() = sp.getBoolean("weather_from_system", false)
        set(v) = sp.edit { putBoolean("weather_from_system", v) }

    /** Weather refresh interval in minutes. */
    var weatherIntervalMin: Int
        get() = sp.getInt("weather_interval_min", 60)
        set(v) = sp.edit { putInt("weather_interval_min", v) }

    /** "state", "time" or "distance". Pace used to be an option; Strava's notification does not carry it, so it is state now. */
    var stravaMetric: String
        get() = (sp.getString("strava_metric", "state") ?: "state").let { if (it == "pace") "state" else it }
        set(v) = sp.edit { putString("strava_metric", v) }

    /** Which ringer modes announce themselves: "ring", "vibrate", "silent". */
    var ringerModes: Set<String>
        get() = sp.getStringSet("ringer_modes", setOf("vibrate", "silent"))?.toSet() ?: emptySet()
        set(v) = sp.edit { putStringSet("ringer_modes", v) }

    /** Package names whose streak notifications get promoted. */
    var streakApps: Set<String>
        get() = sp.getStringSet("streak_apps", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit { putStringSet("streak_apps", v) }

    /** How long before an event the countdown chip appears. */
    var calendarLeadMin: Int
        get() = sp.getInt("calendar_lead_min", 30)
        set(v) = sp.edit { putInt("calendar_lead_min", v) }

    /** Calendar IDs that are ignored. Empty means every calendar counts. */
    var calendarExcluded: Set<String>
        get() = sp.getStringSet("calendar_excluded", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit { putStringSet("calendar_excluded", v) }

    /** True when the phone is held mostly in the right hand. Chosen in onboarding, changeable in Settings. */
    var rightHanded: Boolean
        get() = sp.getBoolean("right_handed", true)
        set(v) = sp.edit { putBoolean("right_handed", v) }

    /** The version whose "what's new" the person has already seen. Null on a build that never recorded one. */
    var seenVersion: String?
        get() = sp.getString("seen_version", null)
        set(v) = sp.edit { putString("seen_version", v) }

    /** Swap the lime for the system accent colour. */
    var materialYou: Boolean
        get() = sp.getBoolean("material_you", false)
        set(v) = sp.edit { putBoolean("material_you", v) }

    var reducedMotion: Boolean
        get() = sp.getBoolean("reduced_motion", false)
        set(v) = sp.edit { putBoolean("reduced_motion", v) }

    var haptics: Boolean
        get() = sp.getBoolean("haptics", true)
        set(v) = sp.edit { putBoolean("haptics", v) }

    /** Micrographics: tiny marks, rules and annotations around the UI. */
    var micro: Boolean
        get() = sp.getBoolean("micro", true)
        set(v) = sp.edit { putBoolean("micro", v) }

    /** Pure black base on dark palettes. */
    var amoled: Boolean
        get() = sp.getBoolean("amoled", false)
        set(v) = sp.edit { putBoolean("amoled", v) }

    /** Weather location: follow the device (true) or use [weatherCity]. */
    var weatherAuto: Boolean
        get() = sp.getBoolean("weather_auto", true)
        set(v) = sp.edit { putBoolean("weather_auto", v) }

    var weatherCity: String
        get() = sp.getString("weather_city", "") ?: ""
        set(v) = sp.edit { putString("weather_city", v) }

    /** "native", "light", "dark" or "system" (see Appearance). */
    var appearance: String
        get() = sp.getString("appearance", "native") ?: "native"
        set(v) = sp.edit { putString("appearance", v) }

    /** Id of the chosen TypefacePack ("sans", "flex", "bodoni", ...). Empty until chosen: older installs inherit their old palette's face. */
    var typeface: String
        get() = sp.getString("typeface", "") ?: ""
        set(v) = sp.edit { putString("typeface", v) }

    /** Id of the chosen accent palette ("lime", "oldmoney", "nothing", "red", "material"). */
    var palette: String
        get() = sp.getString("palette", "lime") ?: "lime"
        set(v) = sp.edit { putString("palette", v) }

    // ---- Battery ------------------------------------------------------------------------------

    /** Keep TAG quiet overnight. OTP codes are exempt; see quietReason(). */
    var nightPause: Boolean
        get() = sp.getBoolean("night_pause", false)
        set(v) = sp.edit { putBoolean("night_pause", v) }

    /** Minutes after midnight. Defaults to 23:00. */
    var nightStartMin: Int
        get() = sp.getInt("night_start_min", 23 * 60)
        set(v) = sp.edit { putInt("night_start_min", v) }

    /** Minutes after midnight. Defaults to 06:00. */
    var nightEndMin: Int
        get() = sp.getInt("night_end_min", 6 * 60)
        set(v) = sp.edit { putInt("night_end_min", v) }

    /** Stay quiet while Android's Battery Saver is on. */
    var pauseOnBatterySaver: Boolean
        get() = sp.getBoolean("pause_battery_saver", false)
        set(v) = sp.edit { putBoolean("pause_battery_saver", v) }

    /** True inside the night window. The window may cross midnight (23:00 to 06:00). */
    fun inNightHours(minuteOfDay: Int = currentMinuteOfDay()): Boolean {
        if (!nightPause) return false
        val s = nightStartMin
        val e = nightEndMin
        return when {
            s == e -> false
            s < e -> minuteOfDay in s until e
            else -> minuteOfDay >= s || minuteOfDay < e
        }
    }

    /** Why TAG should stay silent right now ("night" or "battery saver"), or null when it shouldn't. */
    fun quietReason(): String? = when {
        paused -> "paused"
        inNightHours() -> "night"
        pauseOnBatterySaver && (appContext.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode ->
            "battery saver"
        else -> null
    }

    /** The daily look for a newer release on GitHub. On by default; one request a day, nothing is sent about the person. */
    var updateChecks: Boolean
        get() = sp.getBoolean("update_checks", true)
        set(v) = sp.edit { putBoolean("update_checks", v) }

    /** Whether a manual Disengage silences medication reminders too. Off by default: a muted reminder is a missed dose. */
    var medsIgnoreDisengage: Boolean
        get() = sp.getBoolean("meds_ignore_disengage", false)
        set(v) = sp.edit { putBoolean("meds_ignore_disengage", v) }

    /** True when medication reminders should stay down right now. Only a manual Disengage can do it, and only if asked to. */
    fun medsSilenced(): Boolean = paused && medsIgnoreDisengage

    companion object {
        /** Changing any of these should make the listener re-evaluate straight away. */
        val QUIET_KEYS = setOf("night_pause", "night_start_min", "night_end_min", "pause_battery_saver", "master_paused", "master_paused_until", "meds_ignore_disengage")

        private fun currentMinuteOfDay(): Int {
            val c = Calendar.getInstance()
            return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        }
    }
}

/**
 * Applies every look-and-feel setting: palette, appearance, micrographics and AMOLED.
 * MainActivity calls it, and so must any activity that can start without MainActivity ever running
 * (the Inspect card and image activities), because TagColors lives in the process, not in the activity.
 */
fun TagColors.applySettings(context: Context, settings: TagSettings) {
    // Material You used to be a switch laid over any palette. It is a palette of its own now.
    if (settings.materialYou) { settings.palette = "material"; settings.materialYou = false }
    // Accent, typeface and base used to be one choice. A retired palette hands its typeface over, then folds into
    // the closest accent that remains, so nobody's headings or colours change under them.
    if (settings.typeface.isEmpty()) settings.typeface = TypefacePacks.legacyFor(settings.palette)
    TagPalettes.migrate(settings.palette).let { if (it != settings.palette) settings.palette = it }
    usePalette(context, settings.palette)
    useTypeface(context, settings.typeface)
    useMulticolour(false)
    useAppearance(settings.appearance)
    useMicro(settings.micro)
    useAmoled(settings.amoled)
    TagHand.right = settings.rightHanded
}
