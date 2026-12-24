package com.glyphiq.core.render

import com.glyphiq.core.device.MatrixSurface
import com.glyphiq.core.ringtone.EffectParam
import com.glyphiq.core.ringtone.EffectValues
import com.glyphiq.core.ringtone.GlyphTrack
import com.glyphiq.core.ringtone.ParamGroup
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * How a light comes on (In) or goes off (Out), applied on top of any finished frame: every light
 * with a settings card shares these ("In and out"). Each works both ways: [Transitions.frame]
 * takes how much is shown (0 = nothing, 1 = all) and whether it is coming or going.
 * Saved as an index: only ever add at the end, never reorder or remove.
 */
enum class Transition(val label: String, internal val moves: Boolean = false) {
    NONE("None"),
    FADE("Fade"),
    /** Two gentle blinks (they take at least 1 s). */
    BLINK("Blink"),
    /** Each LED stutters on (or off) on its own, like a neon tube. */
    FLICKER("Flicker"),
    /** Twinkles run over the circle as the picture settles in (or breaks up). */
    SPARKLE("Sparkle"),
    /** A circle opens from the middle, or closes into it. */
    IRIS("Iris"),
    /** A bright ring runs out from the middle, the picture behind it (or a hole). */
    RIPPLE("Ripple"),
    /** From the top down. */
    WIPE("Wipe"),
    /** Out from the middle line to the sides, or back in. */
    SPLIT("Split"),
    /** Rows in random order. */
    BARS("Bars"),
    /** A hand sweeps round clockwise. */
    CLOCK("Clock"),
    /** Grows out of the middle, or shrinks back into it. */
    POP("Pop", moves = true),
    /** Falls in from above and bounces, or drops away. */
    DROP("Drop", moves = true),
    /** Slides in from the left, out to the right. */
    SLIDE("Slide", moves = true),
    /** An old TV: a dot opens into a line, then the picture; off the other way. */
    TV("TV", moves = true),
    /** Rows jump sideways and settle. */
    GLITCH("Glitch", moves = true),
    /** Columns rain down into place, or melt away down. */
    MELT("Melt", moves = true),
}

/**
 * The In and out settings ([params]) and the stage that applies them to a frame. Times are in
 * seconds. Every light keeps its own defaults (a moment light fades, a ringtone starts as it is).
 */
object Transitions {
    const val IN = "intro"
    const val IN_TIME = "intro_s"
    const val OUT = "outro"
    const val OUT_TIME = "outro_s"

    private val labels = Transition.entries.map { it.label }

    fun params(inDefault: Transition = Transition.NONE, inS: Float = 0.4f, outDefault: Transition = Transition.NONE, outS: Float = 0.6f) = listOf(
        EffectParam.choice(IN, "In", labels, inDefault.ordinal, ParamGroup.TRANSITION),
        EffectParam(IN_TIME, "In time", 0.15f, 2f, inS, 0.05f, group = ParamGroup.TRANSITION, unit = " s").needing(IN),
        EffectParam.choice(OUT, "Out", labels, outDefault.ordinal, ParamGroup.TRANSITION),
        EffectParam(OUT_TIME, "Out time", 0.15f, 2f, outS, 0.05f, group = ParamGroup.TRANSITION, unit = " s").needing(OUT),
    )

    /**
     * What [values] ask for, else what [defaults] (a light's own [params]) say; with neither, none
     * ([Transition.NONE], instant).
     */
    class Spec(private val values: EffectValues?, private val defaults: List<EffectParam> = emptyList()) {
        private fun read(key: String): Float? = values?.getOrNull(key) ?: defaults.firstOrNull { it.key == key }?.default
        val enter: Transition = pick(read(IN))
        val leave: Transition = pick(read(OUT))
        val inMs: Long = ms(enter, read(IN_TIME))
        val outMs: Long = ms(leave, read(OUT_TIME))

        private fun pick(v: Float?) = Transition.entries.getOrElse(v?.toInt() ?: 0) { Transition.NONE }
        private fun ms(t: Transition, s: Float?): Long = if (t == Transition.NONE) 0L else maxOf(minMs(t), ((s ?: 0.4f) * 1000).toLong())

        /**
         * Applies In ([sinceStart] ms after the light started) and Out ([untilEnd] ms before it
         * ends, null = not ending) to [px] (a frame on [surface], values 0..[max]), with [gain] (a
         * brightness) in the same rounding.
         */
        fun apply(px: IntArray, surface: MatrixSurface, max: Int, sinceStart: Long, untilEnd: Long?, gain: Double = 1.0) {
            // On a compact matrix each LED is a bigger share of the whole, so the shortest ramps are doubled to stay calm.
            val inMs = if (surface.compact && inMs > 0) maxOf(inMs, 2 * minMs(enter)) else inMs
            val outMs = if (surface.compact && outMs > 0) maxOf(outMs, 2 * minMs(leave)) else outMs
            val a = if (inMs > 0 && sinceStart < inMs) (sinceStart.toDouble() / inMs).coerceIn(0.0, 1.0) else 1.0
            val b = if (untilEnd != null && outMs > 0) (untilEnd.toDouble() / outMs).coerceIn(0.0, 1.0) else if (untilEnd != null && untilEnd <= 0) 0.0 else 1.0
            when {
                a < 1 && b < 1 -> {
                    frame(px, surface, max, enter, a, entering = true, gain, inMs)
                    frame(px, surface, max, leave, b, entering = false, ms = outMs)
                }
                a < 1 -> frame(px, surface, max, enter, a, entering = true, gain, inMs)
                b < 1 -> frame(px, surface, max, leave, b, entering = false, gain, outMs)
                gain < 1 -> for (i in px.indices) px[i] = (px[i] * gain).roundToInt()
            }
        }
    }

    /**
     * A ringtone's rows (60 a second, 0..[GlyphTrack.MAX_VALUE]) with In at their start and Out
     * at their end, so a looping ringtone comes on and goes off each time round.
     */
    fun Spec.track(rows: List<IntArray>, surface: MatrixSurface) {
        val last = rows.size - 1
        if (inMs == 0L && outMs == 0L) return
        rows.forEachIndexed { r, row ->
            apply(row, surface, GlyphTrack.MAX_VALUE, (r * GlyphTrack.FRAME_MS).toLong(), ((last - r) * GlyphTrack.FRAME_MS).toLong())
        }
    }

    /**
     * The shortest a transition may take, whatever is set, so no light comes on faster than a calm
     * fade (`assertCalm`): two gentle blinks need 1 s.
     */
    fun minMs(t: Transition): Long = when (t) {
        Transition.NONE -> 0L
        Transition.FADE -> 150L
        Transition.BLINK -> 1000L
        else -> 400L
    }

    /**
     * Shows [shown] (0..1) of [px] through [t], coming in ([entering]) or going out, scaled by
     * [gain]. It takes [ms] in all: each LED a shape reveals comes on over at least [LED_MS], as
     * gently as the softest fade, however quickly the shape moves.
     */
    fun frame(px: IntArray, surface: MatrixSurface, max: Int, t: Transition, shown: Double, entering: Boolean, gain: Double = 1.0, ms: Long = 400) {
        val p = shown.coerceIn(0.0, 1.0)
        val edge = maxOf(0.1, LED_MS / ms.coerceAtLeast(1).toDouble())
        fun reveal(key: Double) = ((p * (1 + edge) - key) / edge).coerceIn(0.0, 1.0)
        val n = surface.size
        val c = (n - 1) / 2.0
        val r = n / 2.0
        val src = px.copyOf()
        val bright = max * 0.9 * gain
        val front = if (surface.compact) bright * 0.6 else bright // a ring is a bigger share of a small matrix
        fun at(x: Int, y: Int) = if (x in 0 until n && y in 0 until n) src[y * n + x] else 0
        for (y in 0 until n) for (x in 0 until n) {
            val i = y * n + x
            if (!surface.isLed(i)) continue
            val d = hypot(x - c, y - c) / r
            var v = src[i].toDouble()
            var m = 1.0
            when (t) {
                Transition.NONE -> m = if (p > 0) 1.0 else 0.0
                Transition.FADE -> m = p
                Transition.BLINK -> m = blink(p)
                Transition.FLICKER -> m = flicker(p, hash01(x, y, 0x3141) * 0.7)
                Transition.SPARKLE -> {
                    val ramp = maxOf(0.2, edge)
                    val lead = p - hash01(x, y, 0x2718) * (1 - ramp)
                    m = (lead / ramp).coerceIn(0.0, 1.0)
                    if (lead > 0 && lead < 0.1 && hash01(y, x, 0x1618) > 0.55) v = maxOf(v, bright / gain)
                }
                Transition.IRIS -> m = reveal(d)
                Transition.RIPPLE -> {
                    val key = if (entering) d else 1 - d
                    m = reveal(key)
                    // The front: a bright ring where the picture begins.
                    if (p in 0.01..0.99 && abs(key - p * (1 + edge) + edge / 2) < 0.07) v = maxOf(v, front / gain * minOf(1.0, p / edge)).also { m = 1.0 }
                }
                Transition.WIPE -> m = reveal(if (entering) y / (n - 1.0) else 1 - y / (n - 1.0))
                Transition.SPLIT -> m = reveal(abs(x - c) / r)
                Transition.BARS -> m = reveal(hash01(y, 7, 0x0b1a))
                Transition.CLOCK -> {
                    val turns = (atan2(x - c, -(y - c)) / (2 * PI)).let { if (it < 0) it + 1 else it }
                    m = reveal(if (entering) turns else 1 - turns)
                }
                Transition.POP -> {
                    // No overshoot: a picture at the edge would leave the circle and snap back.
                    val s = easeOut(p)
                    v = if (s < 0.05) 0.0 else at((c + (x - c) / s).roundToInt(), (c + (y - c) / s).roundToInt()).toDouble()
                }
                Transition.DROP -> {
                    // No bounce on a small matrix: landing twice in a few frames would flash.
                    val off = if (entering) -(1 - if (surface.compact) easeOut(p) else bounceOut(p)) * n else (1 - p).pow(2) * n
                    v = at(x, (y - off).roundToInt()).toDouble()
                }
                Transition.SLIDE -> {
                    val off = if (entering) -(1 - easeOut(p)) * n else (1 - p).pow(2) * n
                    v = at((x - off).roundToInt(), y).toDouble()
                }
                Transition.TV -> {
                    val line = (p / 0.35).coerceIn(0.0, 1.0)
                    val open = smooth((p - 0.35) / 0.65)
                    v = when {
                        p <= 0 -> 0.0
                        open <= 0.04 -> if (y == c.roundToInt() && abs(x - c) <= line * r) bright / gain else 0.0
                        abs(y - c) > open * r + 0.5 -> 0.0
                        else -> at(x, (c + (y - c) / open).roundToInt()).toDouble()
                    }
                }
                Transition.GLITCH -> {
                    val step = (p * 12).toInt()
                    val amp = (1 - p) * 7
                    val shift = ((hash01(y, step, 0x6e1) - 0.5) * 2 * amp).roundToInt()
                    v = at(x - shift, y).toDouble()
                    m = reveal(hash01(y, step, 0x9e2) * 0.75)
                }
                Transition.MELT -> {
                    val q = ((p - hash01(x, 3, 0x7a1) * 0.5) / 0.5).coerceIn(0.0, 1.0)
                    val off = (1 - q).pow(2) * n * (if (entering) -1 else 1)
                    v = if (q <= 0) 0.0 else at(x, (y - off).roundToInt()).toDouble()
                }
            }
            // What moves also fades with the motion, so a picture never lands all at once.
            if (t.moves) m *= p
            px[i] = (v * m * gain).roundToInt().coerceIn(0, max)
        }
    }

    /** [key]'s value as it plays: a time is never under its transition's shortest ([minMs]). */
    fun shown(key: String, values: EffectValues): Float {
        val t = when (key) { IN_TIME -> values.getOrNull(IN); OUT_TIME -> values.getOrNull(OUT); else -> null }
        val v = values[key]
        return if (t == null) v else maxOf(v, minMs(Transition.entries.getOrElse(t.toInt()) { Transition.NONE }) / 1000f)
    }

    /** Settings with nothing to set: a time whose transition is None. */
    fun unused(values: EffectValues): Set<String> = buildSet {
        if (values.getOrNull(IN)?.toInt() == 0) add(IN_TIME)
        if (values.getOrNull(OUT)?.toInt() == 0) add(OUT_TIME)
    }

    /**
     * In and out of a light that runs until it's stopped (the Music visualizer, Live animation),
     * on rows of 0..[max]: [enter] when it starts, [leave] when it stops, then it is [done] once
     * Out has played. Times are the caller's own clock, in ms.
     */
    class Run(private val spec: Spec, private val surface: MatrixSurface, private val max: Int = GlyphTrack.MAX_VALUE) {
        private var startAt = 0L
        private var endAt: Long? = null

        val active: Boolean get() = spec.inMs > 0 || spec.outMs > 0
        val outMs: Long get() = spec.outMs

        fun enter(ms: Long) {
            startAt = ms
            endAt = null
        }

        fun leave(ms: Long) {
            if (endAt == null) endAt = ms
        }

        fun done(ms: Long): Boolean = endAt?.let { ms - it >= spec.outMs } ?: false

        fun apply(row: IntArray, ms: Long) {
            if (active) spec.apply(row, surface, max, ms - startAt, endAt?.let { it + spec.outMs - ms })
        }
    }

    /** The shortest time one LED takes to come on in a shape's reveal. */
    private const val LED_MS = 150.0

    /**
     * Off, on, off, on: two blinks 60 % of the time apart. Each comes on over 19 % of it (190 ms at
     * the shortest, 1 s), as gently as the softest fade, so even calm lights can blink.
     */
    private fun blink(p: Double): Double = when {
        p < 0.19 -> p / 0.19
        p < 0.35 -> 1.0
        p < 0.5 -> (0.5 - p) / 0.15
        p < 0.6 -> 0.0
        p < 0.79 -> (p - 0.6) / 0.19
        else -> 1.0
    }

    /** One LED starting at [start]: on, a quick drop, then on for good. */
    private fun flicker(p: Double, start: Double): Double {
        val q = (p - start) / 0.3
        return when {
            q <= 0 -> 0.0
            q < 0.3 -> 1.0
            q < 0.5 -> 0.0
            else -> 1.0
        }
    }

    private fun bounceOut(p: Double): Double = when {
        p < 1 / 2.75 -> 7.5625 * p * p
        p < 2 / 2.75 -> (p - 1.5 / 2.75).let { 7.5625 * it * it + 0.75 }
        p < 2.5 / 2.75 -> (p - 2.25 / 2.75).let { 7.5625 * it * it + 0.9375 }
        else -> (p - 2.625 / 2.75).let { 7.5625 * it * it + 0.984375 }
    }
}

/** Applies [spec] to this canvas's frame (0..255), as [Transitions.Spec.apply]. */
internal fun MatrixCanvas.transition(spec: Transitions.Spec, sinceStart: Long, untilEnd: Long?, gain: Double = 1.0) =
    spec.apply(raw, surface, com.glyphiq.core.device.DeviceProfile.MAX_BRIGHTNESS, sinceStart, untilEnd, gain)
