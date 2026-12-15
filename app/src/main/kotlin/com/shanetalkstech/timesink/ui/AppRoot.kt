package com.shanetalkstech.timesink.ui

import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shanetalkstech.timesink.AppSettings
import com.shanetalkstech.timesink.Background
import com.shanetalkstech.timesink.BatteryGuard
import com.shanetalkstech.timesink.BatteryOptions
import com.shanetalkstech.timesink.DeviceZone
import com.shanetalkstech.timesink.PullSyncAction
import com.shanetalkstech.timesink.UsageImporter
import com.shanetalkstech.timesink.choiceAfterTap
import com.shanetalkstech.timesink.pullSyncAction
import com.shanetalkstech.timesink.pullSyncNote
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.timesink_ffi.CustomSpan
import uniffi.timesink_ffi.Database
import uniffi.timesink_ffi.DeviceChoice
import uniffi.timesink_ffi.DeviceEntry
import uniffi.timesink_ffi.DeviceState
import uniffi.timesink_ffi.DaySummary
import uniffi.timesink_ffi.PeriodSummary
import uniffi.timesink_ffi.SyncServer
import uniffi.timesink_ffi.SyncStatus
import uniffi.timesink_ffi.customRange
import uniffi.timesink_ffi.defaultThemeName
import uniffi.timesink_ffi.listThemes

/** The shortest wait between two automatic "sync when I open the app" runs, in seconds. */
private const val AUTO_SYNC_GAP_SECS = 300L

/** How long the line that says how a pull ended stays on screen, in milliseconds. */
private const val PULL_NOTE_MS = 4_000L

/** Days of made-up data a debug build creates when its database is empty. */
private const val DEMO_DAYS = 60L

/** Any fixed number: the same seed always makes the same demo days. */
private const val DEMO_SEED = 7UL

/**
 * The root of the screen: opens the database, loads today's numbers, and shows
 * the banner, the period tabs and the selected period's screen.
 *
 * In a *debug* build (the Run button in Android Studio) an empty database is
 * filled with made-up demo data so the screens can be tried and photographed
 * before sync exists. A release build never does this: it starts empty.
 *
 * @param refreshKey a number that goes up each time the app comes back to the
 *   front; a change makes the numbers load again.
 */
@Composable
fun AppRoot(refreshKey: Int) {
    val context = LocalContext.current

    // The colour theme: the default one by name, falling back to the first.
    val palette = remember {
        val themes = listThemes()
        themes.firstOrNull { it.name == defaultThemeName() } ?: themes.first()
    }
    val colors = remember(palette) { palette.toColors() }

    // What the screen shows: today's numbers, or an error message, or neither yet.
    var summary by remember { mutableStateOf<DaySummary?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var period by remember { mutableStateOf(Period.TODAY) }
    // How many periods back from the current one is on screen (0 = the current one).
    var offset by remember { mutableStateOf(0L) }
    // The day shown on the Today tab. It differs from `summary` (always the real
    // today, used by the banner) when the user has stepped back to an earlier day.
    var shownDay by remember { mutableStateOf<DaySummary?>(null) }
    // The numbers for the other tabs, and which tab they were loaded for, so a
    // slow load for one tab is never drawn under another tab's name.
    var shownRange by remember { mutableStateOf<PeriodSummary?>(null) }
    var shownFor by remember { mutableStateOf(Period.TODAY) }

    // The days chosen for the Custom tab (`null` until the user picks some), and
    // the date prompt that chooses them: open or not, the two typed texts, and
    // the message about the last attempt.
    var custom by remember { mutableStateOf<CustomSpan?>(null) }
    var promptOpen by remember { mutableStateOf(false) }
    var promptFrom by remember { mutableStateOf("") }
    var promptTo by remember { mutableStateOf("") }
    var promptError by remember { mutableStateOf<String?>(null) }

    // The device filter: every device in the database, and the chosen one
    // (`null` = all devices together).
    var devices by remember { mutableStateOf<List<String>>(emptyList()) }
    var device by remember { mutableStateOf<String?>(null) }
    // Every device with where it stands (shown, switched off, removed), for the Devices
    // panel in Settings. The chips above use `devices`, which holds only the shown ones.
    var deviceEntries by remember { mutableStateOf<List<DeviceEntry>>(emptyList()) }
    // True once a sync learned that another device removed THIS phone from the list.
    var removedHere by remember { mutableStateOf(false) }

    // The app editor: the app being edited (`null` = closed), the categories to
    // offer, the message about the last save, and a counter bumped after a save
    // so the numbers reload with the new names.
    var editing by remember { mutableStateOf<EditTarget?>(null) }
    var editCategories by remember { mutableStateOf<List<String>>(emptyList()) }
    var editError by remember { mutableStateOf<String?>(null) }
    var edits by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    // Settings (saved on the phone), and the settings screen's state: shown or
    // not, how syncing has gone, the message about the last attempt, and whether
    // a sync is running right now.
    val settings = remember { AppSettings(context) }
    var showSettings by remember { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(settings.enabled) }
    // The battery rules as saved, and why the app is paused right now (if it is).
    var battery by remember { mutableStateOf(settings.battery) }
    var pauseReason by remember { mutableStateOf<String?>(null) }
    // Asks Android's "allow notifications?" question (Android 13+). Whatever the
    // answer, pausing still works; without it the notice is simply not shown.
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var syncStatus by remember { mutableStateOf<SyncStatus?>(null) }
    var syncMessage by remember { mutableStateOf<String?>(null) }
    var syncFailed by remember { mutableStateOf(false) }
    var syncBusy by remember { mutableStateOf(false) }
    // Pull down to sync: whether a sync that a pull started (or found already
    // running) is in progress, which keeps the "syncing…" line showing, and the
    // one line to say how a pull ended (cleared again after a few seconds).
    var pullSyncing by remember { mutableStateOf(false) }
    var pullNote by remember { mutableStateOf<String?>(null) }
    // Phone usage: whether Android's Usage access is allowed (checked again each
    // time the app is opened, because the user grants it in another screen), and
    // the message about the last recording.
    val usageAllowed = remember(refreshKey) { UsageImporter.hasAccess(context) }
    var usageMessage by remember { mutableStateOf<String?>(null) }
    var usageBusy by remember { mutableStateOf(false) }
    // When usage was last read in this run, to avoid reading twice within a minute.
    var lastUsageImport by remember { mutableStateOf(0L) }
    // Debug builds can show made-up data and delete local data.
    val debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    // When the last automatic sync started, so opening the app twice in a row
    // does not sync twice.
    var lastAutoSync by remember { mutableStateOf(0L) }

    // The database is opened once and kept for the life of this screen.
    var database by remember { mutableStateOf<Database?>(null) }

    // Runs when the screen first appears and again whenever `refreshKey` changes.
    LaunchedEffect(refreshKey, period, offset, custom, device, edits) {
        try {
            // Disk work must not happen on the thread that draws the screen, so
            // it runs on the IO thread pool and this coroutine waits for it.
            // Copy the state first: the loading below runs on another thread, and
            // these values must not change underneath it.
            val loadedFor = period
            val loadedOffset = offset
            val loadedCustom = custom
            val loadedDevice = device
            val data = withContext(Dispatchers.IO) {
                val db = database ?: Database.open(
                    File(context.filesDir, "timesink.db").path,
                    // The device name typed on the settings screen.
                    settings.deviceName,
                    // The phone's own app names and categories are saved here.
                    File(context.filesDir, "apps.conf").path,
                )
                val zone = DeviceZone()
                val now = System.currentTimeMillis() / 1000L
                // This phone's own show/hide choices go in first, so every number read
                // below already leaves out the devices that are switched off.
                val entries = db.setDeviceChoices(
                    settings.deviceChoices.map { (name, show) -> DeviceChoice(name, show) },
                )
                // Made-up phone use for screenshots: debug builds only, and only into an
                // empty database. Only while real tracking is off, so it never mixes with
                // real use.
                if (debuggable && !settings.enabled && db.isEmpty()) {
                    db.fillScreenshotData(now, DEMO_DAYS, DEMO_SEED, zone)
                }
                // The banner always shows the real today.
                val realToday = db.daySummary(0L, loadedDevice, now, zone)
                // The Today tab may show an earlier day; every other tab shows a period.
                val day = if (loadedFor == Period.TODAY && loadedOffset != 0L) {
                    db.daySummary(loadedOffset, loadedDevice, now, zone)
                } else {
                    realToday
                }
                val range = if (loadedFor == Period.TODAY) {
                    null
                } else {
                    db.periodSummary(loadedFor.toBridge(), loadedOffset, loadedCustom, loadedDevice, now, zone)
                }
                Loaded(db, realToday, day, range, db.devices(), entries, db.syncStatus())
            }
            database = data.db
            devices = data.devices
            deviceEntries = data.entries
            syncStatus = data.syncStatus
            // A device that disappeared (or was deleted) goes back to the combined view. A
            // removed device that was kept can still be looked at on its own.
            if (loadedDevice != null && data.entries.none { it.name == loadedDevice }) device = null
            summary = data.today
            shownDay = data.day
            shownRange = data.range
            shownFor = loadedFor
            error = null
        } catch (e: Exception) {
            // Show the problem on screen instead of crashing.
            error = e.explain()
        }
    }

    // Reads Android's usage log into the database (off the drawing thread) and
    // reloads the numbers if anything new was recorded. Needs the master switch
    // and Usage access. Returns without doing anything otherwise.
    suspend fun importUsage() {
        val db = database
        if (db == null || !settings.enabled || !usageAllowed || usageBusy) return
        usageBusy = true
        try {
            val recorded = withContext(Dispatchers.IO) { UsageImporter.importNow(context, db, settings) }
            lastUsageImport = System.currentTimeMillis()
            usageMessage = "Recorded $recorded stretch(es) of app use."
            if (recorded > 0) edits += 1
        } catch (e: Exception) {
            usageMessage = e.explain()
        }
        usageBusy = false
    }

    // Runs one sync with the saved server details, off the drawing thread, and
    // shows how it went. Does nothing if the master switch is off or a sync is
    // already running.
    fun runSync() {
        val db = database
        if (db == null || !settings.enabled || syncBusy) return
        syncBusy = true
        syncMessage = null
        scope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    db.syncNow(
                        SyncServer(settings.serverUrl, settings.database, settings.user, settings.password),
                    )
                }
                syncFailed = false
                syncMessage = "Sent ${outcome.uploaded} day(s), received ${outcome.downloaded} day(s)." +
                    (if (outcome.listsUploaded || outcome.listsDownloaded > 0u)
                        "\nNames and categories: " +
                            (if (outcome.listsUploaded) "sent yours" else "yours unchanged") +
                            ", received ${outcome.listsDownloaded} list(s)."
                    else "") +
                    (if (outcome.removedHere != null)
                        "\nThis phone was removed from the device list on another device, so it no longer sends data."
                    else "") +
                    outcome.warnings.joinToString("") { "\n$it" }
                removedHere = outcome.removedHere != null
            } catch (e: Exception) {
                syncFailed = true
                syncMessage = e.explain()
            }
            syncBusy = false
            // A sync that a pull started or joined says how it went in one line.
            if (pullSyncing) {
                pullSyncing = false
                pullNote = when {
                    syncFailed -> "Sync failed: ${syncMessage ?: "unknown error"}"
                    removedHere -> "Synced, but this phone was removed from the device list, so it sends nothing."
                    else -> "Synced."
                }
            }
            // Reload so new data from other devices shows up.
            edits += 1
        }
    }

    // What letting go of a pull does: start a sync, join the one already running,
    // or explain why nothing can sync (the rules are in PullSync.kt).
    fun onPullRelease() {
        // Nothing to sync until the database has opened.
        if (database == null) return
        val action = pullSyncAction(settings.enabled, settings.syncConfigured, syncBusy)
        pullNote = pullSyncNote(action)
        when (action) {
            PullSyncAction.START -> {
                pullSyncing = true
                runSync()
            }
            PullSyncAction.SHOW_RUNNING -> pullSyncing = true
            PullSyncAction.OFF, PullSyncAction.NOT_SET_UP -> Unit
        }
    }

    // A note about a pull disappears by itself after a few seconds.
    LaunchedEffect(pullNote) {
        if (pullNote != null) {
            delay(PULL_NOTE_MS)
            pullNote = null
        }
    }

    // "Sync when I open the app": once the database is ready, and at most every
    // few minutes. Needs the master switch, the option, and filled-in details.
    LaunchedEffect(refreshKey, database) {
        // The master switch may have been flipped from the Quick Settings tile.
        enabled = settings.enabled
        // Check the battery first: when paused, say so (once) and do nothing automatic.
        pauseReason = BatteryGuard.checkAndNotify(context, settings)
        // Keep the background schedule in step with the settings.
        Background.reschedule(context)
        if (pauseReason != null) return@LaunchedEffect
        // Record the phone's own use, so the sync below sends it too.
        if (System.currentTimeMillis() - lastUsageImport > 60_000L) importUsage()
        val now = System.currentTimeMillis() / 1000L
        if (database != null && settings.enabled && settings.syncOnOpen && settings.syncConfigured &&
            now - lastAutoSync >= AUTO_SYNC_GAP_SECS
        ) {
            lastAutoSync = now
            runSync()
        }
    }

    // Make the colours and theme name available to every composable below.
    CompositionLocalProvider(
        LocalTimesinkColors provides colors,
        LocalThemeName provides palette.name,
        // Tapping an application or website row opens the editor for it.
        LocalAppTapped provides { target: EditTarget ->
            editCategories = database?.categories() ?: emptyList()
            editError = null
            editing = target
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                // Keep content clear of the status bar, navigation bar and camera
                // cut-out (the app draws edge to edge).
                .safeDrawingPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            // The settings screen replaces the dashboard while it is open.
            if (showSettings) {
                MonoText(text = "t i m e s i n k · settings", color = colors.accent, bold = true)
                Spacer(Modifier.height(8.dp))
                SettingsScreen(
                    enabled = enabled,
                    onEnabledChange = {
                        enabled = it
                        settings.enabled = it
                        // Starting or stopping the background job to match; a fresh
                        // start should not remember an old pause notice.
                        settings.pauseNotified = false
                        Background.reschedule(context)
                        pauseReason = if (it) BatteryGuard.pauseReason(context, settings) else null
                        // Turning tracking on records what the log already holds.
                        if (it) scope.launch { importUsage() }
                    },
                    initial = SyncDraft(
                        url = settings.serverUrl,
                        database = settings.database,
                        user = settings.user,
                        password = settings.password,
                        deviceName = settings.deviceName,
                        syncOnOpen = settings.syncOnOpen,
                    ),
                    status = syncStatus,
                    nowSecs = System.currentTimeMillis() / 1000L,
                    message = syncMessage,
                    messageIsError = syncFailed,
                    busy = syncBusy,
                    onSave = { draft ->
                        saveDraft(settings, draft)
                        // A new device name means a new database object; drop the old one.
                        database = null
                        edits += 1
                        syncMessage = "Saved."
                        syncFailed = false
                    },
                    onSyncNow = { draft ->
                        val renamed = AppSettings.cleanDeviceName(draft.deviceName) != settings.deviceName
                        saveDraft(settings, draft)
                        if (renamed) {
                            // Reopen under the new name; the sync starts after the reload.
                            database = null
                            edits += 1
                            syncMessage = "Saved. Press sync now again."
                            syncFailed = false
                        } else {
                            runSync()
                        }
                    },
                    pauseReason = pauseReason,
                    battery = battery,
                    onBattery = { options: BatteryOptions ->
                        val turnedOn = options.backgroundUpdates && !battery.backgroundUpdates
                        battery = options
                        settings.battery = options
                        Background.reschedule(context)
                        pauseReason = if (enabled) BatteryGuard.pauseReason(context, settings) else null
                        // Turning on background updates is when notifications matter, so ask now.
                        val needsAsk = Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        if (turnedOn && needsAsk) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    usageAllowed = usageAllowed,
                    usageLastSecs = settings.usageCursorMs.takeIf { it > 0 }?.div(1000L),
                    usageMessage = usageMessage,
                    onAllowUsage = { context.startActivity(UsageImporter.accessSettingsIntent()) },
                    // The policy page opens in the phone's browser.
                    onPrivacy = {
                        context.startActivity(
                            android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(com.shanetalkstech.timesink.PRIVACY_POLICY_URL),
                            ),
                        )
                    },
                    onRecordNow = { scope.launch { importUsage() } },
                    devices = deviceEntries,
                    onToggleShown = { name ->
                        // Flip what is on screen now: a shown device is hidden, anything else shown.
                        val shownNow = deviceEntries.any { it.name == name && it.state == DeviceState.SHOWN }
                        settings.setDeviceChoice(name, choiceAfterTap(shownNow))
                        edits += 1
                    },
                    onSetTest = { name, test ->
                        val db = database
                        if (db != null) scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    db.markTestDevice(name, test, System.currentTimeMillis() / 1000L)
                                }
                                // Changing the flag puts the device back on the default (a test
                                // device is off, any other on), so an older choice does not
                                // hide the change.
                                settings.setDeviceChoice(name, null)
                                syncMessage = if (test) {
                                    "$name is a test device now (shared at the next sync)."
                                } else {
                                    "$name is no longer a test device (shared at the next sync)."
                                }
                                syncFailed = false
                            } catch (e: Exception) {
                                syncMessage = e.explain()
                                syncFailed = true
                            }
                            edits += 1
                        }
                    },
                    onRemoveKeep = { name ->
                        val db = database
                        if (db != null) scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    db.removeDeviceKeep(name, System.currentTimeMillis() / 1000L)
                                }
                                syncMessage = "$name removed; its history still counts (shared at the next sync)."
                                syncFailed = false
                            } catch (e: Exception) {
                                syncMessage = e.explain()
                                syncFailed = true
                            }
                            edits += 1
                        }
                    },
                    onRemoveDelete = { name ->
                        val db = database
                        // Deleting needs the server, and not while a sync is running.
                        if (db != null && !syncBusy) {
                            syncBusy = true
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        db.removeDeviceDelete(
                                            name,
                                            SyncServer(settings.serverUrl, settings.database, settings.user, settings.password),
                                            System.currentTimeMillis() / 1000L,
                                        )
                                    }
                                    syncMessage = "$name and all its data were deleted."
                                    syncFailed = false
                                } catch (e: Exception) {
                                    syncMessage = e.explain()
                                    syncFailed = true
                                }
                                syncBusy = false
                                edits += 1
                            }
                        }
                    },
                    onRestore = { name ->
                        val db = database
                        if (db != null) scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    db.restoreDevice(name, System.currentTimeMillis() / 1000L)
                                }
                                syncMessage = "$name is back in the list (shared at the next sync)."
                                syncFailed = false
                            } catch (e: Exception) {
                                syncMessage = e.explain()
                                syncFailed = true
                            }
                            edits += 1
                        }
                    },
                    onViewOnly = { name ->
                        device = name
                        showSettings = false
                    },
                    debug = debuggable,
                    onWipe = {
                        val old = database
                        database = null
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                // Close the open database, then remove its files.
                                old?.close()
                                for (suffix in listOf("", "-wal", "-shm")) {
                                    File(context.filesDir, "timesink.db$suffix").delete()
                                }
                                settings.resetUsage()
                            }
                            usageMessage = null
                            syncMessage = "Local data deleted."
                            syncFailed = false
                            edits += 1
                        }
                    },
                    onBack = { showSettings = false },
                )
                return@Column
            }

            // A small way into the settings, out of the way at the top right.
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ActionButton(label = "settings", onClick = { showSettings = true })
            }
            // When paused for the battery, say so on the dashboard.
            if (enabled && pauseReason != null) {
                MonoText(text = "paused: $pauseReason", color = colors.warn, size = 12.sp)
                Spacer(Modifier.height(4.dp))
            }
            val today = summary
            if (today != null) {
                Banner(today)
                Spacer(Modifier.height(8.dp))
            } else {
                MonoText(text = "t i m e s i n k", color = colors.accent, bold = true)
            }
            PeriodTabs(
                selected = period,
                // Choosing a tab starts at its current period, not where the last
                // tab was stepped to.
                onSelect = {
                    period = it
                    offset = 0L
                    // The first time Custom is chosen there are no days yet, so ask.
                    if (it == Period.CUSTOM && custom == null) {
                        promptError = null
                        promptOpen = true
                    }
                },
            )
            DeviceChips(devices, device, onSelect = {
                device = it
                offset = 0L
            })
            Spacer(Modifier.height(8.dp))

            error?.let { MonoText(text = it, color = colors.danger) }

            // The app editor replaces the screen's content while it is open.
            editing?.let { target ->
                AppEditor(
                    target = target,
                    categories = editCategories,
                    error = editError,
                    onSave = { name, category ->
                        val db = database
                        if (db != null) {
                            scope.launch {
                                try {
                                    // Saving writes a file, so it runs off the drawing thread.
                                    withContext(Dispatchers.IO) {
                                        // Sites are saved to the site list, apps to the app list.
                                        if (target.isSite) db.setSite(target.ids, name, category)
                                        else db.setApp(target.ids, name, category)
                                    }
                                    editing = null
                                    editError = null
                                    // Reload so every screen shows the new names.
                                    edits += 1
                                } catch (e: Exception) {
                                    editError = e.explain()
                                }
                            }
                        }
                    },
                    onCancel = {
                        editing = null
                        editError = null
                    },
                )
                Spacer(Modifier.height(8.dp))
            }

            // The date prompt replaces the screen's content while it is open.
            if (promptOpen && period == Period.CUSTOM) {
                DatePrompt(
                    from = promptFrom,
                    to = promptTo,
                    error = promptError,
                    onFromChange = { promptFrom = it },
                    onToChange = { promptTo = it },
                    onShow = {
                        try {
                            // Rust checks the dates with the same rules as the
                            // terminal app and turns them into a span of days.
                            custom = customRange(
                                promptFrom,
                                promptTo,
                                System.currentTimeMillis() / 1000L,
                                DeviceZone(),
                            )
                            offset = 0L
                            promptOpen = false
                            promptError = null
                        } catch (e: Exception) {
                            promptError = e.explain()
                        }
                    },
                    onCancel = {
                        promptOpen = false
                        promptError = null
                    },
                )
                Spacer(Modifier.height(8.dp))
            }

            // How the last pull to sync ended, when it did not simply work silently.
            pullNote?.let {
                MonoText(text = it, color = colors.muted, size = 12.sp)
                Spacer(Modifier.height(4.dp))
            }

            val day = shownDay
            if (today != null && day != null) {
                if (period == Period.TODAY) {
                    StepBar(
                        label = day.label,
                        canBack = day.canBack,
                        canForward = day.canForward,
                        onBack = { if (day.canBack) offset -= 1 },
                        onForward = { if (day.canForward) offset += 1 },
                    )
                    PullToSync(syncing = pullSyncing, onRelease = { onPullRelease() }) { TodayScreen(day) }
                } else {
                    val range = shownRange
                    // Draw only numbers that were loaded for the tab on screen.
                    if (range != null && shownFor == period) {
                        StepBar(
                            label = range.label,
                            canBack = range.canBack,
                            canForward = range.canForward,
                            onBack = { if (range.canBack) offset -= 1 },
                            onForward = { if (range.canForward) offset += 1 },
                        )
                        // Custom also has a way back to the prompt, prefilled with the
                        // days now shown.
                        if (period == Period.CUSTOM && !promptOpen) {
                            ActionButton(
                                label = "choose dates",
                                onClick = {
                                    val shown = custom
                                    promptFrom = shown?.let { LocalDate.ofEpochDay(it.first).toString() } ?: ""
                                    promptTo = shown?.let { LocalDate.ofEpochDay(it.last).toString() } ?: ""
                                    promptError = null
                                    promptOpen = true
                                },
                            )
                        }
                        PullToSync(syncing = pullSyncing, onRelease = { onPullRelease() }) {
                            RangeScreen(range, today = today.day)
                        }
                    }
                }
            }
        }
    }
}

/** What one load of the screen produced: the open database and the numbers to show. */
private class Loaded(
    /** The open database, kept for later loads. */
    val db: Database,
    /** The real today, for the banner. */
    val today: DaySummary,
    /** The day for the Today tab (today, or an earlier day stepped back to). */
    val day: DaySummary,
    /** The numbers for any other tab, or `null` on the Today tab. */
    val range: PeriodSummary?,
    /** The devices that are switched on (for the filter chips). */
    val devices: List<String>,
    /** Every device with where it stands, for the Devices panel in Settings. */
    val entries: List<DeviceEntry>,
    /** How syncing has gone so far. */
    val syncStatus: SyncStatus,
)

/** Writes the edited sync details to the phone's saved settings. */
private fun saveDraft(settings: AppSettings, draft: SyncDraft) {
    settings.serverUrl = draft.url
    settings.database = draft.database
    settings.user = draft.user
    settings.password = draft.password
    settings.deviceName = draft.deviceName
    settings.syncOnOpen = draft.syncOnOpen
}
