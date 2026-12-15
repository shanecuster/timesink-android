package com.shanetalkstech.timesink

/**
 * The rules for "pull down on a screen to sync", kept apart from Android and
 * Compose so a plain JVM test can check every case (see `PullSyncTest`).
 *
 * The gesture itself lives in `ui/PullToSync.kt`; the main screen asks
 * [pullSyncAction] what a finished pull should do, and the gesture uses
 * [pulledDistance] and [pastThreshold] while the finger moves. The idea and the
 * maths are the same as in the zerohour app, so the two apps feel alike.
 */

/**
 * What a pull that went past the threshold does. An `enum class` is a fixed
 * list of named values, so a `when` over it must handle each one.
 */
enum class PullSyncAction {
    /** Start a sync, exactly as the "sync now" button in Settings does. */
    START,

    /** A sync is already running (for example the one at launch): just keep showing "syncing…". */
    SHOW_RUNNING,

    /** The master switch ("Track and sync this phone") is off: say where to turn it on. */
    OFF,

    /** The server details are not all filled in yet: say where to enter them. */
    NOT_SET_UP,
}

/**
 * Decides what a released pull does. Checked in this order:
 *
 * 1. the master switch is off: nothing runs while it is off;
 * 2. the server details are incomplete: there is nothing to sync with;
 * 3. a sync is already running: do not start a second one;
 * 4. otherwise, sync now.
 *
 * @param enabled the master switch is on.
 * @param configured the server address, database, user and password are all filled in.
 * @param running a sync is running right now.
 */
fun pullSyncAction(enabled: Boolean, configured: Boolean, running: Boolean): PullSyncAction = when {
    !enabled -> PullSyncAction.OFF
    !configured -> PullSyncAction.NOT_SET_UP
    running -> PullSyncAction.SHOW_RUNNING
    else -> PullSyncAction.START
}

/**
 * The one line to show after a released pull that did not start a sync, or
 * `null` when there is nothing to say (a sync started or is already running,
 * and the "syncing…" line says so).
 */
fun pullSyncNote(action: PullSyncAction): String? = when (action) {
    PullSyncAction.OFF -> "Sync is off: turn on \"Track and sync this phone\" in Settings."
    PullSyncAction.NOT_SET_UP -> "Sync is not set up: fill in the server details in Settings."
    PullSyncAction.START, PullSyncAction.SHOW_RUNNING -> null
}

/**
 * How much of the finger's movement the pull follows: half, so the screen
 * feels as if it resists being pulled (as in other apps' pull-to-refresh).
 */
const val PULL_RESISTANCE = 0.5f

/**
 * The new pull distance, in pixels, after the finger moved [fingerDelta]
 * pixels (positive is down) from a pull of [current] pixels.
 *
 * Moving down adds half the movement ([PULL_RESISTANCE]); moving back up
 * takes it away again one-for-one, so the screen follows the finger back
 * without lagging. `coerceIn` keeps the result between 0 (no pull) and
 * [maxDistance], so the pull never goes negative or runs off the screen.
 */
fun pulledDistance(current: Float, fingerDelta: Float, maxDistance: Float): Float {
    val change = if (fingerDelta > 0f) fingerDelta * PULL_RESISTANCE else fingerDelta
    return (current + change).coerceIn(0f, maxDistance)
}

/** True when a pull of [distance] pixels is far enough that letting go syncs. */
fun pastThreshold(distance: Float, threshold: Float): Boolean = distance >= threshold
