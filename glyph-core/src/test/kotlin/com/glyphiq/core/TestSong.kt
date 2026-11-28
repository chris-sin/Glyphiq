package com.glyphiq.core

import com.glyphiq.core.ringtone.AudioClip
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh

/**
 * A made-up song with known drum times, so tests can check that effects hit on the beat.
 * Seeded, so it is the same every run.
 *
 * Sections:
 * - Intro: pad and hats.
 * - Groove: kick on every beat, snare on 2 and 4, hats on the eighths, a bass line, an arpeggio.
 * - Break: pad and arpeggio only.
 * - Drop: everything, louder.
 */
class TestSong private constructor(
    val clip: AudioClip,
    val bpm: Double,
    /** Start times in seconds. */
    val kicks: List<Double>,
    val snares: List<Double>,
    val hats: List<Double>,
    val sections: Map<String, ClosedFloatingPointRange<Double>>,
) {
    fun section(t: Double) = sections.entries.first { t in it.value }.key

    /** Writes it as 16-bit stereo WAV (to listen to, or play to the phone's live visualizer). */
    fun writeWav(file: File) {
        val n = clip.sampleCount
        val buf = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray()).putInt(36 + n * 4).put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(2).putInt(RATE).putInt(RATE * 4).putShort(4).putShort(16)
        buf.put("data".toByteArray()).putInt(n * 4)
        for (i in 0 until n) {
            buf.putShort((clip.left[i] * 32767).toInt().toShort())
            buf.putShort((clip.right[i] * 32767).toInt().toShort())
        }
        file.parentFile?.mkdirs()
        file.writeBytes(buf.array())
    }

    companion object {
        const val RATE = 48_000

        fun make(bpm: Double = 122.0, seconds: Double = 24.0, seed: Long = 7): TestSong {
            val n = (seconds * RATE).toInt()
            val l = FloatArray(n)
            val r = FloatArray(n)
            val rnd = Random(seed)
            val beat = 60.0 / bpm
            val sections = linkedMapOf(
                "intro" to 0.0..4.0, "groove" to 4.0..16.0, "break" to 16.0..20.0, "drop" to 20.0..seconds,
            )
            fun sectionAt(t: Double) = sections.entries.first { t >= it.value.start && t < it.value.endInclusive || it.value.endInclusive == seconds && t >= it.value.start }.key

            fun add(start: Double, len: Double, pan: Double, f: (Double) -> Double) {
                val s0 = (start * RATE).toInt()
                for (i in 0 until (len * RATE).toInt()) {
                    val k = s0 + i
                    if (k >= n) break
                    val v = f(i.toDouble() / RATE)
                    l[k] += (v * (1 - pan)).toFloat()
                    r[k] += (v * (1 + pan)).toFloat()
                }
            }

            /** White noise, high-passed by differencing (hats), from its own seed. */
            fun noise(seedOf: Long, highPass: Boolean): (Double) -> Double {
                val g = Random(seedOf)
                var prev = 0.0
                return { _ ->
                    val x = g.nextDouble() * 2 - 1
                    val y = if (highPass) x - prev else x
                    prev = x
                    y
                }
            }

            val kicks = ArrayList<Double>()
            val snares = ArrayList<Double>()
            val hats = ArrayList<Double>()
            // A minor-ish loop: A, F, C, G (bass roots and chord tones in Hz).
            val roots = doubleArrayOf(55.0, 43.65, 65.41, 49.0)
            val chords = arrayOf(
                doubleArrayOf(220.0, 261.63, 329.63), doubleArrayOf(174.61, 220.0, 261.63),
                doubleArrayOf(261.63, 329.63, 392.0), doubleArrayOf(196.0, 246.94, 293.66),
            )
            val beats = (seconds / beat).toInt()
            for (b in 0 until beats) {
                val t = b * beat
                val sec = sectionAt(t)
                val bar = b / 4
                val loud = if (sec == "drop") 1.25 else 1.0
                val drums = sec == "groove" || sec == "drop"
                if (drums) {
                    kicks += t
                    val vel = (0.85 + 0.15 * rnd.nextDouble()) * loud
                    add(t, 0.45, 0.0) { s ->
                        val phase = 2 * PI * (48 * s + 110 / 32.0 * (1 - exp(-32 * s)))
                        vel * (0.85 * sin(phase) * exp(-s * 7) + 0.25 * exp(-s * 300))
                    }
                    if (b % 2 == 1) {
                        snares += t
                        val nz = noise(seed * 31 + b, false)
                        add(t, 0.25, -0.1) { s -> vel * (0.32 * nz(s) * exp(-s * 18) + 0.3 * sin(2 * PI * 190 * s) * exp(-s * 30)) }
                    }
                }
                // Hats on the eighths in every section but the break.
                if (sec != "break") for (e in 0..1) {
                    val th = t + e * beat / 2
                    hats += th
                    val nz = noise(seed * 57 + b * 2 + e, true)
                    val open = e == 1
                    val vel = (if (sec == "intro") 0.6 else 1.0) * loud * (0.8 + 0.2 * rnd.nextDouble())
                    add(th, if (open) 0.2 else 0.08, 0.3) { s -> vel * 0.11 * nz(s) * exp(-s * (if (open) 16 else 55)) }
                }
                // Bass: eighth notes on the bar's root.
                if (drums) for (e in 0..1) {
                    val f = roots[bar % 4]
                    add(t + e * beat / 2, beat / 2, 0.0) { s ->
                        var w = 0.0
                        for (h in 1..5) w += sin(2 * PI * h * f * s) / h
                        loud * 0.22 * w * min(1.0, s / 0.005) * exp(-s * 3)
                    }
                }
                // Arpeggio: sixteenths over the chord, from the groove on.
                if (sec != "intro") for (q in 0..3) {
                    val f = chords[bar % 4][(b * 4 + q) % 3] * 2
                    add(t + q * beat / 4, beat / 4, -0.2) { s -> loud * 0.08 * (sin(2 * PI * f * s) + 0.3 * sin(6 * PI * f * s)) * exp(-s * 9) }
                }
                // Pad: the chord held for the bar, faded in.
                if (b % 4 == 0) {
                    val chord = chords[bar % 4]
                    add(t, beat * 4, 0.0) { s ->
                        var w = 0.0
                        for (f in chord) w += sin(2 * PI * f * s) + sin(2 * PI * f * 1.004 * s)
                        0.022 * w * min(1.0, s / 0.4) * min(1.0, (beat * 4 - s) / 0.1)
                    }
                }
            }
            for (i in 0 until n) {
                l[i] = (tanh(l[i] * 1.1) * 0.9).toFloat()
                r[i] = (tanh(r[i] * 1.1) * 0.9).toFloat()
            }
            return TestSong(AudioClip(RATE, l, r), bpm, kicks, snares, hats, sections)
        }
    }
}
