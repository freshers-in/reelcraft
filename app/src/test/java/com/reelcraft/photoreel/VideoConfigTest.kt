package com.reelcraft.photoreel

import com.reelcraft.photoreel.data.model.AspectRatio
import com.reelcraft.photoreel.data.model.NumberFormat
import com.reelcraft.photoreel.data.model.TextScale
import com.reelcraft.photoreel.data.model.VideoConfig
import com.reelcraft.photoreel.data.model.VideoQuality
import com.reelcraft.photoreel.data.model.VideoResolution
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoConfigTest {

    @Test
    fun resolutionsMatchPlatformTargets() {
        assertEquals(VideoResolution(1080, 1920), AspectRatio.PORTRAIT_9_16.resolution(1080))
        assertEquals(VideoResolution(1920, 1080), AspectRatio.LANDSCAPE_16_9.resolution(1080))
        assertEquals(VideoResolution(1080, 1080), AspectRatio.SQUARE_1_1.resolution(1080))
        assertEquals(VideoResolution(720, 1280), AspectRatio.PORTRAIT_9_16.resolution(720))
    }

    @Test
    fun resolutionsAreAlwaysEven() {
        AspectRatio.entries.forEach { ratio ->
            listOf(719, 720, 1079, 1080).forEach { side ->
                val r = ratio.resolution(side)
                assertEquals(0, r.width % 2)
                assertEquals(0, r.height % 2)
            }
        }
    }

    @Test
    fun configResolutionFollowsQuality() {
        val config = VideoConfig(aspectRatio = AspectRatio.LANDSCAPE_16_9, quality = VideoQuality.HD_720)
        assertEquals(VideoResolution(1280, 720), config.resolution)
    }

    @Test
    fun textScalesWithFrameWidth() {
        assertEquals(96f, TextScale.spToVideoPx(32f, VideoResolution(1080, 1920)), 0.001f)
        assertEquals(64f, TextScale.spToVideoPx(32f, VideoResolution(1280, 720)), 0.001f)
    }

    @Test
    fun numberFormats() {
        assertEquals("3", NumberFormat.PLAIN.format(3, 10))
        assertEquals("#3", NumberFormat.HASH.format(3, 10))
        assertEquals("3/10", NumberFormat.OF_TOTAL.format(3, 10))
    }
}
