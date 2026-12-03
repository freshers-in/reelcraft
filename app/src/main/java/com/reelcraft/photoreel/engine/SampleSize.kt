package com.reelcraft.photoreel.engine

import kotlin.math.max

/**
 * Largest power-of-two sample size that keeps the decoded image at least as large as the
 * smallest size needed to cover the target frame (the "cover" scale of the frame).
 */
internal fun calculateSampleSize(srcWidth: Int, srcHeight: Int, minWidth: Int, minHeight: Int): Int {
    if (srcWidth <= 0 || srcHeight <= 0 || minWidth <= 0 || minHeight <= 0) return 1
    // Cover scale: the photo must cover the frame in Fill mode, so keep enough pixels for that.
    val coverScale = max(minWidth.toFloat() / srcWidth, minHeight.toFloat() / srcHeight)
    if (coverScale >= 1f) return 1
    val neededWidth = srcWidth * coverScale
    val neededHeight = srcHeight * coverScale
    var sample = 1
    while (srcWidth / (sample * 2f) >= neededWidth && srcHeight / (sample * 2f) >= neededHeight) {
        sample *= 2
    }
    return sample
}
