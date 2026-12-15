package com.shanetalkstech.timesink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shanetalkstech.timesink.BatteryOptions
import uniffi.timesink_ffi.DeviceEntry
import uniffi.timesink_ffi.DeviceState
import uniffi.timesink_ffi.SyncStatus

/** The widest a settings text box is, so a web address has room on a phone. */
private const val BOX_DP = 210

/**
 * The server details and options being edited on the settings screen, before
 * they are saved.
 */
data class SyncDraft(
    /** The CouchDB address. */
    val url: String,
    /** The database name on the server. */
    val database: String,
    /** The CouchDB user. */
    val user: String,
    /** The CouchDB password. */
    val password: String,
    /** This phone's name in the synced data. */
    val deviceName: String,
    /** Sync once each time the app is opened. */
    val syncOnOpen: Boolean,
)

/**
 * The settings screen: the master switch and the sync server.
 *
 * Sync is opt-in. With the master switch off nothing runs in the background
 * and nothing is sent, and "sync now" is unavailable.
 *
 * @param enabled the master switch ("Track and sync this phone").
 * @param onEnabledChange called when the master switch is tapped.
 * @param initial the saved server details to start editing from.
 * @param status how syncing has gone so far, or `null` before it is loaded.
 * @param nowSecs the current time, for "synced 5m ago".
 * @param message the result of the last sync attempt, or `null`.
 * @param messageIsError whether [message] is a problem (drawn in the warning colour).
 * @param busy true while a sync is running.
 * @param onSave called with the edited details when "save" is tapped.
 * @param onSyncNow called with the edited details when "sync now" is tapped; the
 *   caller saves them first.
 * @param pauseReason why tracking is paused right now (such as `Battery low (19%)`), or `null`.
 * @param battery the battery rules as saved.
 * @param onBattery called with the new rules whenever one is changed.
 * @param usageAllowed whether Usage access has been granted to the app.
 * @param usageLastSecs when the phone's usage was last recorded (Unix seconds), or `null`.
 * @param usageMessage the result of the last recording, or `null`.
 * @param onAllowUsage called when "continue" is tapped on the Usage access explanation
 *   (opens Android's settings).
 * @param onPrivacy called when "privacy policy" is tapped (opens the policy page).
 * @param onRecordNow called when "record now" is tapped.
 * @param devices every device for the Devices panel: those in the list first, removed ones last.
 * @param onToggleShown called with a device's name when its row is tapped (show or hide it here).
 * @param onSetTest called with a device's name and whether it is now a test device.
 * @param onRemoveKeep called to remove a device but keep its history in the totals.
 * @param onRemoveDelete called, after two confirmations, to delete a device and all its data.
 * @param onRestore called to bring a removed device back into the list.
 * @param onViewOnly called to look at one device alone (closes the settings).
 * @param debug true in debug builds, which add a button to delete all local data.
 * @param onWipe called after the delete button is tapped twice (debug builds only).
 * @param onBack called when "back" is tapped.
 */
@Composable
fun SettingsScreen(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    initial: SyncDraft,
    status: SyncStatus?,
    nowSecs: Long,
    message: String?,
    messageIsError: Boolean,
    busy: Boolean,
    onSave: (SyncDraft) -> Unit,
    onSyncNow: (SyncDraft) -> Unit,
    pauseReason: String?,
    battery: BatteryOptions,
    onBattery: (BatteryOptions) -> Unit,
    usageAllowed: Boolean,
    usageLastSecs: Long?,
    usageMessage: String?,
    onAllowUsage: () -> Unit,
    onPrivacy: () -> Unit,
    onRecordNow: () -> Unit,
    devices: List<DeviceEntry>,
    onToggleShown: (String) -> Unit,
    onSetTest: (String, Boolean) -> Unit,
    onRemoveKeep: (String) -> Unit,
    onRemoveDelete: (String) -> Unit,
    onRestore: (String) -> Unit,
    onViewOnly: (String) -> Unit,
    debug: Boolean,
    onWipe: () -> Unit,
    onBack: () -> Unit,
) {
    val colors = LocalTimesinkColors.current
    // The edits so far; they start as the saved details.
    var draft by remember { mutableStateOf(initial) }
    // Whether the "why Usage access" explanation is showing. Android's own screen
    // says little, so the app explains first and only then opens it.
    var showUsageWhy by remember { mutableStateOf(false) }
    // The delete button needs two taps; this remembers the first.
    var confirmWipe by remember { mutableStateOf(false) }
    // The device being removed (`null` = none) and how far its questions have got:
    // false = "keep or delete?", true = "really delete?" (delete asks twice).
    var removing by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        TuiPanel(title = " This phone ", modifier = Modifier.fillMaxWidth()) {
            ToggleRow(
                label = "Track and sync this phone",
                checked = enabled,
                onChange = onEnabledChange,
            )
            MonoText(
                text = if (enabled) {
                    "On. Nothing runs constantly; only short jobs while this stays on."
                } else {
                    "Off. Nothing runs in the background and nothing is sent."
                },
                color = colors.muted,
                size = 12.sp,
            )
            if (enabled && pauseReason != null) {
                Spacer(Modifier.height(4.dp))
                MonoText(
                    text = "Paused: $pauseReason. It starts again by itself.",
                    color = colors.warn,
                    size = 12.sp,
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        TuiPanel(title = " Battery ", modifier = Modifier.fillMaxWidth()) {
            // The pause level: tap - or + to change it in steps of 5.
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                MonoText(text = "pause at or below", color = colors.text, size = 14.sp)
                ActionButton(
                    label = "-",
                    onClick = { onBattery(battery.copy(thresholdPercent = (battery.thresholdPercent - 5).coerceAtLeast(5))) },
                )
                MonoText(text = "${battery.thresholdPercent}%", color = colors.accent, bold = true, size = 14.sp)
                ActionButton(
                    label = "+",
                    onClick = { onBattery(battery.copy(thresholdPercent = (battery.thresholdPercent + 5).coerceAtMost(50))) },
                )
            }
            MonoText(
                text = "Below this, tracking and sync pause (not while charging) and you get one notice.",
                color = colors.muted,
                size = 11.sp,
            )
            ToggleRow(
                label = "Also pause when Battery Saver is on",
                checked = battery.pauseOnBatterySaver,
                onChange = { onBattery(battery.copy(pauseOnBatterySaver = it)) },
            )
            ToggleRow(
                label = "Update in the background",
                checked = battery.backgroundUpdates,
                onChange = { onBattery(battery.copy(backgroundUpdates = it)) },
            )
            MonoText(
                text = if (battery.backgroundUpdates) {
                    "A short check every 15 minutes; it updates every few hours."
                } else {
                    "Off: the phone is only read when you open the app (uses the least battery)."
                },
                color = colors.muted,
                size = 11.sp,
            )
            ToggleRow(
                label = "Tell me when tracking resumes",
                checked = battery.notifyOnResume,
                onChange = { onBattery(battery.copy(notifyOnResume = it)) },
            )
        }
        Spacer(Modifier.height(8.dp))

        TuiPanel(title = " Phone usage ", modifier = Modifier.fillMaxWidth()) {
            MonoText(
                text = "Records which apps you use on this phone, and for how long. " +
                    "Only app names and times; nothing inside an app is read.",
                color = colors.muted,
                size = 12.sp,
            )
            Spacer(Modifier.height(6.dp))
            if (!usageAllowed) {
                MonoText(text = "Usage access: not allowed yet", color = colors.warn, size = 13.sp)
                if (!showUsageWhy) {
                    ActionButton(label = "allow usage access", onClick = { showUsageWhy = true })
                } else {
                    // The explanation shown before the permission, in plain words.
                    Spacer(Modifier.height(4.dp))
                    MonoText(
                        text = "timesink needs Usage access to record which apps you use on " +
                            "this phone and for how long. It reads only app names and the " +
                            "times they were open, never what you do inside them. The " +
                            "record stays on this phone unless you set up your own sync " +
                            "server, and it is never sent to the developer or anyone else. " +
                            "You can turn it off again in Android's settings at any time.",
                        color = colors.text,
                        size = 12.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(
                            label = "continue",
                            onClick = {
                                showUsageWhy = false
                                onAllowUsage()
                            },
                        )
                        ActionButton(label = "not now", onClick = { showUsageWhy = false })
                    }
                }
            } else {
                MonoText(text = "Usage access: allowed", color = colors.ok, size = 13.sp)
                MonoText(
                    text = if (usageLastSecs != null) "recorded  ${agoLabel(nowSecs, usageLastSecs)}" else "not recorded yet",
                    color = colors.text,
                    size = 13.sp,
                )
                when {
                    !enabled -> MonoText(text = "Turn the switch above on to record.", color = colors.muted, size = 12.sp)
                    else -> ActionButton(label = "record now", onClick = onRecordNow)
                }
            }
            if (usageMessage != null) {
                MonoText(text = usageMessage, color = colors.ok, size = 12.sp)
            }
        }
        Spacer(Modifier.height(8.dp))

        TuiPanel(title = " Devices ", modifier = Modifier.fillMaxWidth()) {
            MonoText(
                text = "Tap a device to show or hide it on this phone. A test device (an " +
                    "emulator, a phone you only try things on) starts switched off. " +
                    "Test flags and removals are shared with your other devices at the next sync.",
                color = colors.muted,
                size = 11.sp,
            )
            Spacer(Modifier.height(4.dp))
            var shownRemovedHeader = false
            for (entry in devices) {
                val removed = entry.state == DeviceState.REMOVED
                // A heading before the first removed device.
                if (removed && !shownRemovedHeader) {
                    shownRemovedHeader = true
                    Spacer(Modifier.height(6.dp))
                    MonoText(text = "removed (history still counts)", color = colors.muted, size = 12.sp)
                }
                if (removed) {
                    MonoText(text = "    " + entry.name, color = colors.muted, size = 14.sp)
                } else {
                    // The whole row is the show/hide switch, like the other toggles here.
                    ToggleRow(
                        label = entry.name +
                            (if (entry.thisPhone) "  (this phone)" else "") +
                            (if (entry.test) "  test" else ""),
                        checked = entry.state == DeviceState.SHOWN,
                        onChange = { onToggleShown(entry.name) },
                    )
                }
                // The actions for this device, or the question being asked about removing it.
                if (removing == entry.name) {
                    if (!confirmDelete) {
                        MonoText(text = "Remove ${entry.name}?", color = colors.accent, bold = true, size = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ActionButton(
                                label = "keep history",
                                onClick = {
                                    removing = null
                                    onRemoveKeep(entry.name)
                                },
                            )
                            ActionButton(label = "delete data", onClick = { confirmDelete = true })
                            ActionButton(label = "cancel", onClick = { removing = null })
                        }
                    } else {
                        // The second, final question: delete cannot be undone.
                        MonoText(
                            text = "Delete ALL data of ${entry.name}, here and on the server? " +
                                "This cannot be undone. Back up first (timesink backup on a computer).",
                            color = colors.danger,
                            size = 12.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            ActionButton(
                                label = "yes, delete",
                                onClick = {
                                    removing = null
                                    confirmDelete = false
                                    onRemoveDelete(entry.name)
                                },
                            )
                            ActionButton(
                                label = "cancel",
                                onClick = {
                                    removing = null
                                    confirmDelete = false
                                },
                            )
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (removed) {
                            ActionButton(label = "restore", onClick = { onRestore(entry.name) })
                            ActionButton(label = "view only", onClick = { onViewOnly(entry.name) })
                        } else {
                            ActionButton(
                                label = if (entry.test) "not a test device" else "test device",
                                onClick = { onSetTest(entry.name, !entry.test) },
                            )
                            ActionButton(label = "view only", onClick = { onViewOnly(entry.name) })
                            // This phone cannot remove itself: remove it from another device.
                            if (!entry.thisPhone) {
                                ActionButton(
                                    label = "remove",
                                    onClick = {
                                        removing = entry.name
                                        confirmDelete = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        TuiPanel(title = " Sync server (CouchDB) ", modifier = Modifier.fillMaxWidth()) {
            LabeledField("server  ", draft.url, { draft = draft.copy(url = it) }, BOX_DP, keyboardType = KeyboardType.Uri)
            Spacer(Modifier.height(6.dp))
            LabeledField("database", draft.database, { draft = draft.copy(database = it) }, BOX_DP)
            Spacer(Modifier.height(6.dp))
            LabeledField("user    ", draft.user, { draft = draft.copy(user = it) }, BOX_DP)
            Spacer(Modifier.height(6.dp))
            LabeledField("password", draft.password, { draft = draft.copy(password = it) }, BOX_DP, secret = true)
            Spacer(Modifier.height(6.dp))
            LabeledField("this is ", draft.deviceName, { draft = draft.copy(deviceName = it) }, BOX_DP)
            MonoText(
                text = "Pick the device name before the first sync. Changing it later starts a new device.",
                color = colors.muted,
                size = 11.sp,
            )
            ToggleRow(
                label = "Sync when I open the app",
                checked = draft.syncOnOpen,
                onChange = { draft = draft.copy(syncOnOpen = it) },
            )
        }
        Spacer(Modifier.height(8.dp))

        TuiPanel(title = " Status ", modifier = Modifier.fillMaxWidth()) {
            val lastOk = status?.lastOk
            MonoText(
                text = if (lastOk != null) "last synced  ${agoLabel(nowSecs, lastOk)}" else "never synced",
                color = colors.text,
                size = 13.sp,
            )
            val failed = status?.lastFailed
            if (failed != null) {
                MonoText(text = "last attempt failed  ${agoLabel(nowSecs, failed)}", color = colors.warn, size = 13.sp)
            }
            val pending = status?.pendingDays ?: 0u
            MonoText(text = "waiting to send  $pending day(s)", color = colors.muted, size = 13.sp)
            Spacer(Modifier.height(4.dp))
            ActionButton(label = "privacy policy", onClick = onPrivacy)
            if (message != null) {
                Spacer(Modifier.height(6.dp))
                MonoText(text = message, color = if (messageIsError) colors.danger else colors.ok, size = 12.sp)
            }
        }
        Spacer(Modifier.height(6.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton(label = "save", onClick = { onSave(draft) })
            when {
                busy -> MonoText(text = "syncing...", color = colors.muted, size = 14.sp)
                !enabled -> MonoText(text = "[ sync now ] needs the switch on", color = colors.muted, size = 12.sp)
                else -> ActionButton(label = "sync now", onClick = { onSyncNow(draft) })
            }
            ActionButton(label = "back", onClick = onBack)
        }
        if (debug) {
            Spacer(Modifier.height(10.dp))
            // Debug builds only: start again from nothing, e.g. to drop the demo data.
            ActionButton(
                label = if (confirmWipe) "really delete everything on this phone?" else "delete all local data (debug)",
                onClick = {
                    if (confirmWipe) {
                        confirmWipe = false
                        onWipe()
                    } else {
                        confirmWipe = true
                    }
                },
            )
        }
    }
}
