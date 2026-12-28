package com.glyphiq.core.ringtone

import com.glyphiq.core.render.wrap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Which way an effect turns as it is designed, so the shared Spin setting knows what to do ([Spin]). */
enum class Turn {
    /** Stands still: Spin turns the finished picture. */
    STILL,

    /** Turns by itself: Spin the other way mirrors the picture, so what leads keeps leading; either way it speeds up. */
    CLOCKWISE, ANTICLOCKWISE,

    /** Reads the Spin setting itself (a record). */
    ITSELF,

    /** Looks the same however it is turned, or must stay upright to be read: no Spin setting. */
    NEVER,
}

/**
 * The Spin setting every effect has: -1 = anticlockwise, 0 = as designed, 1 = clockwise. Effects
 * with a `spin` of their own keep it (same scale, their design's speed as the default); for all others
 * this is the last drawing step, before the shared [Look]. At 0 it is left out, so nothing changes.
 */
internal class Spin private constructor(private val grid: Grid, private val spin: Float, private val turn: Turn) {
    private val n = grid.n
    private val from = FloatArray(n * n)
    private var angle = 0.0
    private var kick = 0.0

    fun apply(m: MusicPulse, out: FloatArray) {
        if (turn != Turn.STILL) {
            // It already turns, faster by [rate]; the other way round is its mirror image.
            if ((turn == Turn.CLOCKWISE) != (spin > 0)) for (y in 0 until n) for (x in 0 until n / 2) {
                val a = y * n + x
                val b = y * n + n - 1 - x
                val v = out[a]; out[a] = out[b]; out[b] = v
            }
            return
        }
        kick = kick * 0.9 + if (m.hit) KICK else 0.0
        angle = wrap(angle + spin * (SLOW + FAST * m.energy + kick))
        // A small matrix stops at clean poses, as its own drawings do.
        val a = if (grid.compact) floor(angle / POSE + 0.5) * POSE else angle
        out.copyInto(from)
        val c = cos(a); val s = sin(a)
        for (y in 0 until n) for (x in 0 until n) {
            var sum = 0f
            var top = 0f
            for (sy in SUB) for (sx in SUB) {
                val dx = x + sx - grid.c; val dy = y + sy - grid.c
                val v = at(grid.c + dx * c + dy * s, grid.c - dx * s + dy * c)
                sum += v
                top = max(top, v)
            }
            // Thin lines lose light where they fall between LEDs: firm them up again.
            out[y * n + x] = min(top, sum / (SUB.size * SUB.size) * FIRM)
        }
    }

    private fun at(x: Double, y: Double): Float {
        val ix = floor(x + 0.5).toInt(); val iy = floor(y + 0.5).toInt()
        return if (ix in 0 until n && iy in 0 until n) from[iy * n + ix] else 0f
    }

    companion object {
        const val KEY = "spin"
        val PARAM = EffectParam(KEY, "Spin", -1f, 1f, 0f)

        /** Radians a frame at full spin: a turn in about 14 s when quiet, 5 s when loud, and a nudge on each hit. */
        private const val SLOW = 0.0075
        private const val FAST = 0.014
        private const val KICK = 0.012
        private const val POSE = PI / 8
        private const val FIRM = 1.35f
        private val SUB = doubleArrayOf(-1.0 / 3, 0.0, 1.0 / 3)

        /** The stage for [effect] with [v], or null when there is nothing to do. */
        fun of(effect: RingtoneEffect, grid: Grid, v: EffectValues): Spin? {
            val spin = v.getOrNull(KEY) ?: return null
            return if (spin == 0f || !effect.sharedSpin || effect.turn == Turn.ITSELF) null else Spin(grid, spin, effect.turn)
        }
    }
}

/** -1 when the Spin setting turns anticlockwise, else 1: what a drawing with a leading side mirrors by. */
internal val EffectValues.way: Int get() = if ((getOrNull(Spin.KEY) ?: 0f) < 0) -1 else 1

/** How much faster a turning effect goes for its Spin setting, whichever way: 1 (as designed) to 2. */
internal val EffectValues.spinRate: Double get() = 1.0 + abs(getOrNull(Spin.KEY) ?: 0f)
