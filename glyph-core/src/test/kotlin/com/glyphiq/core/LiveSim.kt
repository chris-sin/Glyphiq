package com.glyphiq.core

import com.glyphiq.core.ringtone.AudioClip
import com.glyphiq.core.ringtone.AudioFeatures
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.LiveAudioAnalyzer
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The live visualizer's view of a clip: 8-bit Visualizer captures (1024 samples, normalised, as
 * Android delivers them) every third 60 Hz frame (20 a second), through [LiveAudioAnalyzer].
 */
object LiveSim {
    fun features(clip: AudioClip, frames: Int): List<AudioFeatures> {
        val analyzer = LiveAudioAnalyzer()
        val size = 1024
        return List(frames) { f ->
            if (f % 3 == 0) {
                // The capture ending at this frame.
                val end = (f * GlyphTrack.FRAME_MS / 1000 * clip.sampleRate).toInt()
                val mono = DoubleArray(size) { i ->
                    val s = end - size + i
                    if (s in 0 until clip.sampleCount) (clip.left[s] + clip.right[s]) / 2.0 else 0.0
                }
                val peak = mono.maxOf { abs(it) }.coerceAtLeast(1e-6)
                val wave = ByteArray(size) { (128 + mono[it] / peak * 0.98 * 127).roundToInt().toByte() }
                val fft = packFft(DoubleArray(size) { ((wave[it].toInt() and 0xFF) - 128) / 128.0 })
                // What the tap's RMS measurement reports for this capture, in millibels.
                val rms = sqrt(mono.sumOf { it * it } / size)
                val rmsMb = if (rms > 1e-5) (2000 * log10(rms)).roundToInt() else null
                analyzer.push(fft, wave, clip.sampleRate, (f * GlyphTrack.FRAME_MS).toLong(), rmsMb)
            }
            analyzer.next()
        }
    }
}
