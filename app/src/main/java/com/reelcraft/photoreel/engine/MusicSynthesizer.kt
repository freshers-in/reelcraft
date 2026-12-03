package com.reelcraft.photoreel.engine

import android.content.Context
import com.reelcraft.photoreel.data.model.BundledTrack
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Generates the bundled royalty-free music loops on the device.
 *
 * Every track is synthesised from simple oscillators into a seamless loop (note tails wrap
 * around to the start), written once as a 16-bit stereo WAV in the cache and then reused.
 * No network or asset files are needed. Media3 loops the file to cover any video length.
 */
object MusicSynthesizer {

    private const val SAMPLE_RATE = 44_100
    private const val CHANNELS = 2
    private const val VERSION = 1

    /** Returns the WAV file for [track], generating it first if needed. */
    @Throws(IOException::class)
    fun trackFile(context: Context, track: BundledTrack): File {
        val dir = File(context.cacheDir, "audio").apply { mkdirs() }
        val file = File(dir, "v${VERSION}_${track.fileName}")
        if (file.exists() && file.length() > WAV_HEADER_BYTES) return file

        val (left, right) = render(track)
        val temp = File(dir, file.name + ".tmp")
        BufferedOutputStream(FileOutputStream(temp)).use { writeWav(it, left, right) }
        if (!temp.renameTo(file)) {
            temp.delete()
            throw IOException("Could not save ${file.name}")
        }
        return file
    }

    private const val WAV_HEADER_BYTES = 44L

    // region Rendering

    private class Buffer(beats: Int, bpm: Int) {
        val beatSeconds: Double = 60.0 / bpm
        val length: Int = (beats * beatSeconds * SAMPLE_RATE).roundToInt()
        val left = FloatArray(length)
        val right = FloatArray(length)

        /** Mixes [generator] (time in seconds since note start) into the loop, wrapping at the end. */
        fun add(startBeat: Double, seconds: Double, pan: Float, gain: Float, generator: (Double) -> Double) {
            val start = (startBeat * beatSeconds * SAMPLE_RATE).roundToInt()
            val count = (seconds * SAMPLE_RATE).roundToInt()
            val leftGain = gain * (1f - max(0f, pan))
            val rightGain = gain * (1f + min(0f, pan))
            for (i in 0 until count) {
                val value = generator(i.toDouble() / SAMPLE_RATE).toFloat()
                val index = (start + i) % length
                left[index] += value * leftGain
                right[index] += value * rightGain
            }
        }
    }

    private fun render(track: BundledTrack): Pair<FloatArray, FloatArray> {
        val buffer = when (track) {
            BundledTrack.CALM_PAD -> calmPad(track.bpm)
            BundledTrack.UPBEAT_PULSE -> upbeatPulse(track.bpm)
            BundledTrack.GENTLE_CHIMES -> gentleChimes(track.bpm)
            BundledTrack.LOFI_BEAT -> lofiBeat(track.bpm)
        }
        normalize(buffer.left, buffer.right, peak = 0.85f)
        return buffer.left to buffer.right
    }

    private fun midiToHz(note: Int): Double = 440.0 * 2.0.pow((note - 69) / 12.0)

    private fun sine(freq: Double, t: Double): Double = sin(2.0 * PI * freq * t)

    /** Attack-release envelope for pads. */
    private fun padEnvelope(t: Double, length: Double, attack: Double, release: Double): Double = when {
        t < attack -> t / attack
        t > length - release -> max(0.0, (length - t) / release)
        else -> 1.0
    }

    private fun calmPad(bpm: Int): Buffer {
        // Cmaj7 - Am7 - Fmaj7 - G6, two bars each.
        val chords = listOf(
            listOf(48, 55, 59, 64),
            listOf(45, 52, 55, 60),
            listOf(41, 48, 52, 57),
            listOf(43, 50, 55, 59),
        )
        val beatsPerChord = 8
        val b = Buffer(beats = chords.size * beatsPerChord, bpm = bpm)
        val chordSeconds = beatsPerChord * b.beatSeconds
        chords.forEachIndexed { i, chord ->
            val length = chordSeconds + 1.5
            chord.forEachIndexed { voice, note ->
                val f = midiToHz(note + 12)
                val pan = (voice - 1.5f) * 0.3f
                b.add(i * beatsPerChord.toDouble(), length, pan, 0.16f) { t ->
                    val env = padEnvelope(t, length, attack = 1.5, release = 1.8)
                    env * (sine(f, t) + 0.6 * sine(f * 1.004, t) + 0.6 * sine(f * 0.996, t) + 0.15 * sine(f * 2, t))
                }
            }
            val bass = midiToHz(chord.first() - 12)
            b.add(i * beatsPerChord.toDouble(), length, 0f, 0.22f) { t ->
                padEnvelope(t, length, attack = 0.8, release = 1.5) * sine(bass, t)
            }
        }
        return b
    }

    private fun upbeatPulse(bpm: Int): Buffer {
        // C - G - Am - F, one bar each, played twice.
        val chords = listOf(listOf(60, 64, 67, 72), listOf(59, 62, 67, 71), listOf(57, 60, 64, 69), listOf(53, 57, 60, 65))
        val bars = 8
        val b = Buffer(beats = bars * 4, bpm = bpm)
        val random = Random(7)
        for (bar in 0 until bars) {
            val chord = chords[bar % chords.size]
            for (step in 0 until 8) {
                val beat = bar * 4 + step * 0.5
                val note = chord[(step * 3 + bar) % chord.size]
                val f = midiToHz(note)
                b.add(beat, 0.45, if (step % 2 == 0) -0.35f else 0.35f, 0.18f) { t ->
                    val env = exp(-t * 9.0)
                    env * (sine(f, t) + 0.5 * sine(2 * f, t) + 0.33 * sine(3 * f, t) + 0.25 * sine(4 * f, t))
                }
            }
            val bassFreq = midiToHz(chord.first() - 24)
            for (step in 0 until 4) {
                b.add(bar * 4 + step + 0.5, 0.4, 0f, 0.3f) { t -> exp(-t * 6.0) * sine(bassFreq, t) }
            }
            for (beatInBar in 0 until 4) {
                val beat = (bar * 4 + beatInBar).toDouble()
                b.add(beat, 0.35, 0f, 0.6f) { t ->
                    val pitch = 50.0 + 90.0 * exp(-t * 30.0)
                    exp(-t * 9.0) * sin(2.0 * PI * pitch * t)
                }
                val noise = FloatArray((0.06 * SAMPLE_RATE).toInt()) { random.nextFloat() * 2f - 1f }
                b.add(beat + 0.5, 0.06, 0.2f, 0.12f) { t ->
                    val i = (t * SAMPLE_RATE).toInt().coerceIn(0, noise.size - 1)
                    exp(-t * 60.0) * noise[i]
                }
            }
        }
        return b
    }

    private fun gentleChimes(bpm: Int): Buffer {
        // C major pentatonic arpeggio over a soft F - C - G - C pad.
        val scale = listOf(72, 74, 76, 79, 81, 84, 86, 88)
        val pattern = listOf(0, 2, 4, 3, 5, 4, 2, 1, 0, 3, 4, 6, 5, 3, 2, 4)
        val bars = 8
        val b = Buffer(beats = bars * 4, bpm = bpm)
        for (step in 0 until bars * 8) {
            val note = scale[pattern[step % pattern.size] % scale.size]
            val f = midiToHz(note)
            val pan = sin(step * 0.7).toFloat() * 0.5f
            b.add(step * 0.5, 2.2, pan, 0.14f) { t ->
                val env = exp(-t * 2.2)
                env * (sine(f, t) + 0.35 * sine(f * 2.76, t) * exp(-t * 4.0) + 0.15 * sine(f * 5.4, t) * exp(-t * 7.0))
            }
        }
        val padRoots = listOf(53, 48, 55, 48)
        padRoots.forEachIndexed { i, root ->
            val length = 8 * b.beatSeconds + 1.0
            listOf(0, 7, 16).forEach { interval ->
                val f = midiToHz(root + interval)
                b.add(i * 8.0, length, 0f, 0.07f) { t ->
                    padEnvelope(t, length, attack = 1.2, release = 1.2) * (sine(f, t) + 0.5 * sine(f * 1.003, t))
                }
            }
        }
        return b
    }

    private fun lofiBeat(bpm: Int): Buffer {
        // Dm9 - G13 - Cmaj9 - Am9, one bar each, played twice.
        val chords = listOf(
            listOf(50, 57, 60, 64, 65),
            listOf(43, 53, 57, 59, 64),
            listOf(48, 55, 59, 62, 64),
            listOf(45, 52, 55, 59, 60),
        )
        val bars = 8
        val b = Buffer(beats = bars * 4, bpm = bpm)
        val random = Random(11)
        val snareNoise = FloatArray((0.25 * SAMPLE_RATE).toInt()) { random.nextFloat() * 2f - 1f }
        for (bar in 0 until bars) {
            val chord = chords[bar % chords.size]
            val barStart = bar * 4.0
            val length = 4 * b.beatSeconds
            chord.forEachIndexed { voice, note ->
                val f = midiToHz(note)
                b.add(barStart + voice * 0.03, length, (voice - 2) * 0.15f, 0.1f) { t ->
                    val env = exp(-t * 0.9) * min(1.0, t / 0.01)
                    val tremolo = 0.85 + 0.15 * sine(4.5, t)
                    env * tremolo * (sine(f, t) + 0.3 * sine(2 * f, t) * exp(-t * 3.0))
                }
            }
            val bass = midiToHz(chord.first() - 12)
            b.add(barStart, 1.2, 0f, 0.28f) { t -> exp(-t * 2.5) * sine(bass, t) }
            b.add(barStart + 2.5, 1.0, 0f, 0.22f) { t -> exp(-t * 3.0) * sine(bass, t) }
            listOf(0.0, 2.5).forEach { offset ->
                b.add(barStart + offset, 0.4, 0f, 0.55f) { t ->
                    val pitch = 45.0 + 70.0 * exp(-t * 25.0)
                    exp(-t * 8.0) * sin(2.0 * PI * pitch * t)
                }
            }
            listOf(1.0, 3.0).forEach { offset ->
                b.add(barStart + offset, 0.25, 0.1f, 0.22f) { t ->
                    val i = (t * SAMPLE_RATE).toInt().coerceIn(0, snareNoise.size - 1)
                    exp(-t * 18.0) * (0.7 * snareNoise[i] + 0.3 * sine(190.0, t))
                }
            }
            for (step in 0 until 8) {
                b.add(barStart + step * 0.5 + 0.02 * (step % 2), 0.05, -0.25f, 0.05f) { t ->
                    val i = (t * SAMPLE_RATE * 3).toInt().coerceIn(0, snareNoise.size - 1)
                    exp(-t * 70.0) * snareNoise[i]
                }
            }
        }
        return b
    }

    private fun normalize(left: FloatArray, right: FloatArray, peak: Float) {
        var max = 0f
        for (i in left.indices) {
            max = max(max, max(abs(left[i]), abs(right[i])))
        }
        if (max <= 0f) return
        val gain = peak / max
        for (i in left.indices) {
            left[i] *= gain
            right[i] *= gain
        }
    }

    // endregion

    // region WAV

    private fun writeWav(out: OutputStream, left: FloatArray, right: FloatArray) {
        val frames = left.size
        val dataBytes = frames * CHANNELS * 2
        val header = java.nio.ByteBuffer.allocate(WAV_HEADER_BYTES.toInt()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataBytes)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1) // PCM
        header.putShort(CHANNELS.toShort())
        header.putInt(SAMPLE_RATE)
        header.putInt(SAMPLE_RATE * CHANNELS * 2)
        header.putShort((CHANNELS * 2).toShort())
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataBytes)
        out.write(header.array())

        val chunk = java.nio.ByteBuffer.allocate(4096 * CHANNELS * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            chunk.putShort(toPcm16(left[i]))
            chunk.putShort(toPcm16(right[i]))
            if (!chunk.hasRemaining()) {
                out.write(chunk.array(), 0, chunk.position())
                chunk.clear()
            }
        }
        if (chunk.position() > 0) out.write(chunk.array(), 0, chunk.position())
    }

    private fun toPcm16(sample: Float): Short =
        (sample.coerceIn(-1f, 1f) * Short.MAX_VALUE).roundToInt().toShort()

    // endregion
}
