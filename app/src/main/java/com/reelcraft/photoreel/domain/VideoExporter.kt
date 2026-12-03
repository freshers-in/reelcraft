package com.reelcraft.photoreel.domain

import com.reelcraft.photoreel.data.model.ExportResult
import com.reelcraft.photoreel.data.model.ExportStage
import com.reelcraft.photoreel.data.model.SlideItem
import com.reelcraft.photoreel.data.model.VideoConfig
import kotlinx.coroutines.flow.Flow

/** Progress updates emitted while a reel is rendered. */
sealed interface ExportEvent {
    /** @property fraction progress of the whole export, 0.0 to 1.0. */
    data class Progress(val stage: ExportStage, val fraction: Float) : ExportEvent

    data class Completed(val result: ExportResult) : ExportEvent
}

/**
 * Renders slides into an MP4 and saves it to Movies/PhotoReelMaker.
 *
 * The returned flow is cold: rendering starts on collection, and cancelling the collector
 * cancels the encode and deletes any partial output. Failures are thrown from the flow.
 */
interface VideoExporter {
    fun export(slides: List<SlideItem>, config: VideoConfig): Flow<ExportEvent>
}
