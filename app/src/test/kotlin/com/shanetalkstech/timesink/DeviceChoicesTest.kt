package com.shanetalkstech.timesink

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks how the show/hide choices are saved, read back and flipped. */
class DeviceChoicesTest {

    /** What is saved can be read back unchanged, shows and hides alike. */
    @Test
    fun choices_survive_saving_and_reading() {
        val choices = mapOf("pixel" to true, "emulator" to false, "old.phone-2" to false)
        assertEquals(choices, decodeChoices(encodeChoices(choices)))
    }

    /** No choices at all is a valid, empty state. */
    @Test
    fun nothing_saved_means_no_choices() {
        assertTrue(encodeChoices(emptyMap()).isEmpty())
        assertTrue(decodeChoices(emptySet()).isEmpty())
    }

    /** Damaged or unknown entries are skipped; good ones next to them still count. */
    @Test
    fun strange_entries_are_ignored() {
        val saved = setOf("show:pixel", "garbage", "maybe:deck", "hide:", ":x", "hide:laptop")
        assertEquals(mapOf("pixel" to true, "laptop" to false), decodeChoices(saved))
    }

    /** A name with a colon in it keeps the colon: only the first one separates. */
    @Test
    fun a_colon_inside_a_name_is_kept() {
        assertEquals(mapOf("a:b" to true), decodeChoices(setOf("show:a:b")))
    }

    /** Tapping a shown device hides it, and tapping a hidden one shows it. */
    @Test
    fun tapping_flips_the_choice() {
        assertFalse(choiceAfterTap(shownNow = true))
        assertTrue(choiceAfterTap(shownNow = false))
    }
}
