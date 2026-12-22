package com.glyphiq.core.ringtone

import com.glyphiq.core.device.MatrixSurface
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * [AudioFeatures] from a live audio tap instead of a whole clip: the same features the ringtone
 * effects use, so every effect also works as a live visualizer.
 *
 * The tap is Android's Visualizer on the output mix: about 20 captures per second, each an 8-bit
 * waveform plus its FFT. [push] takes a capture; [next] gives one 60 Hz frame, gliding between
 * captures so the lights move smoothly.
 *
 * Differences from [AudioAnalysis], which sees the whole track in advance:
 * - Bands are normalised against a slowly falling per-band peak instead of the track's 98th
 *   percentile over 30 dB, and a band more than 12 dB below the loudest one can't reach full
 *   brightness (the tap's FFT is unwindowed: leakage from a loud band must stay dark).
 * - The level follows an automatic gain, so the lights don't depend on the media volume.
 * - The tap is mono: left and right levels are equal.
 * - The tap normalises each capture to full range. With the tap's RMS measurement ([push]'s
 *   rmsMb) every capture is scaled back to its real level, so loud and quiet moments differ;
 *   without it, only the spectrum's shape moves the lights.
 *
 * Pure and deterministic: the same captures at the same times give the same frames.
 */
class LiveAudioAnalyzer(private val bandCount: Int = AudioAnalysis.BANDS) {

    private val target = FloatArray(bandCount)
    private val bands = FloatArray(bandCount)
    private val top = DoubleArray(bandCount) { Double.NEGATIVE_INFINITY }
    private val dbs = DoubleArray(bandCount)
    private var layout: BandLayout? = null
    private var layoutKey = 0L

    private var targetLevel = 0f
    private var level = 0f
    private var levelTop = 0f
    private var rmsTop = 0.0
    private var smoothed = 0f
    private var onsetPending = false
    private var lastPushMs = Long.MIN_VALUE
    private val fine = FineSpectrum()
    private var mags = DoubleArray(0)
    private val silent = FloatArray(FineSpectrum.BINS)
    private var spectrum = silent
    private var wave = AudioFeatures.NO_WAVE

    /** Time of the last capture that had sound, or [Long.MIN_VALUE] before any. */
    var lastSoundMs: Long = Long.MIN_VALUE
        private set

    /**
     * One capture. [fft] uses the Visualizer layout (`[R0, R(n/2), R1, I1, R2, I2, ...]`, signed
     * bytes), [waveform] is unsigned 8-bit PCM (128 = silence), both from the same [sampleRate]
     * (Hz). [timeMs] is a monotonic clock. [rmsMb] is the tap's measured RMS level in millibels
     * (Visualizer MEASUREMENT_MODE_PEAK_RMS), or null when unavailable.
     */
    fun push(fft: ByteArray, waveform: ByteArray, sampleRate: Int, timeMs: Long, rmsMb: Int? = null) {
        val dtSec = if (lastPushMs == Long.MIN_VALUE) 0.0 else (timeMs - lastPushMs).coerceIn(0, 1000) / 1000.0
        lastPushMs = timeMs

        // Level: mean |sample|, with an automatic gain so a loud passage reaches FULL_LEVEL.
        var sum = 0L
        var squares = 0.0
        for (b in waveform) {
            val s = (b.toInt() and 0xFF) - 128
            sum += abs(s)
            squares += s * s
        }
        // Undo the capture's normalisation, relative to the song's own recent peak (so the media
        // volume still doesn't matter): a capture at that peak keeps scale ~1, quieter ones shrink.
        val waveRms = if (waveform.isEmpty()) 0.0 else sqrt(squares / waveform.size) / 128
        val scale = if (rmsMb != null && waveRms > 1e-3) {
            val real = 10.0.pow(rmsMb / 2000.0)
            rmsTop = max(real, rmsTop * (1 - LEVEL_TOP_FALL_PER_S * dtSec))
            (real / rmsTop * NORMALISED_RMS / waveRms).toFloat().coerceAtMost(4f)
        } else {
            1f
        }
        val raw = if (waveform.isEmpty()) 0f else sum / (waveform.size * 128f) * scale
        val sound = raw > SILENT_LEVEL
        if (sound) lastSoundMs = timeMs
        levelTop = max(max(raw, MIN_GAIN_LEVEL), levelTop * (1 - (LEVEL_TOP_FALL_PER_S * dtSec).toFloat()))
        targetLevel = if (sound) raw / levelTop * BandLayout.FULL_LEVEL else 0f
        if (targetLevel - smoothed > BandLayout.ONSET_JUMP) onsetPending = true
        smoothed = smoothed * (1 - CAPTURE_SMOOTHING) + targetLevel * CAPTURE_SMOOTHING

        val size = fft.size
        if (size < 4 || !sound) {
            target.fill(0f)
            spectrum = silent
            wave = AudioFeatures.NO_WAVE
            return
        }
        // The waveform, sampled evenly across the capture and scaled like the level.
        wave = FloatArray(AudioFeatures.WAVE_SIZE) { k ->
            val i = (k * waveform.size / AudioFeatures.WAVE_SIZE).coerceAtMost(waveform.size - 1)
            ((waveform[i].toInt() and 0xFF) - 128) / 128f * scale
        }
        // Fine spectrum and bands (shared with the clip analysis); Visualizer bytes / 256 ≈ the clip's Hann scale.
        val half = size / 2
        if (mags.size != half) mags = DoubleArray(half)
        mags[0] = abs(fft[0].toDouble()) / 256 * scale
        for (k in 1 until half) mags[k] = hypot(fft[2 * k].toDouble(), fft[2 * k + 1].toDouble()) / 256 * scale
        spectrum = fine.process(mags, half, sampleRate.toDouble() / size, dtSec)

        val key = sampleRate.toLong() shl 32 or size.toLong()
        val bins = layout?.takeIf { layoutKey == key } ?: BandLayout(bandCount, sampleRate, size).also {
            layout = it
            layoutKey = key
        }
        // Each band's peak bin against the band's slowly falling peak.
        for (b in 0 until bandCount) {
            dbs[b] = bins.bandDb(mags, b)
            top[b] = max(dbs[b], top[b] - TOP_FALL_DB_PER_S * dtSec)
        }
        // A band is lifted at most CROSS_BAND_DB above the loudest one, so leakage stays dark.
        val loudest = top.max()
        for (b in 0 until bandCount) target[b] = BandLayout.normalise(dbs[b], max(top[b], loudest - CROSS_BAND_DB), RANGE_DB)
    }

    /** The next 60 Hz frame. */
    fun next(): AudioFeatures {
        level += (targetLevel - level) * GLIDE
        for (b in 0 until bandCount) bands[b] += (target[b] - bands[b]) * GLIDE
        val onset = onsetPending
        onsetPending = false
        return AudioFeatures(
            level = level,
            normLevel = BandLayout.normLevel(level),
            leftLevel = level,
            rightLevel = level,
            bands = bands.copyOf(),
            onset = onset,
            spectrum = spectrum, // new array per capture: effects may keep it until the next one
            wave = wave, // likewise
        )
    }

    /** Forgets the sound so far (a new song may be much quieter or louder). */
    fun reset() {
        target.fill(0f); bands.fill(0f); top.fill(Double.NEGATIVE_INFINITY)
        targetLevel = 0f; level = 0f; levelTop = 0f; smoothed = 0f; rmsTop = 0.0
        onsetPending = false
        fine.reset()
        spectrum = silent
        wave = AudioFeatures.NO_WAVE
        lastPushMs = Long.MIN_VALUE
        lastSoundMs = Long.MIN_VALUE
    }

    private companion object {
        /** Mean |sample| below this (about -54 dBFS) is silence. */
        const val SILENT_LEVEL = 0.002f
        /** The gain never lifts anything quieter than this to full level (keeps hiss dark). */
        const val MIN_GAIN_LEVEL = 0.02f
        /** The level's reference peak falls by this fraction per second. */
        const val LEVEL_TOP_FALL_PER_S = 0.08
        /** Each band's reference peak falls this fast, so a quiet song brightens up within seconds. */
        const val TOP_FALL_DB_PER_S = 4.0
        /** How far below the loudest band a band's own peak may be and still reach full brightness. */
        const val CROSS_BAND_DB = 12.0
        /** Dynamic range per band: the Visualizer's 8-bit, unwindowed FFT has less than the clip analysis. */
        const val RANGE_DB = 30.0
        /** Per-capture smoothing of the onset reference (about 0.1 per 60 Hz frame at 20 captures/s). */
        const val CAPTURE_SMOOTHING = 0.27f
        /** Typical RMS of a full-range (normalised) music capture: the measured scale's reference. */
        const val NORMALISED_RMS = 0.3
        /** Per-frame glide towards the latest capture. */
        const val GLIDE = 0.4f
    }
}

/**
 * Runs a ringtone effect live: one call to [next] per 60 Hz frame gives the matrix row in raw
 * units (0..4095, the ringtone and SDK scale), dark outside the LED circle.
 */
class LiveLights(private val surface: MatrixSurface, effect: RingtoneEffect, values: EffectValues = effect.defaults()) {
    private val renderer = effect.renderer(Grid(surface.size), values)
    private val buf = FloatArray(surface.channelCount)
    private var frame = 0

    fun next(features: AudioFeatures): IntArray {
        buf.fill(0f)
        renderer.render(frame, features, buf)
        frame = if (frame == Int.MAX_VALUE) 0 else frame + 1
        return buf.toRow(surface)
    }
}
