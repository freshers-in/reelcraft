package com.reelcraft.photoreel.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import com.reelcraft.photoreel.data.model.ScaleMode
import com.reelcraft.photoreel.data.model.SlideItem
import com.reelcraft.photoreel.data.model.TextScale
import com.reelcraft.photoreel.data.model.VideoConfig
import com.reelcraft.photoreel.data.model.VideoResolution
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws slide frames with android.graphics.Canvas.
 *
 * The same code renders the small live preview in the editor and the full-resolution frames used
 * for export, so what the user sees in the editor matches the video.
 *
 * A frame has two layers:
 * - the base layer: the photo placed into the output frame (letterboxed or cropped, never stretched),
 * - the overlay layer: slide number and bottom caption, drawn on a transparent bitmap so that
 *   camera motion (Ken Burns) moves the photo but leaves text steady.
 */
object FrameComposer {

    private const val BLUR_DOWNSCALE = 24
    private const val BLUR_SCRIM_COLOR = 0x66000000
    private const val MAX_CAPTION_LINES = 4

    // region Base layer

    /** Creates the base layer for [photo] at [resolution]. */
    fun createBaseFrame(photo: Bitmap, resolution: VideoResolution, config: VideoConfig): Bitmap {
        val frame = Bitmap.createBitmap(resolution.width, resolution.height, Bitmap.Config.ARGB_8888)
        drawBase(Canvas(frame), photo, resolution.width, resolution.height, config)
        return frame
    }

    /** Draws the photo into a [width] x [height] area using the configured [ScaleMode]. */
    fun drawBase(canvas: Canvas, photo: Bitmap, width: Int, height: Int, config: VideoConfig) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val frameRect = RectF(0f, 0f, width.toFloat(), height.toFloat())
        when (config.scaleMode) {
            ScaleMode.FILL -> {
                canvas.drawColor(config.backgroundColor)
                canvas.drawBitmap(photo, centerCropSource(photo, width, height), frameRect, paint)
            }

            ScaleMode.FIT -> {
                canvas.drawColor(config.backgroundColor)
                canvas.drawBitmap(photo, null, fitCenterDestination(photo, width, height), paint)
            }

            ScaleMode.FIT_BLUR -> {
                drawBlurredBackdrop(canvas, photo, width, height)
                canvas.drawBitmap(photo, null, fitCenterDestination(photo, width, height), paint)
            }
        }
    }

    /** Fills the frame with a soft, darkened, cropped copy of the photo. */
    private fun drawBlurredBackdrop(canvas: Canvas, photo: Bitmap, width: Int, height: Int) {
        val smallW = max(1, width / BLUR_DOWNSCALE)
        val smallH = max(1, height / BLUR_DOWNSCALE)
        val small = Bitmap.createBitmap(smallW, smallH, Bitmap.Config.ARGB_8888)
        val filterPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        Canvas(small).drawBitmap(
            photo,
            centerCropSource(photo, width, height),
            RectF(0f, 0f, smallW.toFloat(), smallH.toFloat()),
            filterPaint,
        )
        // Two bilinear upscales give a smooth blur without RenderScript or API 31 RenderEffect.
        val mid = Bitmap.createScaledBitmap(small, max(1, smallW * 4), max(1, smallH * 4), true)
        small.recycle()
        canvas.drawBitmap(mid, null, RectF(0f, 0f, width.toFloat(), height.toFloat()), filterPaint)
        mid.recycle()
        canvas.drawColor(BLUR_SCRIM_COLOR)
    }

    /** Destination rect that shows the whole photo centred in the frame (letterbox / pillarbox). */
    internal fun fitCenterDestination(photo: Bitmap, width: Int, height: Int): RectF =
        fitCenterRect(photo.width, photo.height, width, height)

    internal fun fitCenterRect(srcW: Int, srcH: Int, width: Int, height: Int): RectF {
        val scale = min(width.toFloat() / srcW, height.toFloat() / srcH)
        val w = srcW * scale
        val h = srcH * scale
        val left = (width - w) / 2f
        val top = (height - h) / 2f
        return RectF(left, top, left + w, top + h)
    }

    /** Source rect of the photo that fills the frame's shape, cropping evenly from both sides. */
    internal fun centerCropSource(photo: Bitmap, width: Int, height: Int): Rect =
        centerCropRect(photo.width, photo.height, width, height)

    internal fun centerCropRect(srcW: Int, srcH: Int, width: Int, height: Int): Rect {
        val frameRatio = width.toFloat() / height
        val photoRatio = srcW.toFloat() / srcH
        return if (photoRatio > frameRatio) {
            val cropW = (srcH * frameRatio).roundToInt().coerceIn(1, srcW)
            val left = (srcW - cropW) / 2
            Rect(left, 0, left + cropW, srcH)
        } else {
            val cropH = (srcW / frameRatio).roundToInt().coerceIn(1, srcH)
            val top = (srcH - cropH) / 2
            Rect(0, top, srcW, top + cropH)
        }
    }

    // endregion

    // region Overlay layer

    /** True when [slide] needs a number or caption overlay. */
    fun hasOverlay(slide: SlideItem, config: VideoConfig): Boolean =
        config.numbering.enabled || config.caption.captionFor(slide).isNotEmpty()

    /**
     * Creates the transparent overlay layer for the slide at [index] of [total], or null when the
     * slide has neither a number nor a caption.
     */
    fun createOverlay(
        slide: SlideItem,
        index: Int,
        total: Int,
        config: VideoConfig,
        resolution: VideoResolution,
    ): Bitmap? {
        if (!hasOverlay(slide, config)) return null
        val overlay = Bitmap.createBitmap(resolution.width, resolution.height, Bitmap.Config.ARGB_8888)
        overlay.eraseColor(Color.TRANSPARENT)
        drawOverlays(Canvas(overlay), resolution, slide, index, total, config)
        return overlay
    }

    /** Draws the caption bar and then the number badge onto [canvas]. */
    fun drawOverlays(
        canvas: Canvas,
        resolution: VideoResolution,
        slide: SlideItem,
        index: Int,
        total: Int,
        config: VideoConfig,
    ) {
        val captionTop = drawCaption(canvas, resolution, config.caption.captionFor(slide), config)
        if (config.numbering.enabled) {
            drawNumber(canvas, resolution, config.numbering.labelFor(index, total), config, captionTop)
        }
    }

    /**
     * Draws the bottom caption. Returns the y coordinate of the top of the caption area, or the
     * frame height when nothing was drawn, so the number badge can stay clear of it.
     */
    private fun drawCaption(canvas: Canvas, resolution: VideoResolution, text: String, config: VideoConfig): Float {
        val width = resolution.width
        val height = resolution.height
        if (text.isEmpty()) return height.toFloat()
        val style = config.caption

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = style.textColor
            textSize = TextScale.spToVideoPx(style.sizeSp, resolution)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            if (!style.showBackdrop) {
                setShadowLayer(textSize * 0.12f, 0f, textSize * 0.06f, 0xCC000000.toInt())
            }
        }
        val horizontalPadding = resolution.shortSide * 0.06f
        val verticalPadding = textPaint.textSize * 0.6f
        val layoutWidth = (width - 2 * horizontalPadding).roundToInt().coerceAtLeast(1)

        val layout = StaticLayout.Builder.obtain(text, 0, text.length, textPaint, layoutWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.1f)
            .setIncludePad(false)
            .setMaxLines(MAX_CAPTION_LINES)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

        // Keep the caption clear of the very bottom edge, where phones show gesture bars.
        val bottomMargin = height * 0.03f
        val barHeight = layout.height + 2 * verticalPadding
        val barTop = height - bottomMargin - barHeight

        if (style.showBackdrop) {
            val alpha = (style.backdropOpacity.coerceIn(0f, 1f) * 255).roundToInt()
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(alpha, 0, 0, 0) }
            canvas.drawRect(0f, barTop, width.toFloat(), height.toFloat(), barPaint)
        }

        canvas.save()
        canvas.translate(horizontalPadding, barTop + verticalPadding)
        layout.draw(canvas)
        canvas.restore()
        return barTop
    }

    private fun drawNumber(
        canvas: Canvas,
        resolution: VideoResolution,
        label: String,
        config: VideoConfig,
        captionTop: Float,
    ) {
        val style = config.numbering
        val width = resolution.width.toFloat()
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = style.textColor
            textSize = TextScale.spToVideoPx(style.sizeSp, resolution)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            if (!style.showBadge) {
                setShadowLayer(textSize * 0.1f, 0f, textSize * 0.05f, 0xCC000000.toInt())
            }
        }
        val metrics = textPaint.fontMetrics
        val textHeight = metrics.descent - metrics.ascent
        val textWidth = textPaint.measureText(label)

        val padH = textPaint.textSize * 0.45f
        val padV = textPaint.textSize * 0.15f
        val boxHeight = textHeight + 2 * padV
        val boxWidth = max(textWidth + 2 * padH, boxHeight)
        val margin = resolution.shortSide * 0.045f

        val left = if (style.position.isStart) margin else width - margin - boxWidth
        val top = if (style.position.isTop) {
            margin
        } else {
            min(resolution.height - margin, captionTop - margin * 0.5f) - boxHeight
        }
        val box = RectF(left, top, left + boxWidth, top + boxHeight)

        if (style.showBadge) {
            val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = style.badgeColor }
            val radius = boxHeight / 2f
            canvas.drawRoundRect(box, radius, radius, badgePaint)
        }
        val baseline = box.centerY() - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(label, box.centerX(), baseline, textPaint)
    }

    // endregion

    // region Preview

    /**
     * Renders a complete preview frame (photo + overlays) whose short side is [shortSidePx].
     * Text is scaled with [TextScale] so the preview matches the exported video.
     */
    fun renderPreview(
        photo: Bitmap,
        slide: SlideItem,
        index: Int,
        total: Int,
        config: VideoConfig,
        shortSidePx: Int,
    ): Bitmap {
        val resolution = config.aspectRatio.resolution(shortSidePx)
        val frame = Bitmap.createBitmap(resolution.width, resolution.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(frame)
        drawBase(canvas, photo, resolution.width, resolution.height, config)
        drawOverlays(canvas, resolution, slide, index, total, config)
        return frame
    }

    // endregion
}
