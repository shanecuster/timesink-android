package com.shanetalkstech.timesink.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shanetalkstech.timesink.pastThreshold
import com.shanetalkstech.timesink.pulledDistance

// "Pull down on the screen to sync", in the terminal look: no round spinner,
// just one line of text that appears above the content as it is pulled. Built
// from Compose foundation and ui only (no Material library), and the same
// gesture as in the zerohour app.

/** How tall one line of the hint is, in dp (a 13sp monospace line plus a little air). */
private const val HINT_ROW_DP = 20

/** How far, in hint lines, a pull must go before letting go syncs. */
private const val PULL_THRESHOLD_ROWS = 3

/** How far, as a multiple of the threshold, the screen can be pulled at most. */
private const val PULL_MAX_THRESHOLDS = 2

/**
 * Wraps a scrollable screen ([content]) so that pulling it down while it is at
 * the top, past [PULL_THRESHOLD_ROWS] lines, and letting go calls [onRelease].
 * Letting go earlier only springs back.
 *
 * While pulling, a line appears above the content: "↓ pull to sync" (muted),
 * then "↑ release to sync" (accent) once past the threshold, when the phone
 * also vibrates once. While [syncing] is true the line stays one row high and
 * reads "⇅ syncing…". The caller sets [syncing] only for a sync that the pull
 * started or joined, so the sync at launch never moves the screen.
 *
 * How the pull is noticed: [content] must contain something that scrolls (the
 * Today and period screens do). Every scroll it makes is first offered to its
 * parents through Compose's *nested scroll* system, and what it cannot use (the
 * downward drag when it is already at the top) is offered again afterwards.
 * This wrapper is such a parent ([NestedScrollConnection]): it takes that
 * leftover drag as the pull.
 *
 * @param syncing show the "syncing…" line (a sync started by a pull is running).
 * @param onRelease called once when a pull past the threshold is let go.
 * @param modifier optional layout tweaks from the caller.
 * @param content the scrollable screen.
 */
@Composable
fun PullToSync(
    syncing: Boolean,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = LocalTimesinkColors.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    // The sizes in pixels, which is what the scroll system works in.
    // `with(density)` makes `toPx()` (dp to pixels) available.
    val rowPx = with(density) { HINT_ROW_DP.dp.toPx() }
    val threshold = rowPx * PULL_THRESHOLD_ROWS
    val maxPull = threshold * PULL_MAX_THRESHOLDS

    // How far the screen is pulled right now, in pixels (0 when not pulled).
    var pulled by remember { mutableFloatStateOf(0f) }
    // True once this pull has vibrated, so a finger moving back and forth
    // across the threshold vibrates only once per pull.
    var buzzed by remember { mutableStateOf(false) }
    // The connection below is remembered across redraws, so it reads the
    // newest callback through this holder instead of the first one it saw.
    val currentOnRelease by rememberUpdatedState(onRelease)

    // The nested-scroll connection: the three moments of a drag it hears about.
    // `object : NestedScrollConnection { ... }` makes a one-off object that
    // implements the interface, overriding only the parts needed here.
    val connection = remember(threshold, maxPull) {
        object : NestedScrollConnection {
            /**
             * Before the content scrolls: if the screen is pulled and the finger
             * moves back up, shrink the pull first (and keep that movement from
             * the content), so the content does not scroll until the pull is
             * gone. Only for a finger's drag (`UserInput`), not a fling.
             */
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || pulled <= 0f || available.y >= 0f) {
                    return Offset.Zero
                }
                val before = pulled
                pulled = pulledDistance(pulled, available.y, maxPull)
                // The part of the movement used up (negative, like the movement).
                return Offset(0f, pulled - before)
            }

            /**
             * After the content scrolled: a downward drag it could not use means
             * it is at the top, so that drag becomes the pull. Crossing the
             * threshold vibrates once per pull.
             */
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
                pulled = pulledDistance(pulled, available.y, maxPull)
                if (!buzzed && pastThreshold(pulled, threshold)) {
                    buzzed = true
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
                return Offset(0f, available.y)
            }

            /**
             * The finger was lifted (a fling, possibly at zero speed, always
             * follows a drag). If the screen is pulled: past the threshold it
             * syncs; either way the pull springs back. The fling's speed is used
             * up so the content does not also fly off. `suspend` means this
             * function can wait (here, for the spring-back animation) without
             * blocking the screen.
             */
            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pulled <= 0f) return Velocity.Zero
                if (pastThreshold(pulled, threshold)) currentOnRelease()
                buzzed = false
                // `animate` runs from the current pull down to 0 on the default
                // spring, calling the block with each new value.
                animate(initialValue = pulled, targetValue = 0f) { value, _ -> pulled = value }
                return available
            }
        }
    }

    // The line's height: the pull itself, but at least one row while syncing.
    val shownPx = maxOf(pulled, if (syncing) rowPx else 0f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(connection),
    ) {
        if (shownPx > 0f) {
            // The words and colour for the moment: syncing wins, then whether
            // letting go now would sync. A `Pair` (`a to b`) carries the two
            // values out of the `when`.
            val (text, colour) = when {
                syncing -> "⇅ syncing…" to colors.accent
                pastThreshold(pulled, threshold) -> "↑ release to sync" to colors.accent
                else -> "↓ pull to sync" to colors.muted
            }
            // The line sits at the bottom of the space the pull opens, so it
            // comes down with the content; `clipToBounds` cuts it while the
            // space is still less than a row high.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(with(density) { shownPx.toDp() })
                    .clipToBounds(),
                contentAlignment = Alignment.BottomStart,
            ) {
                MonoText(text = text, color = colour, bold = true, size = 13.sp, singleLine = true)
            }
        }
        // The content takes the rest of the box.
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
    }
}
