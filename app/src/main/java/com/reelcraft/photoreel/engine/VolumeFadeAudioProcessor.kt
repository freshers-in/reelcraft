package com.reelcraft.photoreel.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Applies music volume and an optional linear fade-out that ends exactly at [totalDurationUs].
 *
 * It is added to the composition's audio effects, so it sees the mixed (looped and trimmed)
 * music track and can count time from the start of the video.
 */
@OptIn(UnstableApi::class)
class VolumeFadeAudioProcessor(
    private val volume: Float,
    private val totalDurationUs: Long,
    private val fadeOutUs: Long,
) : BaseAudioProcessor() {

    private var framesProcessed: Long = 0L

    @Throws(AudioProcessor.UnhandledAudioFormatException::class)
    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT &&
            inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT
        ) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        // Same format in and out; always active so volume and fade are applied.
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val format = inputAudioFormat
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val output = replaceOutputBuffer(remaining)
        val input = inputBuffer.order(ByteOrder.nativeOrder())
        output.order(ByteOrder.nativeOrder())

        val channels = format.channelCount.coerceAtLeast(1)
        val sampleRate = format.sampleRate.coerceAtLeast(1)
        val bytesPerSample = if (format.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frameCount = remaining / (bytesPerSample * channels)

        for (frame in 0 until frameCount) {
            val timeUs = (framesProcessed + frame) * C.MICROS_PER_SECOND / sampleRate
            val gain = gainAt(timeUs)
            for (channel in 0 until channels) {
                if (bytesPerSample == 4) {
                    output.putFloat(input.getFloat() * gain)
                } else {
                    val scaled = (input.getShort() * gain).roundToInt()
                    output.putShort(scaled.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort())
                }
            }
        }
        // Pass through any trailing partial frame untouched.
        while (input.hasRemaining()) output.put(input.get())

        framesProcessed += frameCount
        output.flip()
    }

    internal fun gainAt(timeUs: Long): Float {
        val base = volume.coerceIn(0f, 1f)
        if (fadeOutUs <= 0L || totalDurationUs <= 0L) return base
        val fadeStartUs = (totalDurationUs - fadeOutUs).coerceAtLeast(0L)
        if (timeUs <= fadeStartUs) return base
        val fadeLength = (totalDurationUs - fadeStartUs).coerceAtLeast(1L)
        val left = (totalDurationUs - timeUs).coerceAtLeast(0L).toFloat() / fadeLength
        return base * left.coerceIn(0f, 1f)
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        framesProcessed = 0L
    }

    override fun onReset() {
        framesProcessed = 0L
    }
}
