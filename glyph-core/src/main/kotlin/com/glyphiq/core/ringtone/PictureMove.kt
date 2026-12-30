package com.glyphiq.core.ringtone

import com.glyphiq.core.render.Spring
import com.glyphiq.core.ringtone.EffectParam.Companion.choice
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What a picture does on a beat, the same settings for every album-art and picture effect: which beat
 * is the shared Follow setting (kick, bass, vocals, hi-hats...), so any part of the music can enlarge it,
 * shake it, make it jump. [grow] is how much bigger Enlarge can make it. Moves the place a picture is read from, so it works under any effect.
 */
internal class PictureMove(v: EffectValues, private val compact: Boolean, private val grow: Double = 0.6) {
    private val kind = v.int(MOVE)
    private val by = v[BY].toDouble()
    private val spring = Spring(0.0, stiffness = 0.16, damping = 0.72)
    private var scale = 1.0
    private var ox = 0.0
    private var oy = 0.0
    private var ca = 1.0
    private var sa = 0.0

    /** Turns the picture itself by this much more (radians): for an effect whose picture spins. */
    var turned = 0.0

    fun step(m: MusicPulse) {
        spring.target = m.pulse.toDouble()
        val push = spring.step().coerceIn(-0.2, 1.15) * by
        scale = 1.0; ox = 0.0; oy = 0.0
        var tilt = 0.0
        // A shake dies away with the beat, about six times a second: fast, but still a movement to follow.
        val shake = sin(m.frame * 0.62) * m.pulse * by * 0.34
        when (kind) {
            ENLARGE -> scale = 1 + grow * push
            SHRINK -> scale = 1 - 0.45 * push
            SIDEWAYS -> ox = shake
            UP_DOWN -> oy = shake
            JUMP -> oy = -0.5 * push
            TILT -> tilt = 0.6 * push * (if (m.beats % 2 == 0) 1 else -1)
        }
        if (compact) {
            // Whole LEDs and clean poses: a small matrix can't show less.
            ox = (ox * 6).roundToInt() / 6.0; oy = (oy * 6).roundToInt() / 6.0
            scale = (scale * 3).roundToInt() / 3.0
        }
        var a = turned + tilt
        if (compact) a = (a / POSE).roundToInt() * POSE
        ca = cos(a); sa = sin(a)
    }

    /** Where the picture is read for the place ([u], [w]), -1..1 across the matrix. */
    fun u(u: Double, w: Double) = ((u - ox) * ca + (w - oy) * sa) / scale
    fun w(u: Double, w: Double) = (-(u - ox) * sa + (w - oy) * ca) / scale

    /** True while it stands as it is, so a small matrix can show its LEDs one to one. */
    val still get() = scale == 1.0 && ox == 0.0 && oy == 0.0 && abs(sa) < 1e-9 && ca > 0

    companion object {
        private const val ENLARGE = 1
        private const val SHRINK = 2
        private const val SIDEWAYS = 3
        private const val UP_DOWN = 4
        private const val JUMP = 5
        private const val TILT = 6
        private const val POSE = PI / 8
        private const val MOVE = "picMove"
        private const val BY = "picMoveBy"
        private val MOVES = listOf("Nothing", "Enlarge", "Shrink", "Shake sideways", "Shake up and down", "Jump", "Tilt")

        /** The two settings, starting with [default] (0 = Nothing). */
        fun params(default: Int = 0) = arrayOf(choice(MOVE, "On the beat, the picture does", MOVES, default), pct(BY, "How much", 0.6f).needing(MOVE))
    }
}
