package com.reelcraft.photoreel

import com.reelcraft.photoreel.domain.Durations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DurationsTest {

    @Test
    fun snapRoundsToHalfSecondSteps() {
        assertEquals(1_500L, Durations.snap(1_400L))
        assertEquals(1_500L, Durations.snap(1_700L))
        assertEquals(2_000L, Durations.snap(1_750L))
    }

    @Test
    fun snapClampsToAllowedRange() {
        assertEquals(Durations.MIN_SLIDE_MS, Durations.snap(0L))
        assertEquals(Durations.MIN_SLIDE_MS, Durations.snap(-3_000L))
        assertEquals(Durations.MAX_SLIDE_MS, Durations.snap(500_000L))
    }

    @Test
    fun stepperStopsAtBounds() {
        assertEquals(Durations.MIN_SLIDE_MS, Durations.decrease(Durations.MIN_SLIDE_MS))
        assertEquals(Durations.MAX_SLIDE_MS, Durations.increase(Durations.MAX_SLIDE_MS))
        assertEquals(2_500L, Durations.increase(2_000L))
        assertEquals(1_500L, Durations.decrease(2_000L))
    }

    @Test
    fun parsesTypedSeconds() {
        assertEquals(2_500L, Durations.parseSeconds("2.5"))
        assertEquals(2_500L, Durations.parseSeconds("2,5"))
        assertEquals(4_000L, Durations.parseSeconds(" 4s "))
        assertEquals(1_000L, Durations.parseSeconds("1.1"))
        assertNull(Durations.parseSeconds(""))
        assertNull(Durations.parseSeconds("abc"))
        assertNull(Durations.parseSeconds("0"))
        assertNull(Durations.parseSeconds("-2"))
    }

    @Test
    fun formatsDurations() {
        assertEquals("2s", Durations.formatSeconds(2_000L))
        assertEquals("2.5s", Durations.formatSeconds(2_500L))
        assertEquals("0:07", Durations.formatClock(7_000L))
        assertEquals("1:05", Durations.formatClock(65_000L))
    }
}
