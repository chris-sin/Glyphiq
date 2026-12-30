package com.glyphiq.core.ringtone

import com.glyphiq.core.device.MatrixSurface

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * What an effect follows in the music: the trigger for its hits and the root value of its motion.
 * Each has a frequency range for the beat detector and a shortest gap between two hits.
 */
enum class Follow(val label: String, val lowHz: Double, val highHz: Double, val minGapS: Double) {
    /** Kick drum hits, plus some snare: the beat most people tap along to. */
    BEAT("Beat", 30.0, 160.0, 0.22),
    BASS("Bass", 30.0, 250.0, 0.2),
    /** The whole mix: loudness. */
    ENERGY("Energy", 30.0, 16_000.0, 0.16),
    /** Vocals, guitars, keys, snare. */
    MIDS("Mids", 250.0, 4_000.0, 0.12),
    /** Hi-hats, cymbals, sparkle. */
    TREBLE("Treble", 4_000.0, 16_000.0, 0.09),
}

/** An effect's starting music settings: tuned per effect, changeable by the user. */
class SyncDefaults(
    val follow: Follow = Follow.ENERGY,
    val sensitivity: Float = 0.5f,
    /** How long a hit takes to fade, in ms ([MusicSync.FADE] range). */
    val fadeMs: Float = 200f,
)

/** An effect's starting look settings; [contrast] as the power curve it was tuned with ([BaseSettings.levelOfCurve]). */
class LookDefaults(val brightness: Float = 1f, val contrast: Float = 1f, val glow: Float = 0f)

/**
 * The music as an effect sees it, for one 60 Hz frame. Reused between frames: read it during
 * the frame, don't keep it.
 *
 * Everything is 0..1, already scaled by the user's sensitivity and smoothed by their fade time,
 * so effects draw straight from it. With "React to music" off, it is a calm built-in rhythm
 * instead (80 BPM metronome, slow breathing), so every effect still moves on its own.
 */
class MusicPulse internal constructor() {
    /** False when the user turned "React to music" off: the values are the built-in rhythm. */
    var reacting = true; internal set
    /** Frame number (60 per second) since the effect started. */
    var frame = 0; internal set
    /** The followed signal: the beat pulse for [Follow.BEAT], else the followed band's level. */
    var drive = 0f; internal set
    /** True on the frame a hit (beat, onset) of the followed signal is detected. */
    var hit = false; internal set
    /** 1 on a hit, then fading over the fade time. */
    var pulse = 0f; internal set
    /** Hits so far: lets effects cycle through things beat by beat. */
    var beats = 0; internal set
    var energy = 0f; internal set
    var bass = 0f; internal set
    var mids = 0f; internal set
    var treble = 0f; internal set
    /** Stereo balance, -1 left .. 1 right (0 for the live tap, which is mono). */
    var pan = 0f; internal set
    /** [AudioAnalysis.BANDS] bands, bass first, smoothed like the levels. */
    val bands = FloatArray(AudioAnalysis.BANDS)
    /** The fine spectrum ([FineSpectrum.BINS] bins) with the sensitivity applied, not smoothed or clamped. */
    var spectrum: FloatArray = FloatArray(FineSpectrum.BINS); internal set
    /** The sound itself ([AudioFeatures.wave]) with the sensitivity applied, about -1..1. */
    var wave: FloatArray = AudioFeatures.NO_WAVE; internal set
    /** Where the music is within its beat, 0..1 (0 = on the beat): a clock at the song's tempo, pulled onto the hits. */
    var phase = 0f; internal set
    /** Beats of that clock so far: `clock % 4` is the beat in the bar. */
    var clock = 0; internal set
    /** The clock's tempo in BPM (the song's when it has a steady beat, else 120). */
    var bpm = 120f; internal set
}

/**
 * Turns [AudioFeatures] into a [MusicPulse] with the user's music settings: the one place where
 * every effect's audio reaction is decided, so all effects sync the same way.
 *
 * - **Hits** come from an online onset detector: log-compressed spectral flux over the followed
 *   range (the onset function found most reliable across music styles by Bello et al. 2005 and
 *   Dixon 2006), against an adaptive threshold (running mean + k × mean deviation over about a
 *   second) and against the strongest recent flux (so the main hits win over weaker onsets in
 *   the same range), with a shortest gap so one drum hit is one hit. Sensitivity lowers both.
 *   For the beat and the bass, a [TempoTracker] finds the beat period: onsets on the beat grid
 *   (within a fifth of a beat of the last hit's multiples) count easily, onsets off it must be
 *   nearly the strongest (they may be a real change of rhythm).
 * - **Levels** are normalised against their own slowly falling peak (half-life 6 s), so quiet
 *   and loud songs both use the whole range, then gated so room noise stays dark.
 * - **Attack is instant** (one frame, under 17 ms): people notice light that lags sound from
 *   about 45 ms on (ITU-R BT.1359), so nothing here waits. **Fade** is the release time.
 *
 * Deterministic: the same features in the same order give the same pulses.
 */
class MusicSync(v: EffectValues) {
    private val react = v.flag(REACT.key)
    private val follow = Follow.entries[v[FOLLOW.key].toInt().coerceIn(0, Follow.entries.size - 1)]
    private val sensitivity = v[SENSITIVITY.key]
    /** 0.5× .. 2× level gain; 1× at the default. */
    private val gain = 2f.pow((sensitivity - 0.5f) * 2)
    /** Threshold in mean deviations above the mean: 2.6 at sensitivity 0 down to 0.6 at 1. */
    private val k = 2.6f - 2f * sensitivity
    /** A hit must also reach this fraction of the strongest recent flux: 0.8 .. 0.2, 0.5 by default. */
    private val relative = 0.8f - 0.6f * sensitivity
    private val release = fadeKeep(v[FADE.key]).toFloat()
    private val minGapFrames = (follow.minGapS * FPS).toInt()

    private val pulse = MusicPulse()

    // Bins of the followed range, plus the three level regions.
    private val followBins = FineSpectrum.binOf(follow.lowHz)..FineSpectrum.binOf(follow.highHz)
    private val snareBins = FineSpectrum.binOf(160.0)..FineSpectrum.binOf(2_500.0)
    private val beatBins = FineSpectrum.binOf(Follow.BEAT.lowHz)..FineSpectrum.binOf(Follow.BEAT.highHz)
    private val bassBins = FineSpectrum.binOf(30.0)..FineSpectrum.binOf(250.0)
    private val midBins = FineSpectrum.binOf(250.0)..FineSpectrum.binOf(4_000.0)
    private val trebleBins = FineSpectrum.binOf(4_000.0)..FineSpectrum.binOf(16_000.0)

    private val logSpec = FloatArray(FineSpectrum.BINS)
    private val prevLog = FloatArray(FineSpectrum.BINS)
    private var lastSpectrum: FloatArray? = null
    private var framesSinceUpdate = 0
    private var fluxMean = 0f
    private var fluxDev = 0f
    private var fluxPeak = 0f
    private var heldFlux = 0f
    /** Beat grid for the beat and bass: onsets on it count, off it they must be nearly the strongest. */
    private val tempo = if (follow == Follow.BEAT || follow == Follow.BASS) TempoTracker() else null
    private var sinceHit = Int.MAX_VALUE / 2
    private var levelPeak = 0f
    private val scaled = FloatArray(FineSpectrum.BINS)
    private val idleSpectrum = FloatArray(FineSpectrum.BINS)
    private val scaledWave = FloatArray(AudioFeatures.WAVE_SIZE)
    private val idleWave = FloatArray(AudioFeatures.WAVE_SIZE)
    /** Beat clock: always tracks the beat range, so every effect can move in time whatever it follows. */
    private val clockTempo = tempo ?: TempoTracker()
    private var clockPhase = 0.0
    private var beatFlux = 0f

    fun update(frame: Int, a: AudioFeatures): MusicPulse {
        pulse.frame = frame
        pulse.reacting = react
        if (!react) return idle(frame)
        sinceHit++

        // Hits: spectral flux, only when the spectrum is new (the live tap updates ~20 times a second).
        var hit = false
        val spec = a.spectrum
        framesSinceUpdate++
        if (spec !== lastSpectrum) {
            for (b in spec.indices) logSpec[b] = ln(1f + COMPRESSION * max(0f, spec[b]))
            if (lastSpectrum != null) {
                var flux = rise(followBins)
                if (follow == Follow.BEAT) flux += SNARE_WEIGHT * rise(snareBins)
                val alpha = 1 - exp(-framesSinceUpdate * DT / STATS_S).toFloat()
                val threshold = fluxMean + k * fluxDev + MIN_FLUX
                heldFlux = flux
                beatFlux = if (follow == Follow.BEAT) flux else rise(beatBins) + SNARE_WEIGHT * rise(snareBins)
                // Strongest recent flux (half-life 1 s). A sudden entrance (the first kick after a
                // quiet intro) can raise it only a little at a time, so it can't mask what follows.
                fluxPeak = max(fluxPeak * 0.5f.pow(framesSinceUpdate / FPS.toFloat()), min(flux, max(threshold * 3, fluxPeak * 2f)))
                val candidate = spec.maxIn(followBins) > AUDIBLE && flux > threshold && sinceHit >= minGapFrames
                val period = tempo?.period ?: 0.0
                hit = if (period > 0 && sinceHit < period * 4) {
                    val beats = sinceHit / period
                    val onGrid = abs(beats - Math.round(beats)) <= GRID_TOLERANCE
                    candidate && flux >= fluxPeak * (if (onGrid) relative * 0.6f else OFF_GRID)
                } else {
                    candidate && flux >= relative * fluxPeak
                }
                fluxDev += (abs(flux - fluxMean) - fluxDev) * alpha
                fluxMean += (flux - fluxMean) * alpha
            }
            logSpec.copyInto(prevLog)
            lastSpectrum = spec
            framesSinceUpdate = 0
        }
        tempo?.push(heldFlux)
        if (clockTempo !== tempo) clockTempo.push(beatFlux)
        if (hit) {
            sinceHit = 0
            pulse.beats++
        }
        pulse.hit = hit
        pulse.pulse = if (hit) 1f else pulse.pulse * release

        // Levels, each against its own falling peak, gated, then instant attack / faded release.
        levelPeak = max(max(a.level, SILENT_LEVEL), levelPeak * PEAK_FALL)
        pulse.energy = env(pulse.energy, level(a.level / levelPeak))
        pulse.bass = env(pulse.bass, level(spec.maxIn(bassBins)))
        pulse.mids = env(pulse.mids, level(spec.maxIn(midBins)))
        pulse.treble = env(pulse.treble, level(spec.maxIn(trebleBins)))
        for (b in pulse.bands.indices) pulse.bands[b] = env(pulse.bands[b], min(1f, a.bands[b] * gain))
        for (b in spec.indices) scaled[b] = spec[b] * gain
        pulse.spectrum = scaled
        val total = a.leftLevel + a.rightLevel
        pulse.pan = if (total > 0f) (a.rightLevel - a.leftLevel) / total else 0f
        for (i in scaledWave.indices) scaledWave[i] = a.wave[i] * gain
        pulse.wave = scaledWave
        val period = clockTempo.period.takeIf { it > 0 } ?: DEFAULT_PERIOD
        // The clock runs at the tempo; a beat or bass hit pulls it most of the way onto the beat.
        if (hit && (follow == Follow.BEAT || follow == Follow.BASS)) {
            val off = if (clockPhase > 0.5) clockPhase - 1 else clockPhase
            clockPhase -= off * CLOCK_PULL
        }
        tick(period)
        pulse.drive = when (follow) {
            Follow.BEAT -> pulse.pulse
            Follow.BASS -> pulse.bass
            Follow.ENERGY -> pulse.energy
            Follow.MIDS -> pulse.mids
            Follow.TREBLE -> pulse.treble
        }
        return pulse
    }

    /** "React to music" off: an 80 BPM metronome and slow breathing, the same whatever plays. */
    private fun idle(frame: Int): MusicPulse {
        val t = frame / FPS.toDouble()
        val hit = frame % IDLE_BEAT_FRAMES == 0
        if (hit) pulse.beats++
        pulse.hit = hit
        pulse.pulse = if (hit) 1f else pulse.pulse * release
        fun breath(phase: Double) = (0.55 + 0.2 * sin(2 * PI * t / 4 + phase)).toFloat()
        pulse.energy = breath(0.0)
        pulse.bass = breath(1.0)
        pulse.mids = breath(2.0)
        pulse.treble = breath(3.0)
        pulse.drive = if (follow == Follow.BEAT) pulse.pulse * 0.6f else pulse.energy
        for (b in pulse.bands.indices) pulse.bands[b] = (0.45 + 0.25 * sin(t * 0.9 - b * 0.5)).toFloat()
        for (b in idleSpectrum.indices) {
            idleSpectrum[b] = (0.45 + 0.3 * sin(t * 0.8 - b * 0.025) * sin(t * 0.23 + b * 0.011)).toFloat()
        }
        pulse.spectrum = idleSpectrum
        pulse.pan = (0.4 * sin(t * 0.5)).toFloat()
        for (i in idleWave.indices) {
            val s = t + i * AudioFeatures.WAVE_MS / 1000 / AudioFeatures.WAVE_SIZE
            idleWave[i] = (0.45 * pulse.pulse * sin(2 * PI * 70 * s) + 0.25 * sin(2 * PI * 220 * s + t)).toFloat()
        }
        pulse.wave = idleWave
        clockPhase = (frame % IDLE_BEAT_FRAMES).toDouble() / IDLE_BEAT_FRAMES
        pulse.phase = clockPhase.toFloat()
        pulse.clock = frame / IDLE_BEAT_FRAMES
        pulse.bpm = 60f * FPS / IDLE_BEAT_FRAMES
        return pulse
    }

    /** Advances the beat clock by one frame at [period] frames a beat. */
    private fun tick(period: Double) {
        clockPhase += 1 / period
        while (clockPhase >= 1) { clockPhase -= 1; pulse.clock++ }
        if (clockPhase < 0) clockPhase += 1
        pulse.phase = clockPhase.toFloat()
        pulse.bpm = (60.0 * FPS / period).toFloat()
    }

    /** Mean rise of the log spectrum over [bins] since the last update. */
    private fun rise(bins: IntRange): Float {
        var sum = 0f
        for (b in bins) {
            val d = logSpec[b] - prevLog[b]
            if (d > 0f) sum += d
        }
        return sum / (bins.last - bins.first + 1)
    }

    /** Sensitivity, then the noise gate, clamped to 0..1. */
    private fun level(x: Float) = ((x * gain - GATE) / (1 - GATE)).coerceIn(0f, 1f)

    private fun env(current: Float, target: Float) =
        if (target > current) current + (target - current) * ATTACK else target + (current - target) * release

    companion object {
        /** Log compression of the spectrum before the flux (Klapuri 1999; Böck et al. 2012). */
        private const val COMPRESSION = 20f
        /** How much snare-range flux adds to the kick range when following the beat. */
        private const val SNARE_WEIGHT = 0.4f
        /** Time constant of the flux mean and deviation: about a second of music. */
        private const val STATS_S = 0.9
        /** How far from the beat grid (in beats) an onset still counts as on the beat. */
        private const val GRID_TOLERANCE = 0.2
        /** An onset off the beat grid must reach this share of the strongest recent flux. */
        private const val OFF_GRID = 0.9f
        /** Smallest flux that can be a hit, so a near-still spectrum never fires. */
        private const val MIN_FLUX = 0.02f
        /** The followed range must be at least this loud (fine-spectrum units) for a hit. */
        private const val AUDIBLE = 0.05f
        /** Levels below this fraction of their peak are dark. */
        private const val GATE = 0.06f
        /** Per-frame attack: 70 % of the way in one frame. */
        private const val ATTACK = 0.7f
        /** Level peak half-life of 6 s. */
        private val PEAK_FALL = 0.5f.pow(1f / (6 * FPS))
        private const val SILENT_LEVEL = 0.003f
        /** The built-in rhythm with "React to music" off: 80 BPM. */
        private const val IDLE_BEAT_FRAMES = 45
        /** The beat clock's period until a tempo is found: 120 BPM. */
        private const val DEFAULT_PERIOD = 30.0
        /** How far a hit pulls the beat clock onto itself. */
        private const val CLOCK_PULL = 0.6

        val REACT = EffectParam.toggle("react", "React to music", true, ParamGroup.MUSIC)
        val FOLLOW = EffectParam.choice("follow", "Follow", Follow.entries.map { it.label }, 0, ParamGroup.MUSIC)
        val SENSITIVITY = pct("sensitivity", "Sensitivity", 0.5f, ParamGroup.MUSIC)
        val FADE = EffectParam("response", "Fade", 50f, 800f, 200f, step = 10f, group = ParamGroup.MUSIC, unit = " ms")
        val BRIGHTNESS = BaseSettings.BRIGHTNESS
        val CONTRAST = BaseSettings.CONTRAST
        val GLOW = EffectParam("glow", "Background glow", 0f, 0.3f, 0f, group = ParamGroup.LOOK, unit = "%")

        fun lookParams(d: LookDefaults) = listOf(
            BRIGHTNESS.copy(default = d.brightness),
            BaseSettings.contrast(BaseSettings.levelOfCurve(d.contrast)),
            GLOW.copy(default = d.glow),
        )

        fun syncParams(d: SyncDefaults) = listOf(
            REACT,
            FOLLOW.copy(default = d.follow.ordinal.toFloat()).needing(REACT.key, 0.5f),
            SENSITIVITY.copy(default = d.sensitivity).needing(REACT.key, 0.5f),
            FADE.copy(default = d.fadeMs).needing(REACT.key, 0.5f),
        )
    }
}

/** Per-frame share a fading value keeps, for a fade (release) of [ms]. */
internal fun fadeKeep(ms: Float): Double = exp(-1.0 / (ms / 1000.0 * FPS))

/** The shared look stage after every effect: Contrast (as a curve, [BaseSettings.curve]), background glow, Brightness, then the [FlashGuard]. */
internal class Look(v: EffectValues, grid: Grid, wholeFlash: Boolean = false) {
    private val brightness = v[MusicSync.BRIGHTNESS.key]
    private val gamma = BaseSettings.curve(v[MusicSync.CONTRAST.key])
    private val glow = v[MusicSync.GLOW.key]
    private val guard = FlashGuard(grid.n, wholeFlash)
    private val compact = grid.compact

    fun apply(out: FloatArray) {
        for (i in out.indices) {
            var x = out[i].coerceIn(0f, 1f)
            x = BaseSettings.shape(x, gamma)
            if (compact) x *= lit(x)
            out[i] = max(x, glow) * brightness
        }
        guard.apply(out)
    }

    /** On a small matrix the faintest light is only haze round the shapes: it goes dark (smoothly, so fades don't pop). */
    private fun lit(x: Float): Float = ((x - HAZE) / HAZE).coerceIn(0f, 1f)

    private companion object {
        const val HAZE = 0.1f
    }
}

/**
 * Keeps any frame sequence (0..1 per cell, n × n) from strobing. When the whole circle brightens
 * sharply (its mean rises by more than [FLASH_RISE] within 3 frames), that is a flash. Flashes are
 * kept at least [FLASH_GAP] frames apart (at most 3 a second, the general flash threshold of WCAG
 * 2.3.1); a flash that comes sooner is held back to just under the threshold. Used by every light
 * effect (through [Look]) and by video lights, so whatever the effect, settings or video, the
 * matrix can't strobe. Stateful: feed frames in order.
 *
 * After a flash's first frame the next two are held back too, which softens it; with [whole] they stay as bright (Strobe).
 */
class FlashGuard(n: Int, private val whole: Boolean = false) {
    private val surface = MatrixSurface(n)
    private val ledCount = surface.leds.size.coerceAtLeast(1)
    private val means = FloatArray(3)
    private var frames = 0
    private var sinceFlash = FLASH_GAP

    fun apply(out: FloatArray) {
        var sum = 0f
        for (i in out.indices) if (surface.isLed(i)) sum += out[i]
        var mean = sum / ledCount
        sinceFlash++
        if (frames >= 3) {
            val before = min(means[0], min(means[1], means[2]))
            // A touch under the limit, so a rise right at it can't round into a flash once sent.
            if (mean - before > FLASH_RISE * GUARD_MARGIN && !(whole && sinceFlash <= 3)) {
                if (sinceFlash < FLASH_GAP) {
                    val scale = (before + FLASH_RISE * GUARD_MARGIN * 0.95f) / mean
                    for (i in out.indices) out[i] *= scale
                    mean *= scale
                } else {
                    sinceFlash = 0
                }
            }
        }
        means[frames % 3] = mean
        frames++
    }

    companion object {
        /** A rise of the circle's mean brightness (0..1) counted as a flash. */
        const val FLASH_RISE = 0.2f
        /** 3 flashes a second at 60 fps. */
        const val FLASH_GAP = 20
        private const val GUARD_MARGIN = 0.95f
    }
}
