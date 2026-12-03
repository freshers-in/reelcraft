package com.reelcraft.photoreel.engine

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.IOException

/**
 * Decodes photos from content:// URIs into software bitmaps that are just large enough for the
 * requested frame, applying EXIF rotation so portrait photos are never shown sideways.
 */
object ImageDecoding {

    /**
     * Decodes [uri] so that the bitmap is at least [minWidth] x [minHeight] after any
     * downsampling (as long as the source is that large), never loading more pixels than needed.
     *
     * @throws IOException when the image cannot be read or decoded.
     */
    fun decodeForFrame(resolver: ContentResolver, uri: Uri, minWidth: Int, minHeight: Int): Bitmap {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(resolver, uri, minWidth, minHeight)
        } else {
            decodeWithBitmapFactory(resolver, uri, minWidth, minHeight)
        }
    }

    /** ImageDecoder applies EXIF orientation automatically. */
    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(
        resolver: ContentResolver,
        uri: Uri,
        minWidth: Int,
        minHeight: Int,
    ): Bitmap {
        val source = ImageDecoder.createSource(resolver, uri)
        return try {
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                // Software memory so the bitmap can be drawn onto a software Canvas.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = false
                val size = info.size
                val sample = calculateSampleSize(size.width, size.height, minWidth, minHeight)
                if (sample > 1) decoder.setTargetSampleSize(sample)
            }
        } catch (error: ImageDecoder.DecodeException) {
            throw IOException("Could not decode image: ${error.message}", error)
        }
    }

    private fun decodeWithBitmapFactory(
        resolver: ContentResolver,
        uri: Uri,
        minWidth: Int,
        minHeight: Int,
    ): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IOException("Cannot open $uri")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Unsupported image format")
        }

        val orientation = readExifOrientation(resolver, uri)
        val rotatedSideways = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            orientation == ExifInterface.ORIENTATION_TRANSVERSE
        val (srcW, srcH) = if (rotatedSideways) bounds.outHeight to bounds.outWidth else bounds.outWidth to bounds.outHeight

        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateSampleSize(srcW, srcH, minWidth, minHeight)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Could not decode image")
        return applyExifOrientation(decoded, orientation)
    }

    private fun readExifOrientation(resolver: ContentResolver, uri: Uri): Int = try {
        resolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    } catch (_: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.setRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.setRotate(-90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }
}
