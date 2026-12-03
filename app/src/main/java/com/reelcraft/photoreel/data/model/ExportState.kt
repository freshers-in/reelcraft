package com.reelcraft.photoreel.data.model

import android.net.Uri

/** Phase of an export, shown next to the progress bar. */
enum class ExportStage(val label: String) {
    PREPARING(label = "Preparing photos"),
    ENCODING(label = "Encoding video"),
    SAVING(label = "Saving to Movies"),
}

/** A finished video. */
data class ExportResult(
    /** MediaStore URI in Movies/PhotoReelMaker (visible in the Gallery). */
    val mediaStoreUri: Uri,
    /** FileProvider URI used for share intents and the in-app player. */
    val shareUri: Uri,
    val displayName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val resolution: VideoResolution,
)

sealed interface ExportState {
    data object Idle : ExportState

    /** @property progress 0.0 to 1.0 across all stages. */
    data class Rendering(val stage: ExportStage, val progress: Float) : ExportState

    data class Success(val result: ExportResult) : ExportState

    data class Failed(val message: String) : ExportState
}
