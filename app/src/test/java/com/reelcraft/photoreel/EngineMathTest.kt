package com.reelcraft.photoreel

import com.reelcraft.photoreel.engine.calculateSampleSize
import com.reelcraft.photoreel.engine.easeInOut
import com.reelcraft.photoreel.engine.slideProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class EngineMathTest {

    @Test
    fun slideProgressUsesCompositionTimestamps() {
        // Second slide starts at 2 s and lasts 3 s.
        assertEquals(0f, slideProgress(2_000_000L, 2_000_000L, 3_000_000L), 0.0001f)
        assertEquals(0.5f, slideProgress(3_500_000L, 2_000_000L, 3_000_000L), 0.0001f)
        assertEquals(1f, slideProgress(5_000_000L, 2_000_000L, 3_000_000L), 0.0001f)
        // Out-of-range timestamps are clamped.
        assertEquals(0f, slideProgress(0L, 2_000_000L, 3_000_000L), 0.0001f)
        assertEquals(1f, slideProgress(9_000_000L, 2_000_000L, 3_000_000L), 0.0001f)
    }

    @Test
    fun easingStartsAndEndsFlat() {
        assertEquals(0f, easeInOut(0f), 0.0001f)
        assertEquals(0.5f, easeInOut(0.5f), 0.0001f)
        assertEquals(1f, easeInOut(1f), 0.0001f)
        assertEquals(1f, easeInOut(2f), 0.0001f)
    }

    @Test
    fun sampleSizeKeepsEnoughPixelsToCoverTheFrame() {
        // 4000x3000 photo into a 1080x1920 portrait frame: cover scale is 0.64, so at most 1/1 for height.
        assertEquals(1, calculateSampleSize(4000, 3000, 1080, 1920))
        // 8000x6000 into 1080x1080: cover scale 0.18, so 4x downsampling still covers it.
        assertEquals(4, calculateSampleSize(8000, 6000, 1080, 1080))
        // Small photos are never downsampled.
        assertEquals(1, calculateSampleSize(800, 600, 1080, 1920))
    }
}
