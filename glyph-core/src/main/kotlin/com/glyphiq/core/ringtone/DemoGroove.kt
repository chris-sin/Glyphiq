package com.glyphiq.core.ringtone

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * A made-up beat to run the effects on when no music is playing (the effect browser's
 * previews). Not audio: [AudioFeatures] built directly, deterministic per frame (60 fps).
 *
 * 120 BPM in 4/4: kick on every beat, snare on 2 and 4, hats on the eighths, a moving bass
 * line and an arpeggio, so every part of the spectrum (and every zone layout) gets something.
 */
object DemoGroove {
    /** The groove's own tempo; [at] can play it faster or slower. */
    const val BPM = 120.0
    private const val BEAT = 30.0 // frames per beat at 120 BPM
    private const val EIGHTH = BEAT / 2
    private val ARPEGGIO = intArrayOf(0, 3, 7, 10, 12, 10, 7, 3)
    private val BASS = intArrayOf(0, 0, 5, 3)

    private val binHz = DoubleArray(FineSpectrum.BINS) { FineSpectrum.hzOf(it) }

    /** The groove at 60 Hz frame [frame], played at [bpm] (30..240). */
    fun at(frame: Long, bpm: Double = BPM): AudioFeatures {
        val speed = bpm.coerceIn(30.0, 240.0) / BPM
        val g = max(frame, 0L) * speed // position in frames of the 120 BPM groove
        val t = g / FPS
        val beat = floor(g / BEAT).toInt()
        val sinceBeat = (g - beat * BEAT) / FPS
        val eighth = floor(g / EIGHTH).toLong()
        val sinceEighth = (g - eighth * EIGHTH) / FPS
        val bar = beat / 4

        val kick = exp(-sinceBeat * 9)
        val snare = if (beat % 2 == 1) exp(-sinceBeat * 7) else 0.0
        val hat = exp(-sinceEighth * 18) * (if (eighth % 2 == 1L) 0.9 else 0.55)
        val bassHz = 55.0 * 2.0.pow(BASS[bar % BASS.size] / 12.0)
        val bass = 0.45 + 0.25 * sin(t * 1.7)
        val noteHz = 330.0 * 2.0.pow(ARPEGGIO[(eighth % ARPEGGIO.size).toInt()] / 12.0)
        val note = 0.55 * exp(-sinceEighth * 4) + 0.2
        val pad = 0.25 + 0.15 * sin(t * 0.6)
        val noiseStep = (g / 3).toInt()

        val spectrum = FloatArray(FineSpectrum.BINS) { b ->
            val hz = binHz[b]
            var v = 0.04 + 0.03 * hash(b, noiseStep) // a little moving noise floor
            v = max(v, kick * bump(hz, 62.0, 0.55))
            v = max(v, bass * bump(hz, bassHz, 0.18))
            v = max(v, snare * 0.85 * bump(hz, 1800.0, 1.6))
            v = max(v, hat * bump(hz, 9500.0, 0.7))
            v = max(v, note * bump(hz, noteHz, 0.12))
            v = max(v, note * 0.5 * bump(hz, noteHz * 2, 0.12))
            v = max(v, pad * bump(hz, 2600.0 + 900 * sin(t * 0.4), 0.9))
            min(v, 1.1).toFloat()
        }

        val bands = FloatArray(AudioAnalysis.BANDS) { band ->
            val lo = FineSpectrum.binOf(BandLayout.edge(band, AudioAnalysis.BANDS))
            val hi = max(lo + 1, FineSpectrum.binOf(BandLayout.edge(band + 1, AudioAnalysis.BANDS)))
            min(spectrum.maxIn(lo until min(hi, FineSpectrum.BINS)), 1f)
        }
        val level = (0.06 + 0.16 * kick + 0.08 * snare + 0.03 * hat + 0.04 * bass).toFloat()
        val pan = (0.2 * sin(t * 1.3)).toFloat()
        // The sound itself: the kick's thump, the bass line and the arpeggio, a little hiss on hats.
        val wave = FloatArray(AudioFeatures.WAVE_SIZE) { k ->
            val s = t + (k - AudioFeatures.WAVE_SIZE / 2) * AudioFeatures.WAVE_MS / 1000 / AudioFeatures.WAVE_SIZE
            val v = 0.5 * kick * sin(2 * PI * 62 * s) + 0.25 * bass * sin(2 * PI * bassHz * s) +
                0.18 * note * sin(2 * PI * noteHz * s) + 0.12 * (hat + snare) * (hash(k, noiseStep) - 0.5)
            v.toFloat()
        }
        return AudioFeatures(
            level = level,
            normLevel = BandLayout.normLevel(level),
            leftLevel = level * (1 - pan),
            rightLevel = level * (1 + pan),
            bands = bands,
            onset = frame <= 0L || eighth != floor((g - speed) / EIGHTH).toLong(),
            spectrum = spectrum,
            wave = wave,
        )
    }

    /** A peak at [centre] Hz, [width] octaves wide (standard deviation). */
    private fun bump(hz: Double, centre: Double, width: Double): Double {
        val oct = ln(hz / centre) / LN2
        return exp(-oct * oct / (2 * width * width))
    }

    private val LN2 = ln(2.0)

    private fun hash(a: Int, b: Int): Double {
        var h = a * 374_761_393 + b * 668_265_263
        h = (h xor (h ushr 13)) * 1_274_126_177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65_535.0
    }
}
