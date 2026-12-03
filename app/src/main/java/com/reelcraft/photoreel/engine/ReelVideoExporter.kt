package com.reelcraft.photoreel.engine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.reelcraft.photoreel.data.model.AudioSettings
import com.reelcraft.photoreel.data.model.ExportResult
import com.reelcraft.photoreel.data.model.ExportStage
import com.reelcraft.photoreel.data.model.MusicSource
import com.reelcraft.photoreel.data.model.SlideItem
import com.reelcraft.photoreel.data.model.VideoConfig
import com.reelcraft.photoreel.domain.ExportEvent
import com.reelcraft.photoreel.domain.VideoExporter
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.media3.transformer.ExportResult as Media3ExportResult

/** Thrown when the encoder fails; [message] is suitable for showing to the user. */
class VideoExportException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Builds the reel with Media3 Transformer.
 *
 * 1. Prepare: every photo is decoded at the output size and drawn into a base frame (fit, blur
 *    or fill, never stretched); numbers and captions go into a separate transparent overlay.
 * 2. Encode: one video sequence of image items (each with its exact duration) plus, when music is
 *    chosen, a looping audio sequence. Transformer loops short music and cuts long music at the
 *    end of the video. A composition-level audio processor applies volume and the fade-out.
 * 3. Save: the MP4 is copied to Movies/PhotoReelMaker via MediaStore and kept privately for sharing.
 */
@OptIn(UnstableApi::class)
class ReelVideoExporter(context: Context) : VideoExporter {

    private val appContext = context.applicationContext
    private val storage = VideoStorage(appContext)

    override fun export(slides: List<SlideItem>, config: VideoConfig): Flow<ExportEvent> = channelFlow {
        require(slides.isNotEmpty()) { "Add at least one photo." }
        val workDir = withContext(Dispatchers.IO) {
            storage.clearScratch()
            storage.newWorkDir()
        }
        val displayName = storage.newDisplayName()
        val outputFile = File(storage.exportsDir, displayName)
        try {
            send(ExportEvent.Progress(ExportStage.PREPARING, 0f))
            val prepared = withContext(Dispatchers.Default) {
                prepareSlides(slides, config, workDir) { done ->
                    trySend(ExportEvent.Progress(ExportStage.PREPARING, PREPARE_WEIGHT * done / slides.size))
                }
            }
            val musicUri = withContext(Dispatchers.IO) { resolveMusic(config.audio) }
            val composition = buildComposition(prepared, config, musicUri)

            send(ExportEvent.Progress(ExportStage.ENCODING, PREPARE_WEIGHT))
            withContext(Dispatchers.Main) {
                runTransformer(composition, config, outputFile) { percent ->
                    val fraction = PREPARE_WEIGHT + ENCODE_WEIGHT * percent / 100f
                    trySend(ExportEvent.Progress(ExportStage.ENCODING, fraction))
                }
            }

            send(ExportEvent.Progress(ExportStage.SAVING, PREPARE_WEIGHT + ENCODE_WEIGHT))
            val result = withContext(Dispatchers.IO) {
                val keptFile = File(storage.videosDir, displayName)
                if (!outputFile.renameTo(keptFile)) {
                    outputFile.copyTo(keptFile, overwrite = true)
                    outputFile.delete()
                }
                val mediaStoreUri = storage.publishToMovies(keptFile, displayName)
                storage.pruneOldVideos()
                ExportResult(
                    mediaStoreUri = mediaStoreUri,
                    shareUri = storage.shareUriFor(keptFile),
                    displayName = displayName,
                    durationMs = slides.sumOf { it.durationMs },
                    sizeBytes = keptFile.length(),
                    resolution = config.resolution,
                )
            }
            send(ExportEvent.Progress(ExportStage.SAVING, 1f))
            send(ExportEvent.Completed(result))
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                workDir.deleteRecursively()
                if (outputFile.exists()) outputFile.delete()
            }
        }
    }

    // region Preparation

    private class PreparedSlide(
        val baseFile: File,
        val overlayFile: File?,
        val durationUs: Long,
        val startUs: Long,
    )

    private suspend fun prepareSlides(
        slides: List<SlideItem>,
        config: VideoConfig,
        workDir: File,
        onSlideDone: (Int) -> Unit,
    ): List<PreparedSlide> = coroutineScope {
        val resolution = config.resolution
        val resolver = appContext.contentResolver
        var startUs = 0L
        slides.mapIndexed { index, slide ->
            ensureActive()
            val photo = try {
                ImageDecoding.decodeForFrame(resolver, slide.uri, resolution.width, resolution.height)
            } catch (error: IOException) {
                throw VideoExportException("Photo ${index + 1} could not be opened. It may have been deleted.", error)
            } catch (error: SecurityException) {
                throw VideoExportException("Photo ${index + 1} is no longer accessible. Please pick it again.", error)
            }
            val base = FrameComposer.createBaseFrame(photo, resolution, config)
            photo.recycle()
            val baseFile = File(workDir, "base_$index.jpg")
            writeBitmap(base, baseFile, Bitmap.CompressFormat.JPEG, quality = 95)
            base.recycle()

            val overlayFile = FrameComposer.createOverlay(slide, index, slides.size, config, resolution)?.let { overlay ->
                val file = File(workDir, "overlay_$index.png")
                writeBitmap(overlay, file, Bitmap.CompressFormat.PNG, quality = 100)
                overlay.recycle()
                file
            }

            val prepared = PreparedSlide(baseFile, overlayFile, slide.durationUs, startUs)
            startUs += slide.durationUs
            onSlideDone(index + 1)
            prepared
        }
    }

    private fun writeBitmap(bitmap: Bitmap, file: File, format: Bitmap.CompressFormat, quality: Int) {
        FileOutputStream(file).use { out ->
            if (!bitmap.compress(format, quality, out)) throw IOException("Could not write ${file.name}")
        }
    }

    private fun resolveMusic(audio: AudioSettings): Uri? = when (val source = audio.source) {
        MusicSource.None -> null
        is MusicSource.Bundled -> Uri.fromFile(MusicSynthesizer.trackFile(appContext, source.track))
        is MusicSource.Custom -> {
            // Fail early with a clear message if the picked file is gone or no longer readable.
            try {
                appContext.contentResolver.openInputStream(source.uri)?.close()
                    ?: throw VideoExportException("The music file could not be opened.")
            } catch (error: SecurityException) {
                throw VideoExportException("The music file is no longer accessible. Please pick it again.", error)
            } catch (error: IOException) {
                throw VideoExportException("The music file could not be opened.", error)
            }
            source.uri
        }
    }

    // endregion

    // region Composition

    private fun buildComposition(prepared: List<PreparedSlide>, config: VideoConfig, musicUri: Uri?): Composition {
        val resolution = config.resolution
        val fadeUs = VideoConfig.FADE_TRANSITION_MS * 1_000L
        val totalUs = prepared.sumOf { it.durationUs }

        val videoItems = prepared.mapIndexed { index, slide ->
            val effects = mutableListOf<Effect>()
            // Guarantees the exact output size even if a device decoder rounds the image size.
            effects += Presentation.createForWidthAndHeight(
                resolution.width,
                resolution.height,
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
            )
            KenBurnsTransformation.forSlide(config.motion, index, slide.startUs, slide.durationUs)?.let { effects += it }
            slide.overlayFile?.let { file ->
                effects += OverlayEffect(listOf<TextureOverlay>(FileBitmapOverlay(file)))
            }
            if (config.fadeTransitions && prepared.size > 1) {
                effects += FadeThroughBlack(
                    startUs = slide.startUs,
                    durationUs = slide.durationUs,
                    fadeUs = fadeUs,
                    fadeIn = index > 0,
                    fadeOut = index < prepared.lastIndex,
                )
            }
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.fromFile(slide.baseFile))
                .setMimeType(MimeTypes.IMAGE_JPEG)
                .setImageDurationMs(slide.durationUs / 1_000L)
                .build()
            EditedMediaItem.Builder(mediaItem)
                .setDurationUs(slide.durationUs)
                .setFrameRate(config.frameRate)
                .setEffects(Effects(emptyList(), effects))
                .build()
        }

        val videoSequence = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_VIDEO))
            .addItems(videoItems)
            .build()

        if (musicUri == null) {
            return Composition.Builder(videoSequence).build()
        }

        val musicItem = EditedMediaItem.Builder(MediaItem.fromUri(musicUri))
            .setRemoveVideo(true)
            .build()
        val audioSequence = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
            .addItem(musicItem)
            .setIsLooping(true)
            .build()

        val fadeOutUs = if (config.audio.fadeOut) {
            minOf(AudioSettings.FADE_OUT_MS * 1_000L, totalUs / 2)
        } else {
            0L
        }
        val audioProcessors = listOf<AudioProcessor>(
            VolumeFadeAudioProcessor(volume = config.audio.volume, totalDurationUs = totalUs, fadeOutUs = fadeOutUs),
        )
        return Composition.Builder(videoSequence, audioSequence)
            .setEffects(Effects(audioProcessors, emptyList()))
            .build()
    }

    // endregion

    // region Transformer

    /** Runs Transformer on the main thread and suspends until it finishes. */
    private suspend fun runTransformer(
        composition: Composition,
        config: VideoConfig,
        outputFile: File,
        onProgress: (Int) -> Unit,
    ) = coroutineScope {
        val finished = CompletableDeferred<Media3ExportResult>()
        val encoderFactory = DefaultEncoderFactory.Builder(appContext)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(config.quality.bitrateBitsPerSecond)
                    .build(),
            )
            .setEnableFallback(true)
            .build()
        val transformer = Transformer.Builder(appContext)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: Media3ExportResult) {
                    finished.complete(exportResult)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: Media3ExportResult,
                    exportException: ExportException,
                ) {
                    finished.completeExceptionally(
                        VideoExportException(describe(exportException), exportException),
                    )
                }
            })
            .build()

        transformer.start(composition, outputFile.absolutePath)
        val poller = launch {
            val holder = ProgressHolder()
            while (isActive) {
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(holder.progress.coerceIn(0, 100))
                }
                delay(PROGRESS_POLL_MS)
            }
        }
        try {
            finished.await()
        } catch (cancelled: CancellationException) {
            transformer.cancel()
            throw cancelled
        } finally {
            poller.cancel()
        }
    }

    private fun describe(error: ExportException): String = when (error.errorCode) {
        ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
        ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED,
        -> "This phone's video encoder could not handle these settings. Try 720p quality."

        ExportException.ERROR_CODE_DECODER_INIT_FAILED,
        ExportException.ERROR_CODE_DECODING_FAILED,
        ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        -> "A photo or the music file could not be decoded. Try a different file."

        ExportException.ERROR_CODE_IO_FILE_NOT_FOUND,
        ExportException.ERROR_CODE_IO_NO_PERMISSION,
        -> "A file could not be read. Please pick your photos or music again."

        else -> "Video export failed (${ExportException.getErrorCodeName(error.errorCode)})."
    }

    // endregion

    companion object {
        private const val PREPARE_WEIGHT = 0.15f
        private const val ENCODE_WEIGHT = 0.8f
        private const val PROGRESS_POLL_MS = 200L
    }
}
