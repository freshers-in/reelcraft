package com.reelcraft.photoreel.data.model

import android.net.Uri
import com.reelcraft.photoreel.domain.Durations

/**
 * One photo in the reel.
 *
 * @property id stable identifier used for list keys, reordering and undo; unique within a project.
 * @property uri content:// URI returned by the Photo Picker (or shared into the app).
 * @property durationMs how long the photo stays on screen, in 0.5 s steps.
 * @property caption optional per-photo bottom text. Used when [CaptionMode.PER_PHOTO] is active.
 */
data class SlideItem(
    val id: Long,
    val uri: Uri,
    val durationMs: Long = Durations.DEFAULT_SLIDE_MS,
    val caption: String = "",
) {
    val durationUs: Long get() = durationMs * 1_000L
}
