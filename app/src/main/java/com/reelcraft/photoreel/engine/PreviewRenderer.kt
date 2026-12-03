package com.reelcraft.photoreel.engine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import com.reelcraft.photoreel.data.model.SlideItem
import com.reelcraft.photoreel.data.model.VideoConfig
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Renders small live previews of a slide with the exact drawing code used for export.
 * Decoded photos are cached so that moving a slider only redraws the frame.
 */
class PreviewRenderer(context: Context) {

    private val resolver = context.applicationContext.contentResolver

    private val photoCache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }

    /**
     * Returns the preview frame, or null if the photo cannot be read.
     * [shortSidePx] is the size of the preview's shorter edge in pixels.
     */
    suspend fun render(
        slide: SlideItem,
        index: Int,
        total: Int,
        config: VideoConfig,
        shortSidePx: Int,
    ): Bitmap? = withContext(Dispatchers.Default) {
        val size = shortSidePx.coerceIn(MIN_PREVIEW_PX, MAX_PREVIEW_PX)
        val resolution = config.aspectRatio.resolution(size)
        val photo = loadPhoto(slide.uri, resolution.longSide) ?: return@withContext null
        FrameComposer.renderPreview(photo, slide, index, total, config, size)
    }

    private fun loadPhoto(uri: Uri, longSide: Int): Bitmap? {
        val key = "$uri@$longSide"
        photoCache.get(key)?.let { return it }
        return try {
            ImageDecoding.decodeForFrame(resolver, uri, longSide, longSide).also { photoCache.put(key, it) }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    companion object {
        private const val CACHE_BYTES = 24 * 1024 * 1024
        private const val MIN_PREVIEW_PX = 120
        private const val MAX_PREVIEW_PX = 720
    }
}
