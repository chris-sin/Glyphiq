package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.ball
import com.glyphiq.core.render.mid
import com.glyphiq.core.ringtone.DanceKit.Vigour
import com.glyphiq.core.ringtone.DanceKit.movesSetting
import com.glyphiq.core.ringtone.DanceKit.picked
import com.glyphiq.core.ringtone.DanceKit.stamp
import com.glyphiq.core.ringtone.EffectCategory.DANCE
import com.glyphiq.core.ringtone.Festive.MID
import com.glyphiq.core.ringtone.Festive.beat
import com.glyphiq.core.ringtone.Festive.festive
import com.glyphiq.core.ringtone.Festive.t
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** Characters that dance to the music. The stickman's steps are everyday and traditional ones ([DanceMoves]). */
internal object DanceEffects {
    /** The stickman on the Phone (3). */
    val STICKMAN = Build(thigh = 3.8, shin = 3.8, torso = 5.0, upperArm = 3.3, foreArm = 3.3, shoulder = 1.2, hips = 0.6, neck = 3.4)
    const val FLOOR = 21.0

    private val STICKMAN_MOVES = DanceSmall.moves.keys.toList()

    private val stickman = festive(
        "dance-stickman", "Dancing stickman", "A stickman who really dances: nine moves, every step landing on the beat",
        DANCE, movesSetting(STICKMAN_MOVES), pct("size", "Size of the moves", 0.8f),
    ) { g, v ->
        val moves = picked(v, STICKMAN_MOVES)
        val vigour = Vigour(v)
        val dancer = Dancer(STICKMAN, moves, FLOOR, g.c);
        { m ->
            canvas {
                val b = beat(m, 0.5)
                val size = vigour.of(m)
                if (g.compact) {
                    small(moves, m, size, b)
                    stamp(v, m)
                } else stickman(dancer.at(m.t, size), b)
            }
        }
    }

    /** The hand-drawn dancer of a small matrix. Its poses change on the half beats; small moves leave out the ones between. */
    private fun MatrixCanvas.small(moves: List<Move>, m: MusicPulse, size: Double, b: Int) {
        // A pose is shown a little before its half beat, so it stands there on it.
        val half = floor(m.t * 2 + 0.12).toInt()
        val phrase = half / Move.PHRASE
        val step = DanceSmall.moves.getValue(moves[phrase % moves.size])[(if (size < 0.35) half / 2 * 2 else half) % Move.PHRASE]
        val flip = (phrase / moves.size) % 2 == 1
        val rows = DanceSmall.poses.getValue(step.pose)
        rows.forEachIndexed { y, row -> for (x in row.indices) if (row[if (flip) 12 - x else x] == '#') light(x + if (flip) -step.dx else step.dx, y, b) }
    }

    /** A stickman: a round head, one-LED limbs, the far arm and leg dimmer when it stands side on. [mirrored]: on the other side of the matrix. */
    fun MatrixCanvas.stickman(j: Joints, b: Int, mirrored: Boolean = false) {
        fun x(a: Joint) = j.x(a).roundToInt().let { if (mirrored) 2 * mid - it else it }
        fun bone(a: Joint, c: Joint, v: Int = b) = line(x(a), j.y(a).roundToInt(), x(c), j.y(c).roundToInt(), v)
        val sideOn = abs(j.x(Joint.SHOULDER_R) - j.x(Joint.SHOULDER_L)) < 0.8
        val far = if (sideOn && j.facing > 0.9) MID else b
        bone(Joint.HIP_L, Joint.KNEE_L, far); bone(Joint.KNEE_L, Joint.FOOT_L, far)
        bone(Joint.SHOULDER_L, Joint.ELBOW_L, far); bone(Joint.ELBOW_L, Joint.HAND_L, far)
        bone(Joint.HIP_R, Joint.KNEE_R); bone(Joint.KNEE_R, Joint.FOOT_R)
        bone(Joint.SHOULDER_R, Joint.ELBOW_R); bone(Joint.ELBOW_R, Joint.HAND_R)
        bone(Joint.SHOULDER_L, Joint.SHOULDER_R)
        bone(Joint.HEAD, Joint.CHEST); bone(Joint.CHEST, Joint.HIP); bone(Joint.HIP_L, Joint.HIP_R)
        ball(5, b, x(Joint.HEAD), j.y(Joint.HEAD).roundToInt())
    }

    val all: List<RingtoneEffect> = listOf(stickman, DancePair.effect)
}
