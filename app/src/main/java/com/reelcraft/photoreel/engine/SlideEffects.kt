package com.reelcraft.photoreel.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.RgbMatrix
import com.reelcraft.photoreel.data.model.SlideMotion
import java.io.File

/*
 * Time-based video effects for one slide.
 *
 * Inside a Transformer sequence, Media3 hands effects the composition timestamp (the item's
 * start offset plus its own position), so every effect is given the slide's start time and
 * converts back to time-within-slide.
 */

/** Position within a slide from 0.0 (first frame) to 1.0 (last frame). */
internal fun slideProgress(presentationTimeUs: Long, startUs: Long, durationUs: Long): Float {
    if (durationUs <= 0L) return 1f
    val local = (presentationTimeUs - startUs).coerceIn(0L, durationUs)
    return local.toFloat() / durationUs.toFloat()
}

/** Smooth ease-in-out curve so motion starts and stops gently. */
internal fun easeInOut(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

/**
 * Slow zoom ("Ken Burns") applied to the photo layer. Scale never goes below 1.0, so the frame is
 * always fully covered and no black edges appear.
 */
@OptIn(UnstableApi::class)
class KenBurnsTransformation(
    private val startUs: Long,
    private val durationUs: Long,
    private val fromScale: Float,
    private val toScale: Float,
    private val panX: Float,
    private val panY: Float,
) : MatrixTransformation {

    override fun getMatrix(presentationTimeUs: Long): Matrix {
        val t = easeInOut(slideProgress(presentationTimeUs, startUs, durationUs))
        val scale = fromScale + (toScale - fromScale) * t
        // Pan within the margin the zoom creates, in normalised device coordinates.
        val maxShift = scale - 1f
        val shiftX = (panX * (t - 0.5f) * 2f).coerceIn(-1f, 1f) * maxShift
        val shiftY = (panY * (t - 0.5f) * 2f).coerceIn(-1f, 1f) * maxShift
        return Matrix().apply {
            setScale(scale, scale)
            postTranslate(shiftX, shiftY)
        }
    }

    companion object {
        private const val ZOOM = 1.12f

        /** Builds the motion for the slide at [index], or null for [SlideMotion.NONE]. */
        fun forSlide(motion: SlideMotion, index: Int, startUs: Long, durationUs: Long): KenBurnsTransformation? =
            when (motion) {
                SlideMotion.NONE -> null
                SlideMotion.ZOOM_IN -> KenBurnsTransformation(startUs, durationUs, 1f, ZOOM, 0f, 0f)
                SlideMotion.ZOOM_OUT -> KenBurnsTransformation(startUs, durationUs, ZOOM, 1f, 0f, 0f)
                SlideMotion.ALTERNATE -> {
                    // Cycle through four gentle variations so consecutive photos feel different.
                    when (index % 4) {
                        0 -> KenBurnsTransformation(startUs, durationUs, 1f, ZOOM, 0.5f, 0f)
                        1 -> KenBurnsTransformation(startUs, durationUs, ZOOM, 1f, 0f, 0.5f)
                        2 -> KenBurnsTransformation(startUs, durationUs, 1f, ZOOM, -0.5f, 0f)
                        else -> KenBurnsTransformation(startUs, durationUs, ZOOM, 1f, 0f, -0.5f)
                    }
                }
            }
    }
}

/**
 * Fades the slide in from black and/or out to black. Applied after the overlays so text fades
 * together with the photo.
 */
@OptIn(UnstableApi::class)
class FadeThroughBlack(
    private val startUs: Long,
    private val durationUs: Long,
    private val fadeUs: Long,
    private val fadeIn: Boolean,
    private val fadeOut: Boolean,
) : RgbMatrix {

    private val matrix = FloatArray(16)

    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        val local = (presentationTimeUs - startUs).coerceIn(0L, durationUs)
        // Never let the two fades overlap on very short slides.
        val fade = fadeUs.coerceAtMost(durationUs / 2).coerceAtLeast(1L)
        var level = 1f
        if (fadeIn && local < fade) level = minOf(level, local.toFloat() / fade)
        val remaining = durationUs - local
        if (fadeOut && remaining < fade) level = minOf(level, remaining.toFloat() / fade)
        level = level.coerceIn(0f, 1f)

        // Column-major 4x4 matrix scaling R, G and B; alpha untouched.
        matrix.fill(0f)
        matrix[0] = level
        matrix[5] = level
        matrix[10] = level
        matrix[15] = 1f
        return matrix
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = !fadeIn && !fadeOut
}

/**
 * Full-frame overlay (slide number + caption) loaded from a PNG prepared before encoding.
 *
 * Loading lazily keeps only the overlay of the slide currently being encoded in memory; Media3
 * releases the effect when the sequence moves to the next slide.
 */
@OptIn(UnstableApi::class)
class FileBitmapOverlay(private val file: File) : BitmapOverlay() {

    private var bitmap: Bitmap? = null

    @Throws(VideoFrameProcessingException::class)
    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        bitmap?.let { return it }
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPremultiplied = true
        }
        val loaded = BitmapFactory.decodeFile(file.absolutePath, options)
            ?: throw VideoFrameProcessingException("Could not load overlay ${file.name}")
        bitmap = loaded
        return loaded
    }

    @Throws(VideoFrameProcessingException::class)
    override fun release() {
        super.release()
        bitmap?.recycle()
        bitmap = null
    }
}
