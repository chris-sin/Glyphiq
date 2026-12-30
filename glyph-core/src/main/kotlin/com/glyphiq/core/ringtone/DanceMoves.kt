package com.glyphiq.core.ringtone

/**
 * The dance moves: everyday social and traditional steps, written out as poses. Poses 0, 2, 4 and 6
 * land on the beats, the odd ones between them. Knees bend on the beat, so the body bounces with it.
 */
internal object DanceMoves {
    private fun arm(upper: Number, fore: Number = upper) = Arm(upper.toDouble(), fore.toDouble())

    /** Hands together before the chest. */
    private val CLAP = arm(38, -112)
    private val EASY = arm(22, 65)
    private val HIP = arm(55, -45)

    /** Four poses, then the same to the other side. */
    private fun bothWays(vararg k: Key) = k.toList() + k.map { it.mirrored }

    /** Step out wide, bring the other foot in and clap; then back the other way. */
    val TWO_STEP = Move("Two-step", false, bothWays(
        Key(arm(55, 100), arm(-20, -60), hip = 0.05, dip = 0.24, lean = -4.0, leftX = -0.55, rightX = 0.55),
        Key(EASY, EASY, hip = 0.3, dip = 0.05, leftX = -0.05, leftUp = 0.2, rightX = 0.55, lean = 3.0),
        Key(CLAP, CLAP, hip = 0.4, dip = 0.2, lean = 7.0, head = 6.0, leftX = 0.2, rightX = 0.55),
        Key(EASY, EASY, hip = 0.2, dip = 0.04, leftX = -0.25, leftUp = 0.16, rightX = 0.55),
    ))

    /** Seen from the side: a knee drives up while the standing foot slides back, then a split landing. */
    val RUNNING_MAN = Move("Running man", false, List(2) {
        listOf(
            // Left foot ahead, right arm ahead; and the other way round two poses later.
            run(front = true, up = false), run(front = false, up = true), run(front = false, up = false), run(front = true, up = true),
        )
    }.flatten())

    /** [front]: the left foot leads. [up]: its knee is on the way up, the other foot sliding under the body. */
    private fun run(front: Boolean, up: Boolean): Key {
        val lead = if (up) 0.3 else 0.45
        val rest = if (up) -0.02 else -0.5
        val lift = if (up) 0.42 else 0.0
        // The left arm's "out" is behind, the right arm's is ahead.
        val back = arm(62, -20); val ahead = arm(-35, -125)
        val rightAhead = arm(35, 125); val rightBack = arm(-62, 20)
        return Key(
            if (front) back else ahead, if (front) rightAhead else rightBack, dip = if (up) 0.04 else 0.2, lean = 7.0,
            leftX = if (front) lead else rest, leftUp = if (front) lift else 0.0, rightX = if (front) rest else lead, rightUp = if (front) 0.0 else lift,
            kneeL = 1.0, kneeR = 1.0, wide = 0.15, slide = true,
        )
    }

    /** A wave runs in through one arm, over the shoulders and out through the other, then back. */
    val ARM_WAVE = Move("Arm wave", false, listOf(
        wave(arm(88, 140), arm(82, 78), -0.16, -5.0, 0.16),
        wave(arm(122, 62), arm(84, 80), -0.08, -3.0, 0.05),
        wave(arm(80, 72), arm(80, 76), 0.0, 0.0, 0.16),
        wave(arm(84, 80), arm(122, 62), 0.08, 3.0, 0.05),
        wave(arm(82, 78), arm(88, 140), 0.16, 5.0, 0.16),
        wave(arm(84, 80), arm(122, 62), 0.08, 3.0, 0.05),
        wave(arm(80, 72), arm(80, 76), 0.0, 0.0, 0.16),
        wave(arm(122, 62), arm(84, 80), -0.08, -3.0, 0.05),
    ))

    private fun wave(l: Arm, r: Arm, hip: Double, lean: Double, dip: Double) = Key(l, r, hip = hip, dip = dip + 0.06, lean = lean, head = lean, leftX = -0.42, rightX = 0.42)

    /** One hand on the hip, the other points at the sky on one beat and across the body on the next. */
    val DISCO = Move("Disco point", false, List(2) {
        listOf(
            Key(HIP, arm(142), hip = 0.2, dip = 0.12, lean = -5.0, head = 8.0, leftX = -0.42, rightX = 0.42),
            Key(HIP, arm(95, 120), hip = 0.05, dip = 0.05, leftX = -0.42, rightX = 0.42),
            Key(HIP, arm(-28, -50), hip = -0.22, dip = 0.24, lean = 6.0, head = -8.0, leftX = -0.42, rightX = 0.42),
            Key(HIP, arm(75, 40), hip = -0.05, dip = 0.05, leftX = -0.42, rightX = 0.42),
        )
    }.flatten())

    /** The harvest dance of Punjab: arms high, shoulders pumping, each knee hopped up twice. */
    val BHANGRA = Move("Bhangra", false, bothWays(hop(true), hop(false), hop(true), hop(false)))

    private fun hop(up: Boolean) = if (up) Key(arm(122, 172), arm(122, 172), hip = 0.12, dip = 0.02, head = -6.0, lean = -4.0, leftX = -0.36, leftUp = 0.46, rightX = 0.2, jump = 0.03)
    else Key(arm(98, 158), arm(98, 158), hip = 0.05, dip = 0.24, leftX = -0.3, rightX = 0.2)

    /** Square elbows, a dead stop on every beat. */
    val ROBOT = Move("Robot", true, listOf(
        bot(arm(90, 0), arm(90, 180), 0.0), bot(arm(90, 0), arm(90, 180), 0.0),
        bot(arm(90, 180), arm(90, 0), 0.0), bot(arm(90, 180), arm(90, 0), 0.0),
        bot(arm(90, 180), arm(90, 180), 9.0), bot(arm(90, 180), arm(90, 180), 9.0),
        bot(arm(90, 0), arm(90, 0), -9.0), bot(arm(90, 0), arm(90, 0), -9.0),
    ))

    private fun bot(l: Arm, r: Arm, lean: Double) = Key(l, r, dip = if (lean == 0.0) 0.06 else 0.16, lean = lean, head = lean, leftX = -0.32, rightX = 0.32)

    /** Out with the feet and up with the arms, then in and down, a jump between each. */
    val JUMP = Move("Jumping jack", false, List(2) {
        listOf(
            Key(arm(138, 150), arm(138, 150), dip = 0.2, leftX = -0.58, rightX = 0.58),
            Key(arm(92, 80), arm(92, 80), dip = 0.02, jump = 0.2, leftX = -0.36, rightX = 0.36, slide = true),
            Key(arm(24, 12), arm(24, 12), dip = 0.2, leftX = -0.16, rightX = 0.16, slide = true),
            Key(arm(80, 95), arm(80, 95), dip = 0.02, jump = 0.2, leftX = -0.36, rightX = 0.36, slide = true),
        )
    }.flatten().let { listOf(it[0].sliding()) + it.drop(1).mapIndexed { i, k -> if (i == 3) k.sliding() else k } })

    private fun Key.sliding() = Key(left, right, hip, dip, lean, head, leftX, leftUp, rightX, rightUp, jump, kneeL, kneeR, wide, yaw, slide = true)

    /** Low in the knees, which swing one way while the arms swing the other. */
    val TWIST = Move("Twist", false, List(2) {
        listOf(twist(1.0, 0.32), twist(0.0, 0.22), twist(-1.0, 0.32), twist(0.0, 0.22))
    }.flatten())

    private fun twist(way: Double, dip: Double) = Key(
        arm(35 + 35 * way, 100 + 25 * way), arm(35 - 35 * way, 100 - 25 * way), hip = 0.12 * way, dip = dip, lean = -7 * way, head = -5 * way,
        kneeL = way, kneeR = way, leftX = -0.24, rightX = 0.24,
    )

    /** Wind up, a full turn on the spot, and arms out to finish; two claps. */
    val SPIN = Move("Spin", false, listOf(
        Key(arm(70, 60), arm(-20, -60), dip = 0.28, lean = -5.0, leftX = -0.2, rightX = 0.2),
        Key(arm(92), arm(92), dip = 0.03, leftX = -0.2, rightX = 0.2, yaw = 120.0),
        Key(arm(60, -60), arm(60, -60), dip = 0.03, leftX = -0.2, rightX = 0.2, yaw = 270.0),
        Key(arm(80, 90), arm(80, 90), dip = 0.03, leftX = -0.2, rightX = 0.2, yaw = 360.0),
        Key(arm(138, 145), arm(138, 145), dip = 0.24, leftX = -0.5, rightX = 0.5),
        Key(arm(90, 60), arm(90, 60), dip = 0.05, leftX = -0.5, rightX = 0.5),
        Key(CLAP, CLAP, dip = 0.22, leftX = -0.5, rightX = 0.5),
        Key(EASY, EASY, dip = 0.05, leftX = -0.35, leftUp = 0.1, rightX = 0.5),
    ))
}
