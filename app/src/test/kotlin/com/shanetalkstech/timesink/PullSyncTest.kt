package com.shanetalkstech.timesink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks [pullSyncAction] (what a released pull does, one changed fact at a
 * time), [pullSyncNote] (what is said when it does not sync) and the pull's
 * maths ([pulledDistance], [pastThreshold]).
 */
class PullSyncTest {

    /** The decision with sync switched on, set up and idle unless a test changes one fact. */
    private fun decide(
        enabled: Boolean = true,
        configured: Boolean = true,
        running: Boolean = false,
    ) = pullSyncAction(enabled, configured, running)

    /** Everything set up and nothing running: sync now. */
    @Test
    fun startsWhenSetUpAndIdle() {
        assertEquals(PullSyncAction.START, decide())
    }

    /** The master switch off (the app's default): say where to turn it on. */
    @Test
    fun saysOffWhenTheSwitchIsOff() {
        assertEquals(PullSyncAction.OFF, decide(enabled = false))
    }

    /** Server details missing: say where to fill them in. */
    @Test
    fun saysNotSetUpWhenDetailsAreMissing() {
        assertEquals(PullSyncAction.NOT_SET_UP, decide(configured = false))
    }

    /** A running sync (such as the one at launch) is shown, never started twice. */
    @Test
    fun showsARunningSync() {
        assertEquals(PullSyncAction.SHOW_RUNNING, decide(running = true))
    }

    /** Off wins over missing details, and both win over a running sync. */
    @Test
    fun theSwitchWinsThenTheDetails() {
        assertEquals(PullSyncAction.OFF, decide(enabled = false, configured = false, running = true))
        assertEquals(PullSyncAction.NOT_SET_UP, decide(configured = false, running = true))
    }

    /** Only the two "cannot sync" outcomes have a note; starting or joining a sync has none. */
    @Test
    fun onlyTheRefusalsHaveANote() {
        assertNull(pullSyncNote(PullSyncAction.START))
        assertNull(pullSyncNote(PullSyncAction.SHOW_RUNNING))
        assertTrue(pullSyncNote(PullSyncAction.OFF)!!.contains("Settings"))
        assertNotNull(pullSyncNote(PullSyncAction.NOT_SET_UP))
        assertTrue(pullSyncNote(PullSyncAction.NOT_SET_UP)!!.contains("server"))
    }

    /** Pulling down follows half the finger's movement. */
    @Test
    fun pullingDownIsHalved() {
        assertEquals(50f, pulledDistance(0f, 100f, 1000f), 0f)
        assertEquals(70f, pulledDistance(50f, 40f, 1000f), 0f)
    }

    /** Moving back up takes the pull away one-for-one. */
    @Test
    fun movingBackUpIsNotHalved() {
        assertEquals(30f, pulledDistance(50f, -20f, 1000f), 0f)
    }

    /** The pull never goes below nothing, nor past its limit. */
    @Test
    fun pullStaysWithinItsLimits() {
        assertEquals(0f, pulledDistance(10f, -50f, 1000f), 0f)
        assertEquals(120f, pulledDistance(100f, 400f, 120f), 0f)
    }

    /** The threshold itself counts as reached; just short of it does not. */
    @Test
    fun thresholdIsInclusive() {
        assertTrue(pastThreshold(90f, 90f))
        assertTrue(pastThreshold(91f, 90f))
        assertFalse(pastThreshold(89.9f, 90f))
    }
}
