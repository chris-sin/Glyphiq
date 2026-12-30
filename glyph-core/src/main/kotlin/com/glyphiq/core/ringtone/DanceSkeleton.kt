package com.glyphiq.core.ringtone

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * An arm in degrees, each part measured from hanging straight down: 90 out to its own side, 180 up,
 * negative across the body. [fore] is the forearm's own direction, not its bend.
 */
internal class Arm(val upper: Double, val fore: Double)

/**
 * A dancer's pose at one half beat. Distances are in leg lengths, so one move fits every [Build].
 * [hip]: weight to the right. [dip]: how far the knees bend. [jump]: both feet off the floor.
 * Feet stand at [leftX], [rightX], lifted by [leftUp], [rightUp]. [kneeL], [kneeR]: where the knees
 * point (-1 left, 1 right). [wide]: 1 facing us, near 0 side on. [yaw]: turned round, in degrees.
 * [slide]: a foot that moves on into this pose stays on the floor; otherwise it steps.
 */
internal class Key(
    val left: Arm, val right: Arm, val hip: Double = 0.0, val dip: Double = 0.05, val lean: Double = 0.0, val head: Double = 0.0,
    val leftX: Double = -0.3, val leftUp: Double = 0.0, val rightX: Double = 0.3, val rightUp: Double = 0.0, val jump: Double = 0.0,
    val kneeL: Double = -1.0, val kneeR: Double = 1.0, val wide: Double = 1.0, val yaw: Double = 0.0, val slide: Boolean = false,
) {
    /** The same pose seen in a mirror. */
    val mirrored: Key by lazy {
        Key(right, left, -hip, dip, -lean, -head, -rightX, rightUp, -leftX, leftUp, jump, -kneeR, -kneeL, wide, yaw, slide)
    }
}

/** One dance move: a pose per half beat over four beats, the even ones on the beat. [snap]: stops dead between poses, as a robot does. */
internal class Move(val label: String, val snap: Boolean, val keys: List<Key>) {
    init { require(keys.size == PHRASE) { "$label has ${keys.size} poses" } }

    companion object {
        /** Half beats in a move. */
        const val PHRASE = 8
    }
}

/** A dancer's measures in LEDs: limb lengths never change while it dances. */
internal class Build(val thigh: Double, val shin: Double, val torso: Double, val upperArm: Double, val foreArm: Double, val shoulder: Double, val hips: Double, val neck: Double) {
    val leg = thigh + shin
}

/** Where a dancer's joints are, in LEDs; [z] values are towards us, for what is turned out of the picture. */
internal class Joints {
    /** x, y, z of each joint, in [Joint] order. */
    val at = DoubleArray(Joint.entries.size * 3)
    /** True while the foot stands still on the floor. */
    var leftDown = true
    var rightDown = true
    var facing = 1.0
    fun x(j: Joint) = at[j.ordinal * 3]
    fun y(j: Joint) = at[j.ordinal * 3 + 1]
    fun z(j: Joint) = at[j.ordinal * 3 + 2]
    fun put(j: Joint, x: Double, y: Double, z: Double = 0.0) { at[j.ordinal * 3] = x; at[j.ordinal * 3 + 1] = y; at[j.ordinal * 3 + 2] = z }
    fun length(a: Joint, b: Joint) = sqrt((x(a) - x(b)).let { it * it } + (y(a) - y(b)).let { it * it } + (z(a) - z(b)).let { it * it })
}

internal enum class Joint { HIP, CHEST, HEAD, SHOULDER_L, SHOULDER_R, ELBOW_L, ELBOW_R, HAND_L, HAND_R, HIP_L, HIP_R, KNEE_L, KNEE_R, FOOT_L, FOOT_R }

/**
 * Dances [moves] in turn, four beats each, every second round mirrored if it [mirrors]. A pose is held a moment,
 * then left so that the next one is reached exactly on its half beat; forearms and head trail the
 * body a little. Legs are solved from the feet up, so a standing foot never slides.
 */
internal class Dancer(private val build: Build, private val moves: List<Move>, private val floor: Double, private val centre: Double, private val mirrors: Boolean = true) {
    val joints = Joints()

    /** The move danced at beat [t], and whether it is mirrored. */
    fun moveAt(t: Double): Pair<Move, Boolean> {
        val phrase = floor(t * 2 / Move.PHRASE + 1e-9).toInt()
        return moves[phrase.mod(moves.size)] to turned(phrase)
    }

    private fun key(half: Int): Key {
        val phrase = half.floorDiv(Move.PHRASE)
        val k = moves[phrase.mod(moves.size)].keys[half.mod(Move.PHRASE)]
        return if (turned(phrase)) k.mirrored else k
    }

    private fun turned(phrase: Int) = mirrors && (phrase / moves.size) % 2 == 1

    /** How far the body has gone from the last half beat's pose to the next one's at beat [t], 0..1. */
    fun eased(t: Double): Double {
        val half = floor(t * 2).toInt().coerceAtLeast(0)
        return ease((t * 2 - half).coerceIn(0.0, 1.0), moveAt((half + 1) / 2.0).first.snap)
    }

    /** The joints at beat [t]; [size] 0..1: how big the moves are. */
    fun at(t: Double, size: Double): Joints {
        val half = floor(t * 2).toInt().coerceAtLeast(0)
        val s = (t * 2 - half).coerceIn(0.0, 1.0)
        val a = key(half); val b = key(half + 1)
        val snap = moveAt((half + 1) / 2.0).first.snap
        val e = ease(s, snap)
        fun mix(f: (Key) -> Double) = f(a) + (f(b) - f(a)) * e
        val leg = build.leg
        val grow = 0.35 + 0.65 * size

        val from = a.yaw % 360
        val yaw = (from + (b.yaw - from).coerceAtLeast(0.0) * e) * PI / 180
        val turning = a.yaw % 360 != b.yaw % 360
        val face = cos(yaw)
        joints.facing = face
        val turn = face * mix { it.wide }

        // Feet: a step lifts, a slide doesn't.
        fun foot(x: (Key) -> Double, up: (Key) -> Double): DoubleArray {
            val dx = x(b) - x(a)
            val step = if (b.slide || abs(dx) < 0.02) 0.0 else sin(PI * e) * 0.16
            return doubleArrayOf(centre + (x(a) + dx * e) * leg * (if (turning) face else 1.0), max(mix(up) * grow, step) * leg)
        }
        val jump = mix { it.jump } * grow * leg
        val l = foot({ it.leftX }, { it.leftUp })
        val r = foot({ it.rightX }, { it.rightUp })
        val still = !turning && jump < 0.02
        joints.leftDown = still && l[1] < 0.02 && a.leftX == b.leftX
        joints.rightDown = still && r[1] < 0.02 && a.rightX == b.rightX
        val feet = listOf(l, r)

        // Hips: as high as the bent knees allow, and never out of a foot's reach.
        val hipX = centre + mix { it.hip } * leg
        var hipY = floor - jump - leg * (1 - mix { it.dip } * (0.45 + 0.55 * size))
        feet.forEachIndexed { i, f ->
            val dx = f[0] - (hipX + side(i) * build.hips * turn)
            hipY = max(hipY, floor - jump - f[1] - sqrt((leg * leg * 0.995 - dx * dx).coerceAtLeast(0.0)))
        }
        joints.put(Joint.HIP, hipX, hipY)

        val lean = mix { it.lean } * (0.5 + 0.5 * size) * PI / 180
        val chestX = hipX + sin(lean) * build.torso
        val chestY = hipY - cos(lean) * build.torso
        joints.put(Joint.CHEST, chestX, chestY)

        val late = trail(t)
        val nod = late { it.head } * PI / 180 + lean * 0.5
        joints.put(Joint.HEAD, chestX + sin(nod) * build.neck, chestY - cos(nod) * build.neck)

        val shoulderY = chestY
        for (i in 0..1) {
            val f = feet[i]
            val hx = hipX + side(i) * build.hips * turn
            joints.put(if (i == 0) Joint.HIP_L else Joint.HIP_R, hx, hipY)
            val foot = if (i == 0) Joint.FOOT_L else Joint.FOOT_R
            val fy = floor - jump - f[1]
            // The knee, bent off the line from hip to foot; what doesn't point sideways points at us.
            val dx = f[0] - hx; val dy = fy - hipY
            val d = hypot(dx, dy).coerceIn(abs(build.thigh - build.shin) + 0.01, leg)
            val along = (build.thigh * build.thigh - build.shin * build.shin + d * d) / (2 * d)
            val out = sqrt((build.thigh * build.thigh - along * along).coerceAtLeast(0.0))
            val aim = mix { if (i == 0) it.kneeL else it.kneeR }.coerceIn(-1.0, 1.0)
            val ux = dx / hypot(dx, dy); val uy = dy / hypot(dx, dy)
            joints.put(if (i == 0) Joint.KNEE_L else Joint.KNEE_R, hx + ux * along + uy * out * aim, hipY + uy * along - ux * out * aim, out * sqrt(1 - aim * aim))
            joints.put(foot, hx + ux * d, hipY + uy * d)

            // Arms swing from the shoulder, the forearm a touch later. Small moves stay near hanging loose.
            val sx = chestX + side(i) * build.shoulder * turn
            joints.put(if (i == 0) Joint.SHOULDER_L else Joint.SHOULDER_R, sx, shoulderY)
            fun arm(k: Key) = if (i == 0) k.left else k.right
            val loose = 0.5 + 0.5 * size
            val up = (20 + (mix { arm(it).upper } - 20) * loose) * PI / 180
            val fore = (30 + (late { arm(it).fore } - 30) * loose) * PI / 180
            val tx = side(i) * face; val tz = side(i) * sin(yaw)
            val ex = sx + sin(up) * build.upperArm * tx; val ey = shoulderY + cos(up) * build.upperArm; val ez = sin(up) * build.upperArm * tz
            joints.put(if (i == 0) Joint.ELBOW_L else Joint.ELBOW_R, ex, ey, ez)
            joints.put(if (i == 0) Joint.HAND_L else Joint.HAND_R, ex + sin(fore) * build.foreArm * tx, ey + cos(fore) * build.foreArm, ez + sin(fore) * build.foreArm * tz)
        }
        return joints
    }

    /** Reads a value of the pose a moment ago. */
    private fun trail(t: Double): ((Key) -> Double) -> Double {
        val then = max(0.0, t - TRAIL)
        val half = floor(then * 2).toInt()
        val a = key(half); val b = key(half + 1)
        val e = ease(then * 2 - half, moveAt((half + 1) / 2.0).first.snap)
        return { f -> f(a) + (f(b) - f(a)) * e }
    }

    private fun side(i: Int) = if (i == 0) -1 else 1

    /** Held a moment, then off gently and in gently, there on the next half beat; a [snap] is quick and there a little early. */
    private fun ease(s: Double, snap: Boolean): Double {
        val x = (if (snap) (s - 0.5) / 0.3 else (s - 0.2) / 0.8).coerceIn(0.0, 1.0)
        return min(1.0, x * x * (3 - 2 * x))
    }

    private companion object {
        /** How long the forearms and the head trail the body, in beats. */
        const val TRAIL = 0.06
    }
}
