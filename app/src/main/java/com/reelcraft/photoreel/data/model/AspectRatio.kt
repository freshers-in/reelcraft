package com.reelcraft.photoreel.data.model

/**
 * Pixel dimensions of the encoded video. Both sides are always even, which H.264/H.265
 * encoders require.
 */
data class VideoResolution(val width: Int, val height: Int) {
    val shortSide: Int get() = minOf(width, height)
    val longSide: Int get() = maxOf(width, height)
    val isPortrait: Boolean get() = height > width

    override fun toString(): String = "${width}x$height"
}

/** Output frame shapes supported by the editor. */
enum class AspectRatio(
    val widthRatio: Int,
    val heightRatio: Int,
    val label: String,
    val description: String,
) {
    PORTRAIT_9_16(widthRatio = 9, heightRatio = 16, label = "9:16", description = "Reels / Shorts"),
    LANDSCAPE_16_9(widthRatio = 16, heightRatio = 9, label = "16:9", description = "YouTube"),
    SQUARE_1_1(widthRatio = 1, heightRatio = 1, label = "1:1", description = "Square"),
    ;

    /** Width divided by height, e.g. 0.5625 for 9:16. */
    val ratio: Float get() = widthRatio.toFloat() / heightRatio.toFloat()

    /**
     * Resolution for this ratio where the shorter side equals [shortSide]
     * (1080 gives 1080x1920, 1920x1080 and 1080x1080).
     */
    fun resolution(shortSide: Int = VideoQuality.FULL_HD_1080.shortSide): VideoResolution {
        val base = makeEven(shortSide)
        return if (widthRatio <= heightRatio) {
            VideoResolution(width = base, height = makeEven(base * heightRatio / widthRatio))
        } else {
            VideoResolution(width = makeEven(base * widthRatio / heightRatio), height = base)
        }
    }

    private fun makeEven(value: Int): Int = if (value % 2 == 0) value else value + 1
}

/** Output quality preset. The short side of the frame is fixed; the long side follows the ratio. */
enum class VideoQuality(val shortSide: Int, val label: String, val bitrateBitsPerSecond: Int) {
    HD_720(shortSide = 720, label = "720p", bitrateBitsPerSecond = 6_000_000),
    FULL_HD_1080(shortSide = 1080, label = "1080p", bitrateBitsPerSecond = 12_000_000),
}
