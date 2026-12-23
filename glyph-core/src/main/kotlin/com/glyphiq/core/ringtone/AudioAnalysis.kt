package com.glyphiq.core.ringtone

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Decoded audio as float samples in -1..1, one array per channel (mono files use the same array twice). */
class AudioClip(val sampleRate: Int, val left: FloatArray, val right: FloatArray = left) {
    init {
        require(sampleRate > 0) { "Sample rate must be positive, got $sampleRate" }
        require(left.size == right.size) { "Channels differ in length" }
    }

    val sampleCount: Int get() = left.size
    val durationMs: Double get() = sampleCount * 1000.0 / sampleRate
    val isStereo: Boolean get() = left !== right

    /** Linear-interpolation resample, used to reach the 48 kHz Opus needs. */
    fun resampled(targetRate: Int): AudioClip {
        require(targetRate > 0) { "Target rate must be positive, got $targetRate" }
        if (targetRate == sampleRate) return this
        if (sampleCount == 0) return AudioClip(targetRate, FloatArray(0))
        val n = (sampleCount.toLong() * targetRate / sampleRate).toInt()
        fun conv(src: FloatArray) = FloatArray(n) { i ->
            val pos = i.toDouble() * sampleRate / targetRate
            val i0 = pos.toInt().coerceAtMost(src.size - 1)
            val i1 = (i0 + 1).coerceAtMost(src.size - 1)
            val f = (pos - i0).toFloat()
            src[i0] * (1 - f) + src[i1] * f
        }
        val l = conv(left)
        return AudioClip(targetRate, l, if (isStereo) conv(right) else l)
    }

    /** Interleaved 16-bit PCM, stereo, for the Opus encoder. */
    fun toInterleavedPcm16(): ShortArray = ShortArray(sampleCount * 2) { i ->
        val s = if (i % 2 == 0) left[i / 2] else right[i / 2]
        (s.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
    }

    companion object {
        fun fromInterleavedPcm16(pcm: ShortArray, channels: Int, sampleRate: Int): AudioClip {
            val frames = pcm.size / channels
            val l = FloatArray(frames) { pcm[it * channels] / 32768f }
            return if (channels == 1) AudioClip(sampleRate, l)
            else AudioClip(sampleRate, l, FloatArray(frames) { pcm[it * channels + 1] / 32768f })
        }
    }
}

/** In-place iterative radix-2 FFT. [re] and [im] length must be a power of two. */
object Fft {
    fun transform(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        require(n == im.size && n.countOneBits() == 1) { "FFT size must be a power of two" }
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang); val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0; var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = i + k; val b = a + len / 2
                    val xr = re[b] * cr - im[b] * ci
                    val xi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - xr; im[b] = im[a] - xi
                    re[a] += xr; im[a] += xi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr; cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}

/**
 * What the effects see for one 60 Hz frame. The bands come from a real FFT.
 */
class AudioFeatures(
    /** Mean |sample| of the mono mix over ±20 ms. */
    val level: Float,
    /** [level] / 0.3, capped at 1. */
    val normLevel: Float,
    val leftLevel: Float,
    val rightLevel: Float,
    /** [AudioAnalysis.BANDS] log-spaced bands, 0..1, normalised per band over the whole track. */
    val bands: FloatArray,
    /** Transient: [level] jumps more than 0.05 above its smoothed history. */
    val onset: Boolean,
    /** [FineSpectrum.BINS] log bins, 30 Hz–16 kHz, auto-gained to about 0..1 (not clamped). */
    val spectrum: FloatArray = FloatArray(FineSpectrum.BINS),
    /**
     * The sound itself: [WAVE_SIZE] samples of the mono mix (-1..1) spread over the [WAVE_MS] around
     * the frame, as an oscilloscope would draw it. Raw level: effects scale it themselves.
     */
    val wave: FloatArray = NO_WAVE,
) {
    companion object {
        /** Samples in [wave]. */
        const val WAVE_SIZE = 64
        /** The stretch of sound [wave] covers: one live capture (1024 samples at 48 kHz). */
        const val WAVE_MS = 21.3
        val NO_WAVE = FloatArray(WAVE_SIZE)
    }
}

/**
 * Per-frame features for a whole clip, computed once in order (the onset is stateful).
 * Deterministic: same clip, same features.
 */
class AudioAnalysis private constructor(val frames: Array<AudioFeatures>) {

    val frameCount: Int get() = frames.size

    operator fun get(frame: Int): AudioFeatures {
        check(frames.isNotEmpty()) { "No frames: the clip is empty" }
        return frames[frame.coerceIn(0, frames.size - 1)]
    }

    companion object {
        const val BANDS = 16
        private const val FFT_SIZE = 2048

        fun of(clip: AudioClip, frameCount: Int = GlyphTrack.rowsFor(clip.durationMs)): AudioAnalysis {
            val sr = clip.sampleRate
            val window = (sr * 0.02).toInt()
            val hann = DoubleArray(FFT_SIZE) { 0.5 - 0.5 * cos(2 * PI * it / (FFT_SIZE - 1)) }
            val bins = BandLayout(BANDS, sr, FFT_SIZE)
            val re = DoubleArray(FFT_SIZE)
            val im = DoubleArray(FFT_SIZE)

            val levels = FloatArray(frameCount)
            val lefts = FloatArray(frameCount)
            val rights = FloatArray(frameCount)
            val bandDb = Array(frameCount) { DoubleArray(BANDS) }
            val fine = FineSpectrum()
            val mags = DoubleArray(FFT_SIZE / 2 + 1)
            val spectra = arrayOfNulls<FloatArray>(frameCount)
            val waves = arrayOfNulls<FloatArray>(frameCount)
            val waveStep = sr * AudioFeatures.WAVE_MS / 1000 / AudioFeatures.WAVE_SIZE

            for (f in 0 until frameCount) {
                val center = (f * GlyphTrack.FRAME_MS / 1000.0 * sr).toInt()
                // Levels: mean absolute value over ±20 ms
                val from = max(0, center - window)
                val to = min(clip.sampleCount, center + window)
                var m = 0.0; var l = 0.0; var r = 0.0
                for (i in from until to) {
                    val a = clip.left[i]; val b = clip.right[i]
                    m += abs((a + b) / 2); l += abs(a); r += abs(b)
                }
                val count = (to - from).coerceAtLeast(1)
                levels[f] = (m / count).toFloat()
                lefts[f] = (l / count).toFloat()
                rights[f] = (r / count).toFloat()

                // Spectrum around the frame centre
                val start = center - FFT_SIZE / 2
                for (i in 0 until FFT_SIZE) {
                    val s = start + i
                    re[i] = if (s in 0 until clip.sampleCount) (clip.left[s] + clip.right[s]) / 2.0 * hann[i] else 0.0
                    im[i] = 0.0
                }
                Fft.transform(re, im)
                for (k in mags.indices) mags[k] = sqrt(re[k] * re[k] + im[k] * im[k]) / (FFT_SIZE / 2)
                for (b in 0 until BANDS) bandDb[f][b] = bins.bandDb(mags, b)
                waves[f] = FloatArray(AudioFeatures.WAVE_SIZE) { k ->
                    val i = (center + (k - AudioFeatures.WAVE_SIZE / 2) * waveStep).toInt()
                    if (i in 0 until clip.sampleCount) (clip.left[i] + clip.right[i]) / 2 else 0f
                }
                spectra[f] = fine.process(mags, mags.size, sr.toDouble() / FFT_SIZE, if (f == 0) 0.0 else GlyphTrack.FRAME_MS / 1000)
            }

            // Normalise each band against its own loud level, so quiet treble still moves.
            val top = DoubleArray(BANDS) { b ->
                val sorted = DoubleArray(frameCount) { bandDb[it][b] }.also { it.sort() }
                if (sorted.isEmpty()) 0.0 else sorted[((sorted.size - 1) * 0.98).toInt()]
            }

            var smoothed = 0f
            val frames = Array(frameCount) { f ->
                val bands = FloatArray(BANDS) { b -> BandLayout.normalise(bandDb[f][b], top[b]) }
                val onset = levels[f] - smoothed > BandLayout.ONSET_JUMP
                smoothed = smoothed * 0.9f + levels[f] * 0.1f
                AudioFeatures(
                    level = levels[f],
                    normLevel = BandLayout.normLevel(levels[f]),
                    leftLevel = lefts[f],
                    rightLevel = rights[f],
                    bands = bands,
                    onset = onset,
                    spectrum = spectra[f]!!,
                    wave = waves[f]!!,
                )
            }
            return AudioAnalysis(frames)
        }
    }
}

/**
 * Band maths shared by the whole-clip [AudioAnalysis] and the [LiveAudioAnalyzer]: [count]
 * log-spaced bands from 40 Hz to 16 kHz over the bins of an FFT of [fftSize] at [sampleRate].
 */
internal class BandLayout(count: Int, sampleRate: Int, fftSize: Int) {
    private val ranges: Array<IntRange> = run {
        val binHz = sampleRate.toDouble() / fftSize
        val half = fftSize / 2
        Array(count) { b ->
            val lo = (edge(b, count) / binHz).toInt().coerceIn(1, half - 1)
            val hi = (edge(b + 1, count) / binHz).toInt().coerceIn(lo + 1, half)
            lo until hi
        }
    }

    /**
     * Band [b]'s level in dB: its loudest FFT bin in [mags] (bin magnitudes scaled so a full-scale
     * sine is [FULL_MAG], as the fine spectrum takes them). Its bins are never empty; at small FFT
     * sizes the lowest bands share one.
     */
    fun bandDb(mags: DoubleArray, b: Int): Double = db(mags.maxIn(ranges[b]) / FULL_MAG)

    companion object {
        private const val MIN_HZ = 40.0
        private const val MAX_HZ = 16_000.0
        /** Magnitude of a full-scale sine in the bins [bandDb] reads (Hann-windowed FFT / (size / 2)). */
        private const val FULL_MAG = 0.5
        /** Dynamic range mapped onto 0..1 per band, below that band's loud level. */
        private const val RANGE_DB = 48.0
        const val SILENCE_DB = -90.0
        /** A frame whose level jumps this far above its smoothed history is an onset. */
        const val ONSET_JUMP = 0.05f
        /** Level shown at full brightness (level / 0.3). */
        const val FULL_LEVEL = 0.3f

        /** Lower edge of band [i] of [count], in Hz ([count] gives the top edge). */
        fun edge(i: Int, count: Int) = MIN_HZ * (MAX_HZ / MIN_HZ).pow(i.toDouble() / count)

        /** Magnitude relative to full scale, in dB. */
        fun db(relative: Double): Double = 20 * log10(relative + 1e-9)

        /** Maps [db] onto 0..1 over the [rangeDb] below the band's loud level [top]. */
        fun normalise(db: Double, top: Double, rangeDb: Double = RANGE_DB): Float {
            if (top < SILENCE_DB) return 0f
            val floor = max(top - rangeDb, SILENCE_DB)
            return ((db - floor) / max(top - floor, 6.0)).toFloat().coerceIn(0f, 1f)
        }

        fun normLevel(level: Float): Float = (level / FULL_LEVEL).coerceAtMost(1f)
    }
}

/** The largest value in [range], at least 0. */
internal fun FloatArray.maxIn(range: IntRange): Float {
    var m = 0f
    for (i in range) if (this[i] > m) m = this[i]
    return m
}

internal fun DoubleArray.maxIn(range: IntRange): Double {
    var m = 0.0
    for (i in range) if (this[i] > m) m = this[i]
    return m
}
