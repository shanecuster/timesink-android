package com.shanetalkstech.timesink

/**
 * This phone's own show/hide choices for devices, kept apart from Android so a plain
 * JVM test can check them (see `DeviceChoicesTest`).
 *
 * A choice says "show this device here" or "hide it here". It beats the shared "test
 * device" default, and it is saved only on this phone, never synced: each phone and
 * computer decides for itself what it wants to look at.
 *
 * The choices are stored in Android's `SharedPreferences` as a set of short texts,
 * one per device, like `show:pixel` or `hide:emulator`. [encodeChoices] and
 * [decodeChoices] turn them into that form and back.
 */

/**
 * Turns the choices (device name to show-or-hide) into the texts that are saved.
 * Names are saved as they are; a device name never contains a colon here (the app
 * only lets letters, digits, dots, dashes and underscores through), and even if
 * one did, [decodeChoices] splits at the FIRST colon only.
 */
fun encodeChoices(choices: Map<String, Boolean>): Set<String> =
    choices.map { (name, show) -> (if (show) "show:" else "hide:") + name }.toSet()

/**
 * Reads the saved texts back into choices. Anything that is not `show:<name>` or
 * `hide:<name>` (a damaged or future entry) is skipped instead of failing, so a
 * strange saved value can never stop the app from starting.
 */
fun decodeChoices(saved: Set<String>): Map<String, Boolean> {
    val out = mutableMapOf<String, Boolean>()
    for (entry in saved) {
        val colon = entry.indexOf(':')
        if (colon < 0) continue
        val name = entry.substring(colon + 1)
        if (name.isEmpty()) continue
        when (entry.substring(0, colon)) {
            "show" -> out[name] = true
            "hide" -> out[name] = false
        }
    }
    return out
}

/**
 * The choice to save when the user taps a device's row: a device that is shown now is
 * hidden, and anything else (hidden) is shown.
 *
 * @param shownNow whether the device is currently switched on in the views.
 */
fun choiceAfterTap(shownNow: Boolean): Boolean = !shownNow
