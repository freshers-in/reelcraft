package com.reelcraft.photoreel.domain

import java.util.Locale
import kotlin.math.roundToLong

/** Rules for slide durations: 0.5 s steps between 0.5 s and 60 s. */
object Durations {
    const val STEP_MS: Long = 500L
    const val MIN_SLIDE_MS: Long = 500L
    const val MAX_SLIDE_MS: Long = 60_000L
    const val DEFAULT_SLIDE_MS: Long = 2_000L

    /** Quick-select chips for the global duration. */
    val presetsMs: List<Long> = listOf(1_000L, 2_000L, 3_000L, 5_000L)

    /** Rounds to the nearest 0.5 s step and clamps to the allowed range. */
    fun snap(ms: Long): Long {
        val stepped = (ms.toDouble() / STEP_MS).roundToLong() * STEP_MS
        return stepped.coerceIn(MIN_SLIDE_MS, MAX_SLIDE_MS)
    }

    fun increase(ms: Long): Long = snap(ms + STEP_MS)

    fun decrease(ms: Long): Long = snap(ms - STEP_MS)

    /**
     * Parses a seconds value typed by the user, such as "3", "2.5", "2,5" or "4s".
     * Returns the snapped duration in milliseconds, or null when the text is not a positive number.
     */
    fun parseSeconds(text: String): Long? {
        val cleaned = text.trim().lowercase(Locale.ROOT).removeSuffix("s").trim().replace(',', '.')
        val seconds = cleaned.toDoubleOrNull() ?: return null
        if (seconds.isNaN() || seconds.isInfinite() || seconds <= 0.0) return null
        return snap((seconds * 1_000.0).roundToLong())
    }

    /** "2s", "2.5s" or "12s". */
    fun formatSeconds(ms: Long): String {
        val whole = ms / 1_000L
        val tenths = (ms % 1_000L) / 100L
        return if (tenths == 0L) "${whole}s" else "$whole.${tenths}s"
    }

    /** Clock-style duration for totals, e.g. "0:07" or "1:05". */
    fun formatClock(ms: Long): String {
        val totalSeconds = (ms + 500L) / 1_000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}
