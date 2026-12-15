package com.shanetalkstech.timesink

import android.content.Context
import android.os.Build

/**
 * The battery rules the user can change on the settings screen.
 *
 * @property thresholdPercent tracking and sync pause at or below this charge
 *   (unless the phone is charging).
 * @property pauseOnBatterySaver also pause while Android's Battery Saver is on.
 * @property backgroundUpdates let a short scheduled job update the data every few
 *   hours. Off by default: the cheapest mode only updates when the app is opened.
 * @property notifyOnResume send a quiet notice when tracking carries on again.
 */
data class BatteryOptions(
    val thresholdPercent: Int,
    val pauseOnBatterySaver: Boolean,
    val backgroundUpdates: Boolean,
    val notifyOnResume: Boolean,
)

/**
 * The app's saved settings: the master switch and the sync server details.
 *
 * They live in Android's private per-app storage (`SharedPreferences`), which
 * other apps cannot read. The password is kept there as plain text, protected
 * only by that privacy; it is never written to the database, to logs, or into
 * anything that is synced.
 *
 * Everything is off or empty until the user turns it on: a fresh install tracks
 * nothing in the background and sends nothing anywhere.
 */
class AppSettings(context: Context) {
    /** The file all settings are kept in. */
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /**
     * The master switch, "Track and sync this phone". While it is off nothing runs
     * in the background and nothing is sent. Off by default.
     */
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    /** The CouchDB address, such as `http://myserver:5984`. */
    var serverUrl: String
        get() = prefs.getString("server_url", "") ?: ""
        set(value) = prefs.edit().putString("server_url", value.trim()).apply()

    /** The database name on the server. */
    var database: String
        get() = prefs.getString("database", "timesink") ?: "timesink"
        set(value) = prefs.edit().putString("database", value.trim()).apply()

    /** The CouchDB user. */
    var user: String
        get() = prefs.getString("user", "") ?: ""
        set(value) = prefs.edit().putString("user", value.trim()).apply()

    /** The CouchDB password. */
    var password: String
        get() = prefs.getString("password", "") ?: ""
        set(value) = prefs.edit().putString("password", value).apply()

    /**
     * This phone's name in the synced data, such as `pixel-fold`. Typed by the
     * user; until then it is a tidied-up version of the phone's model name.
     */
    var deviceName: String
        get() = prefs.getString("device_name", null) ?: defaultDeviceName()
        set(value) {
            val clean = cleanDeviceName(value)
            // An unusable name keeps the old one rather than saving nothing.
            if (clean.isNotEmpty()) prefs.edit().putString("device_name", clean).apply()
        }

    /**
     * Sync once each time the app is opened (the cheapest automatic mode). On by
     * default; it still does nothing until the master switch is on and the server
     * details are filled in, so a phone that is not set up for sync is unaffected.
     *
     * The saved value lives under `sync_on_open_v2`. The first version of this
     * setting defaulted to off, and the settings screen saved that "off" for
     * everyone who ever pressed Save, so reading the old key would keep phones
     * that never chose it from syncing. A new key starts every phone on the new
     * default; turning it off again is remembered as before.
     */
    var syncOnOpen: Boolean
        get() = prefs.getBoolean("sync_on_open_v2", true)
        set(value) = prefs.edit().putBoolean("sync_on_open_v2", value).apply()

    /**
     * This phone's own show/hide choices for devices (see `DeviceChoices.kt`), by
     * device name: `true` = show it here, `false` = hide it here. A device with no
     * entry follows the shared default (shown, unless it is marked as a test
     * device). Kept only on this phone; never synced.
     */
    var deviceChoices: Map<String, Boolean>
        get() = decodeChoices(prefs.getStringSet("device_choices", emptySet()) ?: emptySet())
        set(value) = prefs.edit().putStringSet("device_choices", encodeChoices(value)).apply()

    /**
     * Saves one device's choice, or forgets it (`null`) so the device follows the
     * shared default again.
     */
    fun setDeviceChoice(name: String, show: Boolean?) {
        val updated = deviceChoices.toMutableMap()
        if (show == null) updated.remove(name) else updated[name] = show
        deviceChoices = updated
    }

    /**
     * How far Android's usage log has been read, in milliseconds since 1970
     * (0 = not yet). The next import starts from here, so nothing is counted twice.
     */
    var usageCursorMs: Long
        get() = prefs.getLong("usage_cursor_ms", 0L)
        set(value) = prefs.edit().putLong("usage_cursor_ms", value).apply()

    /** The app that was still in front when the log was last read, or `null`. */
    var usageOpenPackage: String?
        get() = prefs.getString("usage_open_package", null)
        set(value) = prefs.edit().putString("usage_open_package", value).apply()

    /** Forgets how far the usage log was read (used after local data is deleted). */
    fun resetUsage() {
        prefs.edit().remove("usage_cursor_ms").remove("usage_open_package").apply()
    }

    /** The battery rules: pause level, Battery Saver, background updates, resume notice. */
    var battery: BatteryOptions
        get() = BatteryOptions(
            thresholdPercent = prefs.getInt("battery_threshold", 20),
            pauseOnBatterySaver = prefs.getBoolean("battery_saver_pause", true),
            backgroundUpdates = prefs.getBoolean("background_updates", false),
            notifyOnResume = prefs.getBoolean("notify_on_resume", false),
        )
        set(value) {
            prefs.edit()
                .putInt("battery_threshold", value.thresholdPercent.coerceIn(5, 50))
                .putBoolean("battery_saver_pause", value.pauseOnBatterySaver)
                .putBoolean("background_updates", value.backgroundUpdates)
                .putBoolean("notify_on_resume", value.notifyOnResume)
                .apply()
        }

    /** True once the "paused" notification has been sent for the current pause, so it is sent only once. */
    var pauseNotified: Boolean
        get() = prefs.getBoolean("pause_notified", false)
        set(value) = prefs.edit().putBoolean("pause_notified", value).apply()

    /** When the background job last updated the data (milliseconds since 1970; 0 = never). */
    var lastBackgroundUpdateMs: Long
        get() = prefs.getLong("last_background_update_ms", 0L)
        set(value) = prefs.edit().putLong("last_background_update_ms", value).apply()

    /** Are the server details filled in enough to try a sync? */
    val syncConfigured: Boolean
        get() = serverUrl.isNotEmpty() && database.isNotEmpty() && user.isNotEmpty() && password.isNotEmpty()

    companion object {
        /**
         * Turns typed text into a safe device name: lower case, letters, digits,
         * dots, dashes and underscores only, spaces become dashes. (The name is
         * part of every synced document's id, so a colon or slash would break it.)
         */
        fun cleanDeviceName(text: String): String =
            text.trim().lowercase()
                .replace(Regex("\\s+"), "-")
                .replace(Regex("[^a-z0-9._-]"), "")
                .trim('-')
                .take(40)

        /** The name used until the user types one: the phone's model, tidied. */
        fun defaultDeviceName(): String =
            cleanDeviceName(Build.MODEL).ifEmpty { "phone" }
    }
}
