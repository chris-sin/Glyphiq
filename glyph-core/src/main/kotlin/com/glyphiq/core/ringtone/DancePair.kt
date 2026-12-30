package com.glyphiq.core.ringtone

import com.glyphiq.core.render.MatrixCanvas
import com.glyphiq.core.render.art
import com.glyphiq.core.render.mid
import com.glyphiq.core.ringtone.DanceEffects.stickman
import com.glyphiq.core.ringtone.DanceKit.Vigour
import com.glyphiq.core.ringtone.DanceKit.movesSetting
import com.glyphiq.core.ringtone.EffectCategory.DANCE
import com.glyphiq.core.ringtone.EffectParam.Companion.toggle
import com.glyphiq.core.ringtone.Festive.beat
import com.glyphiq.core.ringtone.Festive.festive
import com.glyphiq.core.ringtone.Festive.lv
import com.glyphiq.core.ringtone.Festive.t
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A move for two. Everything is written for the left dancer, whose right arm is the one next to its
 * partner; the other one dances it in a mirror. [turns]: it takes the second half of the move first, so
 * that they swap parts. [hands]: per half beat, how high the joined hands are over the floor, in leg
 * lengths, or null when they let go. [small]: the poses of a small matrix ([DancePair.poses]).
 */
internal class PairMove(val label: String, val turns: Boolean, val hands: List<Double?>, keys: List<Key>, val small: List<String>) {
    val left = Move(label, false, keys)
    val right = if (turns) Move(label, false, keys.drop(Move.PHRASE / 2) + keys.take(Move.PHRASE / 2)) else left

    init { require(hands.size == Move.PHRASE && small.size == Move.PHRASE) { label } }
}

/** Two plain stick figures dancing with each other: in the mirror, hand in hand, one turning under the other's arm. */
internal object DancePair {
    val BUILD = Build(thigh = 3.4, shin = 3.4, torso = 4.5, upperArm = 3.0, foreArm = 3.0, shoulder = 1.1, hips = 0.6, neck = 4.0)
    /** Where the left one stands on the Phone (3), and the last LED it reaches while their hands are apart. */
    private const val STAND = 6.0
    private const val OWN_SIDE = 10.6

    private fun arm(upper: Number, fore: Number = upper) = Arm(upper.toDouble(), fore.toDouble())
    private fun <T> twice(vararg x: T) = x.toList() + x.toList()

    /** A pose on the feet, the knees bent a little towards us rather than bowed. */
    private fun stand(
        left: Arm, right: Arm, hip: Double = 0.0, dip: Double = 0.04, lean: Double = 0.0, head: Double = 0.0,
        leftX: Double = -0.28, leftUp: Double = 0.0, rightX: Double = 0.28, rightUp: Double = 0.0, kneeL: Double = -0.4, kneeR: Double = 0.4, yaw: Double = 0.0,
    ) = Key(left, right, hip, dip, lean, head, leftX, leftUp, rightX, rightUp, kneeL = kneeL, kneeR = kneeR, yaw = yaw)

    private val DOWN = arm(36, 24)
    private val LOOSE = arm(38, 28)
    private val UP = arm(76, 172)
    private const val LOW = 1.15
    private const val HIGH = 2.25

    /** Arms swing down on one beat and up into each other's hand on the next. */
    private val HIGH_FIVE = PairMove("High five", false, twice(null, null, HIGH, null), twice(
        stand(DOWN, DOWN, dip = 0.2, leftX = -0.28, rightX = 0.28),
        stand(arm(60, 90), arm(70, 120), hip = 0.1, dip = 0.03, leftX = -0.28, rightX = 0.28),
        stand(arm(75, 110), arm(120, 150), hip = 0.06, dip = 0.04, lean = 5.0, leftX = -0.4, leftUp = 0.35, rightX = 0.28, kneeL = -1.0),
        stand(arm(60, 90), arm(70, 120), hip = 0.1, dip = 0.03, leftX = -0.28, rightX = 0.28),
    ), twice("down", "open", "five", "open").let { it.take(6) + "fivekick" + it.last() })

    /** Hand in hand they lean apart on one beat and swing back in on the next. */
    private val SWING_OUT = PairMove("Hand in hand", false, List(8) { if (it % 4 == 0) 1.4 else LOW }, twice(
        stand(arm(25, 10), arm(70), hip = -0.04, dip = 0.2, lean = -9.0, head = -10.0, leftX = -0.25, rightX = 0.3),
        stand(arm(45, 40), arm(40), hip = 0.05, dip = 0.05, leftX = -0.25, rightX = 0.3),
        stand(UP, arm(30), hip = 0.22, dip = 0.12, lean = 6.0, leftX = -0.25, leftUp = 0.12, rightX = 0.3),
        stand(arm(45, 40), arm(40), hip = 0.05, dip = 0.05, leftX = -0.25, rightX = 0.3),
    ), twice("away", "step", "hold", "step"))

    /** Hand in hand: a leg kicked out to the side, then the other knee up. */
    private val KICKS = PairMove("High kicks", false, List(8) { LOW }, twice(
        stand(UP, arm(40), hip = 0.14, dip = 0.03, lean = 3.0, leftX = -0.6, leftUp = 0.6, kneeL = 0.0, rightX = 0.12),
        stand(LOOSE, arm(40), dip = 0.12, leftX = -0.2, rightX = 0.3),
        stand(arm(60, 20), arm(40), hip = -0.08, dip = 0.03, leftX = -0.12, rightX = 0.42, rightUp = 0.45, kneeR = 0.0),
        stand(LOOSE, arm(40), dip = 0.12, leftX = -0.2, rightX = 0.3),
    ), twice("kick", "dip", "hold", "dip"))

    /** One turns under the joined hands while the other sways, then they swap. */
    private val TWIRL = PairMove("Twirl", true, List(8) { HIGH }, listOf(
        stand(arm(70, 110), arm(130), hip = 0.12, dip = 0.2, leftX = -0.35, rightX = 0.3),
        stand(arm(60, 80), arm(130), hip = 0.2, dip = 0.05, leftX = -0.35, rightX = 0.3),
        stand(UP, arm(130), hip = 0.25, dip = 0.2, leftX = -0.35, rightX = 0.3),
        stand(arm(40, 20), arm(130), hip = 0.25, dip = 0.05, leftX = -0.1, rightX = 0.3, leftUp = 0.1),
        stand(arm(25, -40), arm(130), hip = 0.25, dip = 0.03, leftX = 0.1, rightX = 0.3, yaw = 90.0),
        stand(arm(12, -30), arm(130), hip = 0.25, dip = 0.03, leftX = 0.1, rightX = 0.3, yaw = 180.0),
        stand(arm(25, -40), arm(130), hip = 0.25, dip = 0.03, leftX = 0.1, rightX = 0.3, yaw = 270.0),
        stand(arm(90, 110), arm(130), hip = 0.2, dip = 0.05, leftX = -0.35, rightX = 0.3, yaw = 360.0),
    ), listOf("five", "fivekick", "five", "fivekick", "turn1", "turn2", "turn1", "five"))

    /** Low in the knees, towards each other and away. */
    private val TWIST = PairMove("Twist", false, List(8) { null }, twice(twist(1.0, 0.24), twist(0.0, 0.1), twist(-1.0, 0.24), twist(0.0, 0.1)), twice("twist", "low", "twist<", "low"))

    private fun twist(way: Double, dip: Double) = Key(
        arm(35 + 35 * way, 95 + 25 * way), arm(25 - 25 * way, 80 - 30 * way), hip = 0.12 * way, dip = dip, lean = -8 * way, head = -5 * way,
        kneeL = 0.7 * way, kneeR = 0.7 * way, leftX = -0.28, rightX = 0.28,
    )

    /** Arms high, shoulders pumping, the outer knee hopped up on every beat. */
    private val BHANGRA = PairMove("Bhangra", false, List(8) { null }, List(4) {
        listOf(
            Key(arm(105, 176), arm(105, 176), hip = 0.14, dip = 0.02, lean = -4.0, leftX = -0.32, leftUp = 0.5, rightX = 0.15, jump = 0.03),
            Key(arm(85, 160), arm(80, 165), hip = 0.08, dip = 0.26, leftX = -0.3, rightX = 0.25),
        )
    }.flatten(), List(4) { listOf("hop", "hopdown") }.flatten())

    val moves = listOf(HIGH_FIVE, SWING_OUT, KICKS, TWIRL, TWIST, BHANGRA)

    val effect = festive(
        "dance-pair", "Dancing pair", "Two stick figures dancing with each other: high fives, hand in hand, a twirl under the arm",
        DANCE, movesSetting(moves.map { it.left }), pct("size", "Size of the moves", 0.8f), toggle("canon", "One after the other", false),
    ) { g, v ->
        val picked = v.int("moves").let { if (it == 0) moves else listOf(moves[it - 1]) }
        val late = if (v.flag("canon")) 1.0 else 0.0
        val vigour = Vigour(v)
        val couple = Couple(picked, late);
        { m ->
            canvas {
                val b = beat(m, 0.5)
                val size = vigour.of(m)
                if (g.compact) {
                    small(picked, m, size, late, b)
                    // Big moves stamp: a spark between them as their feet land.
                    if (m.phase < 0.4f) light(mid, 11, lv(((v["size"] - 0.85) / 0.15).coerceIn(0.0, 1.0) * m.pulse))
                } else {
                    couple.at(m.t, size)
                    stickman(couple.left, b)
                    stickman(couple.right, b, mirrored = true)
                }
            }
        }
    }

    /** The two on the Phone (3), the right one [late] beats behind: [left] and [right] are both seen as the left one. Hands only meet when they dance together. */
    class Couple(private val moves: List<PairMove>, private val late: Double) {
        private val one = Dancer(BUILD, moves.map { it.left }, DanceEffects.FLOOR, STAND, mirrors = false)
        private val two = Dancer(BUILD, moves.map { it.right }, DanceEffects.FLOOR, STAND, mirrors = false)
        val left get() = one.joints
        val right get() = two.joints

        /** Whether they hold hands, or are about to or just did, at beat [t]. */
        fun holding(t: Double) = late == 0.0 && (hands(floor(t * 2).toInt()) != null || hands(floor(t * 2).toInt() + 1) != null)

        fun at(t: Double, size: Double) {
            reach(one, t, size); reach(two, (t - late).coerceAtLeast(0.0), size)
        }

        private fun hands(half: Int) = moves[half / Move.PHRASE % moves.size].hands[half % Move.PHRASE]

        /** Poses [d], then takes its inner hand to the joined ones: as far as they are holding, the arm bent as it needs. */
        private fun reach(d: Dancer, t: Double, size: Double) {
            val j = d.at(t, size)
            val half = floor(t * 2).toInt()
            val e = d.eased(t)
            val a = hands(half); val b = hands(half + 1)
            val held = (if (a != null) 1 - e else 0.0) + if (b != null) e else 0.0
            val high = (a ?: b ?: 0.0) + ((b ?: a ?: 0.0) - (a ?: b ?: 0.0)) * e
            val edge = if (late == 0.0) OWN_SIDE + (12 - OWN_SIDE) * held else OWN_SIDE
            val tx = min(j.x(Joint.HAND_R), OWN_SIDE).let { it + (edge - it) * held }
            val ty = j.y(Joint.HAND_R).let { it + (DanceEffects.FLOOR - high * BUILD.leg - it) * held }
            val sx = j.x(Joint.SHOULDER_R); val sy = j.y(Joint.SHOULDER_R)
            if (held == 0.0 && j.x(Joint.HAND_R) <= OWN_SIDE && j.x(Joint.ELBOW_R) <= OWN_SIDE) return
            // The elbow, below the line from shoulder to hand.
            val far = hypot(tx - sx, ty - sy).coerceAtLeast(0.01)
            val long = min(far, BUILD.upperArm + BUILD.foreArm)
            val ux = (tx - sx) / far; val uy = (ty - sy) / far
            val out = sqrt((BUILD.upperArm * BUILD.upperArm - long * long / 4).coerceAtLeast(0.0))
            j.put(Joint.ELBOW_R, min(sx + ux * long / 2 - uy * out, OWN_SIDE), sy + uy * long / 2 + ux * out)
            j.put(Joint.HAND_R, tx, ty)
        }
    }

    /** The hand-drawn pair of a small matrix: the column between them is dark unless both hands are on it. */
    private fun MatrixCanvas.small(moves: List<PairMove>, m: MusicPulse, size: Double, late: Double, b: Int) {
        // A pose is shown a little before its half beat, so it stands there on it.
        fun pose(right: Boolean): List<String> {
            var half = floor((m.t - if (right) late else 0.0) * 2 + 0.12).toInt().coerceAtLeast(0)
            if (size < 0.35) half = half / 2 * 2
            val move = moves[half / Move.PHRASE % moves.size]
            return poses.getValue(move.small[(half + if (right && move.turns) Move.PHRASE / 2 else 0) % Move.PHRASE])
        }
        val one = pose(false); val two = pose(true)
        for (y in one.indices) {
            for (x in 0 until mid) {
                if (one[y][x] == '#') light(x, y, b)
                if (two[y][x] == '#') light(2 * mid - x, y, b)
            }
            if (one[y][mid] == '#' && two[y][mid] == '#') light(mid, y, b)
        }
    }

    /** The left dancer of a small matrix, 5 LEDs wide with a hand to spare on each side; the last column is where joined hands meet. */
    private val POSES: Map<String, List<String>> = mapOf(
        "down" to art("""
            .......
            .......
            ..###..
            ..###..
            ..###..
            ...#...
            .####..
            .#.#...
            ..###..
            ..#.#..
            ..#.#..
            ..#.#.."""),
        "open" to art("""
            .......
            ..###..
            ..###..
            ..###..
            #..#...
            .####..
            ...#...
            ...#...
            ..###..
            ..#.#..
            ..#.#..
            ..#.#.."""),
        "five" to art("""
            .......
            .......
            ..###..
            ..###.#
            ..###.#
            #..#.#.
            #.###..
            .#.#...
            ..###..
            ..#.#..
            ..#.#..
            ..#.#.."""),
        "fivekick" to art("""
            .......
            .......
            ..###..
            ..###.#
            ..###.#
            #..#.#.
            #.###..
            .#.#...
            ..###..
            .#..#..
            .#..#..
            ....#.."""),
        "away" to art("""
            .......
            .......
            .###...
            .###...
            .###...
            ..#....
            .######
            #..#...
            ..###..
            ..#.#..
            ..#.#..
            ..#.#.."""),
        "step" to art("""
            .......
            ..###..
            ..###..
            ..###..
            ...#...
            .####..
            .#.#.#.
            .#.#..#
            ..###..
            ..#.#..
            ..#.#..
            ..#.#.."""),
        "hold" to art("""
            .......
            ..###..
            ..###..
            ..###..
            #..#...
            #.###..
            .#.#.#.
            ...#..#
            ..###..
            ..#.#..
            .#..#..
            ......."""),
        "dip" to art("""
            .......
            .......
            ..###..
            ..###..
            ..###..
            ...#...
            .####..
            .#.#.#.
            ..###.#
            ..#.#..
            .#..#..
            ..#.#.."""),
        "kick" to art("""
            .......
            ..###..
            ..###..
            ..###..
            #..#...
            #.###..
            .#.#.#.
            ...#..#
            .####..
            .#..#..
            .#..#..
            ....#.."""),
        "turn1" to art("""
            .......
            .......
            ..###..
            ..###.#
            ..###.#
            ...#.#.
            ...##..
            ...#...
            ...#...
            ...#...
            ...#...
            ...#..."""),
        "turn2" to art("""
            .......
            .......
            ..###..
            ..###.#
            ..###.#
            ...#.#.
            .####..
            ...#...
            ..###..
            ..#.#..
            ..#.#..
            ..#.#.."""),
        "twist" to art("""
            .......
            .......
            ..###..
            ..###..
            ..###..
            ...#...
            .####..
            .#.#...
            ....#..
            .....#.
            ...##..
            ..#.#.."""),
        "low" to art("""
            .......
            .......
            ..###..
            ..###..
            ..###..
            ...#...
            ..####.
            .#.#.#.
            ...#...
            ..#.#..
            .#...#.
            ..#.#.."""),
        "hop" to art("""
            .......
            ..###..
            ..###..
            ..###..
            #..#.#.
            #.###..
            .#.#...
            ...#...
            .####..
            .#..#..
            ....#..
            ....#.."""),
        "hopdown" to art("""
            .......
            .......
            ..###..
            ..###..
            #.###..
            #..#.#.
            .####..
            ...#...
            ...#...
            ..#.#..
            .#...#.
            ..#.#.."""),
    )

    /** Every pose, and the twist to the other side. */
    val poses: Map<String, List<String>> = POSES + ("twist<" to POSES.getValue("twist").map { it.reversed() })
}
