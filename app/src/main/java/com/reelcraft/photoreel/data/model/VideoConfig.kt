package com.reelcraft.photoreel.data.model

import android.net.Uri

/** Colours are stored as ARGB ints so they can be used directly by both Compose and android.graphics. */
object ReelColors {
    const val WHITE: Int = 0xFFFFFFFF.toInt()
    const val BLACK: Int = 0xFF000000.toInt()
    const val YELLOW: Int = 0xFFFFD54F.toInt()
    const val PINK: Int = 0xFFFF4D8D.toInt()
    const val CYAN: Int = 0xFF4DD0E1.toInt()
    const val PURPLE: Int = 0xFF6C3BFF.toInt()
    const val TRANSLUCENT_BLACK: Int = 0x99000000.toInt()

    /** Quick-pick palette offered for text colours. */
    val textPalette: List<Int> = listOf(WHITE, BLACK, YELLOW, PINK, CYAN, PURPLE)

    /** Quick-pick palette offered for the letterbox background and the number badge. */
    val backgroundPalette: List<Int> = listOf(BLACK, WHITE, 0xFF1B1530.toInt(), 0xFF263238.toInt(), PINK, PURPLE)
}

/**
 * Converts text sizes chosen in the editor (in sp, relative to a 360 dp wide phone screen)
 * to pixels in the encoded frame, so the preview and the exported video look the same.
 */
object TextScale {
    const val REFERENCE_WIDTH_DP: Float = 360f

    fun spToVideoPx(sp: Float, resolution: VideoResolution): Float =
        sp * resolution.shortSide / REFERENCE_WIDTH_DP

    fun spToPreviewPx(sp: Float, previewShortSidePx: Float): Float =
        sp * previewShortSidePx / REFERENCE_WIDTH_DP
}

/** How a photo is placed inside a frame whose shape differs from the photo. */
enum class ScaleMode(val label: String, val description: String) {
    /** Whole photo visible, empty space filled with [VideoConfig.backgroundColor]. */
    FIT(label = "Fit", description = "Whole photo with solid bars"),

    /** Whole photo visible, empty space filled with a blurred, zoomed copy of the photo. */
    FIT_BLUR(label = "Fit + Blur", description = "Whole photo on a blurred backdrop"),

    /** Photo fills the frame; edges are cropped evenly. Never stretched. */
    FILL(label = "Fill", description = "Fill the frame, crop the edges"),
}

/** Gentle camera motion applied to each still photo. */
enum class SlideMotion(val label: String) {
    NONE(label = "None"),
    ZOOM_IN(label = "Zoom in"),
    ZOOM_OUT(label = "Zoom out"),
    ALTERNATE(label = "Ken Burns"),
}

enum class NumberPosition(val label: String) {
    TOP_LEFT(label = "Top left"),
    TOP_RIGHT(label = "Top right"),
    BOTTOM_LEFT(label = "Bottom left"),
    BOTTOM_RIGHT(label = "Bottom right"),
    ;

    val isTop: Boolean get() = this == TOP_LEFT || this == TOP_RIGHT
    val isStart: Boolean get() = this == TOP_LEFT || this == BOTTOM_LEFT
}

enum class NumberFormat(val label: String) {
    PLAIN(label = "1"),
    HASH(label = "#1"),
    OF_TOTAL(label = "1/10"),
    ;

    fun format(number: Int, total: Int): String = when (this) {
        PLAIN -> number.toString()
        HASH -> "#$number"
        OF_TOTAL -> "$number/$total"
    }
}

/** Settings for the automatic slide number overlay. */
data class NumberStyle(
    val enabled: Boolean = false,
    val sizeSp: Float = 32f,
    val position: NumberPosition = NumberPosition.TOP_LEFT,
    val textColor: Int = ReelColors.WHITE,
    val showBadge: Boolean = true,
    val badgeColor: Int = ReelColors.TRANSLUCENT_BLACK,
    val format: NumberFormat = NumberFormat.PLAIN,
) {
    /** Label for the slide at zero-based [index] in a reel of [total] slides. */
    fun labelFor(index: Int, total: Int): String = format.format(number = index + 1, total = total)

    companion object {
        const val MIN_SIZE_SP: Float = 16f
        const val MAX_SIZE_SP: Float = 72f
    }
}

enum class CaptionMode(val label: String) {
    OFF(label = "Off"),

    /** The same text on every photo. */
    GLOBAL(label = "Same on all"),

    /** Each photo has its own text; photos left blank fall back to the global text. */
    PER_PHOTO(label = "Per photo"),
}

/** Settings for bottom captions. */
data class CaptionStyle(
    val mode: CaptionMode = CaptionMode.OFF,
    val globalText: String = "",
    val sizeSp: Float = 20f,
    val textColor: Int = ReelColors.WHITE,
    val showBackdrop: Boolean = true,
    val backdropOpacity: Float = 0.55f,
) {
    /** The caption to draw on [slide], or an empty string for none. */
    fun captionFor(slide: SlideItem): String = when (mode) {
        CaptionMode.OFF -> ""
        CaptionMode.GLOBAL -> globalText.trim()
        CaptionMode.PER_PHOTO -> slide.caption.trim().ifEmpty { globalText.trim() }
    }

    companion object {
        const val MIN_SIZE_SP: Float = 12f
        const val MAX_SIZE_SP: Float = 48f
        const val MAX_LENGTH: Int = 200
    }
}

/**
 * Royalty-free tracks synthesised on the device at render time (no network, no bundled files).
 * The audio engine in the export layer generates a short loop for each entry.
 */
enum class BundledTrack(
    val title: String,
    val description: String,
    val bpm: Int,
    val fileName: String,
) {
    CALM_PAD(title = "Calm Pad", description = "Soft, slow chords", bpm = 70, fileName = "calm_pad.wav"),
    UPBEAT_PULSE(title = "Upbeat Pulse", description = "Bright, rhythmic synth", bpm = 120, fileName = "upbeat_pulse.wav"),
    GENTLE_CHIMES(title = "Gentle Chimes", description = "Light bell arpeggio", bpm = 90, fileName = "gentle_chimes.wav"),
    LOFI_BEAT(title = "Lo-fi Beat", description = "Mellow kick and keys", bpm = 85, fileName = "lofi_beat.wav"),
}

/** Where the background music comes from. */
sealed interface MusicSource {
    data object None : MusicSource

    data class Bundled(val track: BundledTrack) : MusicSource

    /** An audio file (MP3, AAC, WAV...) picked from device storage with GetContent. */
    data class Custom(val uri: Uri, val displayName: String) : MusicSource
}

/** Background music settings. Music always loops when short and is trimmed when long. */
data class AudioSettings(
    val source: MusicSource = MusicSource.None,
    /** 0.0 (silent) to 1.0 (original level). */
    val volume: Float = 0.8f,
    val fadeOut: Boolean = true,
) {
    val hasMusic: Boolean get() = source != MusicSource.None

    companion object {
        const val FADE_OUT_MS: Long = 2_000L
    }
}

/** Everything that controls how the reel is rendered, apart from the slides themselves. */
data class VideoConfig(
    val aspectRatio: AspectRatio = AspectRatio.PORTRAIT_9_16,
    val quality: VideoQuality = VideoQuality.FULL_HD_1080,
    val scaleMode: ScaleMode = ScaleMode.FIT_BLUR,
    val backgroundColor: Int = ReelColors.BLACK,
    val frameRate: Int = DEFAULT_FRAME_RATE,
    val motion: SlideMotion = SlideMotion.NONE,
    /** Short fade through black at each photo change. */
    val fadeTransitions: Boolean = false,
    val numbering: NumberStyle = NumberStyle(),
    val caption: CaptionStyle = CaptionStyle(),
    val audio: AudioSettings = AudioSettings(),
) {
    val resolution: VideoResolution get() = aspectRatio.resolution(quality.shortSide)

    companion object {
        const val DEFAULT_FRAME_RATE: Int = 30
        const val FADE_TRANSITION_MS: Long = 300L
    }
}
